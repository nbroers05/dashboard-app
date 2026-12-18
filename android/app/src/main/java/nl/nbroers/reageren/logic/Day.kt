package nl.nbroers.reageren.logic

import nl.nbroers.reageren.Afspraak
import nl.nbroers.reageren.Shared
import nl.nbroers.reageren.Tijd
import nl.nbroers.reageren.Weer
import nl.nbroers.reageren.WeerBron
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private const val MIN = 60000L
/** Minutes before a shift to leave home. */
const val LEAVE_MINUTES = 25

// ---------- Part of the day (theme and painting) ----------
enum class Part { MORNING, AFTERNOON, EVENING }

/** Only the clock times of [rise] and [set] count, so yesterday's weather still works. */
fun dayPart(now: Long, rise: Long?, set: Long?): Part {
    fun time(ms: Long): LocalTime = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime()
    val t = time(now)
    return when {
        t < (rise?.let { time(it) } ?: LocalTime.of(7, 0)) || t >= (set?.let { time(it) } ?: LocalTime.of(20, 0)) -> Part.EVENING
        t.hour < 12 -> Part.MORNING
        else -> Part.AFTERNOON
    }
}

/** What the app calls an appointment: "AH" in the calendar is Appie. */
val Afspraak.name: String get() = if (isAH) "Appie" else titel
val Afspraak.leaveAt: Long get() = start - LEAVE_MINUTES * MIN
private fun weekday(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK))

// ---------- Next up ----------
data class NextUp(val title: String, val big: String, val bigSub: String, val note: String, val ah: Boolean)

private fun timed(events: List<Afspraak>) = events.filter { !it.heleDag && !it.isCanvas && it.eind > it.start }.sortedBy { it.start }

/** What you are doing, or what comes next. null = nothing in sight. */
fun nextUp(events: List<Afspraak>, weather: Weer?, now: Long): NextUp? {
    val list = timed(events).filter { it.eind > now }
    val coming = list.firstOrNull { it.start > now }
    // What's going on now, unless you have to leave for work before it ends
    val busy = list.firstOrNull { it.start <= now }?.takeIf { b -> coming == null || !coming.isAH || coming.leaveAt >= b.eind }
    val e = busy ?: coming ?: return null
    val today = now.day(); val day = e.start.day()
    val from = Tijd.uur(e.start); val to = Tijd.uur(e.eind)
    val after = list.firstOrNull { it.start >= e.eind }?.let { a ->
        val d = a.start.day()
        when {
            d == maxOf(day, today) -> "After that: ${a.name} at ${Tijd.uur(a.start)}."
            d == today.plusDays(1) -> "Tomorrow: ${a.name} at ${Tijd.uur(a.start)}."
            ChronoUnit.DAYS.between(today, d) < 7 -> "On ${weekday(d)}: ${a.name} at ${Tijd.uur(a.start)}."
            else -> ""
        }
    }.orEmpty()
    return when {
        busy != null && e.isAH -> NextUp("Now: Appie, $from to $to", to, "you're done", weatherAt(weather, null, e.eind).ifEmpty { after }, true)
        busy != null -> NextUp("Now: ${e.name}", to, "it ends", after, false)
        e.isAH && day == today -> NextUp("Next: Appie, $from to $to", Tijd.uur(e.leaveAt), "leave home", weatherAt(weather, e.leaveAt, e.eind).ifEmpty { after }, true)
        else -> {
            val title = "Next: ${e.name}" + if (day == today) "" else ", ${dayWords(day, today)}"
            if (e.isAH) NextUp(title, Tijd.uur(e.leaveAt), "leave home", "From $from to $to.", true) else NextUp(title, from, "until $to", after, false)
        }
    }
}

/** "Dry on the way there. Rain around 21:30." */
private fun weatherAt(w: Weer?, there: Long?, back: Long): String {
    val a = there?.let { WeerBron.opMoment(w, it) }
    val b = WeerBron.opMoment(w, back)
    if (a == "dry" && b == "dry") return "Dry on the way there and back."
    return listOfNotNull(a?.let { if (it == "dry") "Dry on the way there." else "Rain on the way there." }, b?.let { if (it == "dry") "Dry on the way back." else "Rain around ${Tijd.uur(back)}." }).joinToString(" ")
}

/** The sentence on the painting. */
fun headline(events: List<Afspraak>, weather: Weer?, now: Long): String {
    val today = now.day()
    val list = timed(events)
    val next = list.firstOrNull { it.start > now && it.start.day() == today }
    if (next != null) {
        val dry = weather?.let { WeerBron.zin(it, now) }.orEmpty().removeSuffix(", next 2 hours").replaceFirstChar { it.lowercase() }
        return "${short(next.name)} at ${Tijd.uur(next.start)}" + (if (dry.isEmpty()) "" else ", and $dry") + "."
    }
    val busy = list.firstOrNull { it.start <= now && it.eind > now }
    if (busy != null) return "${short(busy.name)} until ${Tijd.uur(busy.eind)}."
    val early = list.firstOrNull { it.start.day() == today.plusDays(1) }?.takeIf { Tijd.uur(it.start) < "10:00" }
    val start = if (list.any { it.start.day() == today }) "Done for today." else "Nothing planned today."
    val evening = Tijd.uur(now) >= "18:00"
    return when {
        early != null -> "$start ${short(early.name)} tomorrow at ${Tijd.uur(early.start)}."
        evening && list.isNotEmpty() -> "$start Nothing early tomorrow."
        else -> start
    }
}
private fun short(s: String) = if (s.length <= 22) s else s.take(21).trimEnd() + "…"

// ---------- To do ----------
data class TodoRow(val id: String, val name: String, val sub: String, val late: Boolean, val done: Boolean, val canvas: Boolean, val day: LocalDate?, val today: Boolean, val timed: Boolean = false, val repeats: Boolean = false)

private fun lateText(day: LocalDate, today: LocalDate) = ChronoUnit.DAYS.between(day, today).let { if (it == 1L) "1 day late" else "$it days late" }
fun repeatText(rep: JSONObject?) = when (rep?.optString("f")) { "day" -> "every day"; "wd" -> "every weekday"; "week" -> "every week"; "month" -> "every month"; else -> null }
fun taskTime(t: JSONObject): LocalTime? = t.optString("time").takeIf { it.isNotBlank() }?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

/** Tasks and Canvas together: late first, then by time. What you ticked today stays until midnight; [keep] = just ticked here. */
fun todoRows(shared: Shared, now: Long, keep: Set<String> = emptySet()): List<TodoRow> {
    val today = now.day()
    class Sorted(val row: TodoRow, val at: Long)
    val rows = mutableListOf<Sorted>()
    for (t in shared.tasks) {
        val done = t.optBoolean("done")
        if (done && t.optLong("doneAt").takeIf { it > 0 }?.day() != today) continue
        val day = dueDay(t); val time = taskTime(t)
        val late = day != null && day < today
        val sub = when {
            day == null -> "No date"
            late -> lateText(day, today)
            else -> listOfNotNull(if (day == today) time?.let { "At $it" } else dayWords(day, today).replaceFirstChar { it.uppercase() } + (time?.let { " at $it" } ?: ""), repeatText(t.optJSONObject("rep")))
                .joinToString(", ").replaceFirstChar { it.uppercase() }
        }
        val at = if (day == null) Long.MAX_VALUE else day.atTime(time ?: LocalTime.MAX).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        rows += Sorted(TodoRow(t.optString("id"), t.optString("text"), sub, late, done, false, day, day != null && day <= today, time != null, t.has("rep")), at)
    }
    for (c in shared.canvas) {
        val day = c.due.day()
        val done = c.id in shared.canvasDone
        if (done && day != today && c.id !in keep) continue
        val late = day < today || (!c.allDay && c.due < now)
        rows += Sorted(TodoRow(c.id, c.title, when {
            day < today -> lateText(day, today)
            late -> "Was due at ${Tijd.uur(c.due)}"
            day == today -> if (c.allDay) "Hand in today" else "Hand in before ${Tijd.uur(c.due)}"
            else -> dayWords(day, today).replaceFirstChar { it.uppercase() } + if (c.allDay) "" else ", before ${Tijd.uur(c.due)}"
        }, late, done, true, day, day <= today), c.due)
    }
    return rows.sortedWith(compareBy({ !it.row.late }, { it.at })).map { it.row }
}

// ---------- Planner ----------
/** An appointment from the calendar or a task with a time. */
class PlanItem(val event: Afspraak?, val task: JSONObject?) {
    val name: String = event?.name ?: task!!.optString("text")
    val start: Long = event?.start ?: dueDay(task!!)!!.atTime(taskTime(task)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val end: Long = event?.eind ?: (start + task!!.optInt("dur", 60).coerceAtLeast(5) * MIN)
    val allDay: Boolean = event?.heleDag ?: false
    val ah: Boolean = event?.isAH ?: false
    val school: Boolean = event?.isCollege ?: false
    val key: String = event?.let { "e${it.eventId}-${it.start}" } ?: "t${task!!.optString("id")}"
    fun on(day: LocalDate) = start < day.plusDays(1).ms() && (end > day.ms() || (end == start && start >= day.ms()))
}

/** Canvas stands under Deadlines, so not here. */
fun planItems(events: List<Afspraak>, shared: Shared?): List<PlanItem> =
    events.filter { !it.isCanvas }.map { PlanItem(it, null) } +
        shared?.tasks.orEmpty().filter { !it.optBoolean("done") && dueDay(it) != null && taskTime(it) != null }.map { PlanItem(null, it) }

/** Place in the day view, in dp. */
class Placed(val item: PlanItem, val top: Float, val height: Float, val column: Int, val columns: Int)
class DayLayout(val allDay: List<PlanItem>, val timed: List<Placed>, val firstHour: Int, val lastHour: Int)

const val HOUR_DP = 46f
private const val LEAST_DP = 44f

fun layoutDay(items: List<PlanItem>, day: LocalDate, now: Long): DayLayout {
    val here = items.filter { it.on(day) }
    val (allDay, timed) = here.partition { it.allDay }
    // Clock hours, so the two days a year that the clock changes look like any other day
    fun hour(ms: Long): Float = when { ms <= day.ms() -> 0f; ms >= day.plusDays(1).ms() -> 24f
        else -> Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { it.hour + it.minute / 60f } }
    class Span(val item: PlanItem, val from: Float, val to: Float) { var column = 0; var columns = 1 }
    val spans = timed.map { i -> hour(i.start).let { from -> Span(i, from, maxOf(hour(i.end), from + LEAST_DP / HOUR_DP)) } }.sortedWith(compareBy({ it.from }, { -it.to }))
    var first = spans.minOfOrNull { it.from }?.toInt() ?: 9
    var last = spans.maxOfOrNull { kotlin.math.ceil(hour(it.item.end)).toInt() } ?: 10
    if (now.day() == day) hour(now).let { first = minOf(first, it.toInt()); last = maxOf(last, kotlin.math.ceil(it).toInt()) }
    last = last.coerceIn(first + 1, 24)
    // Appointments that touch each other share the width
    val group = mutableListOf<Span>(); var groupEnd = 0f
    fun close() { val n = (group.maxOfOrNull { it.column } ?: 0) + 1; group.forEach { it.columns = n }; group.clear() }
    for (s in spans) {
        if (s.from >= groupEnd) close()
        s.column = (0..group.size).first { c -> group.none { it.column == c && it.to > s.from } }
        groupEnd = if (group.isEmpty()) s.to else maxOf(groupEnd, s.to)
        group += s
    }
    close()
    return DayLayout(allDay, spans.map { Placed(it.item, (it.from - first) * HOUR_DP, (it.to - it.from) * HOUR_DP, it.column, it.columns) }, first, last)
}

fun countWords(n: Int) = if (n == 1) "One thing" else (listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten").getOrNull(n) ?: "$n") + " things"

fun daySummary(items: List<PlanItem>, day: LocalDate): String {
    val here = items.filter { it.on(day) }
    if (here.isEmpty()) return "Nothing planned, the whole day is free."
    val timed = here.filter { !it.allDay }
    if (timed.isEmpty()) return "${countWords(here.size)} planned, all day."
    return "${countWords(here.size)} planned, from ${Tijd.uur(maxOf(timed.minOf { it.start }, day.ms()))} to ${Tijd.uur(timed.maxOf { it.end }.coerceAtMost(day.plusDays(1).ms()))}."
}

fun weekSentence(items: List<PlanItem>, monday: LocalDate): String {
    val days = (0L..6L).map { monday.plusDays(it) }.associateWith { d ->
        items.filter { !it.allDay && it.on(d) }.sumOf { (minOf(it.end, d.plusDays(1).ms()) - maxOf(it.start, d.ms())) }
    }
    val most = days.maxByOrNull { it.value }!!
    return if (most.value == 0L) "Nothing planned this week." else "${weekday(most.key)} is your fullest day this week."
}

data class Deadline(val name: String, val date: String, val left: String, val late: Boolean)

/** Canvas that isn't handed in and your exams, late first. */
fun deadlines(shared: Shared, now: Long): List<Deadline> {
    val today = now.day()
    fun left(day: LocalDate) = when (val n = ChronoUnit.DAYS.between(today, day)) { 0L -> "today"; 1L -> "tomorrow"; else -> "in $n days" }
    fun date(d: LocalDate) = if (d == today) "Today" else dayWords(d, today).let { if (it == "tomorrow") longDay(d) else it }
    val canvas = shared.canvas.filter { it.id !in shared.canvasDone }.map { c ->
        val d = c.due.day()
        c.due to if (d < today) Deadline(c.title, "Was due on ${longDay(d)}", lateText(d, today), true)
        else if (!c.allDay && c.due < now) Deadline(c.title, "Was due at ${Tijd.uur(c.due)}", "late", true)
        else Deadline(c.title, date(d) + if (c.allDay) "" else if (d == today) " before ${Tijd.uur(c.due)}" else ", before ${Tijd.uur(c.due)}", left(d), false)
    }
    val exams = shared.exams.filter { it.at > now }.map { x -> x.at.day().let { d -> x.at to Deadline("${x.course} exam", "${date(d)}, ${Tijd.uur(x.at)}", left(d), false) } }
    return (canvas + exams).sortedBy { it.first }.map { it.second }
}
