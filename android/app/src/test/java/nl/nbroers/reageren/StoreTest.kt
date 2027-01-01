package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class StoreTest {
    @get:Rule val dir = TemporaryFolder()
    private class Website(var items: String = "[]") : Remote {
        var offline = false; var loseAnswer = false; var writes = 0
        override fun read(): JSONArray { if (offline) throw IOException("offline"); return JSONArray(items) }
        override fun write(items: JSONArray) { writes++; this.items = items.toString(); if (loseAnswer) { loseAnswer = false; throw IOException("no answer") } }
    }
    private val web = Website("""[{"id":"a","text":"A","done":false}]""")
    private fun queue() = TaskQueue(dir.root, web)
    private lateinit var q: TaskQueue
    @Before fun start() { q = queue(); q.sync() }
    private fun add(id: String) = Change.Add(JSONObject().put("id", id).put("text", id).put("done", false))
    private fun ids(a: JSONArray) = a.objects().map { it.getString("id") }

    @Test fun offlineAddSurvivesRestart() {
        web.offline = true
        q.add(add("n")); assertFalse(q.sync())
        val again = queue()
        assertEquals(listOf("a", "n"), ids(again.items())); assertEquals(1, again.waiting)
        web.offline = false
        assertTrue(again.sync()); assertEquals(listOf("a", "n"), ids(JSONArray(web.items))); assertEquals(0, queue().waiting)
    }
    @Test fun sendsOnFreshList() {
        q.add(add("n")); web.items = """[{"id":"b","text":"B"}]"""
        q.sync()
        assertEquals(listOf("b", "n"), ids(JSONArray(web.items))); assertEquals(listOf("b", "n"), ids(q.items()))
    }
    @Test fun failedReadWritesNothing() { web.offline = true; q.add(add("n")); q.sync(); assertEquals(0, web.writes) }
    @Test fun nothingToSendWritesNothing() { q.sync(); assertEquals(0, web.writes) }
    @Test fun orderKept() {
        web.offline = true; q.add(add("n")); q.add(Change.Tick("n", true, 5)); q.sync(); web.offline = false; q.sync()
        assertEquals(1, web.writes); assertTrue(JSONArray(web.items).getJSONObject(1).getBoolean("done"))
    }
    @Test fun lostAnswerDoesNotCountTwice() {
        web.items = """[{"id":"r","text":"Bins","done":false,"due":"2026-12-18","rep":{"f":"week","d":[4]}}]"""; q.sync()
        web.loseAnswer = true
        q.add(Change.Tick("r", true, at("2026-12-18T15:00"))); assertFalse(q.sync()); assertTrue(q.sync())
        assertEquals("2026-12-25", JSONArray(web.items).getJSONObject(0).getString("due"))
    }
    @Test fun changeWhileSending() {
        val slow = object : Remote { var extra: (() -> Unit)? = null
            override fun read() = web.read()
            override fun write(items: JSONArray) { extra?.invoke(); extra = null; web.write(items) } }
        val s = TaskQueue(dir.root, slow); slow.extra = { s.add(add("late")) }
        s.add(add("n")); s.sync()
        assertEquals("the change made in between still waits", 1, s.waiting); assertEquals(listOf("a", "n", "late"), ids(s.items()))
        s.sync(); assertEquals(listOf("a", "n", "late"), ids(JSONArray(web.items)))
    }
    @Test fun unlinkWhileFetchingLeavesNothing() {
        val busy = java.util.concurrent.CountDownLatch(1)
        val s = TaskQueue(dir.root, object : Remote { override fun read(): JSONArray { busy.countDown(); Thread.sleep(400); return web.read() }; override fun write(items: JSONArray) = web.write(items) })
        val fetch = kotlin.concurrent.thread { s.sync() }
        busy.await(); s.clear(); fetch.join()
        assertEquals(0, s.items().length()); assertFalse(dir.root.resolve("tasks.json").exists())
    }
    @Test fun brokenFileIsNotTheEnd() { dir.root.resolve("tasks.json").writeText("{half"); assertEquals(0, queue().items().length()) }

    @Test fun canvasFromTheNewestOfPcAndServer() {
        fun list(at: Long, id: String) = """{"at":$at,"items":[{"id":"$id","title":"Made up","course":"X","due":5,"allDay":false}]}"""
        fun ids(pc: String?, server: String?) = Shared(JSONObject().apply {
            if (pc != null) put("status", JSONObject().put("canvas", JSONObject(pc)))
            if (server != null) put("serverCanvas", JSONObject(server))
        }).canvas.map { it.id }
        assertEquals(listOf("server"), ids(list(100, "pc"), list(200, "server")))
        assertEquals(listOf("pc"), ids(list(300, "pc"), list(200, "server")))
        assertEquals(listOf("server"), ids(null, list(200, "server")))
        assertEquals(listOf("pc"), ids(list(100, "pc"), null))
        assertEquals(listOf("pc"), ids(list(100, "pc"), """{"at":200}"""))
        // The server's empty list is a real answer when it is the newest
        assertTrue(ids(list(100, "pc"), """{"at":200,"items":[]}""").isEmpty())
    }

    @Test fun sharedReadsTheDashboard() {
        val s = Shared(JSONObject("""{"status":{"canvas":{"items":[{"id":"c1","title":"Logbook","course":"X","due":5,"allDay":false}]},"checkin":{"day":"2026-12-18","count":2}},
            "wage":{"hourlyWage":15},"todo":[{"id":"a"}],"exams":[{"id":"e","course":"Statistics","at":9}],"canvasDone":["c0"]}"""))
        assertEquals("Logbook", s.canvas.single().title); assertEquals(setOf("c0"), s.canvasDone); assertEquals(2, s.checkins(d("2026-12-18"))); assertEquals(0, s.checkins(d("2026-12-19")))
        assertEquals(15.0, s.wage!!.hourly, 0.0); assertEquals("Statistics", s.exams.single().course)
        Shared(JSONObject()).let { assertNull(it.wage); assertTrue(it.canvas.isEmpty()); assertEquals(0, it.checkins(d("2026-12-18"))) }
    }
}
