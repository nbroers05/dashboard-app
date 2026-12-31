package nl.nbroers.reageren.logic

import org.json.JSONObject

/** The kinds of news in `_server.status` (written by the server bridge), each with its own switch. */
enum class ServerKind(val id: String, val label: String, val about: String, val byDefault: Boolean) {
    FILM("film", "New films", "A film that's ready to watch", false),
    EPISODE("episode", "New episodes", "An episode that's ready to watch", false),
    PROBLEM("problem", "Problems", "Something on the server needs a look", true),
    TIP("tip", "Tips", "A tip from the server", false),
    SERIES("series", "New series", "A series that may be something for you", false),
}

data class ServerEvent(val id: String, val kind: ServerKind, val title: String, val text: String)

/** The events of the status row. The words in it are Dutch: id, soort, titel, tekst. Unknown kinds are left out. */
fun serverEvents(status: JSONObject?): List<ServerEvent> = status?.optJSONArray("events").objects().mapNotNull { e ->
    val kind = ServerKind.values().firstOrNull { it.id == e.optString("soort") } ?: return@mapNotNull null
    val id = e.optString("id"); val name = e.optString("titel")
    if (id.isEmpty() || name.isEmpty()) return@mapNotNull null
    val title = when (kind) { ServerKind.FILM -> "New film: $name"; ServerKind.EPISODE -> "New episode: $name"; else -> name }
    ServerEvent(id, kind, title, e.optString("tekst"))
}

/** What to tell now: switched on and not seen before. */
fun serverNews(events: List<ServerEvent>, seen: Set<String>, on: Set<ServerKind>): List<ServerEvent> =
    events.distinctBy { it.id }.filter { it.kind in on && it.id !in seen }

/** Every id that was there, also of switched-off kinds, so switching one on doesn't bring up old news. */
fun serverSeen(before: List<String>, events: List<ServerEvent>): List<String> =
    (before + events.map { it.id }).distinct().takeLast(300)
