package nl.nbroers.reageren.logic

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Dates in words, the same rules as parse() in dashboard/widgets/plan-core.js (change both together; tools/fixtures.js
 * compares them): "laundry every sunday 10:00 30 min low". [dayGiven] is false when the day only comes from a time.
 */
data class Parsed(val text: String, val due: LocalDate?, val time: LocalTime?, val minutes: Int?, val rep: JSONObject?, val energy: String?, val exam: Boolean, val dayGiven: Boolean)

private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
private const val DAY_RE = "(?:mon(?:day)?|tue(?:s|sday)?|wed(?:nesday)?|thu(?:r|rs|rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)"
private const val MON_RE = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t|tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)"
private fun dayIdx(w: String) = DAYS.indexOf(w.take(3).lowercase())
private fun dow(d: LocalDate) = d.dayOfWeek.value - 1   // Monday = 0
private fun rep(f: String, d: List<Int>? = null) = JSONObject().put("f", f).apply { if (d != null) put("d", JSONArray(d)) }
private fun repDays(rep: JSONObject): List<Int> = rep.optJSONArray("d")?.let { a -> (0 until a.length()).map { a.getInt(it) } } ?: emptyList()

fun occursOn(rep: JSONObject, day: LocalDate, anchor: LocalDate): Boolean = when (rep.optString("f")) {
    "day" -> true
    "wd" -> dow(day) < 5
    "week" -> dow(day) in repDays(rep).ifEmpty { listOf(dow(anchor)) }
    "month" -> day.dayOfMonth == anchor.dayOfMonth
    else -> false
}

/** First day on (or after) [from] that the repeat falls on. */
fun nextOn(rep: JSONObject, from: LocalDate, inclusive: Boolean, anchor: LocalDate): LocalDate? =
    (if (inclusive) from else from.plusDays(1)).let { first -> (0L until 400L).map { first.plusDays(it) }.firstOrNull { occursOn(rep, it, anchor) } }

fun parseWords(input: String, today: LocalDate): Parsed {
    var s = " ${input.replace(Regex("\\s+"), " ").trim()} "
    var exam = false; var energy: String? = null; var rep: JSONObject? = null; var minutes: Int? = null
    var time: LocalTime? = null; var due: LocalDate? = null

    /** Uses a piece of the text when it matches and [f] accepts it. */
    fun take(re: String, f: (MatchResult) -> Boolean): Boolean {
        val m = Regex(re, RegexOption.IGNORE_CASE).find(s) ?: return false
        if (!f(m)) return false
        s = s.replaceRange(m.range, " ")
        return true
    }
    fun set(day: LocalDate): Boolean { due = day; return true }
    fun date(y: Int?, month: Int, day: Int): LocalDate? {
        fun of(year: Int) = runCatching { LocalDate.of(year, month, day) }.getOrNull()
        val d = of(y ?: today.year) ?: return null
        return if (y == null && d < today) of(today.year + 1) else d
    }

    Regex("^\\s*exam\\s+", RegexOption.IGNORE_CASE).find(s)?.let { exam = true; s = s.replaceRange(it.range, " ") }

    val en = { m: MatchResult -> energy = m.groupValues[1].lowercase().let { if (it.startsWith("med")) "med" else it }; true }
    take("\\s(low|medium|med|high)\\s+energy\\b", en) || take("\\s!(low|medium|med|high)\\b", en) || (!exam && take("\\s(low|medium|med|high)\\s*$", en))

    take("\\s(?:every|each)\\s+($DAY_RE(?:\\s*(?:,|and|&)?\\s*$DAY_RE)*)\\b") { m ->
        val d = m.groupValues[1].lowercase().split(Regex("[\\s,&]+|and")).filter { it.isNotEmpty() }.map { dayIdx(it) }.filter { it >= 0 }.distinct().sorted()
        rep = if (d == listOf(0, 1, 2, 3, 4)) rep("wd") else rep("week", d); true
    } || take("\\s(?:every|each)\\s+(day|weekday|weekdays|week|month)\\b") { m ->
        val w = m.groupValues[1].lowercase(); rep = rep(if (w == "day") "day" else if (w.startsWith("weekday")) "wd" else w); true
    } || take("\\s(daily|weekdays|weekly|monthly)\\b") { m ->
        rep = rep(when (m.groupValues[1].lowercase()) { "daily" -> "day"; "weekdays" -> "wd"; "weekly" -> "week"; else -> "month" }); true
    }

    take("\\s(?:for\\s+)?(\\d+(?:[.,]\\d+)?)\\s*(min|mins|minutes|minute|h|hr|hrs|hour|hours)\\b") { m ->
        val n = m.groupValues[1].replace(',', '.').toDouble()
        val min = (if (m.groupValues[2].startsWith("h", true)) n * 60 else n).let { if (it > 1e6) 0 else it.roundToInt() }
        if (min == 0 || min > 24 * 60) false else { minutes = min; true }
    }

    take("\\s(?:at\\s+)?([01]?\\d|2[0-3])[:.]([0-5]\\d)\\b") { m -> time = LocalTime.of(m.groupValues[1].toInt(), m.groupValues[2].toInt()); true }
        || take("\\s(?:at\\s+)?(\\d{1,2})\\s*(am|pm)\\b") { m ->
            val hh = m.groupValues[1].toInt() % 12 + if (m.groupValues[2].equals("pm", true)) 12 else 0
            time = LocalTime.of(hh, 0); true
        } || take("\\sat\\s+([01]?\\d|2[0-3])\\b") { m -> time = LocalTime.of(m.groupValues[1].toInt(), 0); true }

    take("\\s(?:on\\s+)?(?:today|tod)\\b") { set(today) }
        || take("\\stonight\\b") { if (time == null) time = LocalTime.of(20, 0); set(today) }
        || take("\\s(?:on\\s+)?(?:the\\s+)?day after tomorrow\\b") { set(today.plusDays(2)) }
        || take("\\s(?:on\\s+)?(?:tomorrow|tmrw|tmr|tomorow)\\b") { set(today.plusDays(1)) }
        || take("\\snext week\\b") { set(today.plusDays(7L - dow(today))) }
        || take("\\sin\\s+(\\d{1,3})\\s+(day|days|week|weeks)\\b") { m -> set(today.plusDays(m.groupValues[1].toLong() * if (m.groupValues[2].startsWith("w", true)) 7 else 1)) }
        || take("\\s(?:on\\s+)?(\\d{1,2})[-/](\\d{1,2})(?:[-/](\\d{4}))?\\b") { m -> date(m.groupValues[3].toIntOrNull(), m.groupValues[2].toInt(), m.groupValues[1].toInt())?.let { set(it) } ?: false }
        || take("\\s(?:on\\s+)?(\\d{1,2})(?:st|nd|rd|th)?\\s+$MON_RE\\b(?:\\s+(\\d{4}))?") { m ->
            date(m.groupValues[3].toIntOrNull(), MONTHS.indexOf(m.groupValues[2].take(3).lowercase()) + 1, m.groupValues[1].toInt())?.let { set(it) } ?: false
        } || take("\\s(?:on\\s+)?$MON_RE\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b") { m ->
            date(null, MONTHS.indexOf(m.groupValues[1].take(3).lowercase()) + 1, m.groupValues[2].toInt())?.let { set(it) } ?: false
        } || take("\\s(?:on\\s+|next\\s+|this\\s+)?($DAY_RE)\\b") { m ->
            val want = dayIdx(m.groupValues[1])
            var d = today.plusDays(((want - dow(today) + 7) % 7).toLong())
            if (m.value.contains("next", true) && d == today) d = d.plusDays(7)
            set(d)
        }

    val dayGiven = due != null || rep != null
    rep?.let { r ->
        val from = due ?: today
        if (r.optString("f") == "week" && repDays(r).isEmpty()) r.put("d", JSONArray(listOf(dow(from))))
        nextOn(r, from, true, from)?.let { due = it }
    }
    if (time != null && due == null) due = today
    if (time == null) minutes = null   // a duration only means something with a time
    val text = s.replace(Regex("\\s+"), " ").replace(Regex("\\s(at|on|by|for|every)\\s*$", RegexOption.IGNORE_CASE), "").trim()
    return Parsed(text, due, time, minutes, rep, energy, exam, dayGiven)
}

private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
private val LONG_DAY_YEAR = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.UK)
fun longDay(d: LocalDate): String = d.format(LONG_DAY)

/** "today", "tomorrow", "Tuesday 22 December"; with the year when it's more than half a year away. */
fun dayWords(d: LocalDate, today: LocalDate): String = when (val n = ChronoUnit.DAYS.between(today, d)) {
    -1L -> "yesterday"; 0L -> "today"; 1L -> "tomorrow"
    else -> if (n in -180..180) longDay(d) else d.format(LONG_DAY_YEAR)
}
