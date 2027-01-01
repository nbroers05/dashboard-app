package nl.nbroers.reageren

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.*
import nl.nbroers.reageren.logic.*
import java.time.LocalDate

/** The data behind the screens. Survives turning the phone. */
class AppModel(private val app: Application) : AndroidViewModel(app), Actions {
    var now by mutableLongStateOf(System.currentTimeMillis()); private set
    private var events by mutableStateOf(emptyList<Afspraak>())
    private var calendar by mutableStateOf(Agenda.magLezen(app))
    private var weather by mutableStateOf(WeerBron.known(app))
    private var checkins by mutableStateOf<Int?>(null)
    private var checkinsOn: LocalDate? = null
    private var crash by mutableStateOf(Prefs(app).get(CRASH))
    private var phone by mutableStateOf(Phone.state(app))
    private val version = Updater.installed(app)
    val state = AppState(now.day(), spaceNamed(Prefs(app).get(SPACE))) { Prefs(app).put(SPACE, it.id) }
    override val shop = PhoneShop(app)
    override val anime = PhoneAnime(app)
    /** Asks Android for the calendar; the activity fills it in. */
    var askPermission: (() -> Unit)? = null
    private var answer: CompletableDeferred<Unit>? = null

    init { Store.load(app); Shop.load(app); if (Dash.linked(app)) { Shop.schedule(app); Server.schedule(app) } }

    fun data(store: Store.State, shop: Shop.State, anime: AnimeState) = AppData(
        now, store, events, calendar, weather,
        (checkins.takeIf { checkinsOn == now.day() } ?: 0).coerceAtLeast(store.shared?.checkins(now.day()) ?: 0).takeIf { store.linked },
        Updater.release?.version?.takeIf { Updater.state == "available" || Updater.state == "downloading" }, version, crash, phone, shop, anime,
    )

    fun tick() { now = System.currentTimeMillis() }

    /** The whole year for the AH hours, and more than a year ahead for the planner. */
    suspend fun loadCalendar() {
        val today = LocalDate.now()
        val from = minOf(today.withDayOfYear(1), today.minusDays(62))
        val allowed = Agenda.magLezen(app)
        val list = withContext(Dispatchers.IO) { Agenda.tussen(app, from.ms(), today.plusDays(400).ms()) }
        calendar = allowed
        if (list != events) events = list
    }
    suspend fun loadWeather() { weather = WeerBron.refresh(app) }
    suspend fun loadCheckins() {
        val day = LocalDate.now()
        withContext(Dispatchers.IO) { Archief.verstuur(app); Archief.checkinsVandaag(app) }?.let { checkins = it; checkinsOn = day }
    }

    suspend fun loadPhone() {
        phone = Phone.state(app)
        if (!phone.allowed || !Dash.linked(app)) return
        Phone.schedule(app)
        withContext(Dispatchers.IO) { Phone.collect(app) }
        phone = Phone.state(app)
    }

    /** From a notification, the widget or the icon. */
    fun open(link: Link) {
        when (link) {
            Link.Today -> state.go(Screen.TODAY)
            Link.Add -> { state.go(Screen.TODAY); state.open = null; state.checkin = false; state.typing = true }
            is Link.Checkin -> { state.go(Screen.TODAY); state.open = null; state.prompt = link.prompt; state.checkin = true }
            is Link.Vinted -> { state.go(Screen.SHOP); state.open = null; state.checkin = false; state.shop.focus = link.todo; appScope.launch { shop.refresh() } }
        }
    }

    override fun change(c: Change) = Store.change(app, c)
    override fun canvas(id: String, done: Boolean) = Store.canvasDone(app, id, done)
    override fun askCalendar() { askPermission?.invoke() }
    override fun phoneSwitch() = Phone.openSwitch(app)
    override fun appInfo() = Phone.openAppInfo(app)
    fun answered() { answer?.complete(Unit); answer = null }
    /** 0.9.0 only asked to read. The first change asks for the rest. */
    override suspend fun mayChange(): Boolean {
        if (!Agenda.mayChange(app)) { val ask = askPermission ?: return false; CompletableDeferred<Unit>().also { answer = it; ask(); it.await() } }
        return Agenda.mayChange(app)
    }
    // In appScope: a move or delete is finished even when you close the app at that moment
    private suspend fun <T> finish(work: suspend () -> T): T = appScope.async { work() }.await()
    override suspend fun hasGuests(e: Afspraak) = withContext(Dispatchers.IO) { Agenda.hasGuests(app, e) }
    override suspend fun move(e: Afspraak, to: LocalDate) = mayChange() && finish { withContext(Dispatchers.IO) { Agenda.move(app, e, to) }.also { loadCalendar(); Widget.refresh(app) } }
    override suspend fun delete(e: Afspraak) = mayChange() && finish { withContext(Dispatchers.IO) { Agenda.delete(app, e) }.also { loadCalendar(); Widget.refresh(app) } }

    override suspend fun link(passphrase: String): String? = finish {
        withContext(Dispatchers.IO) { Dash.link(app, passphrase) }.also { if (Dash.linked(app)) { state.data.clear(); Store.load(app); Store.refresh(app); Widget.refresh(app); Shop.schedule(app); Server.schedule(app); Shop.refresh(app); loadCheckins(); loadPhone() } }
    }
    override fun unlink() {
        appScope.launch { withContext(Dispatchers.IO) { Phone.forget(app); Dash.unlink(app); Shop.forget(app); Server.forget(app); Store.forget(app) }; phone = Phone.state(app); state.data.clear(); checkins = null; Widget.refresh(app) }
    }
    override fun checkUpdate() { appScope.launch { Updater.check(app, force = true) } }
    override fun installUpdate() { appScope.launch { Updater.install(app) } }
    override fun clearCrash() { Prefs(app).put(CRASH, null); crash = null }
    override suspend fun saveCheckin(values: Map<String, Int>, note: String, prompt: Long?): Sent = finish {
        val sent = withContext(Dispatchers.IO) { Archief.checkin(app, values, note, prompt) }
        checkins = (checkins?.takeIf { checkinsOn == LocalDate.now() } ?: Store.state.value.shared?.checkins(LocalDate.now()) ?: 0) + 1; checkinsOn = LocalDate.now()
        Store.load(app)
        if (sent) Sent.YES else if (Archief.expired(app)) Sent.LINK else Sent.LATER
    }
    override suspend fun aggregate(group: String) = Store.aggregate(app, group)

    /** Nothing that still waits for Undo may get lost. */
    fun stop() { state.finish(); Widget.refresh(app) }
}

class MainActivity : ComponentActivity() {
    private val model: AppModel by viewModels()
    private var asked = 0L
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        // Android doesn't show the question any more after two times No: then only its own settings page helps
        if (result.values.any { !it } && System.currentTimeMillis() - asked < 400) startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        model.answered()
        lifecycleScope.launch { model.loadCalendar() }
    }

    private val notify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keepCrashes(applicationContext)
        Prefs(this).cleanUp()
        model.askPermission = { asked = System.currentTimeMillis(); permission.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)) }
        model.shop.askNotify = { if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) }
        if (savedInstanceState == null) follow(intent)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        setContent {
            val store by Store.state.collectAsState()
            val shop by Shop.state.collectAsState()
            val anime by remember { AnimeHome.box(applicationContext).state }.collectAsState()
            val data = model.data(store, shop, anime)
            // Dark icons at the top only on the light morning painting; the bar at the bottom is always dark
            val light = data.part == Part.MORNING && model.state.screen == Screen.TODAY && !model.state.checkin && !model.state.switching && model.state.shop.flow == null
            SideEffect { WindowCompat.getInsetsController(window, window.decorView).run { isAppearanceLightStatusBars = light; isAppearanceLightNavigationBars = false } }
            DashboardApp(data, model.state, model, appScope)
        }
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { live() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); follow(intent) }
    private fun follow(intent: Intent?) { if (intent?.flags?.and(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) intent.data?.let { parseLink(it.toString(), System.currentTimeMillis()) }?.let(model::open) }

    override fun onStop() { super.onStop(); if (!isChangingConfigurations) model.stop() }

    /** Everything that keeps the screen up to date, only while you look at it. */
    private suspend fun live(): Unit = coroutineScope {
        val app = applicationContext
        val watcher = object : ContentObserver(Handler(Looper.getMainLooper())) { override fun onChange(self: Boolean) { launch { model.loadCalendar() } } }
        if (Agenda.magLezen(app)) contentResolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, watcher)
        suspend fun every(ms: Long, work: suspend () -> Unit) { while (true) { work(); delay(ms) } }
        launch { while (true) { model.tick(); delay(60_000 - System.currentTimeMillis() % 60_000 + 50) } }
        launch { every(120_000) { model.loadCalendar() } }
        launch { every(600_000) { model.loadWeather() } }
        launch { every(120_000) { Store.refresh(app) } }
        launch { delay(3000); every(3000) { Store.refreshTasks(app) } }
        launch { every(300_000) { if (Store.state.value.linked) model.loadCheckins() } }
        launch { every(600_000) { model.loadPhone() } }
        // The shop: often while you look at it, else only for the line in the list with spaces
        launch { every(15_000) { Shop.refresh(app, if (model.state.space.id == "vinted") 0 else 120_000) } }
        // The anime list: while you look at it, and as long as something waits to be sent
        launch { every(30_000) { if (model.state.space.id == "anime" || AnimeHome.box(app).state.value.waiting > 0) AnimeHome.sync(app) } }
        launch { Updater.check(app) }
        try { awaitCancellation() } finally { contentResolver.unregisterContentObserver(watcher) }
    }
}

const val CRASH = "crash.last"

/** Keeps the last crash, so Settings can show it. */
private fun keepCrashes(app: Context) {
    val before = Thread.getDefaultUncaughtExceptionHandler()
    if (before is Crash) return
    Thread.setDefaultUncaughtExceptionHandler(Crash(app, before))
}
private class Crash(private val app: Context, private val before: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
    override fun uncaughtException(t: Thread, e: Throwable) {
        try { Prefs(app).putNow(CRASH, "${java.time.LocalDateTime.now().withNano(0)}, version ${Updater.installed(app)}\n" + e.stackTraceToString().take(4000)) } catch (x: Exception) { }
        before?.uncaughtException(t, e)
    }
}
