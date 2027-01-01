package nl.nbroers.reageren

import androidx.compose.ui.test.*
import nl.nbroers.reageren.logic.Anime
import nl.nbroers.reageren.logic.weekPath
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config

abstract class AnimeBase : AppTest() {
    private fun page(json: String) = AnimePage(JSONObject(json), AnimeSample.now)
    private fun rows(vararg shows: JSONObject) = JSONArray(shows.toList()).toString()
    fun anime(offline: Boolean = false, waiting: Int = 0): AnimeState {
        val week = JSONArray(listOf(JSONObject().put("at", at("2026-12-19T18:30") / 1000).put("ep", 5).put("show", AnimeSample.lanterns)))
        return AnimeState(AnimeSample.library().map { Anime(it) }, AnimeSample.now - 3 * 3_600_000, offline, waiting, mapOf(
            weekPath(d("2026-12-18"), 0) to page("""{"rows":$week}"""),
            "season/2026/FALL" to page("""{"shows":${rows(AnimeSample.lanterns, AnimeSample.show(9, "Quiet Orbit"))},"stale":false}"""),
            "show/1" to page("""{"show":${AnimeSample.lanterns},"about":"A made-up story about lanterns.","trailer":null,"streams":[],"order":[{"id":1,"title":"Paper Lanterns","year":2026},{"id":12,"title":"Paper Lanterns 2","year":2027}]}"""),
            "missing" to page("""{"rows":[{"id":2,"title":"Ramparts of Ice","series":"Ramparts","missing":[3,4],"have":20,"monitored":true}],"checked":2,"unsure":[]}"""),
        ), address = AnimeHome.HOME)
    }
    init { data = Sample.data().copy(anime = anime()) }
    fun sent() = act.log.filter { it.startsWith("anime") || it.startsWith("undo") }
}

class AnimeScreenTest : AnimeBase() {
    @Test fun week() {
        show("anime-week", go = Screen.ANIME_WEEK)
        listOf("Next up", "Paper Lanterns", "in 1d 3h", "Saturday 19 December").forEach { assertTrue(it, sees(it)) }
        listOf("Week", "List", "Season", "More").forEach { assertTrue(it, rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty()) }
    }
    @Test fun switcher() { show(go = Screen.ANIME_WEEK); tapDock("Anime, change space"); snap("switcher-anime"); assertTrue(sees("2 to watch")); assertTrue((act.anime as FakeAnime).syncs > 0) }
    @Test fun plusAndUndo() {
        show("anime-list", go = Screen.ANIME_LIST)
        tap("Watched episode 11 of Ramparts of Ice"); assertEquals("""anime 2 {"ep":11}""", sent().single()); assertTrue(sees("Episode 11 of Ramparts of Ice."))
        tapDock("Undo"); assertEquals("undo 2", sent().last())
    }
    @Test fun listFiltersAndSearches() {
        show(go = Screen.ANIME_LIST); assertFalse(sees("Harbor Kitchen")); tap("Planned 1"); assertTrue(sees("Harbor Kitchen"))
        rule.onNodeWithContentDescription("Search my list").performTextInput("zzz"); assertTrue(sees("Nothing by that name here.")); assertTrue(sees("Search all anime"))
    }
    @Test fun season() {
        show("anime-season", go = Screen.ANIME_SEASON); assertTrue(sees("Autumn 2026 is on right now.")); assertTrue(sees("Quiet Orbit"))
        rule.onNodeWithContentDescription("Download Quiet Orbit: off").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("""anime 9 {"sonarr":true}""", sent().single())
        tap("Status of Quiet Orbit: not in my list"); snap("anime-status"); rule.onNode(hasText("Watching") and isSelectable()).performScrollTo().performClick(); rule.waitForIdle()
        assertEquals("""anime 9 {"status":"watching","sonarr":true}""", sent().last())
    }
    @Test fun detail() {
        show(go = Screen.ANIME_LIST); tap("Paper Lanterns"); assertEquals(Screen.ANIME_SHOW, state.screen); snap("anime-show")
        assertTrue(sees("A made-up story about lanterns.")); tap("Score 8"); assertEquals("""anime 1 {"score":8}""", sent().last())
        tap("One episode back"); assertEquals("""anime 1 {"ep":2}""", sent().last())
        tap("Status: Watching"); tap("Not in my list"); assertEquals("anime remove 1", sent().last())
        tap("2. Paper Lanterns 2"); assertEquals(listOf(1, 12), state.anime.shows)
        tap("Back"); assertEquals(listOf(1), state.anime.shows); tap("Back"); assertEquals(Screen.ANIME_LIST, state.screen)
    }
    @Test fun more() {
        show("anime-more", go = Screen.ANIME_MORE); assertTrue(sees("Missing 3, 4. 20 on the server.")); tap("Jellyfin"); assertTrue(sees("Loading..."))
    }
    @Test fun offline() {
        show("anime-offline", Sample.data().copy(anime = anime(offline = true, waiting = 2)), Screen.ANIME_LIST)
        assertTrue(sees("Last updated 3 hours ago. 2 changes wait for the server."))
    }
    @Test fun neverReached() { show("anime-nothing", Sample.data().copy(anime = AnimeState(offline = true)), Screen.ANIME_WEEK); assertTrue(sees("Your server can't be reached")) }
    @Test fun evening() { show("anime-week-evening", Sample.data("2026-12-18T22:10", true).copy(anime = anime()), Screen.ANIME_WEEK) }
    @Test fun settings() {
        show(go = Screen.ANIME_LIST); tap("Settings"); snap("settings-anime"); assertTrue(sees("Your server")); tap("Download my list"); assertEquals("open http://192.168.2.211:8585/api/export", act.log.last())
    }
}

@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.5f)
class AnimeLarge : AnimeBase() {
    @Test fun list() = show("large-anime-list", go = Screen.ANIME_LIST)
    @Test fun season() = show("large-anime-season", go = Screen.ANIME_SEASON)
    @Test fun detail() { show(go = Screen.ANIME_LIST); tap("Paper Lanterns"); snap("large-anime-show") }
}
