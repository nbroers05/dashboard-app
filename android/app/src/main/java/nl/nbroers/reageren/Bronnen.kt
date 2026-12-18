package nl.nbroers.reageren

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.pow

// ---------- The phone's calendar ----------
// AH = "AH" as a separate word in the title (like the dashboard); Canvas = calendar with "Canvas" in its name.
data class Afspraak(
    val titel: String,
    val plek: String,
    val start: Long,
    val eind: Long,
    val heleDag: Boolean,
    val agenda: String,
    val eventId: Long = 0,
    private val mine: Boolean = false,   // may be changed on this phone, and doesn't repeat
) {
    /** Can be moved or deleted here. AH, lectures and Canvas come in by themselves. */
    val editable get() = mine && !isAH && !isCollege && !isCanvas
    /** The same appointment on another day, at the same clock time. */
    fun movedTo(to: LocalDate): Afspraak {
        val zone = ZoneId.systemDefault()
        val days = java.time.temporal.ChronoUnit.DAYS.between(Instant.ofEpochMilli(start).atZone(zone).toLocalDate(), to)
        fun shift(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().plusDays(days).atZone(zone).toInstant().toEpochMilli()
        return Afspraak(titel, plek, shift(start), shift(eind), heleDag, agenda, eventId, mine)
    }
    val isAH get() = !heleDag && AH.containsMatchIn(titel)
    val isCanvas get() = agenda.contains("canvas", ignoreCase = true)
    val isCollege get() = !isCanvas && (COLLEGE.containsMatchIn(agenda) || COLLEGE.containsMatchIn(titel))

    companion object {
        private val AH = Regex("""\bAH\b""")
        private val COLLEGE = Regex("""(?i)rooster|timetable|erasmus|\beur\b|college|lecture|werkgroep|tutorial""")
    }
}

object Agenda {
    fun magLezen(context: Context) = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun tussen(context: Context, van: Long, tot: Long): List<Afspraak> {
        if (!magLezen(context)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, van)
            ContentUris.appendId(it, tot)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
            CalendarContract.Instances.VISIBLE, CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.RRULE, CalendarContract.Instances.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Instances.ORIGINAL_ID,
        )
        val out = mutableListOf<Afspraak>()
        try {
            context.contentResolver.query(uri, cols, null, null, "${CalendarContract.Instances.BEGIN} ASC")?.use { c ->
                while (c.moveToNext()) {
                    if (c.getInt(7) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    val agenda = c.getString(5) ?: ""
                    // Not hidden calendars, except Canvas (that one is hidden on the PC too and has its own box)
                    if (c.getInt(6) == 0 && !agenda.contains("canvas", true)) continue
                    val allDay = c.getInt(4) == 1
                    var start = c.getLong(2)
                    var end = c.getLong(3)
                    if (allDay) {
                        // All-day events are at UTC midnight: convert to the own day
                        val zone = ZoneId.systemDefault()
                        start = Instant.ofEpochMilli(start).atZone(ZoneId.of("UTC")).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                        end = Instant.ofEpochMilli(end).atZone(ZoneId.of("UTC")).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
                    }
                    out += Afspraak(c.getString(0) ?: "(no title)", c.getString(1) ?: "", start, end, allDay, agenda,
                        c.getLong(8), c.getString(9).isNullOrBlank() && c.getString(11).isNullOrBlank() && c.getInt(10) >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR)
                }
            }
        } catch (e: SecurityException) { }
        return out
    }

    fun mayChange(context: Context) = context.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Someone else is invited: changing it would send them a mail. Looked up when you open the appointment. */
    fun hasGuests(context: Context, a: Afspraak): Boolean = try {
        context.contentResolver.query(CalendarContract.Attendees.CONTENT_URI, arrayOf(CalendarContract.Attendees._ID),
            "${CalendarContract.Attendees.EVENT_ID} = ?", arrayOf(a.eventId.toString()), null)?.use { it.count > 1 } ?: false
    } catch (e: SecurityException) { true }

    private fun uri(a: Afspraak) = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, a.eventId)

    /** To another day, at the same clock time. */
    fun move(context: Context, a: Afspraak, to: LocalDate): Boolean {
        if (!a.editable || !mayChange(context)) return false
        val b = a.movedTo(to)
        // All-day events are kept at UTC midnight
        fun store(ms: Long) = if (a.heleDag) Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli() else ms
        val v = ContentValues().apply { put(CalendarContract.Events.DTSTART, store(b.start)); put(CalendarContract.Events.DTEND, store(b.eind)) }
        return try { context.contentResolver.update(uri(a), v, null, null) > 0 } catch (e: SecurityException) { false }
    }

    fun delete(context: Context, a: Afspraak): Boolean {
        if (!a.editable || !mayChange(context)) return false
        return try { context.contentResolver.delete(uri(a), null, null) > 0 } catch (e: SecurityException) { false }
    }

    fun dagStart(dag: LocalDate = LocalDate.now()) = dag.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    fun weekStart(): LocalDate = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}

// ---------- Weather (Open-Meteo) and rain (Buienradar), Rotterdam ----------
data class Weer(val temp: Double?, val code: Int?, val regen: List<Pair<Long, Double>>, val zonOnder: Long?, val perUur: Map<Long, Double> = emptyMap(), val zonOp: Long? = null)

object WeerBron {
    private const val LAT = 51.92
    private const val LON = 4.48
    const val REGEN_MIN = 0.1

    /** The last weather that came in, also for the widget. */
    @Volatile var last: Weer? = null; private set
    private var at = 0L
    /** The last weather, or after a restart only the last sunrise and sunset: they decide between day and evening. */
    fun known(context: Context): Weer? = last ?: Prefs(context).get("sun")?.split(" ")?.mapNotNull { it.toLongOrNull() }?.takeIf { it.size == 2 }?.let { (up, down) -> Weer(null, null, emptyList(), down, zonOp = up) }
    /** At most once every 10 minutes. Without a connection the last one stays. */
    suspend fun refresh(context: Context): Weer? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (last == null || System.currentTimeMillis() - at > 9 * 60000) haal().let { if (it.perUur.isNotEmpty() || it.regen.isNotEmpty()) { last = it; at = System.currentTimeMillis(); if (it.zonOp != null && it.zonOnder != null) Prefs(context).put("sun", "${it.zonOp} ${it.zonOnder}") } }
        known(context)
    }

    fun haal(): Weer {
        var temp: Double? = null
        var code: Int? = null
        var zonOnder: Long? = null
        var zonOp: Long? = null
        val perUur = HashMap<Long, Double>()
        try {
            val j = JSONObject(Web.get("https://api.open-meteo.com/v1/forecast?latitude=$LAT&longitude=$LON&current=temperature_2m,weather_code&daily=sunrise,sunset&hourly=precipitation&timeformat=unixtime&timezone=Europe%2FAmsterdam&forecast_days=7"))
            j.optJSONObject("current")?.let { temp = it.optDouble("temperature_2m"); code = it.optInt("weather_code") }
            j.optJSONObject("daily")?.optJSONArray("sunset")?.let { if (it.length() > 0) zonOnder = it.getLong(0) * 1000 }
            j.optJSONObject("daily")?.optJSONArray("sunrise")?.let { if (it.length() > 0) zonOp = it.getLong(0) * 1000 }
            j.optJSONObject("hourly")?.let { h ->
                val t = h.optJSONArray("time"); val p = h.optJSONArray("precipitation")
                if (t != null && p != null) for (i in 0 until minOf(t.length(), p.length())) perUur[t.getLong(i) * 1000] = p.optDouble(i, 0.0)
            }
        } catch (e: Exception) { }
        val regen = try { buienradar() } catch (e: Exception) { emptyList() }
        return Weer(temp, code, regen, zonOnder, perUur, zonOp)
    }

    // "val|HH:MM" per 5 minutes, next 2 hours; mm/h = 10^((val-109)/32)
    private fun buienradar(): List<Pair<Long, Double>> {
        val text = Web.get("https://gpsgadget.buienradar.nl/data/raintext?lat=$LAT&lon=$LON")
        val now = System.currentTimeMillis()
        val zone = ZoneId.of("Europe/Amsterdam")
        val today = LocalDate.now(zone)
        return text.lines().mapNotNull { line ->
            val parts = line.trim().split("|")
            if (parts.size != 2) return@mapNotNull null
            val v = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
            val (h, m) = parts[1].trim().split(":").map { it.toIntOrNull() ?: return@mapNotNull null }
            var t = today.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
            if (t < now - 12 * 3600000) t += 24 * 3600000   // after midnight
            t to (if (v == 0) 0.0 else 10.0.pow((v - 109) / 32.0))
        }
    }

    fun zin(w: Weer, now: Long): String {
        val slots = w.regen.filter { it.first + 5 * 60000 > now }
        if (slots.isEmpty()) return omschrijving(w.code)
        val nat = slots.firstOrNull { it.second >= REGEN_MIN } ?: return "Dry, next 2 hours"
        if (nat.first <= now) {
            val droog = slots.dropWhile { it.second >= REGEN_MIN }.firstOrNull()
            return if (droog != null) "Rain until ${Tijd.uur(droog.first)}" else "Rain, next 2 hours"
        }
        return "Dry until ${Tijd.uur(nat.first)}"
    }

    /** "dry", "rain" or "showers" at a moment: within 2 hours from Buienradar, after that per hour from Open-Meteo; null = too far away. */
    fun opMoment(w: Weer?, ms: Long): String? {
        w ?: return null
        w.regen.firstOrNull { ms >= it.first && ms < it.first + 5 * 60000 }?.let { return if (it.second >= REGEN_MIN) "rain" else "dry" }
        val uur = ms - Math.floorMod(ms, 3600000L)
        val mm = w.perUur[uur] ?: return null
        return if (mm >= 0.2) "showers" else "dry"
    }

    fun omschrijving(code: Int?) = when (code) {
        null -> ""
        0 -> "Clear"
        1, 2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        in 85..86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> ""
    }
}

object Tijd {
    private val zone get() = ZoneId.systemDefault()
    fun uur(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime().let { "%02d:%02d".format(it.hour, it.minute) }
}
