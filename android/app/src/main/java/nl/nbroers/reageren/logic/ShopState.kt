package nl.nbroers.reageren.logic

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

data class ShopItem(
    val id: String, val title: String, val status: String, val price: Double?, val soldPrice: Double?, val cost: Double,
    val views: Int?, val likes: Int?, val url: String?, val listed: String?, val sold: String?,
) {
    val isSold get() = status == "sold" || status == "shipped"
    val isListed get() = status == "listed" || status == "reserved"
    /** What it went for, or what it costs now. */
    val amount: Double? get() = if (isSold) soldPrice ?: price else price
}
/** [kind]: ship, approve, photo or something else */
data class ShopTodo(
    val id: String, val kind: String, val text: String, val due: String?, val item: String?, val done: Boolean,
    val price: Double?, val url: String?, val reason: String?, val decision: String?,
)
data class ShopEvent(val t: String, val type: String, val who: String, val text: String, val why: String, val link: String?)
data class ShopNote(val t: String, val text: String, val read: Boolean)
data class PriceChange(val item: String?, val title: String, val from: Double?, val to: Double)
data class Expense(val date: String, val what: String, val amount: Double)

/** The whole shop as the PC last wrote it (`_vinted.state`). */
class ShopState(val raw: JSONObject) {
    val at: String = raw.optString("at")
    private val control = raw.optJSONObject("control") ?: JSONObject()
    val paused = control.optBoolean("paused")
    val runModel = control.optString("runModel").ifEmpty { "auto" }
    private val run: JSONObject? = control.optJSONObject("lastRun")
    val runEnd: String = run?.str("end").orEmpty()
    /** When it ended, or started while it is still busy. */
    val runAt: String? = run?.str("end") ?: run?.str("start")
    val runSummary: String = run?.str("summary").orEmpty()
    val apiKeyOk = raw.optBoolean("apiKeyOk", true)
    val inbox: List<String> = raw.optJSONArray("inbox").strings()
    val items: List<ShopItem> = raw.optJSONArray("items").objects().map {
        ShopItem(it.optString("id"), it.optString("title"), it.optString("status"), it.num("price"), it.num("soldPrice"),
            it.num("cost") ?: 0.0, it.int("views"), it.int("likes"), it.str("url"), it.str("listed"), it.str("sold"))
    }
    val todos: List<ShopTodo> = raw.optJSONArray("todos").objects().map {
        ShopTodo(it.optString("id"), it.optString("kind"), it.optString("text"), it.str("due"), it.str("item"), it.optBoolean("done"),
            it.num("price"), it.str("url"), it.str("reason"), it.str("decision"))
    }
    val activity: List<ShopEvent> = raw.optJSONArray("activity").objects().map {
        ShopEvent(it.optString("t"), it.optString("type"), it.optString("who"), it.optString("text"), it.str("why").orEmpty(), it.str("link"))
    }.sortedByDescending { it.t }
    val notes: List<ShopNote> = control.optJSONArray("notes").objects().map { ShopNote(it.optString("t"), it.optString("text"), it.optBoolean("read")) }.reversed()
    val priceChanges: List<PriceChange> = control.optJSONArray("priceChanges").objects().map { PriceChange(it.str("item"), it.optString("title"), it.num("from"), it.num("to") ?: 0.0) }
    val expenses: List<Expense> = raw.optJSONArray("expenses").objects().map { Expense(it.optString("date"), it.optString("what"), it.num("amount") ?: 0.0) }

    val sold get() = items.filter { it.isSold }
    val listed get() = items.filter { it.isListed }
    val revenue get() = sold.sumOf { it.amount ?: 0.0 }
    val costs get() = items.sumOf { it.cost } + expenses.sumOf { it.amount }
    val profit get() = revenue - costs
    val openTodos get() = todos.filter { !it.done }
    val toShip get() = openTodos.count { it.kind == "ship" }

    /** The PC writes at least every 2 minutes while it's on. */
    fun pcOnline(now: Long): Boolean = shopTime(at)?.let { now - it < 5 * 60000 } ?: false
    fun title(id: String?) = items.firstOrNull { it.id == id }?.title
    fun newPrice(i: ShopItem) = priceChanges.lastOrNull { if (it.item != null) it.item == i.id else it.title == i.title }?.to

    /** What was sold in each of the last eight weeks, by the Monday it starts on. */
    fun weeks(today: LocalDate): List<Pair<LocalDate, Double>> {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val perWeek = sold.groupBy { i -> i.sold?.let(::shopDay)?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }.mapValues { (_, l) -> l.sumOf { it.amount ?: 0.0 } }
        return (7L downTo 0L).map { monday.minusWeeks(it) }.map { it to (perWeek[it] ?: 0.0) }
    }
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }
private fun JSONObject.num(k: String): Double? = if (isNull(k)) null else optDouble(k).takeIf { !it.isNaN() }
private fun JSONObject.int(k: String): Int? = num(k)?.toInt()
private fun JSONObject.str(k: String): String? = if (isNull(k)) null else optString(k).ifEmpty { null }

// ---------- Words ----------
/** "€ 14" or "€ 6.50" */
fun shopEuro(n: Double?): String = if (n == null) "no price" else (if (n < 0) "-" else "") + euro(kotlin.math.abs(n), n % 1.0 != 0.0)

/** The PC writes local time, with or without the offset. */
fun shopTime(t: String?): Long? {
    if (t.isNullOrBlank()) return null
    return runCatching { OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrNull()
        ?: runCatching { LocalDateTime.parse(t.take(19)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrNull()
}
private fun shopDay(t: String): LocalDate? = runCatching { LocalDate.parse(t.take(10)) }.getOrNull()

fun ago(t: String?, now: Long): String {
    val m = shopTime(t)?.let { (now - it) / 60000 } ?: return "never"
    fun of(n: Long, one: String, more: String) = if (n == 1L) "1 $one ago" else "$n $more ago"
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; m < 60 * 24 -> of(m / 60, "hour", "hours"); else -> of(m / 1440, "day", "days") }
}

/** "by Wednesday 23 December" becomes "by tomorrow"; what isn't a date stays as it is. */
fun dueWords(due: String, today: LocalDate): String = "by " + (shopDay(due)?.let { dayWords(it, today) } ?: due)

private fun day(d: LocalDate) = d.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.UK))
/** The heading above the activity of one day. */
fun activityDay(t: String, today: LocalDate): String = when (val d = shopDay(t)) { null -> ""; today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> day(d) }

fun shipWords(n: Int) = when (n) { 0 -> "Nothing to ship"; else -> "$n to ship" }

/** The sentence on the painting. */
fun shopSentence(s: ShopState?): String {
    if (s == null) return "Your shop on Vinted."
    val approve = s.openTodos.count { it.kind == "approve" }
    fun number(n: Int) = listOf("No", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten").getOrNull(n) ?: "$n"
    return when {
        s.toShip > 0 -> if (s.toShip == 1) "One parcel to send." else "${number(s.toShip)} parcels to send."
        approve > 0 -> if (approve == 1) "One purchase to approve." else "${number(approve)} purchases to approve."
        s.openTodos.isNotEmpty() -> if (s.openTodos.size == 1) "One thing to do." else "${number(s.openTodos.size)} things to do."
        s.paused -> "The shop is paused."
        else -> "Nothing to do for you."
    }
}

/** "12,50" and "12.50" are both a price. null = not a price above zero. */
fun readPrice(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

// ---------- Notifications ----------
/** [todo]: what to open, null = the shop */
data class ShopNews(val title: String, val text: String, val todo: String?)
/** What was seen before. null in [run] = never looked. */
data class ShopSeen(val todos: Set<String> = emptySet(), val run: String? = null)

/** What is new since last time. The first look only remembers. */
fun shopNews(s: ShopState, seen: ShopSeen, today: LocalDate): List<ShopNews> {
    if (seen.run == null) return emptyList()
    val todos = s.openTodos.filter { it.id !in seen.todos }.mapNotNull { t ->
        when (t.kind) {
            "ship" -> ShopNews("Something to ship", listOfNotNull(t.text, t.due?.let { dueWords(it, today) }).joinToString(", "), t.id)
            "approve" -> ShopNews("Approval needed", listOfNotNull(t.text, t.price?.let(::shopEuro)).joinToString(", "), t.id)
            else -> null
        }
    }
    val run = if (s.runEnd.isNotEmpty() && s.runEnd != seen.run) listOf(ShopNews("Run finished", s.runSummary.ifEmpty { "The shop is up to date." }, null)) else emptyList()
    return todos + run
}
