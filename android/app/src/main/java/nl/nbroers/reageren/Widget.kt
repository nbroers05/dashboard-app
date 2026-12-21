package nl.nbroers.reageren

import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import nl.nbroers.reageren.logic.*
import nl.nbroers.reageren.ui.Day
import nl.nbroers.reageren.ui.Evening

/** Work that has to finish even when the screen it started on is gone. */
val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

/** Draws the widget: what comes next, the first two tasks, New task and Open. */
object Widget {
    const val TICK = "nl.nbroers.reageren.TICK"

    /** From what is on the phone. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        appScope.launch(Dispatchers.IO) { draw(app) }
    }

    fun draw(context: Context) {
        val manager = AppWidgetManager.getInstance(context) ?: return
        val ids = manager.getAppWidgetIds(ComponentName(context, WidgetProvider::class.java))
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        val day = now.day()
        val data = AppData(now, Store.state.value, Agenda.tussen(context, day.ms(), day.plusDays(60).ms()), Agenda.magLezen(context), WeerBron.known(context))
        for (id in ids) manager.updateAppWidget(id, views(context, data, manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT).takeIf { it > 0 } ?: 300))
    }

    /** [height] in dp: how many tasks fit. */
    fun views(context: Context, data: AppData, height: Int = 300): RemoteViews {
        val v = RemoteViews(context.packageName, R.layout.widget)
        val evening = data.part == Part.EVENING
        val p = if (evening) Evening else Day
        fun background(id: Int, day: Int, night: Int) = v.setInt(id, "setBackgroundResource", if (evening) night else day)
        fun text(id: Int, text: String, color: Int) { v.setTextViewText(id, text); v.setTextColor(id, color); v.setViewVisibility(id, if (text.isEmpty()) View.GONE else View.VISIBLE) }
        background(R.id.widget, R.drawable.widget_day, R.drawable.widget_evening)
        background(R.id.add, R.drawable.widget_main_day, R.drawable.widget_main_evening)
        background(R.id.open, R.drawable.widget_button_day, R.drawable.widget_button_evening)
        v.setTextColor(R.id.open, p.ink.toArgb())
        v.setInt(R.id.line, "setBackgroundColor", p.line.toArgb())

        val next = if (data.calendar) nextUp(data.events, data.weather, data.now) else null
        val ink = (if (next?.ah == true) p.onAh else p.ink).toArgb()
        v.setInt(R.id.next, "setBackgroundResource", if (next?.ah == true) R.drawable.widget_ah else 0)
        text(R.id.title, next?.title ?: if (data.calendar) "Nothing planned" else "Open the app to show your calendar", ink)
        text(R.id.unit, next?.bigSub.orEmpty(), if (next?.ah == true) ink else p.muted.toArgb())
        text(R.id.sky, if (next?.ah == true) data.events.filter { it.isAH && it.eind > data.now }.minByOrNull { it.start }?.let { sky(data.weather, maxOf(it.leaveAt, data.now)) }.orEmpty() else "", ink)
        v.setViewVisibility(R.id.number, if (next == null) View.GONE else View.VISIBLE)
        if (next != null) { v.setImageViewBitmap(R.id.number, number(context, next.big, if (next.ah) ink else p.number.toArgb())); v.setContentDescription(R.id.number, next.big) }

        val room = when { height < 215 -> 0; height < 272 -> 1; else -> 2 }
        val rows = data.shared?.let { s -> todoRows(s, data.now).filter { it.today && !it.done }.take(room) }.orEmpty()
        listOf(intArrayOf(R.id.row1, R.id.tick1, R.id.open1, R.id.name1, R.id.sub1), intArrayOf(R.id.row2, R.id.tick2, R.id.open2, R.id.name2, R.id.sub2)).forEachIndexed { i, (row, tick, open, name, sub) ->
            val t = rows.getOrNull(i)
            v.setViewVisibility(row, if (t == null) View.GONE else View.VISIBLE)
            if (t == null) return@forEachIndexed
            text(name, t.name, p.ink.toArgb()); text(sub, t.sub, (if (t.late) p.late else p.muted).toArgb())
            v.setImageViewResource(tick, if (evening) R.drawable.widget_tick_evening else R.drawable.widget_tick_day)
            v.setContentDescription(tick, "${t.name} is done")
            v.setOnClickPendingIntent(tick, tick(context, t))
            v.setOnClickPendingIntent(open, open(context, "today"))
        }
        v.setViewVisibility(R.id.line, if (rows.size > 1) View.VISIBLE else View.GONE)
        text(R.id.empty, if (room == 0 || rows.isNotEmpty()) "" else if (data.shared == null) "Link your dashboard in the app." else "Nothing left for today.", p.muted.toArgb())
        v.setViewVisibility(R.id.buttons, if (height < 150) View.GONE else View.VISIBLE)
        v.setOnClickPendingIntent(R.id.next, open(context, "today"))
        v.setOnClickPendingIntent(R.id.open, open(context, "today"))
        v.setOnClickPendingIntent(R.id.add, open(context, "add"))
        return v
    }

    private fun sky(w: Weer?, at: Long) = when (WeerBron.opMoment(w, at)) { null -> ""; "dry" -> "Dry"; else -> "Rain" }

    private fun open(context: Context, where: String): PendingIntent =
        PendingIntent.getActivity(context, 0, Intent(Intent.ACTION_VIEW, Uri.parse("dashboard://$where"), context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    fun tickIntent(context: Context, t: TodoRow): Intent = Intent(TICK, Uri.Builder().scheme("dashboard").authority("tick").appendPath(t.id).build(), context, WidgetProvider::class.java).putExtra("canvas", t.canvas).putExtra("due", t.day?.toString())
    private fun tick(context: Context, t: TodoRow): PendingIntent = PendingIntent.getBroadcast(context, 0, tickIntent(context, t), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** A widget can't use the app's own letters, so the big number is a small picture. */
    private fun number(context: Context, text: String, color: Int): Bitmap {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, R.font.numbers); this.color = color; letterSpacing = -0.01f
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 50f, context.resources.displayMetrics)
        }
        val box = Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        val bitmap = Bitmap.createBitmap(box.width() + 2, box.height() + 2, Bitmap.Config.ARGB_8888).apply { density = context.resources.displayMetrics.densityDpi }
        Canvas(bitmap).drawText(text, 1f - box.left, 1f - box.top, paint)
        return bitmap
    }
}

class WidgetProvider : AppWidgetProvider() {
    /** Every half hour: first what is on the phone, then the newest from the internet. */
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = work(context) { app ->
        Store.load(app)
        Widget.draw(app)
        WeerBron.refresh(app)
        Store.refresh(app)
        Widget.draw(app)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle?) = work(context) { app -> Store.load(app); Widget.draw(app) }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Widget.TICK) return super.onReceive(context, intent)
        val id = intent.data?.lastPathSegment ?: return
        val canvas = intent.getBooleanExtra("canvas", false)
        val due = intent.getStringExtra("due")?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
        work(context) { app ->
            Store.load(app)
            if (canvas) Store.canvasDone(app, id, true) else Store.change(app, Change.Tick(id, true, System.currentTimeMillis(), due))
            Widget.draw(app)
            Store.refreshTasks(app)
        }
    }

    /** Android gives a widget about 10 seconds; what isn't sent by then, SendLater sends. */
    private fun work(context: Context, block: suspend (Context) -> Unit) {
        val app = context.applicationContext
        val wait: BroadcastReceiver.PendingResult? = goAsync()
        appScope.launch(Dispatchers.IO) { try { if (!within(9000) { block(app) }) SendLater.schedule(app) } finally { wait?.finish() } }
    }
}
/** Waits at most [ms]. The work itself goes on: a request that is busy can't be stopped halfway. */
internal suspend fun within(ms: Long, work: suspend () -> Unit): Boolean {
    val job = appScope.launch(Dispatchers.IO) { work() }
    return withTimeoutOrNull(ms) { job.join(); true } ?: false
}

/** Sends what waits as soon as there's a connection, also when the app is closed or the phone restarted. */
object SendLater {
    private const val ID = 1
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(ID) != null) return
        // The app tries at once itself; this is for when that fails or the app is closed
        jobs.schedule(JobInfo.Builder(ID, ComponentName(context, SendJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true)
            .setMinimumLatency(15000).build())
    }
}

class SendJob : JobService() {
    // One service does both jobs: what waits, and phone use
    private val running = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        running[params.jobId] = appScope.launch(Dispatchers.IO) {
            Store.load(app)
            Phone.collect(app)
            if (Store.state.value.waiting > 0) Store.refreshTasks(app)
            val checkins = Archief.verstuur(app)
            Store.load(app)
            Widget.draw(app)
            // Not linked any more: nothing left to try. Otherwise again later, with longer and longer pauses.
            val s = Store.state.value
            jobFinished(params, params.jobId != Phone.JOB && s.linked && !s.loginExpired && (s.waiting > 0 || (!checkins && !s.archiveExpired)))
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { running.remove(params.jobId)?.cancel(); return true }
}
