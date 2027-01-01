package nl.nbroers.reageren

import org.json.JSONObject

class FakeAnime(private val log: MutableList<String>) : AnimeActions {
    var syncs = 0
    override suspend fun sync() { syncs++ }
    override fun change(id: Int, patch: JSONObject, show: JSONObject?): () -> Unit { log += "anime $id $patch"; return { log += "undo $id" } }
    override fun remove(id: Int): () -> Unit { log += "anime remove $id"; return { log += "undo $id" } }
    override suspend fun load(path: String, age: Long): String? = null
    override suspend fun post(path: String, body: JSONObject): Pair<JSONObject?, String?> { log += "post $path $body"; return JSONObject() to null }
    override fun addresses() = AnimeHome.HOME to AnimeHome.AWAY
    override fun setAddresses(home: String, away: String) { log += "addresses $home $away" }
    override fun limits() = 8.2 to 5.0
    override fun setLimits(rating: Double, hours: Double) { log += "limits $rating $hours" }
    override fun open(url: String) { log += "open $url" }
}
