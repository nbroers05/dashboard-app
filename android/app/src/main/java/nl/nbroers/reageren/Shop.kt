package nl.nbroers.reageren

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate

/**
 * The Vinted shop that Claude runs from the PC. The PC writes `_vinted.state`; the phone sends commands as rows `_vinted.cmd.<id>`,
 * which the PC handles and deletes, so a row that is still there waits for the PC. Photos go to the bucket vinted-inbox.
 */
object Shop {
    /** [pending]: what the PC still has to handle. */
    data class State(val shop: ShopState? = null, val pending: List<JSONObject> = emptyList(), val offline: Boolean = false) {
        val waitingTodos get() = pending.filter { it.optString("type") == "todo" }.map { it.optString("id") }.toSet()
        fun sentPrice(item: String) = pending.lastOrNull { it.optString("type") == "price" && it.optString("item") == item }?.optDouble("to")
    }
    private const val SEEN_TODOS = "shop.seen.todos"
    private const val SEEN_RUN = "shop.seen.run"
    /** Android's question about notifications was asked. */
    const val ASKED = "shop.asked"
    val KEYS = setOf(SEEN_TODOS, SEEN_RUN, ASKED)
    private const val CHANNEL = "shop"
    const val JOB = 3

    private val flow = MutableStateFlow(State())
    val state: StateFlow<State> = flow
    @Volatile private var checked = 0L
    /** One look at a time, so an old answer never comes after a new one. */
    private val looking = Mutex()

    private fun file(context: Context) = File(File(context.applicationContext.filesDir, "store").apply { mkdirs() }, "shop.json")

    /** The copy on the phone, straight away. */
    fun load(context: Context) {
        if (flow.value.shop != null || !Dash.linked(context)) return
        val copy = file(context).readOrNull()?.let { runCatching { ShopState(JSONObject(it)) }.getOrNull() } ?: return
        flow.value = flow.value.copy(shop = copy)
    }

    @Throws(IOException::class, NeedLogin::class)
    private fun fetch(context: Context): ShopState? {
        val fresh = Dash.shopState(context)?.let { ShopState(it) }
        val known = flow.value.shop
        if (fresh != null && fresh.raw.toString() == known?.raw?.toString()) return known
        // Unlinked while this was on its way: nothing may come back
        synchronized(this) { if (!Dash.linked(context)) return null; if (fresh != null) file(context).replaceText(fresh.raw.toString()) }
        return fresh
    }

    /** At once, or only when it's longer than [age] ago. */
    suspend fun refresh(context: Context, age: Long = 0): Unit = withContext(Dispatchers.IO) {
        if (!Dash.linked(context) || System.currentTimeMillis() - checked < age) return@withContext
        checked = System.currentTimeMillis()
        try {
            looking.withLock {
                val fresh = fetch(context); val waiting = Dash.shopWaiting(context)
                synchronized(this@Shop) { flow.value = if (Dash.linked(context)) State(fresh, waiting) else State() }
            }
        } catch (e: NeedLogin) { // Store says so on every page
        } catch (e: Exception) { flow.value = flow.value.copy(offline = true) }   // no connection, or not what we expected
    }

    /** One command for the PC. An error to show, or null when it worked. */
    suspend fun send(context: Context, type: String, data: JSONObject = JSONObject()): String? = withContext(Dispatchers.IO) {
        try { Dash.shopCommand(context, type, data); refresh(context); null }
        catch (e: NeedLogin) { "Not sent. Link your dashboard again in Settings." }
        catch (e: Exception) { "Not sent, there's no connection. Try it again." }
    }

    suspend fun sendDraft(context: Context, d: Draft, progress: (Int, Int) -> Unit): String? = withContext(Dispatchers.IO) {
        try {
            Photos.send(d, { folder, name, jpeg -> Dash.shopPhoto(context, folder, name, jpeg) }, { Dash.shopCommand(context, "newitem", it) }, progress)
            refresh(context); null
        } catch (e: NeedLogin) { "Not sent. Link your dashboard again in Settings; the photos stay here." }
        catch (e: Exception) { "Not sent (${e.message ?: "no connection"}). The photos stay on this phone, so try it again." }
    }

    /** After unlinking. Photos that aren't sent stay. */
    fun forget(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB)
        synchronized(this) { file(context).delete(); flow.value = State(); checked = 0 }
        KEYS.forEach { Prefs(context).put(it, null) }
    }

    // ---------- Notifications ----------
    /** Every 15 minutes, the shortest Android allows, also when the app is closed. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, ShopJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15 * 60000L).build())
    }
    fun mayNotify(context: Context) = NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** Looks at the shop and tells what's new. */
    @Throws(IOException::class, NeedLogin::class)
    fun check(context: Context) { if (Dash.linked(context)) fetch(context)?.let { s -> flow.value = flow.value.copy(shop = s); tell(context, s) } }

    /** Every new thing once. */
    internal fun tell(context: Context, s: ShopState, today: LocalDate = LocalDate.now()) {
        val prefs = Prefs(context)
        val seen = ShopSeen(prefs.get(SEEN_TODOS).orEmpty().split("\n").filter { it.isNotEmpty() }.toSet(), prefs.get(SEEN_RUN))
        shopNews(s, seen, today).forEach { show(context, it) }
        prefs.put(SEEN_TODOS, (seen.todos + s.openTodos.map { it.id }).toList().takeLast(200).joinToString("\n"))
        prefs.put(SEEN_RUN, s.runEnd)
    }

    private fun show(context: Context, n: ShopNews) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Vinted", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Something to ship, approvals and finished runs" })
        val link = Uri.parse("dashboard://vinted" + (n.todo?.let { "/" + Uri.encode(it) } ?: ""))
        val open = PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW, link, context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        NotificationManagerCompat.from(context).notify("shop-" + (n.todo ?: "run"), 1, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.shop_notify).setContentTitle(n.title).setContentText(n.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(n.text)).setContentIntent(open).setAutoCancel(true).build())
    }
}

class ShopJob : JobService() {
    private var running: kotlinx.coroutines.Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        running = appScope.launch(Dispatchers.IO) {
            // Without a connection the next round is soon enough
            try { Shop.check(app) } catch (e: IOException) { } catch (e: NeedLogin) { } catch (e: org.json.JSONException) { }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { running?.cancel(); return false }
}

/** Where you are in Shoot item. */
sealed interface Flow {
    /** Which kind. [reshootFor]: the item that gets new photos. */
    data class Pick(val reshootFor: String? = null) : Flow
    class Shoot(val draft: Draft, at: Int = 0) : Flow { var index by mutableStateOf(at.coerceIn(0, draft.kind.shots.size)) }
    data class Review(val draft: Draft) : Flow
}

/** What you picked in the Vinted space. Lives as long as the app is open. */
class ShopUi {
    var flow by mutableStateOf<Flow?>(null)
    var filter by mutableStateOf("listed")
    var item by mutableStateOf<String?>(null)
    var allActivity by mutableStateOf(false)
    var doneOpen by mutableStateOf(false)
    var note by mutableStateOf("")
    /** Tapped just now and on its way, so a second tap doesn't send it twice. */
    var busy by mutableStateOf(emptySet<String>())
    /** The to-do from a notification. */
    var focus by mutableStateOf<String?>(null)
    /** The draft that is being sent, and how far it is. */
    var sending by mutableStateOf<Pair<String, String>?>(null)
    var sendError by mutableStateOf<String?>(null)
}

/** What the Vinted screens can do outside themselves. */
interface ShopActions {
    /** An error to show, or null when it worked. */
    suspend fun send(type: String, data: JSONObject = JSONObject()): String?
    suspend fun sendDraft(d: Draft, progress: (Int, Int) -> Unit): String?
    suspend fun refresh()
    fun drafts(): List<Draft>
    fun newDraft(kind: ItemKind, reshootFor: String?): Draft
    fun open(url: String)
    fun mayNotify(): Boolean
    /** Once, when you first open the shop. */
    fun askNotifyOnce()
    /** Android's page with the switch. */
    fun notifySettings()
}

class PhoneShop(private val app: Application) : ShopActions {
    /** Asks Android; the activity fills it in. */
    var askNotify: (() -> Unit)? = null
    override suspend fun send(type: String, data: JSONObject) = appScope.async { Shop.send(app, type, data) }.await()   // finished even when you leave the page
    override suspend fun sendDraft(d: Draft, progress: (Int, Int) -> Unit) = appScope.async { Shop.sendDraft(app, d, progress) }.await()
    override suspend fun refresh() = Shop.refresh(app)
    override fun drafts() = Draft.unsent(app)
    override fun newDraft(kind: ItemKind, reshootFor: String?) = Draft.create(app, kind, reshootFor)
    override fun open(url: String) {
        // The address comes from the shop's data: only a web page
        if (Uri.parse(url).scheme != "https") return
        try { app.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: ActivityNotFoundException) { }
    }
    override fun mayNotify() = Shop.mayNotify(app)
    override fun askNotifyOnce() {
        if (Build.VERSION.SDK_INT < 33 || mayNotify() || !Dash.linked(app) || Prefs(app).get(Shop.ASKED) != null) return
        Prefs(app).put(Shop.ASKED, "1"); askNotify?.invoke()
    }
    override fun notifySettings() =
        app.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
