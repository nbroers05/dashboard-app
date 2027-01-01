package nl.nbroers.reageren

import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/** Made-up titles only. */
object AnimeSample {
    val now = at("2026-12-18T15:10")
    private fun seconds(s: String) = at(s) / 1000
    fun show(id: Int, title: String, episodes: Int? = 12, airing: String = "FINISHED", next: Int? = null, airs: String? = null, format: String = "TV", avg: Int? = 78, pop: Int = 12000): JSONObject =
        JSONObject().put("id", id).put("title", title).put("format", format).put("episodes", episodes ?: JSONObject.NULL).put("airing", airing)
            .put("next", next ?: JSONObject.NULL).put("airs", airs?.let { seconds(it) } ?: JSONObject.NULL).put("avg", avg ?: JSONObject.NULL).put("pop", pop)
            .put("minutes", 24).put("studio", "Studio Example").put("season", "FALL").put("year", 2026).put("source", "MANGA").put("genres", JSONArray(listOf("Drama")))
    fun entry(show: JSONObject, status: String = "watching", ep: Int = 0, score: Int = 0): JSONObject = newEntry(show, now).put("status", status).put("ep", ep).put("score", score)
    val lanterns get() = show(1, "Paper Lanterns", airing = "RELEASING", next = 5, airs = "2026-12-19T18:30")
    val ramparts get() = show(2, "Ramparts of Ice", episodes = 24)
    val harbor get() = show(3, "Harbor Kitchen", airing = "NOT_YET_RELEASED", next = 1, airs = "2027-01-08T17:00", avg = null)
    val film get() = show(4, "The Glass Comet", episodes = 1, format = "MOVIE", avg = 84)
    fun library() = listOf(entry(lanterns, ep = 3), entry(ramparts, ep = 10), entry(harbor, "planned"), entry(film, "completed", 1, 9))
}

/** The anime app on the server, as far as the phone uses it. */
class FakeServer(var list: List<JSONObject> = AnimeSample.library()) : AnimeRemote {
    var reachable = true
    var rev = 1
    val posts = mutableListOf<String>()
    var refuse: Pair<Int, String>? = null
    var during: (() -> Unit)? = null
    fun entry(id: Int) = list.first { it.getInt("id") == id }
    override fun get(path: String): HttpResult {
        if (!reachable) throw IOException("off")
        return when (path) {
            "api/version" -> HttpResult(200, """{"version":3,"test":false,"rev":$rev}""")
            "api/library" -> HttpResult(200, JSONArray(list).toString())
            "api/missing" -> HttpResult(200, """{"rows":[],"checked":2,"unsure":[]}""")
            else -> HttpResult(502, """{"error":"AniList is not responding."}""")
        }
    }
    override fun post(path: String, body: JSONObject): HttpResult {
        if (!reachable) throw IOException("off")
        posts += "$path $body"
        during?.invoke()
        refuse?.let { return HttpResult(it.first, """{"error":"${it.second}"}""") }
        rev++
        val id = body.getInt("id")
        if (path == "api/delete") { val e = entry(id); list = list.filter { it !== e }; return HttpResult(200, e.toString()) }
        val old = list.firstOrNull { it.getInt("id") == id } ?: newEntry(AnimeSample.show(id, "New $id"), AnimeSample.now)
        val new = changed(old, body.getJSONObject("patch"), d("2026-12-18"), body.optBoolean("undo"))
        list = list.filter { it.getInt("id") != id } + new
        return HttpResult(200, new.toString())
    }
}

@RunWith(RobolectricTestRunner::class)
class AnimeLogicTest {
    private val now = AnimeSample.now

    @Test fun readsWhatTheServerSends() {
        val a = Anime(AnimeSample.entry(AnimeSample.lanterns, ep = 3))
        assertEquals("Paper Lanterns", a.title); assertEquals("7.8", a.rating); assertEquals("Autumn 2026", a.seasonName)
        assertEquals(4, a.aired(now)); assertEquals(1, a.left(now)); assertTrue(a.canPlus(now))
        val empty = Anime(JSONObject("""{"id":9,"title":null,"episodes":null,"cover":"http://x/y.jpg"}"""))
        assertEquals("Untitled", empty.title); assertNull(empty.episodes); assertNull(empty.cover); assertNull(empty.status); assertNull(empty.aired(now))
    }
    @Test fun aired() {
        assertEquals(24, Anime(AnimeSample.ramparts).aired(now))
        assertEquals("not yet", 0, Anime(AnimeSample.harbor).aired(now))
        assertEquals("the time has passed", 5, Anime(AnimeSample.lanterns).aired(at("2026-12-20T00:00")))
        assertFalse(Anime(AnimeSample.entry(AnimeSample.lanterns, ep = 4)).canPlus(now))
    }
    @Test fun countsDown() {
        assertEquals("out now", countdown(now, now))
        assertEquals("1 min", countdown(now + 20_000, now))
        assertEquals("59 min", countdown(now + 59 * 60_000, now))
        assertEquals("3h 12m", countdown(now + 192 * 60_000, now))
        assertEquals("2d 3h", countdown(now + (2 * 1440 + 190) * 60_000L, now))
    }
    @Test fun seasonsAndWeeks() {
        val q = Quarter.of(d("2026-12-18")); assertEquals("Autumn 2026", q.words); assertEquals("WINTER", (q + 1).season); assertEquals(2027, (q + 1).year)
        assertEquals(d("2026-12-14"), weekStart(d("2026-12-18"), 0)); assertEquals(d("2026-12-21"), weekStart(d("2026-12-18"), 1))
        assertEquals("week/" + at("2026-12-14") / 1000, weekPath(d("2026-12-18"), 0, AMS))
        val rows = JSONObject().put("rows", JSONArray(listOf(
            JSONObject().put("at", at("2026-12-19T18:30") / 1000).put("ep", 5).put("show", AnimeSample.lanterns),
            JSONObject().put("at", at("2026-12-15T12:00") / 1000).put("ep", 2).put("show", AnimeSample.show(8, "Quiet Orbit", pop = 100)))))
        val mine = mapOf(1 to Anime(AnimeSample.entry(AnimeSample.lanterns)))
        fun titles(show: WeekShow) = weekDays(rows, d("2026-12-14"), show, mine, AMS).flatMap { it.second }.map { it.show.title }
        assertEquals(listOf("Paper Lanterns"), titles(WeekShow.MINE)); assertEquals(listOf("Paper Lanterns"), titles(WeekShow.MAIN)); assertEquals(listOf("Quiet Orbit", "Paper Lanterns"), titles(WeekShow.ALL))
        assertEquals(d("2026-12-19"), weekDays(rows, d("2026-12-14"), WeekShow.MINE, mine, AMS).first { it.second.isNotEmpty() }.first)
    }
    @Test fun listsAndSeasonFilter() {
        val all = AnimeSample.library().map { Anime(it) }
        assertEquals(listOf("Paper Lanterns", "Ramparts of Ice"), listed(all, "watching", "", ListSort.NEXT, now).map { it.title })
        assertEquals(listOf("Ramparts of Ice"), listed(all, "watching", "ICE", ListSort.NAME, now).map { it.title })
        assertTrue(listed(all, "rewatch", "", ListSort.NAME, now).isEmpty())
        val mine = all.associateBy { it.id }
        val shows = listOf(AnimeSample.lanterns, AnimeSample.film, AnimeSample.show(8, "Quiet Orbit", pop = 99000)).map { Anime(it) }
        fun names(kind: SeasonKind, which: SeasonWhich, sort: SeasonSort = SeasonSort.POPULAR, guide: JSONObject? = null) = seasonShows(shows, mine, kind, which, "", "", sort, guide).map { it.title }
        assertEquals(listOf("Quiet Orbit", "Paper Lanterns"), names(SeasonKind.SERIES, SeasonWhich.ALL))
        assertEquals(listOf("The Glass Comet"), names(SeasonKind.FILMS, SeasonWhich.MINE))
        assertEquals(listOf("Quiet Orbit"), names(SeasonKind.ALL, SeasonWhich.NEW))
        assertEquals(listOf("Paper Lanterns", "Quiet Orbit"), names(SeasonKind.SERIES, SeasonWhich.ALL, SeasonSort.TASTE, JSONObject("""{"shows":{"1":{"rank":9.5},"8":{"rank":7}}}""")))
    }
    @Test fun changesWorkOutAsOnTheServer() {
        val today = d("2026-12-18")
        val planned = AnimeSample.entry(AnimeSample.ramparts, "planned")
        changed(planned, JSONObject().put("ep", 1), today).let { assertEquals("watching", it.getString("status")); assertEquals("2026-12-18", it.getString("started")) }
        changed(planned, JSONObject().put("ep", 30), today).let { assertEquals(24, it.getInt("ep")); assertEquals("completed", it.getString("status")) }
        changed(planned, JSONObject().put("status", "completed"), today).let { assertEquals(24, it.getInt("ep")) }
        assertFalse(changed(planned.put("sonarr", true), JSONObject().put("status", "dropped"), today).getBoolean("sonarr"))
    }
    @Test fun aWaitingEpisodeNeverLowers() {
        val up = Edit(1, 2, Edit.Kind.UP, JSONObject().put("ep", 11))
        assertNull("the server is further", request(up, AnimeSample.entry(AnimeSample.ramparts, ep = 14)))
        assertNull("the server has it", request(up, AnimeSample.entry(AnimeSample.ramparts, ep = 11)))
        assertEquals(11, request(up, AnimeSample.entry(AnimeSample.ramparts, ep = 10))!!.second.getJSONObject("patch").getInt("ep"))
        assertNull("taken off the list elsewhere", request(up, null))
        val shown = applyEdits(listOf(AnimeSample.entry(AnimeSample.ramparts, ep = 14)), listOf(up), now, d("2026-12-18"))
        assertEquals(14, shown.single().getInt("ep"))
    }
    @Test fun onlyTheChangedFieldIsSent() {
        val set = Edit(1, 2, Edit.Kind.SET, JSONObject().put("score", 8))
        val (path, body) = request(set, AnimeSample.entry(AnimeSample.ramparts, ep = 20))!!
        assertEquals("api/entry", path); assertEquals("""{"score":8}""", body.getJSONObject("patch").toString())
    }
    @Test fun undoLeavesANewerCountAlone() {
        val restore = restoreEdit(1, 2, AnimeSample.entry(AnimeSample.ramparts, ep = 10), JSONObject().put("ep", 11), d("2026-12-18"))
        assertNotNull(request(restore, AnimeSample.entry(AnimeSample.ramparts, ep = 11)))
        assertNull(request(restore, AnimeSample.entry(AnimeSample.ramparts, ep = 13)))
    }
    @Test fun undoOnlyPutsBackWhatChanged() {
        val score = restoreEdit(1, 2, AnimeSample.entry(AnimeSample.ramparts, ep = 10), JSONObject().put("score", 8), d("2026-12-18"))
        assertEquals("""{"score":0}""", score.patch.toString()); assertNull(score.expect)
    }
    @Test fun judgesAndSync() {
        val all = AnimeSample.library().map { Anime(it) }
        val three = judges(Anime(AnimeSample.film), all, 8.2, 5.0)
        assertEquals(listOf(true, true, false), three.map { it.yes }); assertTrue(three[1].why.contains("0.4 hours"))
        assertEquals(94, syncRate(all))
    }
    @Test fun agoAndLine() {
        assertEquals("5 min ago", agoWords(now - 5 * 60_000, now)); assertEquals("1 day ago", agoWords(now - 30 * 3_600_000L, now))
        assertEquals("Not reached yet", nl.nbroers.reageren.ui.animeLine(AnimeState(), now))
        assertEquals("2 to watch", nl.nbroers.reageren.ui.animeLine(AnimeState(AnimeSample.library().map { Anime(it) }), now))
    }
}

@RunWith(RobolectricTestRunner::class)
class AnimeQueueTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = FakeServer()
    private var time = AnimeSample.now
    private val dir by lazy { folder.newFolder("anime") }
    private fun box() = AnimeBox(dir, server) { time }
    private fun plus(b: AnimeBox, id: Int) = b.change(id, JSONObject().put("ep", b.state.value.mine[id]!!.ep + 1))
    private fun ep(b: AnimeBox, id: Int) = b.state.value.mine[id]!!.ep

    @Test fun showsTheCopyWithoutAConnection() {
        box().sync()
        server.reachable = false; time += 3_600_000
        val b = box()
        assertFalse(b.sync()); assertTrue(b.state.value.offline); assertEquals(4, b.state.value.library!!.size); assertEquals(AnimeSample.now, b.state.value.at)
    }
    @Test fun neverReached() { server.reachable = false; val b = box(); assertFalse(b.sync()); assertNull(b.state.value.library) }

    @Test fun waitsAndSendsLater() {
        val b = box(); b.sync(); server.reachable = false
        plus(b, 2); plus(b, 2); b.change(2, JSONObject().put("score", 7)); b.change(1, JSONObject().put("status", "paused"))
        assertEquals("shown at once", 12, ep(b, 2)); assertFalse(b.sync()); assertEquals(3, b.state.value.waiting)
        // After a restart of the phone it still waits
        val again = box(); assertEquals(3, again.state.value.waiting); assertEquals(12, ep(again, 2))
        server.reachable = true; assertTrue(again.sync())
        assertEquals(0, again.state.value.waiting); assertEquals(12, server.entry(2).getInt("ep")); assertEquals(7, server.entry(2).getInt("score")); assertEquals("paused", server.entry(1).getString("status"))
        assertEquals(listOf("""api/entry {"id":2,"patch":{"ep":12}}""", """api/entry {"id":2,"patch":{"score":7}}""", """api/entry {"id":1,"patch":{"status":"paused"}}"""), server.posts)
    }
    @Test fun aChangeOnTheServerMeanwhileStays() {
        val b = box(); b.sync(); server.reachable = false
        plus(b, 2)
        server.reachable = true; server.list = server.list.map { if (it.getInt("id") == 2) JSONObject(it.toString()).put("ep", 15).put("score", 6) else it }; server.rev++
        b.sync()
        assertTrue(server.posts.isEmpty()); assertEquals(15, ep(b, 2)); assertEquals(6, b.state.value.mine[2]!!.score); assertEquals(0, b.state.value.waiting)
    }
    @Test fun undoBeforeAndAfterSending() {
        val b = box(); b.sync()
        server.reachable = false; val undo = plus(b, 2); undo(); assertEquals(0, b.state.value.waiting); assertEquals(10, ep(b, 2))
        server.reachable = true; val second = plus(b, 2); b.sync(); second(); b.sync()
        assertEquals(10, server.entry(2).getInt("ep")); assertTrue(server.posts.last().contains("\"undo\":true"))
    }
    @Test fun undoWhileItIsBeingSent() {
        val b = box(); b.sync()
        val undo = plus(b, 2)
        server.during = { server.during = null; undo() }
        b.sync(); b.sync()
        assertEquals(10, server.entry(2).getInt("ep")); assertEquals(0, b.state.value.waiting)
    }
    @Test fun undoOfAnEpisodeTheServerAlreadyPassed() {
        val b = box(); b.sync()
        server.list = server.list.map { if (it.getInt("id") == 2) JSONObject(it.toString()).put("ep", 15) else it }
        val undo = plus(b, 2); b.sync(); assertEquals(15, ep(b, 2)); undo(); b.sync()
        assertEquals("what Jellyfin counted stays", 15, server.entry(2).getInt("ep"))
    }
    @Test fun undoOfASentRemoval() {
        val b = box(); b.sync(); val undo = b.remove(2); b.sync()
        server.reachable = false; undo(); assertNotNull(b.state.value.mine[2])
        server.reachable = true; server.refuse = 502 to "x"; b.sync()
        assertEquals("api/undelete {\"id\":2}", server.posts.last())
    }
    @Test fun addAndRemove() {
        val b = box(); b.sync(); server.reachable = false
        b.change(9, JSONObject().put("status", "planned"), AnimeSample.show(9, "Quiet Orbit"))
        assertEquals("planned", b.state.value.mine[9]!!.status)
        b.remove(3); assertNull(b.state.value.mine[3])
        server.reachable = true; b.sync()
        assertEquals(setOf(1, 2, 4, 9), server.list.map { it.getInt("id") }.toSet())
    }
    @Test fun refusedChanges() {
        val b = box(); b.sync()
        server.refuse = 502 to "AniList is not responding."; plus(b, 2); b.sync()
        assertEquals("tried again later", 1, b.state.value.waiting); assertEquals("AniList is not responding.", b.state.value.problem)
        server.refuse = 400 to "This could not be saved."; b.sync()
        assertEquals(0, b.state.value.waiting); assertEquals(10, ep(b, 2))
        server.refuse = 502 to "Radarr did not take this film."; b.change(4, JSONObject().put("sonarr", true)); b.sync()
        assertEquals("a refused film doesn't stay in the way", 0, b.state.value.waiting)
    }
    @Test fun keepsPages() {
        val b = box()
        assertNull(b.load("missing", 60_000))
        assertEquals("AniList is not responding.", b.load("season/2027/WINTER", 60_000))
        server.reachable = false
        assertNull("fresh enough", b.load("missing", 60_000))
        assertEquals(2, box().state.value.pages["missing"]!!.body.getInt("checked"))
        time += 120_000; assertNotNull(b.load("missing", 60_000))
    }
}
