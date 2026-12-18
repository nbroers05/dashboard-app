package nl.nbroers.reageren.logic

import nl.nbroers.reageren.Afspraak
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

/**
 * AH pay, the same rules as dashboard/widgets/ah.js (change both together; tools/fixtures.js compares them):
 * per minute the wage with the allowance that applies then, unpaid break spread over the shift, hours paid out as a
 * percentage of all hours, holiday allowance and profit share over those together, net = gross × netRatio.
 * The wage settings come from the dashboard's Supabase (`_phone.wage`).
 */
data class Period(val start: LocalDate, val end: LocalDate, val payday: LocalDate, val exact: Boolean)   // end = first day after it
data class ShiftPay(val shift: Afspraak, val paidMinutes: Double, val gross: Double, val extras: Map<String, Double>)
data class PayLine(val name: String, val sub: String, val amount: Double)
data class PayResult(val period: Period, val shifts: List<ShiftPay>, val lines: List<PayLine>, val gross: Double, val net: Double?)
/** Minutes. [days] runs Monday to Sunday: minutes and whether everything that day is worked. */
data class PaySummary(val pay: PayResult, val weekGross: Double, val weekDone: Int, val weekPlanned: Int, val periodDone: Int, val periodPlanned: Int, val days: List<Pair<Int, Boolean>>)

private fun zone(): ZoneId = ZoneId.systemDefault()
internal fun LocalDate.ms(): Long = atStartOfDay(zone()).toInstant().toEpochMilli()
internal fun Long.day(): LocalDate = Instant.ofEpochMilli(this).atZone(zone()).toLocalDate()
internal fun LocalDate.monday(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
internal fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
private fun JSONObject.number(key: String): Double? = if (isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }

fun euro(amount: Double, cents: Boolean): String = "€ " + String.format(Locale.UK, if (cents) "%,.2f" else "%,.0f", amount)
/** 4.5 hours = "4 h 30". */
fun hoursText(minutes: Int): String = "${minutes / 60} h" + if (minutes % 60 == 0) "" else " %02d".format(minutes % 60)
fun percentText(p: Double): String = (if (p % 1.0 == 0.0) "%.0f" else "%.2f").format(Locale.UK, p) + "%"

class Wage(raw: JSONObject) {
    class Rule(val name: String, val percent: Double, val from: Int, val to: Int, val days: Set<String>)
    private val l = normalize(raw)
    val hourly: Double = l.number("hourlyWage") ?: 0.0
    val rules: List<Rule> = l.optJSONArray("allowances").objects().mapNotNull { r ->
        val pct = r.number("percent"); val from = r.optString("from"); val to = r.optString("to")
        if (pct == null || from.isBlank() || to.isBlank()) null else Rule(r.optString("name"), pct, toMin(from), toMin(to), r.optJSONArray("days").strings().toSet())
    }
    val addUp = l.optString("multipleAllowances") == "add"
    private val holidays = l.optJSONArray("holidays").strings().toSet()
    private val breaks = l.optJSONArray("breaks").objects().mapNotNull { b -> b.number("longerThanHours")?.let { h -> b.number("minutes")?.let { h to it } } }.sortedByDescending { it.first }
    private val holidayPct = l.number("holidayPayPercent")
    private val holidayInPeriod = l.optBoolean("holidayPayPerPeriod", false)
    private val profitPct = l.number("profitSharePercent")
    private val paidHours = l.optJSONArray("paidHours").objects().mapNotNull { x -> x.number("percent")?.let { x.optString("name") to it } }
    private val fixed = l.optJSONArray("fixedAllowances").objects().mapNotNull { f -> f.number("amount")?.let { f.optString("name") to it } }
    val netRatio = l.number("netRatio")

    private fun toMin(hhmm: String): Int = hhmm.split(":").let { (it[0].toIntOrNull() ?: 0) * 60 + (it.getOrNull(1)?.toIntOrNull() ?: 0) }

    private val holidayCache = HashMap<Int, Set<LocalDate>>()
    /** Dutch public holidays; Easter by the Gregorian rule. */
    private fun holidaysOf(y: Int): Set<LocalDate> = holidayCache.getOrPut(y) {
        val a = y % 19; val b = y / 100; val c = y % 100; val d = b / 4; val e = b % 4
        val f = (b + 8) / 25; val g = (b - f + 1) / 3; val hh = (19 * a + b - d - g + 15) % 30
        val i = c / 4; val k = c % 4; val l = (32 + 2 * e + 2 * i - hh - k) % 7; val m = (a + 11 * hh + 22 * l) / 451
        val easter = LocalDate.of(y, (hh + l - 7 * m + 114) / 31, (hh + l - 7 * m + 114) % 31 + 1)
        var king = LocalDate.of(y, 4, 27); if (king.dayOfWeek == DayOfWeek.SUNDAY) king = king.minusDays(1)
        mapOf("newyear" to LocalDate.of(y, 1, 1), "easter1" to easter, "easter2" to easter.plusDays(1), "kingsday" to king,
            "liberationday" to LocalDate.of(y, 5, 5), "ascension" to easter.plusDays(39), "whit1" to easter.plusDays(49),
            "whit2" to easter.plusDays(50), "christmas1" to LocalDate.of(y, 12, 25), "christmas2" to LocalDate.of(y, 12, 26),
        ).filterKeys { it in holidays }.values.toSet()
    }

    /** Pay for the part of a shift within [from, to). */
    fun shift(s: Afspraak, from: Long = Long.MIN_VALUE, to: Long = Long.MAX_VALUE): ShiftPay {
        val a = maxOf(s.start, from); val b = minOf(s.eind, to)
        if (b <= a) return ShiftPay(s, 0.0, 0.0, emptyMap())
        var raw = 0.0; var min = 0
        val extras = LinkedHashMap<String, Double>()
        for (t in a until b step 60000L) {
            val dt = Instant.ofEpochMilli(t).atZone(zone())
            val minute = dt.hour * 60 + dt.minute
            val holiday = dt.toLocalDate() in holidaysOf(dt.year)
            val hits = rules.filter { (DAYS[dt.dayOfWeek.value - 1] in it.days || (holiday && "holiday" in it.days)) && minute >= it.from && minute < it.to }
            var pct = 0.0
            if (hits.isNotEmpty()) {
                val top = hits.maxBy { it.percent }
                pct = if (addUp) hits.sumOf { it.percent } else top.percent
                val name = if (addUp) hits.joinToString(" + ") { it.name } else top.name
                extras[name] = (extras[name] ?: 0.0) + 1
            }
            raw += hourly / 60 * (1 + pct / 100)
            min++
        }
        // The unpaid break depends on the whole shift and is spread over it
        val full = (s.eind - s.start) / 3600000.0
        val unpaid = breaks.firstOrNull { full > it.first }?.let { minOf(min.toDouble(), it.second * (min / ((s.eind - s.start) / 60000.0))) } ?: 0.0
        val factor = (min - unpaid) / min
        return ShiftPay(s, min - unpaid, raw * factor, extras.mapValues { it.value * factor })
    }

    fun period(shifts: List<Afspraak>, p: Period): PayResult {
        val rows = shifts.map { shift(it, p.start.ms(), p.end.ms()) }.filter { it.paidMinutes > 0 }.sortedBy { it.shift.start }
        val own = rows.sumOf { it.gross }
        val allHours = if (hourly > 0) own / hourly else 0.0
        val lines = mutableListOf(PayLine("Your shifts", "${hoursText(rows.sumOf { it.paidMinutes }.roundToInt())}, at ${euro(hourly, true)} an hour", own))
        paidHours.forEach { (name, pct) -> (allHours * pct / 100).let { h -> lines += PayLine("$name paid out", hoursText((h * 60).roundToInt()), h * hourly) } }
        val base = lines.sumOf { it.amount }
        fixed.forEach { (name, amount) -> lines += PayLine(name, "Every period", amount) }
        if (holidayInPeriod && holidayPct != null) lines += PayLine("Holiday allowance", percentText(holidayPct), base * holidayPct / 100)
        if (profitPct != null) lines += PayLine("Profit share (WUK)", percentText(profitPct), base * profitPct / 100)
        val gross = lines.sumOf { it.amount }
        return PayResult(p, rows, lines, gross, netRatio?.let { gross * it })
    }

    /** "Sundays count +50%, public holidays +100%, and never both at once." */
    val rulesText: String get() = rules.joinToString(", ") { r -> "${r.name} +${percentText(r.percent)}" }

    companion object {
        private val DAYS = listOf("mon", "tue", "wed", "thu", "fri", "sat", "sun")
        private val OLD_DAY = mapOf("ma" to "mon", "di" to "tue", "wo" to "wed", "do" to "thu", "vr" to "fri", "za" to "sat", "zo" to "sun", "feestdag" to "holiday")
        private val OLD_HOLIDAY = mapOf("nieuwjaar" to "newyear", "pasen1" to "easter1", "pasen2" to "easter2", "koningsdag" to "kingsday",
            "bevrijdingsdag" to "liberationday", "hemelvaart" to "ascension", "pinksteren1" to "whit1", "pinksteren2" to "whit2", "kerst1" to "christmas1", "kerst2" to "christmas2")

        /** Old Dutch field names (before dashboard 1.7.0) to English, like normalize() in ah.js. */
        fun normalize(l: JSONObject): JSONObject {
            if (l.has("hourlyWage") || !l.has("brutoUurloon")) return l
            fun rename(o: JSONObject, vararg names: Pair<String, String>) = JSONObject().apply { names.forEach { (old, new) -> if (o.has(old)) put(new, o.get(old)) } }
            fun words(key: JSONArray?, map: Map<String, String>) = JSONArray(key.strings().map { map[it] ?: it })
            val out = rename(l, "brutoUurloon" to "hourlyWage", "vakantiegeldProcent" to "holidayPayPercent", "vakantiegeldPerPeriode" to "holidayPayPerPeriod",
                "winstuitkeringProcent" to "profitSharePercent", "nettoVerhouding" to "netRatio")
            out.put("allowances", JSONArray(l.optJSONArray("toeslagen").objects().map { rename(it, "naam" to "name", "van" to "from", "tot" to "to", "procent" to "percent").put("days", words(it.optJSONArray("dagen"), OLD_DAY)) }))
            out.put("multipleAllowances", if (l.optString("meerdereToeslagen") == "optellen") "add" else "highest")
            out.put("holidays", words(l.optJSONArray("feestdagen"), OLD_HOLIDAY))
            out.put("breaks", JSONArray(l.optJSONArray("pauzes").objects().map { rename(it, "langerDanUren" to "longerThanHours", "minuten" to "minutes") }))
            out.put("paidHours", JSONArray(l.optJSONArray("uitbetaaldeUren").objects().map { rename(it, "naam" to "name", "procent" to "percent") }))
            out.put("fixedAllowances", JSONArray(l.optJSONArray("vasteToeslagen").objects().map { rename(it, "naam" to "name", "bedrag" to "amount") }))
            return out
        }
    }
}

// An AH period is 4 weeks (Monday to Sunday), then a week in between, then the week with the pay day: an appointment with
// "salaris" or "salary" in its title. LONG: periods of 5 weeks, by first day. Same list as in ah.js.
private val LONG = setOf(LocalDate.of(2026, 11, 30))
private fun LocalDate.periodDays() = if (this in LONG) 35L else 28L

/** The AH period that [now] is in, or null when the calendar has no pay day. */
fun ahPeriod(events: List<Afspraak>, now: Long): Period? {
    val paydays = events.filter { it.titel.contains("salaris", true) || it.titel.contains("salary", true) }.map { it.start.day() }.sorted()
    if (paydays.isEmpty()) return null
    fun endOf(p: LocalDate) = p.monday().minusDays(7)
    fun before(end: LocalDate) = end.minusDays(35).takeIf { it in LONG } ?: end.minusDays(28)
    val today = now.day()
    var start = before(endOf(paydays[0]))
    while (today >= start.plusDays(start.periodDays())) start = start.plusDays(start.periodDays())
    while (today < start) start = before(start)
    val end = start.plusDays(start.periodDays())
    val payday = paydays.firstOrNull { endOf(it) == end }
    return Period(start, end, payday ?: end.plusDays(7), payday != null)
}

/** Minutes worked and still planned between two moments; a shift that is going on counts in both. */
fun workMinutes(shifts: List<Afspraak>, from: Long, to: Long, now: Long): Pair<Int, Int> {
    var done = 0L; var planned = 0L
    shifts.forEach { s ->
        val a = maxOf(s.start, from); val b = minOf(s.eind, to)
        if (b > a) { done += (minOf(b, now) - a).coerceAtLeast(0); planned += (b - maxOf(a, now)).coerceAtLeast(0) }
    }
    return (done / 60000).toInt() to (planned / 60000).toInt()
}

fun paySummary(events: List<Afspraak>, wage: Wage, now: Long): PaySummary? {
    val p = ahPeriod(events, now) ?: return null
    val shifts = events.filter { it.isAH }
    val monday = now.day().monday()
    val week = workMinutes(shifts, monday.ms(), monday.plusDays(7).ms(), now)
    val period = workMinutes(shifts, p.start.ms(), p.end.ms(), now)
    val days = (0L..6L).map { i -> workMinutes(shifts, monday.plusDays(i).ms(), monday.plusDays(i + 1).ms(), now).let { (it.first + it.second) to (it.second == 0) } }
    return PaySummary(wage.period(shifts, p), shifts.sumOf { wage.shift(it, monday.ms(), monday.plusDays(7).ms()).gross }, week.first, week.second, period.first, period.second, days)
}
