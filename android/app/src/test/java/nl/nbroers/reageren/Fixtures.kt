package nl.nbroers.reageren

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

val AMS: ZoneId = ZoneId.of("Europe/Amsterdam")
fun d(s: String): LocalDate = LocalDate.parse(s)
fun at(s: String): Long = (if ('T' in s) LocalDateTime.parse(s) else d(s).atStartOfDay()).atZone(AMS).toInstant().toEpochMilli()
fun resource(name: String): String = object {}.javaClass.getResource("/$name")!!.readText()
fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }
fun JSONArray.strings(): List<String> = List(length()) { getString(it) }

/** An appointment in the made-up calendar. */
fun ev(title: String, from: String, to: String, calendar: String = "Own", place: String = "", allDay: Boolean = false) =
    Afspraak(title, place, at(from), at(to), allDay, calendar)
fun ah(from: String, to: String) = ev("AH", from, to, "Work")
