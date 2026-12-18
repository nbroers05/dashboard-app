package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DayTest {
    private val now = at("2026-12-18T15:10")
    private fun e(title: String, from: String, to: String, calendar: String = "Own", allDay: Boolean = false) = Afspraak(title, "", at(from), at(to), allDay, calendar)
    private val gym = e("Gym", "2026-12-18T13:00", "2026-12-18T14:15")
    private val shift = e("AH", "2026-12-18T17:00", "2026-12-18T21:30")
    private val film = e("Film night", "2026-12-19T20:00", "2026-12-19T23:00")
    private val sunday = e("AH", "2026-12-20T08:00", "2026-12-20T13:00")
    private val all = listOf(gym, shift, film, sunday)
    /** Rain from [rain] on, dry before. */
    private fun weather(from: String, rain: String) = Weer(8.0, 3, (0L..23L).map { at(from) + it * 300000 }.map { it to if (it >= at(rain)) 1.0 else 0.0 }, null,
        (0L..30L).map { at("2026-12-18T00:00") + it * 3600000 }.associateWith { if (it >= at("2026-12-18T21:00")) 1.0 else 0.0 })

    @Test fun partOfTheDay() {
        val rise = at("2026-12-18T08:44"); val set = at("2026-12-18T16:31")
        fun part(t: String) = dayPart(at(t), rise, set)
        assertEquals(Part.EVENING, part("2026-12-18T08:43")); assertEquals(Part.MORNING, part("2026-12-18T08:44")); assertEquals(Part.MORNING, part("2026-12-18T11:59"))
        assertEquals(Part.AFTERNOON, part("2026-12-18T12:00")); assertEquals(Part.AFTERNOON, part("2026-12-18T16:30")); assertEquals(Part.EVENING, part("2026-12-18T16:31"))
        assertEquals("yesterday's sunset still works", Part.AFTERNOON, part("2026-12-19T13:00"))
        assertEquals(Part.EVENING, dayPart(at("2026-12-18T06:59"), null, null)); assertEquals(Part.MORNING, dayPart(at("2026-12-18T07:00"), null, null)); assertEquals(Part.EVENING, dayPart(at("2026-12-18T20:00"), null, null))
    }

    // ---------- Next up ----------
    @Test fun nextShift() {
        val n = nextUp(all, weather("2026-12-18T15:10", "2026-12-18T21:00"), now)!!
        assertEquals(NextUp("Next: Appie, 17:00 to 21:30", "16:35", "leave home", "Dry on the way there. Rain around 21:30.", true), n)
        assertEquals("Next: Appie, 17:00 to 21:30", nextUp(all, null, now)!!.title)
        assertEquals("without weather: what comes after", "Tomorrow: Film night at 20:00.", nextUp(all, null, now)!!.note)
    }
    @Test fun duringShift() = nextUp(all, null, at("2026-12-18T18:00"))!!.let { assertEquals("Now: Appie, 17:00 to 21:30", it.title); assertEquals("21:30", it.big); assertEquals("you're done", it.bigSub); assertTrue(it.ah) }
    @Test fun duringAppointment() = nextUp(all, null, at("2026-12-18T13:30"))!!.let { assertEquals("Now: Gym", it.title); assertEquals("14:15", it.big); assertEquals("it ends", it.bigSub); assertEquals("After that: Appie at 17:00.", it.note); assertFalse(it.ah) }
    @Test fun afterTheLastOne() = nextUp(all, null, at("2026-12-18T22:10"))!!.let { assertEquals("Next: Film night, tomorrow", it.title); assertEquals("20:00", it.big); assertEquals("until 23:00", it.bigSub); assertEquals("On Sunday: Appie at 08:00.", it.note) }
    @Test fun otherDay() = nextUp(listOf(sunday), null, now)!!.let { assertEquals("Next: Appie, Sunday 20 December", it.title); assertEquals("07:35", it.big); assertEquals("leave home", it.bigSub); assertEquals("From 08:00 to 13:00.", it.note) }
    @Test fun nothingNext() { assertNull(nextUp(listOf(gym), null, now)); assertNull("all day is not an appointment at a time", nextUp(listOf(e("Holiday", "2026-12-19T00:00", "2026-12-20T00:00", allDay = true)), null, now)) }
    @Test fun canvasIsNoAppointment() = assertNull(nextUp(listOf(e("Essay", "2026-12-19T12:00", "2026-12-19T12:00", "Canvas")), null, now))

    @Test fun sentence() {
        assertEquals("Appie at 17:00, and dry until 17:05.", headline(all, weather("2026-12-18T15:10", "2026-12-18T17:05"), now))
        assertEquals("Appie at 17:00.", headline(all, null, now))
        assertEquals("Done for today. Nothing early tomorrow.", headline(all, null, at("2026-12-18T22:10")))
        assertEquals("Done for today. Appie tomorrow at 08:00.", headline(all, null, at("2026-12-19T23:10")))
        assertEquals("Nothing planned today.", headline(emptyList(), null, now))
    }

    // ---------- To do ----------
    private fun task(id: String, due: String? = null, time: String? = null, done: Boolean = false, doneAt: Long? = null, rep: String? = null) =
        JSONObject().put("id", id).put("text", id).put("done", done).apply { due?.let { put("due", it) }; time?.let { put("time", it) }; doneAt?.let { put("doneAt", it) }; rep?.let { put("rep", JSONObject(it)) } }
    private fun canvas(id: String, due: String) = JSONObject().put("id", id).put("title", id).put("course", "X").put("due", at(due)).put("allDay", false)
    private fun shared(tasks: List<JSONObject> = emptyList(), canvas: List<JSONObject> = emptyList(), done: List<String> = emptyList(), exams: List<JSONObject> = emptyList()) =
        Shared(JSONObject().put("todo", org.json.JSONArray(tasks)).put("canvasDone", org.json.JSONArray(done)).put("exams", org.json.JSONArray(exams))
            .put("status", JSONObject().put("canvas", JSONObject().put("items", org.json.JSONArray(canvas)))))

    @Test fun todayAndLater() {
        val s = shared(listOf(task("parcel", "2026-12-18"), task("dentist", "2026-12-18", "16:00"), task("someday"), task("laundry", "2026-12-20"), task("old", "2026-12-17")),
            listOf(canvas("logbook", "2026-12-14T23:59"), canvas("reading", "2026-12-18T23:59"), canvas("essay", "2027-01-04T23:59")))
        val (today, later) = todoRows(s, now).partition { it.today }
        assertEquals(listOf("logbook", "old", "dentist", "reading", "parcel"), today.map { it.name })
        assertEquals(listOf("4 days late", "1 day late", "At 16:00", "Hand in before 23:59", ""), today.map { it.sub }); assertEquals(listOf(true, true, false, false, false), today.map { it.late })
        assertEquals(listOf("laundry", "essay", "someday"), later.map { it.name }); assertEquals(listOf("Sunday 20 December", "Monday 4 January, before 23:59", "No date"), later.map { it.sub })
    }
    @Test fun doneStaysUntilMidnight() {
        val s = shared(listOf(task("a", "2026-12-18", done = true, doneAt = at("2026-12-18T09:00")), task("b", "2026-12-17", done = true, doneAt = at("2026-12-17T23:00")), task("c", "2026-12-16", done = true)))
        assertEquals(listOf("a"), todoRows(s, now).map { it.name }); assertTrue(todoRows(s, now)[0].done)
        assertTrue(todoRows(s, at("2026-12-19T00:01")).isEmpty())
    }
    @Test fun canvasDone() {
        val s = shared(canvas = listOf(canvas("today", "2026-12-18T23:59"), canvas("old", "2026-12-14T23:59"), canvas("later", "2026-12-28T23:59")), done = listOf("today", "old", "later"))
        assertEquals(listOf("today"), todoRows(s, now).map { it.name })
        assertEquals("just ticked here: still there, to untick", listOf("old", "today"), todoRows(s, now, keep = setOf("old")).map { it.name })
    }
    @Test fun canvasEarlierToday() = todoRows(shared(canvas = listOf(canvas("quiz", "2026-12-18T14:00"))), now)[0].let { assertTrue(it.late); assertEquals("Was due at 14:00", it.sub) }
    @Test fun repeating() = assertEquals("Sunday 20 December, every week", todoRows(shared(listOf(task("bins", "2026-12-20", rep = """{"f":"week","d":[6]}"""))), now)[0].sub)

    // ---------- Planner ----------
    private fun plan(vararg e: Afspraak) = e.map { PlanItem(it, null) }
    private val day = d("2026-12-18")
    @Test fun twoNextToEachOther() = layoutDay(plan(e("A", "2026-12-18T10:00", "2026-12-18T12:00"), e("B", "2026-12-18T11:00", "2026-12-18T13:00")), day, at("2026-12-17T10:00")).let { l ->
        assertEquals(listOf(0 to 2, 1 to 2), l.timed.map { it.column to it.columns }); assertEquals(10 to 13, l.firstHour to l.lastHour)
        assertEquals(46f, l.timed[1].top, 0.01f); assertEquals(92f, l.timed[1].height, 0.01f)
    }
    @Test fun chainGetsTwoColumns() = layoutDay(plan(e("A", "2026-12-18T10:00", "2026-12-18T12:00"), e("B", "2026-12-18T11:00", "2026-12-18T14:00"), e("C", "2026-12-18T13:00", "2026-12-18T15:00"), e("D", "2026-12-18T16:00", "2026-12-18T17:00")), day, at("2026-12-17T10:00"))
        .let { l -> assertEquals(listOf(0 to 2, 1 to 2, 0 to 2, 0 to 1), l.timed.map { it.column to it.columns }) }
    @Test fun pastMidnight() {
        val p = plan(e("Party", "2026-12-18T22:00", "2026-12-19T02:00"))
        layoutDay(p, day, at("2026-12-17T10:00")).let { assertEquals(22 to 24, it.firstHour to it.lastHour); assertEquals(92f, it.timed[0].height, 0.01f) }
        layoutDay(p, d("2026-12-19"), at("2026-12-17T10:00")).let { assertEquals(0 to 2, it.firstHour to it.lastHour); assertEquals(0f, it.timed[0].top, 0.01f) }
        assertTrue("ends at midnight: not on the next day", layoutDay(plan(e("X", "2026-12-18T22:00", "2026-12-19T00:00")), d("2026-12-19"), at("2026-12-17T10:00")).timed.isEmpty())
    }
    @Test fun allDayAbove() = layoutDay(plan(e("Holiday", "2026-12-18T00:00", "2026-12-19T00:00", allDay = true), gym), day, at("2026-12-17T10:00")).let { assertEquals(listOf("Holiday"), it.allDay.map { i -> i.name }); assertEquals(1, it.timed.size) }
    @Test fun shortOnesStayReadable() = layoutDay(plan(e("Call", "2026-12-18T10:00", "2026-12-18T10:10"), e("Next", "2026-12-18T10:15", "2026-12-18T11:30")), day, at("2026-12-17T10:00")).let { l ->
        assertEquals(44f, l.timed[0].height, 0.01f); assertEquals("so they stand next to each other", listOf(2, 2), l.timed.map { it.columns })
    }
    @Test fun hoursIncludeNow() = layoutDay(plan(gym), day, now).let { assertEquals(13 to 16, it.firstHour to it.lastHour) }
    @Test fun summaries() {
        val items = plan(e("Statistics lecture", "2026-12-18T10:15", "2026-12-18T12:00"), gym, shift)
        assertEquals("Three things planned, from 10:15 to 21:30.", daySummary(items, day)); assertEquals("One thing planned, from 13:00 to 14:15.", daySummary(plan(gym), day))
        assertEquals("Nothing planned, the whole day is free.", daySummary(emptyList(), day))
        assertEquals("One thing planned, all day.", daySummary(plan(e("Holiday", "2026-12-18T00:00", "2026-12-19T00:00", allDay = true)), day))
        assertEquals("Friday is your fullest day this week.", weekSentence(plan(gym, shift, film, sunday), d("2026-12-14"))); assertEquals("Nothing planned this week.", weekSentence(emptyList(), d("2026-12-14")))
    }
    @Test fun planItems() {
        val s = shared(listOf(task("dentist", "2026-12-22", "14:00"), task("loose", "2026-12-22"), task("ticked", "2026-12-22", "15:00", done = true)))
        val items = planItems(all + e("Essay", "2026-12-18T23:59", "2026-12-18T23:59", "Canvas"), s)
        assertEquals("Canvas stands under Deadlines", listOf("Gym", "Appie", "Film night", "Appie", "dentist"), items.map { it.name })
        assertEquals(at("2026-12-22T15:00"), items.last().end)
    }
    @Test fun deadlineList() {
        val exam = JSONObject().put("id", "e").put("course", "Statistics").put("at", at("2027-01-12T09:30"))
        val past = JSONObject().put("id", "p").put("course", "Old").put("at", at("2026-12-01T09:30"))
        val l = deadlines(shared(canvas = listOf(canvas("Essay", "2027-01-04T23:59"), canvas("Reading", "2026-12-18T23:59"), canvas("Logbook", "2026-12-14T23:59"), canvas("Handed in", "2026-12-20T23:59")), done = listOf("Handed in"), exams = listOf(exam, past)), now)
        assertEquals(listOf(Deadline("Logbook", "Was due on Monday 14 December", "4 days late", true), Deadline("Reading", "Today before 23:59", "today", false),
            Deadline("Essay", "Monday 4 January, before 23:59", "in 17 days", false), Deadline("Statistics exam", "Tuesday 12 January, 09:30", "in 25 days", false)), l)
    }
}
