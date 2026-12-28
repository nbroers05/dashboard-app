package nl.nbroers.reageren

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import nl.nbroers.reageren.logic.ShopState
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A made-up shop, on Friday 18 December 2026 at 15:10. */
object ShopSample {
    private fun item(id: String, title: String, status: String, price: Int, views: Int, likes: Int, more: String = "") =
        """{"id":"$id","title":"$title","status":"$status","price":$price,"views":$views,"likes":$likes,"url":"https://www.vinted.nl/items/$id","listed":"2026-12-01"$more}"""
    val items = listOf(
        item("i1", "Grey hoodie", "sold", 14, 84, 6, ""","soldPrice":12.5,"sold":"2026-12-17""""), item("i2", "Straight jeans", "listed", 12, 51, 2), item("i3", "White sneakers", "listed", 22, 132, 9),
        item("i4", "Flannel shirt", "listed", 8, 23, 1), item("i5", "Rain jacket", "reserved", 16, 40, 3), item("i6", "Wool scarf", "shipped", 9, 60, 4, ""","soldPrice":9,"cost":2,"sold":"2026-12-08""""),
        item("i7", "Winter coat", "shipped", 35, 210, 14, ""","soldPrice":32,"cost":10,"sold":"2026-11-20""""))
    val todos = listOf("""{"id":"t1","kind":"ship","text":"Ship the grey hoodie","due":"2026-12-21","item":"i1","done":false}""",
        """{"id":"t2","kind":"approve","text":"Buy a lot of 3 shirts","price":9,"url":"https://www.vinted.nl/items/x","reason":"Sells for about € 24","done":false}""",
        """{"id":"t3","kind":"photo","text":"New photos of the straight jeans","item":"i2","done":false}""", """{"id":"t4","kind":"other","text":"Buy packing tape","done":false}""",
        """{"id":"t0","kind":"ship","text":"Ship the wool scarf","done":true}""")
    private val activity = listOf(Triple("2026-12-18T14:02:00", "price", "Price lowered on the jeans"), Triple("2026-12-18T11:40:00", "message", "Answered a question about the sneakers"), Triple("2026-12-17T19:20:00", "sale", "Sold: grey hoodie"),
        Triple("2026-12-15T10:00:00", "listing", "Listed the flannel shirt")) + (1..8).map { Triple("2026-12-0${it}T10:00:00", "message", "Answered a question, number $it") }
    fun raw(todos: List<String> = this.todos, paused: Boolean = false, at: String = "2026-12-18T15:09:00+01:00", run: String = "2026-12-18T14:03:00") = JSONObject("""{"at":"$at","control":{"paused":$paused,"runModel":"auto",
        "lastRun":{"start":"2026-12-18T14:00:00","end":"$run","summary":"Answered 1 buyer, lowered 1 price"},"notes":[{"t":"2026-12-10T09:30:00","text":"Bundles get 10% off","read":true},{"t":"2026-12-18T12:00:00","text":"No sales to pick up","read":false}],
        "priceChanges":[{"item":"i3","title":"White sneakers","from":22,"to":19.5}]},"items":[${items.joinToString()}],"todos":[${todos.joinToString()}],"expenses":[{"date":"2026-12-02","what":"Packing bags","amount":4.95}],"inbox":["jacket-20261218-101500"]}""")
        .put("activity", JSONArray(activity.map { (t, type, text) -> JSONObject().put("t", t).put("type", type).put("text", text).put("who", if (type == "listing") "you" else "claude").put("why", if (type == "price") "Few views this week" else "").put("link", if (type == "sale") "https://www.vinted.nl/items/i1" else JSONObject.NULL) }))
    fun shop(vararg pending: String, raw: JSONObject = raw()) = Shop.State(ShopState(raw), pending.map { JSONObject(it) })
    fun data(shop: Shop.State = shop(), now: String = "2026-12-18T15:10") = Sample.data(now).copy(shop = shop)

    /** A photo with stripes, so it counts as sharp, or an even one. */
    fun photo(to: File, sharp: Boolean = true, light: Int = 190, width: Int = 1200, height: Int = 1600) {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(light, light, light))
        if (sharp) { val p = Paint().apply { color = Color.rgb(40, 70, 130) }; for (x in 0 until width step 60) c.drawRect(x.toFloat(), 0f, x + 25f, height.toFloat(), p) }
        to.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }
    fun draft(vararg labels: String, kind: ItemKind = ItemKind.Top): Draft = Draft.create(ApplicationProvider.getApplicationContext(), kind).apply {
        labels.forEachIndexed { i, l -> val f = nextFile(); photo(f, light = 220 - i * 25); add(Shot(l, f, i == 1, i == 2)) }
    }
}

class FakeShop(private val log: MutableList<String>) : ShopActions {
    var error: String? = null
    var notify = true
    var refreshed = 0
    /** Waits with the answer until you say so. */
    var gate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    private val app = ApplicationProvider.getApplicationContext<Context>()
    override suspend fun send(type: String, data: JSONObject): String? { log += "$type ${data.keys().asSequence().sorted().joinToString(" ") { "$it=${data.get(it)}" }}".trim(); gate?.await(); return error }
    override suspend fun sendDraft(d: Draft, progress: (Int, Int) -> Unit): String? { log += "photos ${d.shots.joinToString("|") { it.label }} ${d.size} ${d.minPrice} ${d.notes}".trim(); progress(1, d.shots.size); gate?.await(); if (error == null) d.dir.deleteRecursively(); return error }
    override suspend fun refresh() { refreshed++ }
    override fun drafts() = Draft.unsent(app)
    override fun newDraft(kind: ItemKind, reshootFor: String?) = Draft.create(app, kind, reshootFor)
    override fun open(url: String) { log += "open $url" }
    override fun mayNotify() = notify
    override fun askNotifyOnce() { log += "ask notifications" }
    override fun notifySettings() { log += "notifications" }
}

/** Sees a wooden floor. */
class FakeCamera(private val sharp: () -> Boolean = { true }) : Camera {
    @Composable override fun Finder(modifier: Modifier, onLight: (Double) -> Unit, onError: (String) -> Unit) = Box(modifier.background(androidx.compose.ui.graphics.Color(0xFF9A7B57)))
    override suspend fun take(to: File) = ShopSample.photo(to, sharp())
}
