package nl.nbroers.reageren

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import java.io.IOException

/** Messages from the home server: the phone looks at `_server.status` and tells each event once. It only reads. */
object Server {
    private const val SEEN = "server.seen"
    private fun switch(kind: ServerKind) = "server.on." + kind.id
    val KEYS = setOf(SEEN) + ServerKind.values().map { switch(it) }
    private const val CHANNEL = "server"
    const val JOB = 4

    fun isOn(context: Context, kind: ServerKind) = Prefs(context).get(switch(kind))?.let { it == "1" } ?: kind.byDefault
    fun setOn(context: Context, kind: ServerKind, on: Boolean) = Prefs(context).put(switch(kind), if (on) "1" else "0")

    /** Every 15 minutes, like the shop. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, ServerJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15 * 60000L).build())
    }

    /** After unlinking. */
    fun forget(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB)
        KEYS.forEach { Prefs(context).put(it, null) }
    }

    @Throws(IOException::class, NeedLogin::class)
    fun check(context: Context) { if (Dash.linked(context)) tell(context, Dash.serverStatus(context)) }

    internal fun tell(context: Context, status: JSONObject?) {
        // Without permission nothing counts as seen, so it still comes once you allow notifications
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val events = serverEvents(status)
        if (events.isEmpty()) return
        val prefs = Prefs(context)
        val seen = prefs.get(SEEN).orEmpty().split("\n").filter { it.isNotEmpty() }
        serverNews(events, seen.toSet(), ServerKind.values().filter { isOn(context, it) }.toSet()).forEach { show(context, it) }
        prefs.put(SEEN, serverSeen(seen, events).joinToString("\n"))
    }

    private fun show(context: Context, e: ServerEvent) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Server", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "News and problems from your home server" })
        val open = PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW, Uri.parse("dashboard://today"), context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        NotificationManagerCompat.from(context).notify("server-" + e.id, 1, NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.shop_notify).setContentTitle(e.title).setContentText(e.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(e.text)).setContentIntent(open).setAutoCancel(true).build())
    }
}

class ServerJob : JobService() {
    private var running: kotlinx.coroutines.Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        running = appScope.launch(Dispatchers.IO) {
            try { Server.check(app) } catch (e: IOException) { } catch (e: NeedLogin) { } catch (e: org.json.JSONException) { }
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { running?.cancel(); return false }
}
