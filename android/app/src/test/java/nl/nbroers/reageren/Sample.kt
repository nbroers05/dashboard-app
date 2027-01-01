package nl.nbroers.reageren

import nl.nbroers.reageren.logic.Change
import org.json.JSONObject
import java.time.LocalDate

/** The made-up data of the design, on Friday 18 December 2026. */
object Sample {
    val shifts = listOf(2 to "17:00-21:30", 5 to "17:00-21:30", 6 to "10:00-17:00", 9 to "17:00-21:30", 12 to "17:00-21:30", 16 to "17:00-21:30", 18 to "17:00-21:30",
        20 to "08:00-13:00", 23 to "17:00-21:30", 26 to "08:00-13:00", 30 to "17:00-21:30").map { (d, t) -> t.split("-").let { ah(day(d, it[0]), day(d, it[1])) } } + ah("2027-01-01T14:30", "2027-01-01T20:00")
    private var id = 100L
    private fun day(d: Int, t: String) = "2026-12-%02dT$t".format(d)
    fun own(title: String, from: String, to: String) = Afspraak(title, "", at(from), at(to), false, "Own", id++, true)
    val events = shifts + listOf(4, 7, 11, 14, 18).map { ev("Statistics lecture", day(it, "10:15"), day(it, "12:00"), "School timetable", "Room 2.14") } +
        listOf(3, 10, 17).map { ev("Work group lecture", day(it, "09:00"), day(it, "10:45"), "School timetable", "Room 0.08") } +
        listOf(1, 8, 15, 18, 21, 28).map { own("Gym", day(it, "13:00"), day(it, "14:15")) } + own("Film night", day(19, "20:00"), day(19, "23:00")) + own("Dinner", day(20, "18:00"), day(20, "20:30")) +
        own("Salary", "2027-01-11T09:00", "2027-01-11T09:15")

    /** Made up: € 15.00 an hour. */
    val wage = JSONObject("""{"hourlyWage":15,"allowances":[{"name":"Sunday","days":["sun"],"from":"00:00","to":"24:00","percent":50},{"name":"Public holiday","days":["holiday"],"from":"00:00","to":"24:00","percent":100}],
        "multipleAllowances":"highest","holidays":["christmas1","christmas2","newyear"],"paidHours":[{"name":"ADV hours","percent":9},{"name":"Holiday hours","percent":11.1}],
        "holidayPayPercent":8,"holidayPayPerPeriod":true,"profitSharePercent":3.46,"netRatio":0.95}""")

    private fun task(id: String, text: String, due: String, done: Boolean = false) = JSONObject().put("id", id).put("text", text).put("done", done).put("due", due).apply { if (done) put("doneAt", at("2026-12-18T12:00")) }
    private fun canvas(id: String, title: String, due: String) = """{"id":"$id","title":"$title","course":"X","due":${at(due)},"allDay":false}"""
    fun shared(done: Boolean = false, wage: JSONObject? = this.wage) = Shared(JSONObject("""{"exams":[{"id":"e","course":"Statistics","at":${at("2027-01-12T09:30")}}],"canvasDone":[${if (done) "\"c2\"" else ""}],
        "status":{"canvas":{"items":[${if (done) "" else canvas("c1", "Logbook week 7", "2026-12-14T23:59") + ","}${canvas("c2", "Reading assignment chapter 5", "2026-12-18T23:59")},${canvas("c3", "Essay, first draft", "2027-01-04T23:59")}]}}}""")
        .put("todo", org.json.JSONArray(listOf(task("p", "Post the parcel", "2026-12-18", done), task("g", "Present for Grandma", "2026-12-19"), task("l", "Laundry", "2026-12-20"), task("t", "Book train tickets", "2026-12-21"))))
        .put("wage", wage ?: JSONObject.NULL))

    private val dayStart = at("2026-12-18T00:00")
    val weather = Weer(8.0, 3, (0L until 24L).map { at("2026-12-18T15:10") + it * 300000 to if (it == 23L) 1.0 else 0.0 }, at("2026-12-18T16:31"), (0L..47L).associate { dayStart + it * 3600000 to if (it == 21L) 1.0 else 0.0 }, at("2026-12-18T08:44"))
    fun data(now: String = "2026-12-18T15:10", done: Boolean = false) = AppData(at(now), Store.State(shared(done), linked = true), events, weather = weather, checkins = 1, version = "1.0.0")
}

class FakeActions(private val guests: Boolean = false) : Actions {
    val log = mutableListOf<String>()
    val changes = mutableListOf<Change>()
    var groups: Map<String, JSONObject> = emptyMap()
    var sent = Sent.YES
    var may = true
    override fun change(c: Change) { changes += c }
    override fun canvas(id: String, done: Boolean) { log += "canvas $id $done" }
    override fun askCalendar() { log += "calendar" }
    override suspend fun hasGuests(e: Afspraak) = guests
    override suspend fun move(e: Afspraak, to: LocalDate): Boolean { log += "move ${e.titel} from ${Tijd.uur(e.start)} to $to"; return true }
    override suspend fun delete(e: Afspraak): Boolean { log += "delete ${e.titel}"; return true }
    override suspend fun link(passphrase: String): String? { log += "link"; return if (passphrase == "right") null else "That passphrase is wrong." }
    override fun phoneSwitch() { log += "phone" }
    override fun appInfo() { log += "info" }
    override fun unlink() { log += "unlink" }
    override fun checkUpdate() { log += "check" }
    override fun installUpdate() { log += "install" }
    override fun clearCrash() { log += "clear" }
    override suspend fun saveCheckin(values: Map<String, Int>, note: String, prompt: Long?): Sent { log += "checkin ${values.toSortedMap()} $note $prompt"; return sent }
    override suspend fun mayChange() = may
    override suspend fun aggregate(group: String): Store.Group? { return groups[group]?.let { Store.Group(it, at("2026-12-18T15:00")) } }
    override val shop = FakeShop(log)
    override val anime = FakeAnime(log)
}
