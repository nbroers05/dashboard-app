package nl.nbroers.reageren.logic

import nl.nbroers.reageren.Afspraak
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

// Everything that can be measured: its name, where it is stored (data/aggregates/<source>.json) and how to say it.

/** CLOCK: hours since midnight; after midnight it goes on, so 24.5 is 00:30. */
enum class Fmt { HOURS, WHOLE, ONE, PERCENT, EURO, CLOCK }
enum class Span(val days: Int) { WEEK(7), MONTH(30), YEAR(0) }

/**
 * [sum]: the period adds up, otherwise it is an average per day. [range]: a scale that doesn't start at 0, drawn as dots.
 * [live]: is collected every day and only written down when something happened, so an empty day is a 0.
 */
data class Measure(
    val id: String, val name: String, val group: String, val source: String, val key: String, val unit: String, val format: Fmt,
    val sum: Boolean = false, val range: Triple<Int, Int, Int>? = null, val monthly: Boolean = false, val live: Boolean = false,
) {
    /** Stored in minutes, shown in hours. */
    val scale: Double get() = if (format == Fmt.HOURS && !key.endsWith("_h") && !key.endsWith("_hours")) 1 / 60.0 else 1.0
    /** The answers themselves stay closed until there are 120 check-ins. */
    val closed: Boolean get() = group == "checkins" && range != null
}

/** Id and name of the groups, in the order of the screen. */
val GROUPS = listOf("body" to "Body", "checkins" to "Check-ins", "work" to "Work and study", "computer" to "Phone and PC", "music" to "Music", "youtube" to "YouTube",
    "films" to "Films and series", "places" to "Places and travel", "social" to "Messages and searches", "money" to "Money", "weather" to "Weather", "calendar" to "Calendar and moon")

val FAVOURITES = listOf("sleep", "steps", "ah", "mood", "phone", "pc", "music", "films")

val MEASURES: List<Measure> = buildList {
    fun avg(group: String, source: String, id: String, name: String, key: String, unit: String, f: Fmt, range: Triple<Int, Int, Int>? = null) = add(Measure(id, name, group, source, key, unit, f, range = range))
    fun tot(group: String, source: String, id: String, name: String, key: String, unit: String, f: Fmt = Fmt.WHOLE, live: Boolean = false) = add(Measure(id, name, group, source, key, unit, f, sum = true, live = live))
    fun money(id: String, name: String, key: String) = add(Measure(id, name, "money", "money", key, "this year", Fmt.EURO, sum = true, monthly = true))

    avg("body", "body", "sleep", "Sleep", "sleep_h", "a night", Fmt.HOURS)
    avg("body", "body", "steps", "Steps", "steps", "a day", Fmt.WHOLE)
    avg("body", "body", "hrRest", "Resting heart rate", "resting_hr", "beats a minute", Fmt.WHOLE, Triple(50, 60, 70))
    avg("body", "body", "hr", "Average heart rate", "avg_hr", "beats a minute", Fmt.WHOLE, Triple(60, 80, 100))
    for ((id, name) in listOf("mood" to "Mood", "energy" to "Energy", "focus" to "Focus", "stress" to "Stress")) avg("checkins", "checkins", id, name, id, "on average, of 5", Fmt.ONE, Triple(1, 3, 5))
    tot("checkins", "checkins", "checkins", "Check-ins filled in", "checkins", "times", live = true)
    tot("checkins", "checkins", "prompts", "Check-in notifications", "prompts", "times", live = true)
    tot("checkins", "checkins", "answered", "Filled in after a notification", "answered", "times", live = true)
    tot("work", "work", "ah", "AH hours", "ah_hours", "worked", Fmt.HOURS, live = true)
    tot("work", "work", "lectures", "Lectures", "colleges", "times", live = true)
    tot("work", "work", "events", "Appointments", "events", "times", live = true)
    tot("work", "work", "deadlines", "Deadlines", "deadlines", "times", live = true)
    tot("work", "work", "exams", "Exams", "exams", "times", live = true)
    avg("computer", "computer", "phone", "Phone", "phone_min", "a day", Fmt.HOURS)
    avg("computer", "computer", "pickups", "Pickups", "phone_pickups", "a day", Fmt.WHOLE)
    avg("computer", "computer", "phoneLast", "Last use of the day", "phone_last", "on average", Fmt.CLOCK, Triple(18, 23, 28))
    avg("computer", "computer", "pc", "PC", "pc_active_min", "a day", Fmt.HOURS)
    avg("computer", "computer", "pcOn", "PC switched on", "pc_on_min", "a day", Fmt.HOURS)
    tot("computer", "computer", "gaming", "Gaming on Steam", "steam_min", "played", Fmt.HOURS, live = true)
    tot("computer", "computer", "web", "Websites opened", "ff_visits", "times", live = true)
    tot("computer", "computer", "notes", "Notifications", "notifications", "times", live = true)
    tot("computer", "computer", "claudeChats", "Chats with Claude", "claude_chats", "chats")
    tot("computer", "computer", "claudeMsgs", "Messages to Claude", "claude_msgs", "messages")
    tot("computer", "computer", "boots", "PC started", "boots", "times", live = true)
    tot("computer", "computer", "crashes", "PC crashed", "pc_crashes", "times", live = true)
    tot("music", "spotify", "music", "Music", "minutes", "listened", Fmt.HOURS, live = true)
    tot("youtube", "youtube", "videos", "Videos watched", "videos", "videos")
    tot("youtube", "youtube", "ytSearch", "YouTube searches", "searches", "times")
    tot("films", "letterboxd", "films", "Films", "films", "watched", live = true)
    tot("films", "series", "episodes", "Episodes watched", "episodes", "episodes", live = true)
    avg("places", "places", "home", "At home", "home_min", "a day", Fmt.HOURS)
    avg("places", "places", "atWork", "At work", "work_min", "a day", Fmt.HOURS)
    avg("places", "places", "away", "Somewhere else", "away_min", "a day", Fmt.HOURS)
    avg("places", "places", "travel", "On the way", "travel_min", "a day", Fmt.HOURS)
    tot("places", "places", "ov", "In public transport", "ov_min", "travelled", Fmt.HOURS)
    tot("places", "places", "ovTrips", "Public transport trips", "ov_trips", "trips")
    tot("places", "places", "visits", "Places visited", "visits", "visits")
    tot("places", "places", "photos", "Photos taken", "photos", "photos")
    tot("places", "places", "photosGeo", "Photos with a place", "photos_geo", "photos")
    tot("social", "social", "sent", "Messages sent", "sent", "messages")
    tot("social", "social", "received", "Messages received", "received", "messages")
    tot("social", "social", "snapText", "Sent on Snapchat", "sent_snapchat", "messages")
    tot("social", "social", "snaps", "Snaps sent", "sent_snapchat-snaps", "snaps")
    tot("social", "social", "google", "Google searches", "searches", "times")
    money("out", "Money out", "out"); money("in", "Money in", "in")
    money("groceries", "Groceries", "Boodschappen"); money("food", "Food and drink", "Eten en drinken"); money("online", "Online shopping", "Online"); money("transport", "Transport", "Vervoer")
    avg("weather", "weather", "tmax", "Warmest of the day", "tmax", "°C on average", Fmt.ONE, Triple(0, 15, 30))
    avg("weather", "weather", "tmin", "Coldest of the day", "tmin", "°C on average", Fmt.ONE, Triple(-5, 5, 15))
    tot("weather", "weather", "rain", "Rain", "rain_mm", "mm")
    tot("weather", "weather", "sun", "Sunshine", "sun_h", "of sun", Fmt.HOURS)
    avg("weather", "weather", "cloud", "Clouds", "cloud", "of the sky", Fmt.PERCENT)
    avg("weather", "weather", "wind", "Hardest wind", "wind", "km/h on average", Fmt.WHOLE)
    avg("weather", "weather", "daylight", "Daylight", "daylight_h", "a day", Fmt.HOURS)
    tot("calendar", "context", "teaching", "Teaching weeks", "eur_teaching", "days")
    tot("calendar", "context", "examWeeks", "Exam weeks", "eur_exams", "days")
    tot("calendar", "context", "school", "School holidays", "school_vacation", "days")
    tot("calendar", "context", "holidays", "Public holidays", "holiday", "days")
    avg("calendar", "context", "moon", "Moon lit up", "moon", "on average", Fmt.PERCENT)
}
private val BY_ID = MEASURES.associateBy { it.id }
fun measure(id: String): Measure = BY_ID.getValue(id)

fun checkinCount(checkins: JSONObject): Int = checkins.optJSONObject("daily")?.optJSONObject("checkins")?.let { d -> d.keys().asSequence().sumOf { d.optInt(it) } } ?: 0
const val CHECKINS_NEEDED = 120
fun checkinsOpen(checkins: JSONObject): Boolean = checkinCount(checkins) >= CHECKINS_NEEDED

/** The phone's own shifts, in the same shape as a file from the archive. Only days that are over. */
fun ahData(events: List<Afspraak>, now: Long): JSONObject {
    val shifts = events.filter { it.isAH && it.start < now.day().ms() }
    val days = JSONObject()
    shifts.flatMap { listOf(it.start.day(), (it.eind - 1).day()) }.toSet().filter { it < now.day() }.forEach { d -> days.put(d.toString(), workMinutes(shifts, d.ms(), d.plusDays(1).ms(), now).first / 60.0) }
    return JSONObject().put("daily", JSONObject().put("ah_hours", days))
}

/**
 * What the chart shows. [labels]: the days, or the first days of the months. A value is null when nothing was measured.
 * [total]: null = no data at all in this period. [upTo]: set when the data stops more than 3 days ago.
 */
data class Series(val labels: List<LocalDate>, val values: List<Double?>, val total: Double?, val note: String, val upTo: LocalDate?)

private fun Measure.total(v: List<Double?>): Double? = v.filterNotNull().let { if (it.isEmpty()) null else if (sum) it.sum() else it.average() }

fun series(m: Measure, data: JSONObject, span: Span, today: LocalDate): Series {
    val january = today.withDayOfYear(1)
    val months = (0L..11L).map { january.plusMonths(it) }
    if (m.monthly) {
        val values = months.map { moneyOf(m, data, it) }
        val last = months.zip(values).lastOrNull { it.second != null }?.first
        return Series(months, values, m.total(values), yearNote(m, months, values, " Money comes in per month."), last?.withDayOfMonth(last.lengthOfMonth())?.takeIf { it < today.withDayOfMonth(1).minusDays(1) })
    }
    val stored = data.optJSONObject("daily")?.optJSONObject(m.key) ?: JSONObject()
    val yesterday = today.minusDays(1)
    val dates = stored.keys().asSequence().filter { it <= yesterday.toString() && !stored.isNull(it) }.toList()
    val first = dates.minOrNull()?.let(LocalDate::parse)
    val last = if (m.live && first != null) yesterday else dates.maxOrNull()?.let(LocalDate::parse)
    val old = last != null && last < today.minusDays(3)
    val upTo = last.takeIf { old }
    fun value(d: LocalDate): Double? {
        if (first == null || last == null || d < first || d > last) return null
        val key = d.toString()
        return if (stored.has(key) && !stored.isNull(key)) stored.optDouble(key) * m.scale else if (m.sum) 0.0 else null
    }
    if (span == Span.YEAR) {
        val days = months.map { mo -> (0 until mo.lengthOfMonth()).map { value(mo.plusDays(it.toLong())) } }
        val values = days.map { m.total(it) }
        return Series(months, values, m.total(days.flatten()), yearNote(m, months, values, ""), upTo)
    }
    val end = if (old) last!! else yesterday
    val n = span.days
    val labels = (n - 1 downTo 0).map { end.minusDays(it.toLong()) }
    val values = labels.map(::value)
    return Series(labels, values, m.total(values), compareNote(m, values, labels.map { value(it.minusDays(n.toLong())) }), upTo)
}

private fun moneyOf(m: Measure, data: JSONObject, month: LocalDate): Double? {
    val o = data.optJSONObject("monthly")?.optJSONObject(month.toString().take(7)) ?: return null
    return if (m.key == "in" || m.key == "out") o.optDouble(m.key).takeIf { !it.isNaN() } else o.optJSONObject("cats")?.optJSONArray(m.key)?.optDouble(1, 0.0) ?: 0.0
}

private fun yearNote(m: Measure, months: List<LocalDate>, values: List<Double?>, extra: String): String {
    val high = values.filterNotNull().maxOrNull() ?: return ""
    if (high <= 0 && m.range == null) return "None in this period."
    return "${if (m.format == Fmt.CLOCK) "Latest" else "Highest"} in ${monthName(months[values.indexOf(high)])}, with ${say(m, high)}.$extra"
}

private fun compareNote(m: Measure, now: List<Double?>, before: List<Double?>): String {
    val known = now.filterNotNull()
    if (known.isEmpty()) return ""
    if (m.range == null && known.all { it == 0.0 }) return "None in this period."
    // Half a period next to a whole one says nothing
    val enough = { v: List<Double?> -> v.count { it != null } >= if (m.sum) v.size else (v.size + 1) / 2 }
    if (!enough(now) || !enough(before)) return ""
    val diff = m.total(now)!! - m.total(before)!!
    val size = abs(diff).let { if (m.format in setOf(Fmt.HOURS, Fmt.CLOCK) && (it * 60).roundToInt() < 60) "${(it * 60).roundToInt()} min" else if (m.format == Fmt.CLOCK) (it * 60).roundToInt().let { t -> "${t / 60} h %02d".format(t % 60) } else if (m.format == Fmt.PERCENT) "${it.roundToInt()} ${if (it.roundToInt() == 1) "point" else "points"}" else say(m, it) }
    if (size in setOf("0", "0.0", "0 min", "0 points")) return "The same as the ${now.size} days before."
    return "$size ${if (m.format == Fmt.CLOCK) (if (diff > 0) "later" else "earlier") else if (diff > 0) "more" else "less"} than the ${now.size} days before."
}

private val MONTH_NAME = DateTimeFormatter.ofPattern("MMMM", Locale.UK)
fun monthName(d: LocalDate): String = d.format(MONTH_NAME)

/** "7 h 12", "8,229", "3.6", "71%" or "€ 640" */
fun say(m: Measure, v: Double): String = when (m.format) {
    Fmt.HOURS -> if (v >= 24) "${v.roundToInt()} h" else (v * 60).roundToInt().let { "${it / 60} h %02d".format(it % 60) }
    Fmt.ONE -> "%.1f".format(Locale.UK, v).let { if (it == "-0.0") "0.0" else it }
    Fmt.EURO -> euro(v, false)
    Fmt.PERCENT -> "${v.roundToInt()}%"
    Fmt.CLOCK -> (v * 60).roundToInt().let { "%02d:%02d".format(it / 60 % 24, it % 60) }
    Fmt.WHOLE -> "%,d".format(Locale.UK, v.roundToLong())
}

/** The number and what it counts, for the tiles and the list. Money always shows its last month here. */
fun shown(m: Measure, data: JSONObject, span: Span, today: LocalDate): Pair<String, String>? {
    val s = series(m, data, span, today)
    if (m.monthly && span != Span.YEAR) {
        val i = s.values.indexOfLast { it != null }
        return if (i < 0) null else say(m, s.values[i]!!) to "in ${monthName(s.labels[i])}"
    }
    return s.total?.let { say(m, it).let { n -> n to unitFor(m, n) + if (estimated(m, data, span, today)) ", estimated" else "" } }
}
/** Some of the nights in this period were not measured but worked out from phone and PC use. */
fun estimated(m: Measure, data: JSONObject, span: Span, today: LocalDate): Boolean {
    val nights = data.takeIf { m.id == "sleep" }?.optJSONObject("daily")?.optJSONObject("sleep_estimated") ?: return false
    val from = series(m, data, span, today).labels.first().toString()
    return nights.keys().asSequence().any { it >= from && it < today.toString() }
}
fun unitFor(m: Measure, number: String): String = if (number == "1") m.unit.removeSuffix("s") else m.unit

/** The round number at the top of the chart. */
fun topOf(m: Measure, highest: Double): Double {
    if (highest <= 0) return 2.0
    val p = 10.0.pow(floor(log10(highest)))
    val steps = if (p >= 10) listOf(1.0, 1.2, 1.6, 2.0, 4.0, 6.0, 8.0, 10.0) else listOf(1.0, 2.0, 4.0, 6.0, 8.0, 10.0)
    return maxOf((steps.firstOrNull { it * p >= highest } ?: 10.0) * p, if (m.format == Fmt.HOURS) 1.0 else 2.0)
}
fun tickText(m: Measure, v: Double): String {
    fun short(x: Double) = if (x % 1.0 == 0.0) "%.0f".format(Locale.UK, x) else "%.1f".format(Locale.UK, x)
    return when (m.format) { Fmt.HOURS -> "${short(v)} h"; Fmt.PERCENT -> "${short(v)}%"; Fmt.CLOCK -> say(m, v); else -> (if (m.format == Fmt.EURO) "€" else "") + if (v >= 1000) "${short(v / 1000)}k" else short(v) }
}

/** The top lists under a group: title and names. [data] gives a file that is already here, or null. */
fun topLists(group: String, year: Int, data: (String) -> JSONObject?): List<Pair<String, String>> {
    fun top(source: String, key: String): String {
        val sum = HashMap<String, Double>()
        val months = data(source)?.optJSONObject("monthly") ?: return ""
        months.keys().forEach { mo ->
            if (mo.startsWith("$year-")) months.optJSONObject(mo)?.optJSONArray(key)?.let { a -> for (i in 0 until a.length()) a.optJSONArray(i)?.let { sum.merge(it.optString(0), it.optDouble(1, 0.0), Double::plus) } }
        }
        return sum.entries.filter { it.key.isNotBlank() }.sortedWith(compareBy({ -it.value }, { it.key })).take(3).joinToString(", ") { it.key }
    }
    return when (group) {
        "computer" -> listOf("Most used apps on your phone in $year" to top("computer", "phone_apps"), "Most used apps on your PC in $year" to top("computer", "apps"), "Most visited sites in $year" to top("computer", "ff_sites"), "Most notifications in $year" to top("computer", "notif_apps"))
        "music" -> listOf("Most played artists in $year" to top("spotify", "artists"), "Most played songs in $year" to top("spotify", "tracks"))
        "youtube" -> listOf("Most watched channels in $year" to top("youtube", "channels"))
        "films" -> listOf("Your best films from $year" to bestFilms(data("films"), year), "Most watched series in $year" to top("series", "series"))
        "places" -> places(data("places"), year)
        "social" -> listOf("Most messages in $year" to top("social", "apps"))
        else -> emptyList()
    }.filter { it.second.isNotEmpty() }
}

/** Films that came out this year, by your own rating. The file has no date on which you watched them. */
private fun bestFilms(films: JSONObject?, year: Int): String {
    val a = films?.optJSONArray("films") ?: return ""
    return (0 until a.length()).mapNotNull { a.optJSONArray(it) }.filter { it.optString(1) == "$year" && it.optString(2).toDoubleOrNull() != null }
        .sortedWith(compareBy({ -it.optString(2).toDouble() }, { it.optString(0) })).take(3).joinToString(", ") { "${it.optString(0)}, ${it.optString(2).removeSuffix(".0")} stars" }
}

private class Spot(val name: String, val lat: Double, val lng: Double) { var minutes = 0.0 }
private fun places(data: JSONObject?, year: Int): List<Pair<String, String>> {
    val spots = HashMap<String, Spot>()
    val months = data?.optJSONObject("monthly") ?: return emptyList()
    months.keys().forEach { mo ->
        if (mo.startsWith("$year-")) months.optJSONObject(mo)?.optJSONArray("places")?.let { a ->
            for (i in 0 until a.length()) a.optJSONArray(i)?.let { p ->
                val name = when (p.optString(3)) { "HOME" -> "Home"; "WORK", "INFERRED_WORK" -> "Work"; else -> "Place ${p.optInt(0)}" }
                spots.getOrPut(p.optString(0)) { Spot(name, p.optDouble(4), p.optDouble(5)) }.minutes += p.optDouble(1, 0.0)
            }
        }
    }
    val most = spots.values.groupBy { it.name }.mapValues { g -> g.value.sumOf { it.minutes } }.entries.sortedByDescending { it.value }.take(3).joinToString(", ") { it.key }
    val home = spots.values.filter { it.name == "Home" }.maxByOrNull { it.minutes }
    val far = home?.let { h -> spots.values.filter { !it.lat.isNaN() && !it.lng.isNaN() }.maxOfOrNull { km(h, it) } }?.takeIf { it >= 1 }
    return listOf("Where you were most in $year" to most, "Furthest from home in $year" to (far?.let { "%,.0f km".format(Locale.UK, it) } ?: ""))
}
private fun km(a: Spot, b: Spot): Double {
    val r = Math.PI / 180
    val h = Math.sin((b.lat - a.lat) * r / 2).pow(2) + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin((b.lng - a.lng) * r / 2).pow(2)
    return 12742 * Math.asin(Math.sqrt(h.coerceIn(0.0, 1.0)))
}

/** Which files a group needs. */
fun sourcesOf(group: String): List<String> = (MEASURES.filter { it.group == group && it.id != "ah" }.map { it.source } + if (group == "films") listOf("films") else emptyList()).distinct()
