package nl.nbroers.reageren

import android.app.AppOpsManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Settings
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

/**
 * How the phone is used, from Android's own log (logic/Usage.kt turns it into days). Android keeps that log about a week, so a
 * missed day is caught up later. Minutes per app only go to the private archive; the dashboard's Supabase gets totals.
 */
object Phone {
    const val JOB = 2
    /** The last day that was put in the waiting list, the totals of two weeks, and the totals the dashboard already has. */
    private const val DONE = "usage.done"
    private const val RHYTHM = "usage.rhythm"
    private const val SENT = "usage.sent"
    val KEYS = setOf(DONE, RHYTHM, SENT)
    private const val BACK = 7L

    /** [upTo]: the last day that was collected. */
    data class State(val allowed: Boolean = false, val upTo: LocalDate? = null)
    fun state(context: Context) = State(allowed(context), Prefs(context).get(DONE)?.let(LocalDate::parse))

    /** Noah's own switch in Android. */
    fun allowed(context: Context): Boolean =
        context.getSystemService(AppOpsManager::class.java)?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName) == AppOpsManager.MODE_ALLOWED

    /** Android's page with the switch. */
    fun openSwitch(context: Context) {
        val page = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Not every phone can go straight to this app in that list
        try { context.startActivity(Intent(page).setData(Uri.parse("package:${context.packageName}"))) } catch (e: ActivityNotFoundException) { try { context.startActivity(page) } catch (e: ActivityNotFoundException) { } }
    }
    fun openAppInfo(context: Context) = context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    /** Every few hours, also when the app stays closed. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (jobs.getPendingJob(JOB) != null) return
        jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, SendJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(3 * 3600000L).build())
    }

    fun forget(context: Context) {
        context.getSystemService(JobScheduler::class.java)?.cancel(JOB)
        Archief.drop(context, "phone-days", "phone-use")
        KEYS.forEach { Prefs(context).put(it, null) }
    }

    /** null = Android doesn't give it now, for example when the phone is locked after a restart. */
    private fun log(context: Context, from: Long, to: Long): List<LogLine>? {
        // Some phones throw instead of giving nothing; that may never stop the app
        val events = try { context.getSystemService(UsageStatsManager::class.java)?.queryEvents(from, to) } catch (e: RuntimeException) { null } ?: return null
        val out = mutableListOf<LogLine>()
        while (events.hasNextEvent()) {
            val e = UsageEvents.Event()
            events.getNextEvent(e)
            val kind = when (e.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> Kind.OPENED
                UsageEvents.Event.ACTIVITY_PAUSED -> Kind.CLOSED
                UsageEvents.Event.SCREEN_INTERACTIVE -> Kind.SCREEN_ON
                UsageEvents.Event.SCREEN_NON_INTERACTIVE -> Kind.SCREEN_OFF
                UsageEvents.Event.KEYGUARD_HIDDEN -> Kind.UNLOCKED
                UsageEvents.Event.KEYGUARD_SHOWN -> Kind.LOCKED
                UsageEvents.Event.DEVICE_SHUTDOWN -> Kind.SHUTDOWN
                UsageEvents.Event.DEVICE_STARTUP -> Kind.STARTUP
                else -> null
            } ?: continue
            out += LogLine(e.timeStamp, kind, e.packageName.orEmpty(), e.className.orEmpty())
        }
        return out.sortedBy { it.at }
    }

    /** The home screen and Android itself are not use. */
    private fun ignored(context: Context): Set<String> =
        setOfNotNull("android", "com.android.systemui", context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName)

    private fun name(context: Context, app: String): String =
        try { context.packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } } catch (e: PackageManager.NameNotFoundException) { app }

    private fun one(v: Double) = "%.1f".format(Locale.ROOT, v)

    private fun rows(context: Context, d: UseDay, now: Long): List<JSONObject> {
        val start = Instant.ofEpochMilli(d.date.ms())
        fun utc(t: Long?) = t?.let { Archief.utc(Instant.ofEpochMilli(it)) } ?: ""
        fun row(source: String, id: String) = JSONObject().put("timestamp_utc", Archief.utc(start)).put("timestamp_local", Archief.lokaal(start)).put("source", source).put("collected_at", utc(now)).put("id", id).put("date", d.date.toString())
        val day = row("phone-days", "day-${d.date}").put("minutes", one(d.minutes)).put("pickups", d.pickups).put("first_utc", utc(d.first)).put("last_utc", utc(d.last))
            .put("quiet_start_utc", utc(d.quiet?.from)).put("quiet_end_utc", utc(d.quiet?.to)).put("looked_min", d.quiet?.let { one(it.looked) } ?: "")
        return listOf(day) + d.apps.entries.sortedByDescending { it.value }.filter { it.value >= 0.1 }.map { (app, min) -> row("phone-use", "${d.date}-$app").put("app", name(context, app)).put("minutes", one(min)) }
    }

    /** Puts the days that are over in the waiting list and gives the totals for the dashboard. null = nothing to see. */
    @Synchronized
    internal fun gather(context: Context, now: Long = System.currentTimeMillis()): JSONObject? {
        if (!allowed(context) || !Dash.linked(context)) return null
        val prefs = Prefs(context)
        val today = now.day(); val full = lastFullDay(now)
        // Two days more than needed: a day only counts when the log starts before it
        val log = log(context, today.minusDays(BACK + 2).ms(), now)?.takeIf { it.isNotEmpty() } ?: return null
        val uses = uses(log, now, ignored(context))
        val days = (BACK downTo 0).map { today.minusDays(it) }.mapNotNull { useDay(it, log, uses) }

        val done = prefs.get(DONE)?.let(LocalDate::parse)
        Archief.add(context, days.filter { it.date <= full && (done == null || it.date > done) }.flatMap { rows(context, it, now) })
        if (done == null || full > done) prefs.putNow(DONE, full.toString())

        val before = prefs.get(RHYTHM)?.let { JSONObject(it) } ?: JSONObject()
        val oldest = today.minusDays(14).toString()
        fun kept(key: String, fresh: Map<String, Any>): JSONObject {
            val old = before.optJSONObject(key) ?: JSONObject()
            return (old.keys().asSequence().associateWith { old.get(it) } + fresh).filterKeys { it >= oldest }.toSortedMap().entries.fold(JSONObject()) { o, (k, v) -> o.put(k, v) }
        }
        val totals = JSONObject()
            .put("lastUse", kept("lastUse", days.filter { it.date <= full && it.last != null }.associate { it.date.toString() to Tijd.uur(it.last!!) }))
            .put("screenPhone", kept("screenPhone", days.associate { it.date.toString() to it.minutes.roundToInt() }))
        prefs.put(RHYTHM, totals.toString())
        return JSONObject(totals.toString()).put("at", now)
    }

    /** Collects and sends. What can't be sent now goes later. */
    fun collect(context: Context) {
        val totals = gather(context) ?: return
        Archief.verstuur(context)
        val text = Prefs(context).get(RHYTHM)
        if (text == null || text == Prefs(context).get(SENT)) return
        try { Dash.writeSetting(context, "_phone.rhythm", totals); Prefs(context).put(SENT, text) } catch (e: IOException) { } catch (e: NeedLogin) { }
    }
}
