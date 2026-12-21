package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MeasuresTest {
    private val today = d("2026-12-18")
    /** days back from today -> value */
    private fun daily(key: String, vararg v: Pair<Int, Double>) = JSONObject().put("daily", JSONObject().put(key, JSONObject().apply { v.forEach { (n, x) -> put(today.minusDays(n.toLong()).toString(), x) } }))
    private fun all(from: Int, to: Int, v: Double) = (from..to).map { it to v }.toTypedArray()

    @Test fun missingDayIsLeftOutOfAnAverage() {
        val s = series(measure("steps"), daily("steps", 1 to 8000.0, 3 to 4000.0, 7 to 0.0), Span.WEEK, today)
        assertEquals(listOf(0.0, null, null, null, 4000.0, null, 8000.0), s.values)
        assertEquals("a stored 0 counts", 4000.0, s.total!!, 0.01); assertNull(s.upTo)
        assertEquals(d("2026-12-11"), s.labels.first()); assertEquals(d("2026-12-17"), s.labels.last())
    }
    @Test fun todayIsNotOver() = assertEquals(5.0, series(measure("prompts"), daily("prompts", 0 to 9.0, 1 to 5.0), Span.WEEK, today).total!!, 0.0)
    @Test fun oldDataEndsOnItsLastDay() {
        val s = series(measure("videos"), daily("videos", *all(50, 70, 2.0)), Span.WEEK, today)
        assertEquals(d("2026-10-29"), s.upTo); assertEquals(d("2026-10-29"), s.labels.last()); assertEquals(14.0, s.total!!, 0.0)
        assertNull("3 days is not old", series(measure("steps"), daily("steps", 3 to 1.0), Span.WEEK, today).upTo)
        assertNotNull(series(measure("steps"), daily("steps", 4 to 1.0), Span.WEEK, today).upTo)
    }
    @Test fun noFilmIsZeroFilms() {
        val s = series(measure("films"), daily("films", 40 to 1.0, 3 to 2.0), Span.WEEK, today)
        assertEquals(listOf(0.0, 0.0, 0.0, 0.0, 2.0, 0.0, 0.0), s.values); assertNull(s.upTo)
        assertEquals("None in this period.", series(measure("films"), daily("films", 40 to 1.0), Span.WEEK, today).note)
    }
    @Test fun beforeTheFirstDayIsUnknown() = assertEquals(listOf(null, null, null, null, null, 1.0, 0.0), series(measure("gaming"), daily("steam_min", 2 to 60.0), Span.WEEK, today).values)
    @Test fun comparesWithTheDaysBefore() {
        fun note(m: String, key: String, vararg v: Pair<Int, Double>) = series(measure(m), daily(key, *v), Span.WEEK, today).note
        assertEquals("1,000 more than the 7 days before.", note("steps", "steps", *all(1, 7, 6000.0), *all(8, 14, 5000.0)))
        assertEquals("30 min less than the 7 days before.", note("pc", "pc_active_min", *all(1, 7, 60.0), *all(8, 14, 90.0)))
        assertEquals("1 point more than the 7 days before.", note("cloud", "cloud", *all(1, 7, 51.0), *all(8, 14, 50.0)))
        assertEquals("The same as the 7 days before.", note("steps", "steps", *all(1, 14, 5000.0)))
        assertEquals("nothing to compare with", "", note("steps", "steps", *all(1, 7, 5000.0)))
        assertEquals("half a week of a sum says nothing", "", note("videos", "videos", *all(1, 10, 5.0)))
    }
    @Test fun year() {
        val s = series(measure("steps"), daily("steps", 1 to 8000.0, 2 to 6000.0, 60 to 9000.0, 400 to 99999.0), Span.YEAR, today)
        assertEquals(12, s.values.size); assertEquals(7000.0, s.values[11]!!, 0.0); assertEquals(9000.0, s.values[9]!!, 0.0); assertNull(s.values[0])
        assertEquals("Highest in October, with 9,000.", s.note); assertEquals(d("2026-01-01"), s.labels[0])
    }
    @Test fun money() {
        val data = JSONObject("""{"monthly":{"2026-09":{"in":800,"out":700.4,"cats":{"Boodschappen":[0,150]}},"2026-10":{"in":900,"out":650,"cats":{"Eten en drinken":[5,80]}},"2025-10":{"in":1,"out":1,"cats":{}}}}""")
        val s = series(measure("out"), data, Span.WEEK, today)
        assertEquals(1350.4, s.total!!, 0.01); assertEquals(d("2026-10-31"), s.upTo); assertEquals("Highest in September, with € 700. Money comes in per month.", s.note)
        assertEquals("€ 650" to "in October", shown(measure("out"), data, Span.WEEK, today)); assertEquals("€ 1,350" to "this year", shown(measure("out"), data, Span.YEAR, today))
        assertEquals("€ 0" to "in October", shown(measure("groceries"), data, Span.MONTH, today)); assertEquals("€ 80" to "in October", shown(measure("food"), data, Span.MONTH, today))
    }
    @Test fun nothingMeasured() {
        MEASURES.forEach { m -> Span.entries.forEach { assertNull(m.id, series(m, JSONObject(), it, today).total); assertNull(shown(m, JSONObject(), it, today)) } }
    }
    @Test fun checkinsOpenAt120() {
        assertFalse(checkinsOpen(daily("checkins", 1 to 59.0, 2 to 60.0))); assertTrue(checkinsOpen(daily("checkins", 1 to 60.0, 2 to 60.0))); assertFalse(checkinsOpen(JSONObject()))
        assertEquals(listOf("mood", "energy", "focus", "stress"), MEASURES.filter { it.closed }.map { it.id })
    }
    @Test fun everyMeasureHasItsPlace() {
        assertEquals(65, MEASURES.size); assertEquals(65, MEASURES.map { it.id }.toSet().size); assertEquals(65, MEASURES.map { it.source to it.key }.toSet().size)
        assertEquals(GROUPS.map { it.first }.toSet(), MEASURES.map { it.group }.toSet()); FAVOURITES.forEach { measure(it) }
    }
    @Test fun hoursAndNumbers() {
        assertEquals("7 h 12", say(measure("sleep"), 7.2)); assertEquals("38 h", say(measure("music"), 38.4)); assertEquals("-0.4", say(measure("tmin"), -0.4)); assertEquals("0.0", say(measure("tmin"), -0.04))
        assertEquals("1" to "time", shown(measure("boots"), daily("boots", 2 to 1.0), Span.WEEK, today)); assertEquals("1 h 30" to "a day", shown(measure("pc"), daily("pc_active_min", 1 to 90.0), Span.WEEK, today))
        assertEquals(8.0, topOf(measure("sleep"), 7.9), 0.0); assertEquals(12000.0, topOf(measure("steps"), 11800.0), 0.0); assertEquals("12k", tickText(measure("steps"), 12000.0)); assertEquals("0.5 h", tickText(measure("pc"), 0.5)); assertEquals("€400", tickText(measure("out"), 400.0))
    }
    @Test fun clockTimes() {
        val m = measure("phoneLast"); fun data(vararg v: Pair<Int, Double>) = daily("phone_last", *v)
        assertEquals("23:30", say(m, 23.5)); assertEquals("after midnight", "00:20", say(m, 24 + 1 / 3.0)); assertEquals("05:00", say(m, 29.0)); assertEquals("24:00 is 00:00", "00:00", say(m, 23.999))
        assertEquals("23:00", tickText(m, 23.0)); assertEquals("04:00", tickText(m, 28.0))
        assertEquals("the average of 23:00 and 01:00 is midnight", "00:00" to "on average", shown(m, data(1 to 23.0, 2 to 25.0), Span.WEEK, today))
        assertEquals("30 min later than the 7 days before.", series(m, data(*all(1, 7, 24.0), *all(8, 14, 23.5)), Span.WEEK, today).note)
        assertEquals("1 h 30 earlier than the 7 days before.", series(m, data(*all(1, 7, 22.0), *all(8, 14, 23.5)), Span.WEEK, today).note)
        assertEquals("Latest in December, with 00:30.", series(m, data(1 to 24.5, 40 to 23.0), Span.YEAR, today).note)
    }
    @Test fun estimatedSleepSaysSo() {
        val m = measure("sleep"); val data = daily("sleep_h", 1 to 7.0, 40 to 8.0)
        assertEquals("7 h 00" to "a night", shown(m, data, Span.WEEK, today)); assertFalse(estimated(m, data, Span.WEEK, today))
        data.getJSONObject("daily").put("sleep_estimated", JSONObject().put("2026-12-17", 1))
        assertEquals("7 h 00" to "a night, estimated", shown(m, data, Span.WEEK, today)); assertTrue(estimated(m, data, Span.YEAR, today)); assertFalse(estimated(measure("steps"), data, Span.WEEK, today))
        data.getJSONObject("daily").put("sleep_estimated", JSONObject().put("2026-11-08", 1)); assertFalse("not in this week", estimated(m, data, Span.WEEK, today))
    }
    @Test fun phoneApps() {
        val file = JSONObject("""{"monthly":{"2026-12":{"apps":[["Firefox",9]],"phone_apps":[["WhatsApp",90],["YouTube",200]]}}}""")
        assertEquals(listOf("Most used apps on your phone in 2026" to "YouTube, WhatsApp", "Most used apps on your PC in 2026" to "Firefox"), topLists("computer", 2026) { file })
    }
    @Test fun ownShifts() {
        val data = ahData(Sample.events, at("2026-12-18T18:00"))
        val s = series(measure("ah"), data, Span.WEEK, today)
        assertEquals(listOf(0.0, 4.5, 0.0, 0.0, 0.0, 4.5, 0.0), s.values); assertEquals("today is not over", 9.0, s.total!!, 0.0)
        assertNull("no shifts", series(measure("ah"), ahData(emptyList(), at("2026-12-18T18:00")), Span.WEEK, today).total)
    }
    @Test fun lists() {
        val files = mapOf("spotify" to JSONObject("""{"monthly":{"2026-01":{"artists":[["A",10],["B",30]],"tracks":[]},"2026-02":{"artists":[["A",25],["C",1],["D",0.5]]},"2025-01":{"artists":[["Old",999]]}}}"""),
            "films" to JSONObject("""{"films":[["Good",2026,4.5,"",3.1,10],["Best","2026",5,"",null,0],["Unrated",2026,null,"",4,1],["Older",2025,5,"",4,1]]}"""),
            "places" to JSONObject("""{"monthly":{"2026-03":{"places":[[1,900,3,"HOME",52.0,4.5],[2,100,3,"WORK",52.0,4.6],[7,50,1,"UNKNOWN",43.0,4.5]]}}}"""))
        assertEquals(listOf("Most played artists in 2026" to "A, B, C"), topLists("music", 2026) { files[it] })
        assertEquals(listOf("Your best films from 2026" to "Best, 5 stars, Good, 4.5 stars"), topLists("films", 2026) { files[it] })
        assertEquals(listOf("Where you were most in 2026" to "Home, Work, Place 7", "Furthest from home in 2026" to "1,001 km"), topLists("places", 2026) { files[it] })
        assertEquals(emptyList<Any>(), topLists("computer", 2026) { null }); assertEquals(listOf("letterboxd", "series", "films"), sourcesOf("films"))
    }
}
