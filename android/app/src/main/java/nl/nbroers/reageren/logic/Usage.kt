package nl.nbroers.reageren.logic

import java.time.LocalDate
import java.time.ZoneId

// Android's own log of the phone, turned into days. No Android in here, so the tests can use made-up logs.

enum class Kind { OPENED, CLOSED, SCREEN_ON, SCREEN_OFF, UNLOCKED, LOCKED, SHUTDOWN, STARTUP }
/** [app]: the package. [screen]: which screen of that app, because opening a second one closes the first a moment later. */
class LogLine(val at: Long, val kind: Kind, val app: String = "", val screen: String = "")
data class Use(val from: Long, val to: Long, val app: String)
/** The longest time at night without the phone. [looked]: minutes of quick looks in it. */
data class Quiet(val from: Long, val to: Long, val looked: Double)
data class UseDay(val date: LocalDate, val apps: Map<String, Double>, val pickups: Int, val first: Long?, val last: Long?, val quiet: Quiet?) { val minutes: Double get() = apps.values.sum() }

/**
 * When which app was in front, with the screen on and the phone unlocked. [ignore]: the home screen and such.
 * Use that is still going on ends at [now].
 */
fun uses(log: List<LogLine>, now: Long, ignore: Set<String> = emptySet()): List<Use> {
    val out = mutableListOf<Use>()
    var on = true; var locked = false
    var app: String? = null; var screen = ""
    var since: Long? = null; var last = 0L
    fun stop(at: Long) { since?.let { if (at > it) out += Use(it, at, app!!) }; since = null }
    for (e in log) {
        // The phone went off without saying so: what was open ended at the last sign of life
        stop(if (e.kind == Kind.STARTUP) last else e.at)
        when (e.kind) {
            Kind.OPENED -> { app = e.app; screen = e.screen }
            Kind.CLOSED -> if (e.app == app && e.screen == screen) app = null
            Kind.SCREEN_ON -> on = true
            Kind.SCREEN_OFF -> on = false
            Kind.UNLOCKED -> locked = false
            Kind.LOCKED -> locked = true
            Kind.SHUTDOWN, Kind.STARTUP -> { app = null; locked = true }
        }
        if (on && !locked && app != null && app !in ignore) since = e.at
        last = e.at
    }
    stop(now)
    return out
}

private fun LocalDate.hour(h: Int): Long = atTime(h, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
private const val MINUTE = 60000.0

/** Minutes per app from midnight to midnight. */
fun minutesOn(date: LocalDate, uses: List<Use>): Map<String, Double> {
    val from = date.ms(); val to = date.plusDays(1).ms()
    val sum = LinkedHashMap<String, Double>()
    for (u in uses) { val m = (minOf(u.to, to) - maxOf(u.from, from)) / MINUTE; if (m > 0) sum.merge(u.app, m, Double::plus) }
    return sum
}

/** null = the log starts too late for this day. */
fun useDay(date: LocalDate, log: List<LogLine>, uses: List<Use>): UseDay? {
    val start = log.firstOrNull()?.at ?: return null
    if (start > date.ms()) return null
    val from = date.hour(5); val to = date.plusDays(1).hour(5)
    val mine = uses.filter { it.to > from && it.from < to }
    return UseDay(
        date, minutesOn(date, uses), log.count { it.kind == Kind.UNLOCKED && it.at.day() == date }, mine.minOfOrNull { maxOf(it.from, from) }, mine.maxOfOrNull { minOf(it.to, to) },
        if (start <= date.minusDays(1).hour(20)) quiet(date, uses) else null,
    )
}

/** Uses within 10 minutes of each other are one moment with the phone. */
private class Moment(val from: Long, var to: Long, var minutes: Double)

private fun quiet(date: LocalDate, uses: List<Use>): Quiet? {
    val moments = mutableListOf<Moment>()
    for (u in uses) {
        val m = moments.lastOrNull(); val min = (u.to - u.from) / MINUTE
        if (m != null && u.from - m.to <= 10 * MINUTE) { m.to = u.to; m.minutes += min } else moments += Moment(u.from, u.to, min)
    }
    val evening = date.minusDays(1).hour(20); val noon = date.hour(13)
    fun gap(i: Int) = moments[i + 1].from - moments[i].to
    var a = (0 until moments.size - 1).filter { moments[it].to < noon && moments[it + 1].from > evening }
        .maxByOrNull { minOf(moments[it + 1].from, noon) - maxOf(moments[it].to, evening) } ?: return null
    var b = a + 1
    // A quick look in the night doesn't end it. In the evening it does: then you were still up.
    fun look(i: Int) = moments[i].let { it.minutes < 5 && it.from >= date.hour(1) && it.to <= date.hour(7) }
    var looked = 0.0
    while (a > 0 && look(a) && gap(a - 1) >= 60 * MINUTE) looked += moments[a--].minutes
    while (b < moments.size - 1 && look(b) && gap(b) >= 60 * MINUTE) looked += moments[b++].minutes
    return Quiet(moments[a].to, moments[b].from, looked)
}

/** The last day that is completely over: use until 05:00 still belongs to the day before. */
fun lastFullDay(now: Long): LocalDate = now.day().let { if (now >= it.hour(5)) it.minusDays(1) else it.minusDays(2) }
