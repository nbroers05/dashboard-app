package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WordsTest {
    private val today = d("2026-12-18")
    @Test fun sameAsWebsite() {
        val wrong = JSONArray(resource("words.json")).objects().mapNotNull { c ->
            fun s(k: String) = if (c.isNull(k)) null else c.get(k).toString()
            val p = parseWords(c.getString("input"), today)
            val want = listOf(c.getString("text"), s("due"), s("time"), s("dur"), s("rep"), s("en"), c.getBoolean("exam"))
            val got = listOf(p.text, p.due?.toString(), p.time?.toString(), p.minutes?.toString(), p.rep?.toString(), p.energy, p.exam)
            if (want == got) null else "${c.getString("input")}: wanted $want, got $got"
        }
        assertEquals("", wrong.joinToString("\n"))
    }
    @Test fun whenInWords() {
        assertEquals("today", dayWords(today, today)); assertEquals("tomorrow", dayWords(today.plusDays(1), today))
        assertEquals("Tuesday 22 December", dayWords(d("2026-12-22"), today)); assertEquals("yesterday", dayWords(d("2026-12-17"), today))
        assertEquals("Friday 1 January 2027".removeSuffix(" 2027"), dayWords(d("2027-01-01"), today))
        assertEquals("Monday 20 December 2027", dayWords(d("2027-12-20"), today))
    }
}

@RunWith(RobolectricTestRunner::class)
class TasksTest {
    private val now = at("2026-12-18T15:10")
    private val today = d("2026-12-18")
    private fun list(vararg s: String) = JSONArray(s.map { JSONObject(it) })
    private fun one(a: JSONArray) = a.getJSONObject(0)

    @Test fun unknownFieldsStay() {
        val t = one(applyChanges(list("""{"id":"a","text":"Read","done":false,"hist":["x"],"x":1}"""), listOf(Change.Tick("a", true, now))))
        assertEquals(1, t.getInt("x")); assertEquals("x", t.getJSONArray("hist").getString(0)); assertTrue(t.getBoolean("done")); assertEquals(now, t.getLong("doneAt"))
    }
    @Test fun untick() = assertFalse(one(applyChanges(list("""{"id":"a","text":"Read","done":true,"doneAt":5}"""), listOf(Change.Tick("a", false, now)))).let { it.getBoolean("done") || it.has("doneAt") })
    @Test fun repeatMovesOn() {
        val t = one(applyChanges(list("""{"id":"a","text":"Bins","done":false,"due":"2026-12-18","time":"08:00","rep":{"f":"week","d":[4]}}"""), listOf(Change.Tick("a", true, now))))
        assertFalse(t.getBoolean("done")); assertEquals("2026-12-25", t.getString("due")); assertEquals("08:00", t.getString("time"))
        assertEquals("2026-12-18", t.getJSONArray("hist").let { it.getString(it.length() - 1) })
    }
    @Test fun lateRepeatSkipsPastDays() = assertEquals("2026-12-19", one(applyChanges(list("""{"id":"a","text":"Run","done":false,"due":"2026-12-10","rep":{"f":"day"}}"""), listOf(Change.Tick("a", true, now)))).getString("due"))
    @Test fun tickOnRemovedTask() = assertEquals("""[{"id":"b"}]""", applyChanges(list("""{"id":"b"}"""), listOf(Change.Tick("a", true, now))).toString())
    @Test fun addTwice() { val a = Change.Add(JSONObject("""{"id":"n","text":"New"}""")); assertEquals(1, applyChanges(JSONArray(), listOf(a, a)).length()) }
    @Test fun moveAndRemove() {
        val l = list("""{"id":"a","text":"A","due":"2026-12-18","time":"14:00"}""", """{"id":"b","text":"B"}""")
        val r = applyChanges(l, listOf(Change.Move("a", d("2026-12-20")), Change.Remove("b")))
        assertEquals(1, r.length()); assertEquals("2026-12-20", one(r).getString("due")); assertEquals("14:00", one(r).getString("time"))
        assertEquals("the list that came in stays as it was", "2026-12-18", l.getJSONObject(0).getString("due"))
    }
    @Test fun typedOnOtherDay() {
        assertEquals("2026-12-20", newTask(parseWords("Laundry", today), d("2026-12-20")).getString("due"))
        assertEquals("2026-12-21", newTask(parseWords("Laundry monday", today), d("2026-12-20")).getString("due"))
        assertFalse(newTask(parseWords("Laundry", today), null).has("due"))
        assertEquals("a time alone lands on the chosen day", "2026-12-20", newTask(parseWords("call mum 14:00", today), d("2026-12-20")).getString("due"))
        assertEquals("2026-12-18", newTask(parseWords("call mum today 14:00", today), d("2026-12-20")).getString("due"))
    }
    @Test fun sameShapeAsWebsite() {
        val t = newTask(parseWords("laundry every sunday 10:00 30 min low", today), null)
        assertEquals("Laundry", t.getString("text")); assertFalse(t.getBoolean("done")); assertEquals("10:00", t.getString("time")); assertEquals(30, t.getInt("dur"))
        assertEquals("""{"f":"week","d":[6]}""", t.getJSONObject("rep").toString()); assertEquals("low", t.getString("en")); assertTrue(t.getString("id").length >= 8)
    }
    @Test fun examBecomesATask() = assertEquals("Exam AQM", newTask(parseWords("exam AQM 4 jan 9:00", today), null).getString("text"))
    @Test fun changesSurviveAsText() {
        val all = listOf(Change.Add(JSONObject("""{"id":"n"}""")), Change.Tick("a", true, 5), Change.Tick("a", true, 5, today), Change.Move("a", today), Change.Remove("b"))
        assertEquals(all.map { it.toJson().toString() }, all.map { Change.from(JSONObject(it.toJson().toString()))!!.toJson().toString() })
        assertNull(Change.from(JSONObject("""{"kind":"later"}""")))
    }

    @Test fun untickRepeatGoesBack() {
        val list = org.json.JSONArray("""[{"id":"r","text":"Bins","done":false,"due":"2026-12-18","rep":{"f":"week","d":[4]},"hist":["2026-12-11"]}]""")
        val ticked = applyChanges(list, listOf(Change.Tick("r", true, at("2026-12-18T15:00"))))
        assertEquals("2026-12-25", ticked.getJSONObject(0).getString("due"))
        val back = applyChanges(ticked, listOf(Change.Tick("r", false, at("2026-12-18T15:00")), Change.Tick("r", false, at("2026-12-18T15:00")))).getJSONObject(0)
        assertEquals("2026-12-18", back.getString("due")); assertEquals("""["2026-12-11"]""", back.getJSONArray("hist").toString()); assertFalse(back.has("doneAt"))
    }

    private val moved = org.json.JSONArray("""[{"id":"r","text":"Bins","done":false,"due":"2026-12-25","rep":{"f":"week","d":[4]},"hist":["2026-12-18"],"doneAt":77}]""")
    @Test fun repeatTickedElsewhereStays() = assertEquals(moved.toString(), applyChanges(moved, listOf(Change.Tick("r", true, at("2026-12-18T15:00"), d("2026-12-18")))).toString())
    @Test fun twoQuickTapsAreOneTick() {
        val list = org.json.JSONArray("""[{"id":"r","text":"Bins","done":false,"due":"2026-12-18","rep":{"f":"week","d":[4]}}]""")
        val t = applyChanges(list, listOf(Change.Tick("r", true, at("2026-12-18T15:00"), d("2026-12-18")), Change.Tick("r", true, at("2026-12-18T15:00") + 300, d("2026-12-18")))).getJSONObject(0)
        assertEquals("2026-12-25", t.getString("due")); assertEquals("""["2026-12-18"]""", t.getJSONArray("hist").toString())
    }
    @Test fun undoOnlyItsOwnTick() = assertEquals(moved.toString(), applyChanges(moved, listOf(Change.Tick("r", false, at("2026-12-18T15:00")))).toString())
}
