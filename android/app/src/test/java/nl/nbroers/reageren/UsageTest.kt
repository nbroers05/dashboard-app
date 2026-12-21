package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import nl.nbroers.reageren.logic.Kind.*
import org.junit.Assert.*
import org.junit.Test

class UsageTest {
    private val log = mutableListOf(LogLine(at("2026-12-16T09:00"), SCREEN_OFF))
    private fun line(t: String, k: Kind, app: String = "", screen: String = "") { log += LogLine(at(t), k, app, screen) }
    private fun wake(t: String) { line(t, SCREEN_ON); line(t, UNLOCKED) }
    private fun sleep(t: String) { line(t, SCREEN_OFF); line(t, LOCKED) }
    /** Unlock, use one app, lock. */
    private fun use(from: String, to: String, app: String = "chat") { wake(from); line(from, OPENED, app, "a"); line(to, CLOSED, app, "a"); sleep(to) }
    private val now = at("2026-12-20T12:00")
    private fun list() = uses(log.sortedBy { it.at }, now, setOf("home"))
    private fun on(date: String) = useDay(d(date), log.sortedBy { it.at }, list())

    @Test fun minutesAndPickups() {
        use("2026-12-18T10:00", "2026-12-18T10:20"); use("2026-12-18T12:00", "2026-12-18T12:10", "maps"); use("2026-12-18T13:00", "2026-12-18T13:05")
        val u = on("2026-12-18")!!
        assertEquals(mapOf("chat" to 25.0, "maps" to 10.0), u.apps); assertEquals(3, u.pickups); assertEquals(35.0, u.minutes, 0.01)
        assertEquals(at("2026-12-18T10:00"), u.first); assertEquals(at("2026-12-18T13:05"), u.last)
    }
    @Test fun overMidnightIsSplit() {
        use("2026-12-18T23:50", "2026-12-19T00:30")
        assertEquals(10.0, on("2026-12-18")!!.minutes, 0.01); assertEquals(30.0, on("2026-12-19")!!.minutes, 0.01)
        assertEquals("belongs to the evening", at("2026-12-19T00:30"), on("2026-12-18")!!.last); assertNull(on("2026-12-19")!!.last)
    }
    @Test fun homeScreenAndLockScreenDontCount() {
        wake("2026-12-18T10:00"); line("2026-12-18T10:00", OPENED, "home"); line("2026-12-18T10:10", CLOSED, "home"); sleep("2026-12-18T10:10")
        line("2026-12-18T11:00", SCREEN_ON); line("2026-12-18T11:00", OPENED, "clock"); line("2026-12-18T11:10", SCREEN_OFF)
        assertEquals(0.0, on("2026-12-18")!!.minutes, 0.01); assertEquals(1, on("2026-12-18")!!.pickups); assertNull(on("2026-12-18")!!.last)
    }
    @Test fun screenOffEndsItEvenWithoutAClosedLine() {
        wake("2026-12-18T10:00"); line("2026-12-18T10:00", OPENED, "video"); line("2026-12-18T10:30", SCREEN_OFF); line("2026-12-18T10:30", LOCKED)
        assertEquals(30.0, on("2026-12-18")!!.minutes, 0.01)
    }
    @Test fun aSecondScreenOfTheSameApp() {
        wake("2026-12-18T10:00"); line("2026-12-18T10:00", OPENED, "chat", "a"); line("2026-12-18T10:05", OPENED, "chat", "b"); line("2026-12-18T10:06", CLOSED, "chat", "a"); line("2026-12-18T10:20", CLOSED, "chat", "b"); sleep("2026-12-18T10:20")
        assertEquals(20.0, on("2026-12-18")!!.minutes, 0.01)
    }
    @Test fun emptyBatteryStopsAtTheLastLine() {
        wake("2026-12-18T10:00"); line("2026-12-18T10:00", OPENED, "video"); line("2026-12-18T10:15", OPENED, "chat"); line("2026-12-18T14:00", STARTUP)
        assertEquals(15.0, on("2026-12-18")!!.minutes, 0.01)
    }
    @Test fun halfALogIsNoDay() {
        log.clear(); use("2026-12-18T10:00", "2026-12-18T10:20"); use("2026-12-19T10:00", "2026-12-19T10:20")
        assertNull(on("2026-12-18")); assertNotNull(on("2026-12-19"))
        log.clear(); use("2026-12-18T22:30", "2026-12-18T22:40"); use("2026-12-19T10:00", "2026-12-19T10:20"); assertNull("the evening before isn't complete", on("2026-12-19")!!.quiet)
        log.clear(); assertNull(on("2026-12-19"))
    }
    @Test fun theNight() {
        use("2026-12-17T21:00", "2026-12-17T23:40"); use("2026-12-18T07:45", "2026-12-18T08:00")
        assertEquals(Quiet(at("2026-12-17T23:40"), at("2026-12-18T07:45"), 0.0), on("2026-12-18")!!.quiet)
    }
    @Test fun aLookInTheNight() {
        use("2026-12-17T21:00", "2026-12-17T23:40"); use("2026-12-18T04:00", "2026-12-18T04:02"); use("2026-12-18T07:45", "2026-12-18T08:00")
        assertEquals(Quiet(at("2026-12-17T23:40"), at("2026-12-18T07:45"), 2.0), on("2026-12-18")!!.quiet)
    }
    @Test fun aLookBeforeBedStartsTheNight() {
        use("2026-12-17T20:30", "2026-12-17T21:00"); use("2026-12-17T23:55", "2026-12-17T23:57"); use("2026-12-18T07:45", "2026-12-18T08:00")
        assertEquals(at("2026-12-17T23:57"), on("2026-12-18")!!.quiet!!.from)
    }
    @Test fun awakeInTheNightEndsIt() {
        use("2026-12-17T21:00", "2026-12-17T23:00"); use("2026-12-18T04:00", "2026-12-18T04:40"); use("2026-12-18T07:45", "2026-12-18T08:00")
        assertEquals(at("2026-12-17T23:00") to at("2026-12-18T04:00"), on("2026-12-18")!!.quiet!!.let { it.from to it.to })
    }
    @Test fun aQuietAfternoonIsNoNight() {
        use("2026-12-17T21:00", "2026-12-17T23:59"); for (h in 0..12) use("2026-12-18T%02d:10".format(h), "2026-12-18T%02d:50".format(h)); use("2026-12-18T22:00", "2026-12-18T22:10")
        assertTrue(on("2026-12-18")!!.quiet!!.let { it.to - it.from <= 3600000 })
    }
    @Test fun phoneOffFromTheAfternoonOn() {
        use("2026-12-17T15:00", "2026-12-17T15:10"); use("2026-12-18T09:00", "2026-12-18T09:10")
        assertEquals("the real start, so the archive sees that it is too long", at("2026-12-17T15:10"), on("2026-12-18")!!.quiet!!.from)
    }
    @Test fun clockChange() {
        log.clear(); line("2026-10-20T09:00", SCREEN_OFF); use("2026-10-25T00:00", "2026-10-25T23:59", "video")
        assertEquals("a day of 25 hours", 25 * 60 - 1.0, minutesOn(d("2026-10-25"), uses(log, at("2026-10-26T12:00"))).values.sum(), 0.01)
    }
    @Test fun whichDaysAreOver() { assertEquals(d("2026-12-18"), lastFullDay(at("2026-12-20T04:59"))); assertEquals(d("2026-12-19"), lastFullDay(at("2026-12-20T05:00"))) }
    @Test fun stillOpenNow() { wake("2026-12-20T11:30"); line("2026-12-20T11:30", OPENED, "chat"); assertEquals(30.0, minutesOn(d("2026-12-20"), list()).values.sum(), 0.01) }
}
