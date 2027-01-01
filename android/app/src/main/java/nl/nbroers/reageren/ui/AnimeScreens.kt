package nl.nbroers.reageren.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import nl.nbroers.reageren.*
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A list of choices at the bottom: status, sort, genre. */
class Picker(val title: String, val options: List<String>, val selected: Int, val pick: (Int) -> Unit)

/** Where you are in the anime space. */
class AnimeUi(today: LocalDate) {
    var week by mutableStateOf(0)
    var weekShow by mutableStateOf(WeekShow.MAIN)
    var status by mutableStateOf("watching")
    var query by mutableStateOf("")
    var sort by mutableStateOf(ListSort.NEXT)
    var limit by mutableStateOf(40)
    /** What was searched for on AniList, "" = nothing. */
    var search by mutableStateOf("")
    var quarter by mutableStateOf(Quarter.of(today))
    var kind by mutableStateOf(SeasonKind.SERIES)
    var which by mutableStateOf(SeasonWhich.ALL)
    var genre by mutableStateOf("")
    var seasonQuery by mutableStateOf("")
    var seasonSort by mutableStateOf(SeasonSort.POPULAR)
    var seasonLimit by mutableStateOf(30)
    var more by mutableStateOf(0)
    /** The pages of anime opened on top of each other. */
    var shows by mutableStateOf(emptyList<Int>())
    var picker by mutableStateOf<Picker?>(null)
}

@Composable
fun PickerSheet(picker: Picker, state: AppState) = Sheet(picker.title, { state.anime.picker = null }) {
    picker.options.forEachIndexed { i, option ->
        PaintButton(option, Modifier.fillMaxWidth().padding(bottom = 10.dp), i == picker.selected, 46.dp, 16f, selected = i == picker.selected) { state.anime.picker = null; picker.pick(i) }
    }
}

/** The line in the list with spaces. */
fun animeLine(a: AnimeState, now: Long): String {
    if (a.library == null) return "Not reached yet"
    val watching = a.library.filter { it.status == "watching" }
    val ready = watching.count { it.left(now) > 0 }
    if (ready > 0) return "$ready to watch"
    val next = watching.filter { (it.airs ?: 0) > now }.minByOrNull { it.airs!! }
    return if (next != null) "Next in ${countdown(next.airs!!, now)}" else "All caught up"
}

// ---------- What you can do with a title ----------
private class Doing(val state: AppState, val act: Actions) {
    fun plus(a: Anime) {
        val undo = act.anime.change(a.id, JSONObject().put("ep", a.ep + 1), a.json)
        state.say("Episode ${a.ep + 1} of ${a.title}.", undo)
    }
    /** "" takes it off the list. Starting something new also downloads it, as in the web app. */
    fun status(a: Anime, status: String) {
        if (status.isEmpty()) {
            if (a.status != null) state.say("Taken off your list.", act.anime.remove(a.id))
            return
        }
        val fresh = a.status == null || a.ep == 0 && a.status !in listOf("watching", "completed", "paused", "dropped")
        val download = status == "watching" && fresh && !a.film
        val undo = act.anime.change(a.id, JSONObject().put("status", status).apply { if (download) put("sonarr", true) }, a.json)
        state.say(if (download) "Watching. Sonarr will download it." else "Moved to ${ANIME_STATUSES[status]}.", undo)
    }
    fun chooseStatus(a: Anime) {
        val keys = ANIME_STATUSES.keys.toList() + ""
        state.anime.picker = Picker(a.title, ANIME_STATUSES.values + "Not in my list", keys.indexOf(a.status ?: "")) { status(a, keys[it]) }
    }
    fun set(a: Anime, patch: JSONObject, words: String) = state.say(words, act.anime.change(a.id, patch, a.json))
    fun download(a: Anime) = set(a, JSONObject().put("sonarr", !a.download), when {
        a.film -> if (a.download) "Switched off here, Radarr still has it." else "Radarr will look for it."
        else -> if (a.download) "Sonarr leaves it alone now." else "Sonarr will download it."
    })
}

/** Fetches a page of the server when the screen shows it. The error, or null. */
@Composable
private fun fetched(path: String, act: Actions, age: Long, offline: Boolean): String? {
    var error by remember(path) { mutableStateOf<String?>(null) }
    LaunchedEffect(path, offline) { error = act.anime.load(path, age) }
    return error
}

private const val HOUR = 3_600_000L

/** A page of the anime space: how fresh it is, what waits, and what to do when the server was never reached. */
@Composable
private fun AnimeScaffold(title: String, sentence: String, art: Art, data: AppData, state: AppState, needsList: Boolean = true, content: @Composable ColumnScope.() -> Unit) =
    Page(title, sentence, art, corner = { Gear(state) }, menu = { SpaceButton(state) }) {
        val a = data.anime
        if (a.offline && a.library != null) Note("Last updated ${agoWords(a.at, data.now)}." + if (a.waiting > 0) " " + changes(a.waiting) + " for the server." else "")
        a.problem?.let { Notice("The server did not take a change", it) }
        if (a.library == null && needsList) Notice(if (a.offline) "Your server can't be reached" else "Getting your list", if (a.offline) "It works at home, or with Tailscale on. The list stays on this phone once it has come in." else "One moment.", if (a.offline) "Server address" else null) { state.go(Screen.SETTINGS) }
        else content()
    }
private fun changes(n: Int) = if (n == 1) "1 change waits" else "$n changes wait"

/** A cover, a title and what goes with it; the row opens the title, [end] is a button of its own. */
@Composable
private fun AnimeRow(a: Anime, lines: List<String>, state: AppState, line: Boolean = true, accent: String = "", end: @Composable () -> Unit = {}) {
    if (line) Line()
    Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(role = Role.Button) { state.openAnime(a.id) }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(a.cover)
            Column(Modifier.weight(1f)) {
                Txt(a.title, bold = true, maxLines = 2)
                lines.filter { it.isNotEmpty() }.forEach { Note(it, size = 14.5f) }
                if (accent.isNotEmpty()) Txt(accent, size = 14.5f, bold = true, color = LocalPaint.current.accent)
            }
        }
        end()
    }
}

@Composable
private fun PlusButton(a: Anime, doing: Doing, now: Long) =
    PaintButton("+1", Modifier.padding(bottom = 3.dp), true, enabled = a.canPlus(now), label = "Watched episode ${a.ep + 1} of ${a.title}") { doing.plus(a) }

private fun progress(a: Anime, now: Long) = "${a.ep} of ${a.episodes ?: a.aired(now) ?: "?"}"
private fun behind(a: Anime, now: Long) = a.left(now).let { n ->
    when { a.status == "completed" || n <= 0 -> ""; a.airing == "RELEASING" -> "$n behind"; a.ep > 0 -> "$n to go"; else -> "Ready to watch" }
}
private fun comes(a: Anime, now: Long) = a.airs?.takeIf { it > now }?.let { "Episode ${a.next} in ${countdown(it, now)}" }.orEmpty()

@Composable
private fun Busy(text: String) = Tile { Note(text) }

// ---------- Week ----------
private val DAY = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK)
private val SHORT = DateTimeFormatter.ofPattern("d MMM", Locale.UK)
private val CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)

@Composable
fun AnimeWeekScreen(data: AppData, state: AppState, act: Actions) {
    val ui = state.anime
    val now = data.now
    val doing = Doing(state, act)
    val start = weekStart(data.today, ui.week)
    val path = weekPath(data.today, ui.week)
    val error = fetched(path, act, HOUR, data.anime.offline)
    val mine = data.anime.mine
    val ready = data.anime.library.orEmpty().filter { it.status == "watching" && it.left(now) > 0 }.sortedByDescending { it.updated }
    val sentence = when { data.anime.library == null -> "What comes out, day by day."; ready.isEmpty() -> "You're up to date."; ready.size == 1 -> "1 show is waiting for you."; else -> "${ready.size} shows are waiting for you." }
    AnimeScaffold("Week", sentence, Art.SEA, data, state) {
        if (ready.isNotEmpty() && ui.week == 0) Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 6.dp)) {
            TileTitle("Next up", Modifier.padding(bottom = 6.dp))
            ready.take(5).forEachIndexed { i, a -> AnimeRow(a, listOf(progress(a, now)), state, i > 0, behind(a, now)) { PlusButton(a, doing, now) } }
        }
        Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IconButton(Icons.LEFT, "Previous week") { ui.week-- }
            PaintButton(when (ui.week) { 0 -> "This week"; 1 -> "Next week"; -1 -> "Last week"; else -> "${start.format(SHORT)} to ${start.plusDays(6).format(SHORT)}" },
                Modifier.weight(1f), ui.week == 0, label = "Back to this week") { ui.week = 0 }
            IconButton(Icons.RIGHT, "Next week") { ui.week++ }
        }
        PaintButton(ui.weekShow.label, Modifier.fillMaxWidth().padding(bottom = 3.dp), label = "Show: ${ui.weekShow.label}") {
            ui.picker = Picker("Show", WeekShow.values().map { it.label }, ui.weekShow.ordinal) { ui.weekShow = WeekShow.values()[it] }
        }
        val page = data.anime.pages[path]
        if (page == null) Busy(error ?: "Loading...")
        else {
            weekDays(page.body, start, ui.weekShow, mine).forEach { (day, rows) ->
                Tile(chosen = day == data.today, padding = PaddingValues(18.dp, 12.dp, 18.dp, 6.dp)) {
                    TileTitle(day.format(DAY) + if (day == data.today) ", today" else "", Modifier.padding(bottom = 6.dp))
                    if (rows.isEmpty()) Note("Nothing on.", Modifier.padding(bottom = 8.dp))
                    rows.forEach { r ->
                        val a = mine[r.show.id] ?: r.show
                        val time = Instant.ofEpochMilli(r.at).atZone(ZoneId.systemDefault()).format(CLOCK)
                        AnimeRow(a, listOf("$time, episode ${r.episode}", if (r.at > now) "in ${countdown(r.at, now)}" else ""), state, accent = a.status?.let { ANIME_STATUSES[it] }.orEmpty())
                    }
                }
            }
            if (ui.week != 0 && weekDays(page.body, start, WeekShow.ALL, mine).all { it.second.isEmpty() }) Note("AniList has no dates for this week yet.")
        }
    }
}

// ---------- List ----------
@Composable
fun AnimeListScreen(data: AppData, state: AppState, act: Actions) {
    val ui = state.anime
    val now = data.now
    val doing = Doing(state, act)
    val all = data.anime.library.orEmpty()
    AnimeScaffold("List", "Everything you have seen, and what you gave it.", Art.WATER, data, state) {
        val tabs = ANIME_STATUSES.entries.map { it.key to it.value } + ("rewatch" to "Rewatch")
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
            tabs.forEach { (key, name) ->
                val n = all.count { if (key == "rewatch") it.rewatch else it.status == key }
                if (n > 0 || key == ui.status || key in listOf("watching", "planned", "completed"))
                    PaintButton("$name $n", main = ui.status == key, selected = ui.status == key) { ui.status = key; ui.limit = 40 }
            }
        }
        PaintField(ui.query, { ui.query = it; ui.limit = 40; if (it.isBlank()) ui.search = "" }, "Search my list", "Search my list", Modifier.fillMaxWidth())
        if (ui.query.trim().length >= 2) PaintButton("Search all anime", Modifier.fillMaxWidth().padding(bottom = 3.dp)) { ui.search = ui.query.trim() }
        if (ui.search.isNotEmpty()) SearchResults(data, state, act)
        PaintButton("Sort: ${ui.sort.label}", Modifier.fillMaxWidth().padding(bottom = 3.dp)) {
            ui.picker = Picker("Sort", ListSort.values().map { it.label }, ui.sort.ordinal) { ui.sort = ListSort.values()[it] }
        }
        val rows = listed(all, ui.status, ui.query, ui.sort, now)
        if (rows.isEmpty()) Busy(if (ui.query.isNotBlank()) "Nothing by that name here." else "Nothing here yet.")
        else Tile(padding = PaddingValues(18.dp, 4.dp)) {
            rows.take(ui.limit).forEachIndexed { i, a ->
                val scores = listOfNotNull(a.score.takeIf { it > 0 }?.let { "you $it" }, a.avg?.let { "everyone ${a.rating}" }).joinToString(", ")
                AnimeRow(a, listOf(if (a.film) "Film" else progress(a, now), scores, comes(a, now)), state, i > 0, behind(a, now)) {
                    if (a.status != "completed") PlusButton(a, doing, now)
                }
            }
        }
        if (rows.size > ui.limit) PaintButton("Show more", Modifier.fillMaxWidth().padding(bottom = 3.dp)) { ui.limit += 40 }
        if (ui.status == "completed") syncRate(all)?.let { Note("Sync rate $it%: how close your scores sit to everyone else's.") }
    }
}

@Composable
private fun SearchResults(data: AppData, state: AppState, act: Actions) {
    val path = "search?q=" + java.net.URLEncoder.encode(state.anime.search, "UTF-8")
    val error = fetched(path, act, HOUR, data.anime.offline)
    Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 6.dp)) {
        TileTitle("On AniList: ${state.anime.search}", Modifier.padding(bottom = 6.dp))
        val shows = data.anime.pages[path]?.body?.optJSONArray("shows")?.let { s -> List(s.length()) { Anime(s.getJSONObject(it)) } }
        if (shows == null) Note(error ?: "Searching...", Modifier.padding(bottom = 10.dp))
        else if (shows.isEmpty()) Note("Nothing by that name.", Modifier.padding(bottom = 10.dp))
        shows.orEmpty().forEach { s ->
            val a = data.anime.mine[s.id] ?: s
            AnimeRow(a, listOf(listOf(a.formatName, a.seasonName).filter { it.isNotEmpty() }.joinToString(", "), a.avg?.let { "Everyone ${a.rating}" }.orEmpty()), state, accent = a.status?.let { ANIME_STATUSES[it] }.orEmpty())
        }
        TextButton("Close the search") { state.anime.search = "" }
    }
}

// ---------- Season ----------
@Composable
fun AnimeSeasonScreen(data: AppData, state: AppState, act: Actions) {
    val ui = state.anime
    val now = data.now
    val doing = Doing(state, act)
    val q = ui.quarter
    val path = "season/${q.year}/${q.season}"
    val error = fetched(path, act, 3 * HOUR, data.anime.offline)
    val guidePath = "guide/${q.year}/${q.season}"
    var guideError by remember(guidePath) { mutableStateOf<String?>(null) }
    LaunchedEffect(guidePath, ui.seasonSort) { if (ui.seasonSort == SeasonSort.TASTE) guideError = act.anime.load(guidePath, 12 * HOUR) }
    val current = Quarter.of(data.today)
    val sentence = when { q.index < current.index -> "${q.words}, the ratings have settled."; q.index > current.index -> "${q.words} still has to start."; else -> "${q.words} is on right now." }
    AnimeScaffold("Season", sentence, Art.CLOUDS, data, state) {
        fun to(n: Int) { ui.quarter = q + n; ui.seasonQuery = ""; ui.seasonLimit = 30 }
        Row(Modifier.fillMaxWidth().padding(bottom = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            IconButton(Icons.LEFT, "${(q + -1).words}") { to(-1) }
            PaintButton(q.words, Modifier.weight(1f), q == current, label = "${q.words}, back to now") { to(current.index - q.index) }
            IconButton(Icons.RIGHT, "${(q + 1).words}") { to(1) }
        }
        Segments(SeasonKind.values().map { it.label }, ui.kind.ordinal, size = 14.5f) { ui.kind = SeasonKind.values()[it] }
        Segments(SeasonWhich.values().map { it.label }, ui.which.ordinal, size = 14.5f) { ui.which = SeasonWhich.values()[it] }
        val shows = data.anime.pages[path]?.body?.optJSONArray("shows")?.let { s -> List(s.length()) { Anime(s.getJSONObject(it)) } }
        val genres = shows.orEmpty().flatMap { it.genres }.distinct().sorted()
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
            PaintButton(ui.seasonSort.label, Modifier.weight(1f).fillMaxHeight(), label = "Sort: ${ui.seasonSort.label}") {
                ui.picker = Picker("Sort", SeasonSort.values().map { it.label }, ui.seasonSort.ordinal) { ui.seasonSort = SeasonSort.values()[it] }
            }
            PaintButton(ui.genre.ifEmpty { "All genres" }, Modifier.weight(1f).fillMaxHeight(), label = "Genre: ${ui.genre.ifEmpty { "all" }}") {
                ui.picker = Picker("Genre", listOf("All genres") + genres, genres.indexOf(ui.genre) + 1) { ui.genre = if (it == 0) "" else genres[it - 1] }
            }
        }
        PaintField(ui.seasonQuery, { ui.seasonQuery = it; ui.seasonLimit = 30 }, "Search this season", "Search this season", Modifier.fillMaxWidth())
        if (shows == null) Busy(error ?: "Loading...")
        else {
            val guide = data.anime.pages[guidePath]?.body.takeIf { ui.seasonSort == SeasonSort.TASTE }
            if (data.anime.pages[path]?.body?.optBoolean("stale") == true) Note("AniList is not responding, so this is the last saved version.")
            if (ui.seasonSort == SeasonSort.TASTE) Note(if (guide != null) "Ranked against your ${guide.optInt("rated")} scores. Sequels are a decent guess. For new shows this is barely better than chance." else guideError ?: "Working out your taste...")
            val rows = seasonShows(shows, data.anime.mine, ui.kind, ui.which, ui.genre, ui.seasonQuery, ui.seasonSort, guide)
            if (rows.isEmpty()) Busy(if (shows.isEmpty()) "Nothing is known about this season yet." else "Nothing matches these filters.")
            rows.take(ui.seasonLimit).forEach { a ->
                Tile(padding = PaddingValues(18.dp, 4.dp, 18.dp, 10.dp)) {
                    val about = listOf(if (a.film) "Film" else "${a.episodes ?: "?"} episodes", a.avg?.let { "everyone ${a.rating}" } ?: "no rating yet").joinToString(", ")
                    AnimeRow(a, listOf(about, comes(a, now).ifEmpty { a.studio }), state, false, guide?.optJSONObject("shows")?.optJSONObject(a.id.toString())?.optString("why").orEmpty())
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
                        val status = a.status?.let { ANIME_STATUSES[it] } ?: "Follow"
                        PaintButton(status, Modifier.weight(1f).fillMaxHeight(), a.status != null, label = "Status of ${a.title}: ${a.status?.let { ANIME_STATUSES[it] } ?: "not in my list"}") { doing.chooseStatus(a) }
                        PaintButton(if (a.download) "Download on" else "Download off", Modifier.weight(1f).fillMaxHeight(), a.download, label = "Download ${a.title}: ${if (a.download) "on" else "off"}", selected = a.download) { doing.download(a) }
                    }
                }
            }
            if (rows.size > ui.seasonLimit) PaintButton("Show more", Modifier.fillMaxWidth().padding(bottom = 3.dp)) { ui.seasonLimit += 30 }
        }
    }
}

// ---------- One title ----------
private fun JSONObject.list(key: String): List<JSONObject> = optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }.orEmpty()

/** What is known about a title that isn't on your list: from its own page, else from a list it was in. */
private fun known(id: Int, a: AnimeState): JSONObject? = a.pages["show/$id"]?.body?.optJSONObject("show")
    ?: a.pages.values.asSequence().flatMap { p -> p.body.list("shows") + p.body.list("rows").mapNotNull { it.optJSONObject("show") } }.firstOrNull { it.optInt("id") == id }

@Composable
fun AnimeShowScreen(data: AppData, state: AppState, act: Actions) {
    val ui = state.anime
    val id = ui.shows.lastOrNull() ?: return
    val now = data.now
    val doing = Doing(state, act)
    val path = "show/$id"
    val error = fetched(path, act, 12 * HOUR, data.anime.offline)
    val page = data.anime.pages[path]?.body
    val entry = data.anime.mine[id]
    val info = known(id, data.anime)
    val a = if (entry == null && info == null) null else Anime(JSONObject().apply {
        listOfNotNull(info, entry?.json).forEach { from -> from.keys().forEach { put(it, from.get(it)) } }
    })
    key(id) {
        Page("Anime", a?.title ?: "One moment.", Art.SEA, corner = { PaintButton("Back") { state.back() } }) {
            if (data.anime.offline && data.anime.library != null) Note("Last updated ${agoWords(data.anime.at, now)}." + if (data.anime.waiting > 0) " " + changes(data.anime.waiting) + " for the server." else "")
            data.anime.problem?.let { Notice("The server did not take a change", it) }
            if (a == null) { Busy(error ?: "Loading..."); return@Page }
            Tile {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Cover(a.cover, 96.dp)
                    Column(Modifier.weight(1f)) {
                        Txt(a.title, size = 18f, bold = true)
                        Note(listOf(a.studio, if (a.film) "film" else a.episodes?.let { "$it episodes" } ?: "", a.seasonName).filter { it.isNotEmpty() }.joinToString(", "), Modifier.padding(top = 4.dp))
                        Note((a.avg?.let { "Everyone ${a.rating}" } ?: "No rating yet") + if (a.score > 0) ", you ${a.score}" else "", Modifier.padding(top = 4.dp))
                        comes(a, now).takeIf { it.isNotEmpty() }?.let { Txt(it, Modifier.padding(top = 4.dp), bold = true, color = LocalPaint.current.accent) }
                    }
                }
                PaintButton(a.status?.let { ANIME_STATUSES[it] } ?: "Not in my list", Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 3.dp), a.status != null,
                    label = "Status: ${a.status?.let { ANIME_STATUSES[it] } ?: "Not in my list"}") { doing.chooseStatus(a) }
                if (a.status != "completed" || a.download) {
                    PaintButton(if (a.download) "Stop downloading" else "Download to my server", Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp)) { doing.download(a) }
                    Note(when {
                        a.film -> if (a.download) "Goes through Radarr. To remove it, go there." else "Not requested from here."
                        a.download -> a.tvdb?.let { "Goes through Sonarr, TVDB number $it." } ?: "Sonarr picks it up as soon as its TVDB number is known."
                        else -> "Not on your server."
                    }, Modifier.padding(top = 6.dp), 14.5f)
                }
                if (a.status == "completed") PaintButton(if (a.rewatch) "On your rewatch list" else "Watch again some day", Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 3.dp), a.rewatch, selected = a.rewatch) {
                    doing.set(a, JSONObject().put("rewatch", !a.rewatch), if (a.rewatch) "Taken off your rewatch list." else "On your rewatch list.")
                }
            }
            val fresh = a.status == null || a.ep == 0 && a.status !in listOf("watching", "completed", "paused", "dropped")
            if (fresh) Judges(a, data, doing, act)
            if (a.episodes != 1 || a.status != null) Episodes(a, now, doing)
            if (a.status != null || a.airing == "FINISHED") Score(a, doing)
            Tile {
                TileTitle("About")
                Note(page?.optString("about")?.ifEmpty { "AniList has no summary for this one." } ?: error ?: "Loading...", Modifier.padding(top = 6.dp))
                Note((listOf(a.formatName, a.source.takeIf { it.isNotEmpty() }?.let { if (it == "ORIGINAL") "original story" else "from a " + it.lowercase().replace('_', ' ') }.orEmpty(),
                    a.minutes?.let { "$it min" }.orEmpty()) + a.genres).filter { it.isNotEmpty() }.joinToString(", "), Modifier.padding(top = 8.dp), 14.5f)
                val links = listOfNotNull(page?.takeIf { !it.isNull("trailer") }?.optString("trailer")?.let { "Trailer" to it }) +
                    page?.list("streams").orEmpty().map { it.optString("site") to it.optString("url") } + listOf("AniList" to a.url)
                links.filter { it.second.startsWith("https://") }.forEach { (name, url) -> TextButton(name) { act.anime.open(url) } }
            }
            val order = page?.list("order").orEmpty()
            if (order.size > 1) Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 6.dp)) {
                TileTitle("Watch in this order", Modifier.padding(bottom = 6.dp))
                order.forEachIndexed { i, o ->
                    val other = data.anime.mine[o.optInt("id")]
                    val here = o.optInt("id") == id
                    PartRow("${i + 1}. ${o.optString("title")}", listOfNotNull(o.optInt("year").takeIf { it > 0 }?.toString() ?: "no date yet", if (here) "you are here" else other?.status?.let { ANIME_STATUSES[it]?.lowercase() }).joinToString(", "),
                        if (here) null else ({ state.openAnime(o.optInt("id")) }))
                }
            }
            if (a.status != null) Notes(a, doing)
            if (a.status != null && !a.film) Tvdb(a, doing)
        }
    }
}

/** A numbered part of a series; tap to open it. */
@Composable
private fun PartRow(name: String, sub: String, onClick: (() -> Unit)?) {
    Line()
    Column(Modifier.fillMaxWidth().then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)).heightIn(min = 52.dp).padding(vertical = 8.dp)) {
        Txt(name, bold = true)
        if (sub.isNotEmpty()) Note(sub, size = 14.5f)
    }
}

private fun digits(s: String) = s.filter { it.isDigit() }.take(7)

@Composable
private fun Episodes(a: Anime, now: Long, doing: Doing) = Tile {
    var number by remember(a.ep) { mutableStateOf("") }
    TileTitle("Episodes, ${a.ep} of ${a.episodes ?: "?"}")
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 12.dp, bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
        PaintButton("-1", Modifier.fillMaxHeight(), enabled = a.status != null && a.ep > 0, label = "One episode back") { doing.set(a, JSONObject().put("ep", a.ep - 1), "Back to episode ${a.ep - 1}.") }
        PaintButton("Watched episode ${a.ep + 1}", Modifier.weight(1f).fillMaxHeight(), true, enabled = a.canPlus(now)) { doing.plus(a) }
    }
    fun set() { val n = number.toIntOrNull() ?: return; number = ""; doing.set(a, JSONObject().put("ep", n.coerceAtMost(a.episodes ?: 99999)), "Episode changed.") }
    Row(Modifier.padding(top = 10.dp, bottom = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        PaintField(number, { number = digits(it) }, "I am at episode", "I am at episode", Modifier.weight(1f), type = KeyboardType.Number, onDone = ::set)
        PaintButton("Set", label = "Set episode", enabled = number.isNotEmpty()) { set() }
    }
    val dates = listOfNotNull(a.started.takeIf { it.isNotEmpty() }?.let { "Started $it" }, a.finished.takeIf { it.isNotEmpty() }?.let { "finished $it" }).joinToString(", ")
    if (dates.isNotEmpty()) Note(dates.replaceFirstChar { it.uppercase() } + ".", Modifier.padding(top = 8.dp))
}

@Composable
private fun Score(a: Anime, doing: Doing) = Tile {
    TileTitle("Your score", Modifier.padding(bottom = 10.dp))
    fun rate(n: Int) {
        val same = a.score == n
        val patch = JSONObject().put("score", if (same) 0 else n)
        if (a.status == null) patch.put("status", "completed")
        doing.set(a, patch, if (same) "Score removed." else if (a.status == null) "You gave it a $n, so it counts as seen." else "You gave it a $n.")
    }
    listOf(1..5, 6..10).forEach { row ->
        Segments(row.map { "$it" }, (a.score - row.first).takeIf { it in 0..4 }, Modifier.padding(bottom = 6.dp), label = { "Score ${row.first + it}" }) { rate(row.first + it) }
    }
}

@Composable
private fun Judges(a: Anime, data: AppData, doing: Doing, act: Actions) = Tile {
    var open by remember { mutableStateOf(false) }
    if (!open) { PaintButton("Should I start this?", Modifier.fillMaxWidth().padding(bottom = 3.dp)) { open = true }; return@Tile }
    val (bar, hours) = act.anime.limits()
    val three = judges(a, data.anime.library.orEmpty(), bar, hours)
    val yes = three.count { it.yes }
    TileTitle(if (yes >= 2) "Start it" else "Leave it")
    Note(listOf("All three said no.", "Only one of the three wants you to.", "Two of the three want you to.", "All three want you to.")[yes], Modifier.padding(top = 4.dp, bottom = 6.dp))
    three.forEach { j ->
        Line()
        Column(Modifier.padding(vertical = 8.dp)) {
            Txt("${j.name}: ${if (j.yes) "yes" else "no"}", bold = true)
            Note(j.who, size = 14f)
            Txt(j.why, Modifier.padding(top = 2.dp), 15f)
        }
    }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
        PaintButton(if (yes >= 2) "Start watching" else "Skip it", Modifier.weight(1f).fillMaxHeight(), true) { open = false; doing.status(a, if (yes >= 2) "watching" else "skipping") }
        PaintButton(if (yes >= 2) "Save for later" else "Start anyway", Modifier.weight(1f).fillMaxHeight()) { open = false; doing.status(a, if (yes >= 2) "planned" else "watching") }
    }
}

@Composable
private fun Notes(a: Anime, doing: Doing) = Tile {
    var text by remember(a.notes) { mutableStateOf(a.notes) }
    TileTitle("Notes", Modifier.padding(bottom = 10.dp))
    PaintField(text, { text = it.take(5000) }, "What did you think of it?", "Notes", Modifier.fillMaxWidth(), lines = 3)
    PaintButton("Save note", Modifier.padding(top = 10.dp, bottom = 3.dp), enabled = text != a.notes) { doing.set(a, JSONObject().put("notes", text), "Note saved.") }
}

@Composable
private fun Tvdb(a: Anime, doing: Doing) = Tile {
    var open by remember { mutableStateOf(false) }
    var number by remember(a.manual) { mutableStateOf(a.manual?.toString().orEmpty()) }
    if (!open) { TextButton("Change the TVDB number") { open = true }; return@Tile }
    TileTitle("TVDB number")
    Note("Empty is automatic.", Modifier.padding(top = 4.dp, bottom = 8.dp))
    PaintField(number, { number = digits(it) }, "Automatic", "TVDB number", Modifier.fillMaxWidth(), type = KeyboardType.Number)
    PaintButton("Save number", Modifier.padding(top = 10.dp, bottom = 3.dp)) { open = false; doing.set(a, JSONObject().put("manual", number.toIntOrNull() ?: 0), "Number saved.") }
}

// ---------- More ----------
private val MORE = listOf("missing" to "Missing", "order" to "Order", "hooklog" to "Jellyfin", "disk" to "Disk")
private val WHEN = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", Locale.UK)

@Composable
fun AnimeMoreScreen(data: AppData, state: AppState, act: Actions) {
    val ui = state.anime
    val path = MORE[ui.more].first
    val error = fetched(path, act, 60_000, data.anime.offline)
    val body = data.anime.pages[path]?.body
    // The server works out the watch order the first time: ask again until it is done
    LaunchedEffect(path, body?.optBoolean("busy")) { if (body?.optBoolean("busy") == true) { delay(8000); act.anime.load(path, 0) } }
    val scope = rememberCoroutineScope()
    AnimeScaffold("More", "What's missing, what comes first and what Jellyfin counted.", Art.SHADE, data, state, needsList = false) {
        Segments(MORE.map { it.second }, ui.more, size = 14.5f) { ui.more = it }
        if (body == null) { Busy(error ?: "Loading..."); return@AnimeScaffold }
        if (error != null) Note(error)
        when (path) {
            "missing" -> {
                val rows = body.list("rows")
                Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 8.dp)) {
                    TileTitle("Missing episodes", Modifier.padding(bottom = 6.dp))
                    if (rows.isEmpty()) Note("Every episode that is out is on your server.", Modifier.padding(bottom = 8.dp))
                    rows.forEach { r ->
                        val gone = r.optJSONArray("missing")?.let { m -> (0 until m.length()).joinToString(", ") { m.optInt(it).toString() } }.orEmpty()
                        PartRow(r.optString("title"), "Missing $gone. ${r.optInt("have")} on the server." + if (r.optBoolean("monitored")) "" else " Sonarr is not watching it.") { state.openAnime(r.optInt("id")) }
                    }
                }
                body.list("unsure").takeIf { it.isNotEmpty() }?.let { unsure ->
                    Note("Could not be checked: " + unsure.joinToString(", ") { it.optString("title") } + ".")
                }
            }
            "order" -> {
                if (body.optBoolean("busy")) Busy("Working out the order. The first time takes a few minutes.")
                if (body.optBoolean("failed")) Busy("AniList stopped answering halfway. Open this again later.")
                body.list("chains").take(ui.limit).forEach { c ->
                    Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 6.dp)) {
                        TileTitle(c.optString("name"), Modifier.padding(bottom = 4.dp))
                        c.list("parts").forEachIndexed { i, p ->
                            val status = data.anime.mine[p.optInt("id")]?.status
                            PartRow("${i + 1}. ${p.optString("title")}", listOfNotNull(p.optInt("year").takeIf { it > 0 }?.toString(), status?.let { ANIME_STATUSES[it]?.lowercase() }).joinToString(", ")) { state.openAnime(p.optInt("id")) }
                        }
                    }
                }
                if (body.list("chains").size > ui.limit) PaintButton("Show more", Modifier.fillMaxWidth().padding(bottom = 3.dp)) { ui.limit += 40 }
            }
            "hooklog" -> Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 8.dp)) {
                TileTitle("Counted by Jellyfin", Modifier.padding(bottom = 6.dp))
                val rows = body.list("rows")
                if (rows.isEmpty()) Note("Jellyfin has not sent anything yet.", Modifier.padding(bottom = 8.dp))
                rows.forEach { r ->
                    val at = Instant.ofEpochSecond(r.optLong("at")).atZone(ZoneId.systemDefault()).format(WHEN)
                    val undone = r.optBoolean("undone")
                    Line()
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Txt(r.optString("anime").ifEmpty { r.optString("title") }, bold = true)
                            Note("${r.optString("title")}, $at. ${if (undone) "Undone." else r.optString("result")}", size = 14.5f)
                        }
                        if (!r.isNull("before") && !undone) PaintButton("Undo", label = "Undo ${r.optString("title")}") {
                            scope.launch {
                                val (_, wrong) = act.anime.post("api/hook/undo", JSONObject().put("id", r.optInt("id")))
                                state.say(wrong ?: "Undone.")
                                act.anime.load(path, 0); act.anime.sync()
                            }
                        }
                    }
                }
            }
            else -> Tile(padding = PaddingValues(18.dp, 14.dp, 18.dp, 8.dp)) {
                TileTitle("Still on the disk")
                val rows = body.list("rows")
                Note(if (rows.isEmpty()) "Nothing that you finished or dropped is still on the server." else "${"%.1f".format(Locale.US, body.optDouble("gb", 0.0))} GB of things you finished or dropped. Remove it in Sonarr or Radarr.", Modifier.padding(top = 4.dp, bottom = 8.dp))
                body.optString("note").takeIf { it.isNotEmpty() && !body.isNull("note") }?.let { Note(it, Modifier.padding(bottom = 8.dp)) }
                rows.forEach { r ->
                    val host = data.anime.address?.let { runCatching { java.net.URI(it).host }.getOrNull() }
                    val url = if (host != null && r.optInt("port") > 0) "http://$host:${r.optInt("port")}${r.optString("path")}" else null
                    val other = r.list("other").joinToString(", ") { it.optString("title") }
                    PartRow(r.optString("name"), "${"%.1f".format(Locale.US, r.optDouble("gb", 0.0))} GB. Open in ${r.optString("app").replaceFirstChar { it.uppercase() }}." + (if (other.isNotEmpty()) " Also holds: $other." else "") + (if (r.optBoolean("unsure")) " The size is of the whole series." else ""),
                        url?.let { u -> { act.anime.open(u) } })
                }
            }
        }
    }
}

// ---------- Settings ----------
@Composable
fun AnimeSettings(data: AppData, state: AppState, act: Actions) {
    val scope = rememberCoroutineScope()
    val a = data.anime
    Tile {
        val (home, away) = remember { act.anime.addresses() }
        var h by remember { mutableStateOf(home) }
        var w by remember { mutableStateOf(away) }
        TileTitle("Your server")
        Note((if (a.at == 0L) "Not reached yet." else if (a.offline) "Not reachable. Last updated ${agoWords(a.at, data.now)}." else "Connected" + (a.address?.let { " to $it" } ?: "") + ".") +
            if (a.waiting > 0) " " + changes(a.waiting) + "." else "", Modifier.padding(top = 6.dp, bottom = 10.dp))
        Note("At home")
        PaintField(h, { h = it }, "http://192.168.2.211:8585", "Address at home", Modifier.fillMaxWidth().padding(bottom = 8.dp), type = KeyboardType.Uri)
        Note("Away, over Tailscale")
        PaintField(w, { w = it }, "http://server:8585", "Address away", Modifier.fillMaxWidth(), type = KeyboardType.Uri)
        Note("Plain http only works for 192.168.2.211 and server. Another address needs https.", Modifier.padding(top = 8.dp), 14f)
        Row(Modifier.padding(top = 12.dp, bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
            PaintButton("Save", main = true) { act.anime.setAddresses(h, w); state.say("Saved.") }
            PaintButton("Check now") { scope.launch { act.anime.sync() } }
        }
    }
    Tile {
        var user by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var result by remember { mutableStateOf("") }
        TileTitle("Copy from MyAnimeList")
        Note("Status, scores, episodes and dates come along. What you changed here stays. For an export file, use the web page.", Modifier.padding(top = 6.dp, bottom = 10.dp))
        PaintField(user, { user = it }, "Username", "MyAnimeList username", Modifier.fillMaxWidth())
        PaintButton(if (busy) "Copying, this can take a minute" else "Copy", Modifier.padding(top = 10.dp, bottom = 3.dp), enabled = !busy && user.isNotBlank()) {
            busy = true; result = ""
            scope.launch {
                val (d, wrong) = act.anime.post("api/import", JSONObject().put("user", user.trim()))
                result = wrong ?: "Done. ${d?.optInt("added")} new, ${d?.optInt("updated")} updated, ${d?.optInt("kept")} left as they were." +
                    (d?.optJSONArray("missing")?.takeIf { it.length() > 0 }?.let { m -> " Not found: " + (0 until m.length()).joinToString(", ") { m.optString(it) } + "." } ?: "")
                busy = false
                act.anime.sync()
            }
        }
        if (result.isNotEmpty()) Note(result, Modifier.padding(top = 8.dp))
    }
    Tile {
        val (bar, hours) = remember { act.anime.limits() }
        var b by remember { mutableStateOf("$bar") }
        var h by remember { mutableStateOf("$hours") }
        fun number(s: String) = s.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
        TileTitle("The three judges")
        Note("Rating that wins Melchior over", Modifier.padding(top = 8.dp))
        PaintField(b, { b = it }, "8.2", "Rating that wins Melchior over", Modifier.fillMaxWidth(), type = KeyboardType.Decimal)
        Note("Hours Balthasar allows", Modifier.padding(top = 8.dp))
        PaintField(h, { h = it }, "5.0", "Hours Balthasar allows", Modifier.fillMaxWidth(), type = KeyboardType.Decimal)
        PaintButton("Save limits", Modifier.padding(top = 10.dp, bottom = 3.dp), enabled = number(b) != null && number(h) != null) { act.anime.setLimits(number(b)!!, number(h)!!); state.say("Saved.") }
    }
    Tile {
        TileTitle("Keep a copy")
        Note("Download your whole list from the server.", Modifier.padding(top = 6.dp))
        PaintButton("Download my list", Modifier.padding(top = 10.dp, bottom = 3.dp)) { act.anime.open((a.address ?: act.anime.addresses().first).trimEnd('/') + "/api/export") }
    }
}
