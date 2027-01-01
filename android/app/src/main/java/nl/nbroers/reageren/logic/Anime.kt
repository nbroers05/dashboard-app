package nl.nbroers.reageren.logic

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * The rules of the anime app on the home server (app.py and web/index.html there): what counts as aired, how a
 * change works out, and how changes made on the phone are sent later without undoing what happened meanwhile.
 */

val ANIME_STATUSES = linkedMapOf("watching" to "Watching", "completed" to "Completed", "planned" to "Planned", "considering" to "Considering",
    "paused" to "Paused", "dropped" to "Dropped", "skipping" to "Skipping")
val ANIME_SEASONS = listOf("WINTER", "SPRING", "SUMMER", "FALL")
private val SEASON_NAMES = listOf("Winter", "Spring", "Summer", "Autumn")
private val FORMATS = mapOf("TV" to "Series", "TV_SHORT" to "Short series", "MOVIE" to "Film", "OVA" to "OVA", "ONA" to "Web series", "SPECIAL" to "Special", "MUSIC" to "Music")

private fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)
private fun JSONObject.number(key: String): Int? = if (isNull(key) || !has(key)) null else optInt(key)

/** A title, from your list or from AniList. Reads the server's JSON, which may miss fields. */
class Anime(val json: JSONObject) {
    val id get() = json.optInt("id")
    val title get() = json.text("title").ifEmpty { "Untitled" }
    val romaji get() = json.text("romaji")
    val cover get() = json.text("cover").takeIf { it.startsWith("https://") }
    val format get() = json.text("format")
    val film get() = format == "MOVIE"
    val airing get() = json.text("airing")
    val episodes get() = json.number("episodes")?.takeIf { it > 0 }
    val minutes get() = json.number("minutes")
    val avg get() = json.number("avg")?.takeIf { it > 0 }
    val pop get() = json.optInt("pop")
    val year get() = json.number("year")?.takeIf { it > 0 }
    val season get() = json.text("season")
    val studio get() = json.text("studio")
    val source get() = json.text("source")
    val url get() = json.text("url")
    val genres: List<String> get() = json.optJSONArray("genres")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
    /** When episode [next] airs, in ms. */
    val airs: Long? get() = if (json.isNull("airs")) null else json.optLong("airs").takeIf { it > 0 }?.times(1000)
    val next get() = json.number("next")

    /** null = not on your list */
    val status get() = json.text("status").takeIf { it.isNotEmpty() }
    val ep get() = json.optInt("ep")
    val score get() = json.optInt("score")
    val notes get() = json.text("notes")
    val download get() = json.optBoolean("sonarr")
    val rewatch get() = json.optBoolean("rewatch")
    val manual get() = json.number("manual")
    val tvdb get() = json.number("tvdb")
    val started get() = json.text("started")
    val finished get() = json.text("finished")
    val updated get() = json.optLong("updated")

    val formatName get() = FORMATS[format] ?: ""
    val seasonName get() = year?.let { y -> (ANIME_SEASONS.indexOf(season).takeIf { it >= 0 }?.let { SEASON_NAMES[it] + " " } ?: "") + y } ?: ""
    val rating get() = avg?.let { "%.1f".format(java.util.Locale.US, it / 10.0) } ?: "-"

    /** How many episodes are out, null = nobody knows. */
    fun aired(now: Long): Int? = when {
        airing == "FINISHED" -> episodes
        next != null && next!! > 0 -> if ((airs ?: 0L) < now) next else next!! - 1
        airing == "NOT_YET_RELEASED" -> 0
        else -> null
    }
    /** Episodes that are out and not watched. */
    fun left(now: Long) = maxOf(0, (aired(now) ?: episodes ?: ep) - ep)
    fun canPlus(now: Long) = (episodes == null || ep < episodes!!) && (aired(now) == null || left(now) > 0)
    fun matches(query: String) = query.isBlank() || "$title $romaji".contains(query.trim(), ignoreCase = true)
}

/** "2d 3h", "3h 12m", "12 min", "out now" */
fun countdown(at: Long, now: Long): String {
    val minutes = (at - now + 59_999) / 60_000
    return when {
        at <= now -> "out now"
        minutes >= 1440 -> "${minutes / 1440}d ${minutes % 1440 / 60}h"
        minutes >= 60 -> "${minutes / 60}h ${minutes % 60}m"
        else -> "$minutes min"
    }
}

/** A year and one of the four seasons; [index] = year * 4 + season, so adding moves through time. */
data class Quarter(val index: Int) {
    val year get() = Math.floorDiv(index, 4)
    val season get() = ANIME_SEASONS[Math.floorMod(index, 4)]
    val words get() = SEASON_NAMES[Math.floorMod(index, 4)] + " " + year
    operator fun plus(n: Int) = Quarter(index + n)
    companion object { fun of(day: LocalDate) = Quarter(day.year * 4 + (day.monthValue - 1) / 3) }
}

/** The Monday of the week, [offset] weeks from this one. */
fun weekStart(today: LocalDate, offset: Int): LocalDate = today.minusDays(today.dayOfWeek.value - 1L).plusWeeks(offset.toLong())
fun weekPath(today: LocalDate, offset: Int, zone: ZoneId = ZoneId.systemDefault()) = "week/" + weekStart(today, offset).atStartOfDay(zone).toEpochSecond()

class Airing(val at: Long, val episode: Int, val show: Anime)
enum class WeekShow(val label: String) { MAIN("Mine and popular"), MINE("Only mine"), ALL("Everything") }

/** The seven days of a week with what airs, narrowed to [show]. */
fun weekDays(rows: JSONObject?, start: LocalDate, show: WeekShow, mine: Map<Int, Anime>, zone: ZoneId = ZoneId.systemDefault()): List<Pair<LocalDate, List<Airing>>> {
    val all = rows?.optJSONArray("rows").objects().mapNotNull { r -> r.optJSONObject("show")?.let { Airing(r.optLong("at") * 1000, r.optInt("ep"), Anime(it)) } }
    val shown = all.filter { a ->
        val m = mine[a.show.id]
        val on = m != null && m.status != "skipping" && m.status != "dropped"
        show == WeekShow.ALL || on || (show == WeekShow.MAIN && m == null && a.show.pop >= 8000)
    }.sortedBy { it.at }
    return (0L until 7).map { i -> start.plusDays(i).let { day -> day to shown.filter { Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == day } } }
}

enum class ListSort(val label: String) { NEXT("Next episode"), RECENT("Last changed"), SCORE("My score"), AVERAGE("Everyone's score"), YEAR("Newest first"), NAME("Name") }

/** Your list with one status ("rewatch" is a list of its own). */
fun listed(all: Collection<Anime>, status: String, query: String, sort: ListSort, now: Long): List<Anime> {
    val r = all.filter { (if (status == "rewatch") it.rewatch else it.status == status) && it.matches(query) }
    return when (sort) {
        ListSort.NEXT -> r.sortedWith(compareByDescending<Anime> { it.left(now) > 0 }.thenBy { a -> a.airs?.takeIf { it > now } ?: Long.MAX_VALUE }.thenByDescending { it.updated })
        ListSort.RECENT -> r.sortedByDescending { it.updated }
        ListSort.SCORE -> r.sortedWith(compareByDescending<Anime> { it.score }.thenByDescending { it.avg ?: 0 })
        ListSort.AVERAGE -> r.sortedByDescending { it.avg ?: 0 }
        ListSort.YEAR -> r.sortedWith(compareByDescending<Anime> { it.year ?: 0 }.thenBy { it.title.lowercase() })
        ListSort.NAME -> r.sortedBy { it.title.lowercase() }
    }
}

/** How close your scores are to everyone's, in percent. */
fun syncRate(all: Collection<Anime>): Int? {
    val s = all.filter { it.score > 0 && it.avg != null }
    if (s.isEmpty()) return null
    return maxOf(0, Math.round(100 - 10 * s.map { Math.abs(it.score - it.avg!! / 10.0) }.average()).toInt())
}

enum class SeasonSort(val label: String) { POPULAR("Most popular"), RATING("Rating"), DATE("Next episode"), NAME("Name"), TASTE("My taste") }
enum class SeasonKind(val label: String) { SERIES("Series"), FILMS("Films"), ALL("Everything") }
enum class SeasonWhich(val label: String) { ALL("All"), NEW("Not in my list"), MINE("In my list") }

/** [guide]: the answer of /api/guide, only used for [SeasonSort.TASTE]. Titles on your list come with your status. */
fun seasonShows(shows: List<Anime>, mine: Map<Int, Anime>, kind: SeasonKind, which: SeasonWhich, genre: String, query: String, sort: SeasonSort, guide: JSONObject? = null): List<Anime> {
    val r = shows.filter { a ->
        (genre.isEmpty() || genre in a.genres) && a.matches(query) &&
            (which == SeasonWhich.ALL || (which == SeasonWhich.MINE) == (a.id in mine)) &&
            when (kind) { SeasonKind.ALL -> true; SeasonKind.FILMS -> a.film; SeasonKind.SERIES -> !a.film && a.format != "OVA" && a.format != "SPECIAL" }
    }.map { mine[it.id] ?: it }
    val popular = compareByDescending<Anime> { it.pop }
    val ranks = guide?.optJSONObject("shows")
    return when (sort) {
        SeasonSort.POPULAR -> r.sortedWith(popular)
        SeasonSort.RATING -> r.sortedWith(compareByDescending<Anime> { it.avg ?: 0 }.then(popular))
        SeasonSort.DATE -> r.sortedWith(compareBy<Anime> { it.airs ?: Long.MAX_VALUE }.then(popular))
        SeasonSort.NAME -> r.sortedBy { it.title.lowercase() }
        SeasonSort.TASTE -> r.sortedWith(compareByDescending<Anime> { ranks?.optJSONObject(it.id.toString())?.optDouble("rank") ?: 0.0 }.then(popular))
    }
}

/** "Should I start this?": three judges, two yes is a yes. */
class Judge(val name: String, val who: String, val yes: Boolean, val why: String)
fun judges(a: Anime, all: Collection<Anime>, bar: Double, maxHours: Double): List<Judge> {
    fun one(d: Double) = "%.1f".format(java.util.Locale.US, d)
    val busy = all.count { it.status == "watching" }
    val hours = (a.episodes ?: 0) * (a.minutes ?: 0) / 60.0
    val scored = all.filter { it.score > 0 }
    val average = if (scored.isEmpty()) 0.0 else scored.map { it.score }.average()
    val genres = a.genres.mapNotNull { g -> scored.filter { g in it.genres }.takeIf { it.size >= 5 }?.let { s -> g.lowercase() to s.map { it.score }.average() } }
    val like = genres.isNotEmpty() && genres.map { it.second }.average() >= average
    val best = if (like) genres.maxByOrNull { it.second } else genres.minByOrNull { it.second }
    val long = one(hours).removeSuffix(".0").let { if (it == "1") "1 hour" else "$it hours" }
    val going = if (busy == 0) "" else "You already have $busy ${if (busy == 1) "show" else "shows"} on the go. "
    return listOf(
        Judge("Melchior", "The scientist, only trusts ratings", (a.avg ?: 0) / 10.0 >= bar,
            if (a.avg != null) "Everyone gives it ${a.rating}. It takes ${one(bar)} to win me over." else "Nobody has rated it yet. Come back after a few episodes."),
        Judge("Balthasar", "The mother, thinks about your sleep", hours > 0 && hours <= maxHours,
            going + if (hours == 0.0) "Nobody knows how long this one gets." else if (hours <= maxHours) "This is only $long, so fine." else "This is another $long."),
        Judge("Casper", "The romantic, looks at what you loved", like,
            if (best != null) "You give ${best.first} a ${one(best.second)} on average, against ${one(average)} for everything." else "You have not scored enough shows like this for me to know."),
    )
}

// ---------- Changes ----------
/**
 * A change that still has to reach the server. UP: an episode was counted, never lowers. SET: exactly the fields
 * that were changed. REMOVE: off the list. BACK: undo of a removal that was already sent. RESTORE: undo of a change.
 */
data class Edit(val uid: Long, val id: Int, val kind: Kind, val patch: JSONObject = JSONObject(), val expect: Int? = null, val listed: Boolean = true, val show: JSONObject? = null) {
    enum class Kind { UP, SET, REMOVE, BACK, RESTORE }
    fun toJson(): JSONObject = JSONObject().put("uid", uid).put("id", id).put("kind", kind.name).put("patch", patch).put("expect", expect ?: JSONObject.NULL).put("listed", listed).put("show", show ?: JSONObject.NULL)
    companion object {
        fun from(j: JSONObject): Edit? = runCatching {
            Edit(j.getLong("uid"), j.getInt("id"), Kind.valueOf(j.getString("kind")), j.optJSONObject("patch") ?: JSONObject(), if (j.isNull("expect")) null else j.getInt("expect"), j.optBoolean("listed", true), j.optJSONObject("show"))
        }.getOrNull()
    }
}

private fun JSONObject.copy() = JSONObject(toString())
private val RESTORABLE = listOf("status", "ep", "score", "sonarr", "rewatch", "notes", "manual", "started", "finished")

/** The values to put back when you undo a change of [entry]. */
fun before(entry: JSONObject): JSONObject = JSONObject().apply { RESTORABLE.forEach { put(it, entry.opt(it) ?: JSONObject.NULL) }; put("manual", entry.number("manual") ?: 0); put("notes", entry.text("notes")); put("sonarr", entry.optBoolean("sonarr")); put("rewatch", entry.optBoolean("rewatch")) }

/** Puts back what [patch] changed on [old], and nothing else, so an undo leaves the rest of the server's title alone. */
fun restoreEdit(uid: Long, id: Int, old: JSONObject, patch: JSONObject, today: LocalDate): Edit {
    val new = changed(old, patch, today)
    val was = before(old)
    val now = before(new)
    val values = JSONObject().apply { RESTORABLE.filter { patch.has(it) || was.get(it).toString() != now.get(it).toString() }.forEach { put(it, was.get(it)) } }
    // The episode only goes back while it still is what this change made of it
    return Edit(uid, id, Edit.Kind.RESTORE, values, expect = if (values.has("ep")) new.optInt("ep") else null)
}

/** The same rules as change() in app.py, so the phone shows at once what the server will make of it. */
fun changed(entry: JSONObject, patch: JSONObject, today: LocalDate, exact: Boolean = false): JSONObject {
    val e = entry.copy()
    val total = e.optInt("episodes")
    val oldEp = e.optInt("ep")
    listOf("score", "notes", "sonarr", "rewatch", "status").forEach { if (patch.has(it)) e.put(it, patch.get(it)) }
    if (patch.has("manual")) e.put("manual", patch.optInt("manual").takeIf { it > 0 } ?: JSONObject.NULL)
    if (patch.has("ep")) e.put("ep", patch.optInt("ep").coerceIn(0, if (total > 0) total else 99999))
    if (exact) listOf("started", "finished").forEach { if (patch.has(it)) e.put(it, patch.get(it)) }
    else {
        val day = today.toString()
        val status = patch.optString("status")
        if (patch.has("ep") && !patch.has("status") && e.optInt("ep") > oldEp) {
            if (total > 0 && e.optInt("ep") >= total && e.text("status") != "completed") e.put("status", "completed").put("finished", day)
            else if (e.text("status") in listOf("planned", "paused", "considering", "skipping")) e.put("status", "watching")
            if (e.text("started").isEmpty()) e.put("started", day)
        }
        if (status == "completed") { if (total > 0) e.put("ep", total); if (e.text("finished").isEmpty()) e.put("finished", day) }
        else if (status == "watching") { if (e.text("started").isEmpty()) e.put("started", day) }
        else if (status == "dropped" || status == "skipping") e.put("sonarr", false)
    }
    return e
}

/** A title that isn't on the list yet, as the server would start it. */
fun newEntry(show: JSONObject, now: Long): JSONObject = show.copy().put("status", "planned").put("score", 0).put("ep", 0).put("notes", "").put("started", JSONObject.NULL)
    .put("finished", JSONObject.NULL).put("sonarr", false).put("rewatch", false).put("manual", JSONObject.NULL).put("updated", now / 1000)

/** The list as the server sent it, with everything that still waits on top. */
fun applyEdits(list: List<JSONObject>, edits: List<Edit>, now: Long, today: LocalDate): List<JSONObject> {
    if (edits.isEmpty()) return list
    val byId = LinkedHashMap<Int, JSONObject>().apply { list.forEach { put(it.optInt("id"), it) } }
    for (x in edits) {
        if (x.kind == Edit.Kind.BACK) { x.show?.let { byId[x.id] = it }; continue }
        val e = byId[x.id] ?: x.show?.takeIf { !x.listed }?.let { newEntry(it, now) } ?: continue
        when (x.kind) {
            Edit.Kind.BACK -> {}
            Edit.Kind.REMOVE -> byId.remove(x.id)
            Edit.Kind.UP -> byId[x.id] = if (x.patch.optInt("ep") > e.optInt("ep")) changed(e, x.patch, today).put("updated", now / 1000) else e
            Edit.Kind.SET -> byId[x.id] = changed(e, x.patch, today).put("updated", now / 1000)
            Edit.Kind.RESTORE -> if (x.expect == null || e.optInt("ep") == x.expect) byId[x.id] = changed(e, x.patch, today, exact = true)
        }
    }
    return byId.values.toList()
}

/** What to POST for a waiting change, given the title as it is on the server now (null = not on the list). null = nothing to send. */
fun request(x: Edit, server: JSONObject?): Pair<String, JSONObject>? {
    // Taken off the list on another device: a waiting change doesn't bring it back
    if (server == null && (x.listed || x.kind == Edit.Kind.REMOVE || x.kind == Edit.Kind.RESTORE)) return null
    fun entry(patch: JSONObject) = "api/entry" to JSONObject().put("id", x.id).put("patch", patch)
    return when (x.kind) {
        Edit.Kind.REMOVE -> "api/delete" to JSONObject().put("id", x.id)
        Edit.Kind.UP -> if (server != null && server.optInt("ep") >= x.patch.optInt("ep")) null else entry(x.patch)
        Edit.Kind.SET -> entry(x.patch)
        Edit.Kind.BACK -> if (server != null) null else "api/undelete" to JSONObject().put("id", x.id)
        Edit.Kind.RESTORE -> if (x.expect != null && server!!.optInt("ep") != x.expect) null else "api/entry" to JSONObject().put("id", x.id).put("patch", x.patch).put("undo", true)
    }
}

/** "just now", "5 min ago", "3 hours ago" */
fun agoWords(at: Long, now: Long): String {
    val m = (now - at) / 60_000
    fun of(n: Long, one: String) = if (n == 1L) "1 $one ago" else "$n ${one}s ago"
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; m < 1440 -> of(m / 60, "hour"); else -> of(m / 1440, "day") }
}
