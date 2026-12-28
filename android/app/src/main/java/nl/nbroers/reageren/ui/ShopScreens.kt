package nl.nbroers.reageren.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nl.nbroers.reageren.*
import nl.nbroers.reageren.logic.*
import org.json.JSONObject

/** What the PC still has to do, in words. */
private val COMMANDS = mapOf("price" to "a new price", "todo" to "a to-do", "run" to "a run", "note" to "a note", "pause" to "pause or open", "model" to "the run model", "newitem" to "photos", "expense" to "a cost")

/** Gives the PC a command and says how it went. [key]: a second tap waits until this one is done. */
@Composable
private fun rememberCommand(state: AppState, act: Actions): (key: String, type: String, data: JSONObject, done: String) -> Unit {
    val scope = rememberCoroutineScope()
    return { key, type, data, done ->
        val ui = state.shop
        if (key !in ui.busy) {
            ui.busy += key
            scope.launch { try { state.say(act.shop.send(type, data) ?: done) } finally { ui.busy -= key } }
        }
    }
}

/** A page of the Vinted space. Says what is wrong when there is no shop to show. */
@Composable
private fun ShopPage(title: String, sentence: String, data: AppData, state: AppState, content: @Composable ColumnScope.(ShopState) -> Unit) =
    Page(title, sentence, Art.MARKET, corner = { Gear(state) }, menu = { SpaceButton(state) }) {
        val shop = data.shop.shop
        if (!data.store.linked) Notice("Link your dashboard", "Your shop comes in the same way as your tasks. You need your passphrase once.", "Link") { state.go(Screen.SETTINGS) }
        else if (data.store.loginExpired) Notice("Link your dashboard again", "The link doesn't work any more, so nothing new comes in.", "Link") { state.go(Screen.SETTINGS) }
        else if (shop == null) Notice(if (data.shop.offline) "No connection" else "Nothing from the PC yet", if (data.shop.offline) "Your shop shows up when you're online." else "Your shop shows up here when the PC is on.")
        if (data.shop.offline && shop != null) Notice("No connection", "This is how the shop was ${ago(shop.at, data.now)}.")
        if (data.store.linked && shop != null) content(shop)
    }

/** A row you can tap. */
@Composable
private fun OpenRow(name: String, sub: String, value: String, extra: String = "", line: Boolean = true, onClick: () -> Unit) {
    val p = LocalPaint.current
    if (line) Line()
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Txt(name, bold = true)
            if (sub.isNotEmpty()) Note(sub, size = 15f)
            if (extra.isNotEmpty()) Txt(extra, size = 15f, bold = true, color = p.accent)
        }
        if (value.isNotEmpty()) Txt(value, bold = true) else PathIcon(Icons.RIGHT, p.ink)
    }
}

@Composable
private fun RowScope.Figure(name: String, value: String, accent: Boolean = false) = Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
    Note(name, size = 15f)
    BigNumber(value, size = 34f, modifier = Modifier.padding(top = 4.dp), color = if (accent) LocalPaint.current.number else LocalPaint.current.ink)
}

private fun counted(n: Int, one: String, more: String = one + "s") = if (n == 1) "1 $one" else "$n $more"

// ---------- Home ----------
@Composable
fun ShopScreen(data: AppData, state: AppState, act: Actions) = ShopPage("Shop", shopSentence(data.shop.shop.takeIf { data.store.linked }), data, state) { shop ->
    val command = rememberCommand(state, act)
    val ui = state.shop
    val online = shop.pcOnline(data.now)
    Tile {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            TileTitle(if (shop.paused) "Shop is paused" else "Shop is open")
            Note(if (online) "PC online" else "PC off, seen ${ago(shop.at, data.now)}", Modifier.weight(1f), 15f, TextAlign.End)
        }
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp)) {
            Figure("Listed", "${shop.listed.size}"); Figure("Sold", shopEuro(shop.revenue)); Figure("Profit", shopEuro(shop.profit), true)
        }
        Note("Last run ${ago(shop.runAt, data.now)}" + if (shop.runSummary.isEmpty()) "." else ": ${shop.runSummary}", Modifier.padding(top = 10.dp, bottom = 14.dp))
        val asked = "run" in ui.busy || data.shop.pending.any { it.optString("type") == "run" }
        Row(Modifier.height(IntrinsicSize.Min).padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
            PaintButton("Shoot item", Modifier.weight(1f).fillMaxHeight(), true, 48.dp, 16f) { ui.flow = Flow.Pick() }
            PaintButton(if (asked) "Run asked" else "Start run", Modifier.weight(1f).fillMaxHeight(), height = 48.dp, size = 16f, enabled = !asked) {
                command("run", "run", JSONObject(), if (online) "Asked for a run. The PC starts it within a minute." else "Asked for a run. The PC starts it when it's on.")
            }
        }
        val waiting = data.shop.pending
        if (waiting.isNotEmpty()) Note("Waiting for the PC: " + waiting.groupingBy { it.optString("type") }.eachCount().map { (t, n) -> (COMMANDS[t] ?: t) + if (n > 1) " ($n)" else "" }.joinToString(", ") + ".", Modifier.padding(top = 12.dp))
    }

    val drafts = remember(data.shop, ui.sending) { act.shop.drafts() }
    if (drafts.isNotEmpty()) Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 6.dp)) {
        TileTitle("Not sent yet", Modifier.padding(bottom = 10.dp))
        drafts.forEach { d -> OpenRow("${d.kind.label}, ${counted(d.shots.size, "photo")}", ui.sending?.takeIf { it.first == d.folder }?.second ?: "Look at them and send", "") { ui.sendError = null; ui.flow = Flow.Review(d) } }
    }

    val open = shop.openTodos
    Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        TileTitle("To do", Modifier.padding(bottom = 10.dp))
        if (open.isEmpty()) RowNote("Nothing now. Parcels to pack and purchases to approve show up here.")
        open.forEach { t -> key(t.id) { TodoItem(t, shop, data, state, act, command) } }
        val done = shop.todos.filter { it.done }.reversed()
        if (done.isNotEmpty()) {
            Line()
            Box(Modifier.padding(vertical = 4.dp)) { Fold("Done", "${done.size}", ui.doneOpen) { ui.doneOpen = !ui.doneOpen } }
            if (ui.doneOpen) done.forEach { ValueRow(it.text, "", it.decision ?: "done", boldValue = false) }
        }
    }

    if (shop.activity.isNotEmpty()) Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        TileTitle("Activity")
        val shown = shop.activity.take(if (ui.allActivity) 60 else 8)
        shown.forEachIndexed { i, a ->
            val day = activityDay(a.t, data.today)
            if (i == 0 || day != activityDay(shown[i - 1].t, data.today)) Txt(day, Modifier.padding(top = 12.dp, bottom = 8.dp), 15f, true, LocalPaint.current.muted)
            Line()
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Txt((if (a.who.isNotEmpty() && a.who != "claude") "You: " else "") + a.text)
                    if (a.why.isNotEmpty()) Note(a.why, size = 15f)
                    a.link?.let { TextButton("Open on Vinted") { act.shop.open(it) } }
                }
                Column(horizontalAlignment = Alignment.End) { Note(shopTime(a.t)?.let(Tijd::uur).orEmpty(), size = 15f); Note(a.type, size = 15f) }
            }
        }
        val more = shop.activity.size - shown.size
        if (more > 0) { Line(); TextButton("Show $more more") { ui.allActivity = true } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TodoItem(t: ShopTodo, shop: ShopState, data: AppData, state: AppState, act: Actions, command: (String, String, JSONObject, String) -> Unit) {
    val p = LocalPaint.current
    val here = state.shop.focus == t.id
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(here) { if (here) { withFrameNanos { }; view.bringIntoView() } }   // a frame later: the page needs its size first
    fun send(done: String, vararg what: Pair<String, Any>) = command(t.id, "todo", JSONObject(mapOf("id" to t.id, *what)), done)
    Line()
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).drawBehind { if (here) drawRect(p.accent, Offset(-12.dp.toPx(), 8.dp.toPx()), Size(4.dp.toPx(), size.height - 16.dp.toPx())) }.padding(vertical = 12.dp)) {
        Txt(t.text, bold = true)
        val sub = listOfNotNull(t.due?.let { dueWords(it, data.today) }, shop.title(t.item), t.price?.let(::shopEuro), t.reason).joinToString(", ")
        if (sub.isNotEmpty()) Note(sub, size = 15f)
        if (t.id in data.shop.waitingTodos || t.id in state.shop.busy) Note("Sent. The PC still has to pick it up.", Modifier.padding(top = 8.dp))
        else Row(Modifier.padding(top = 10.dp, bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
            when (t.kind) {
                "approve" -> {
                    PaintButton("Approve", main = true) { send("Approved. You confirm the total at the PC before Claude pays.", "decision" to "approved") }
                    PaintButton("No") { send("Declined.", "decision" to "rejected") }
                }
                "ship" -> PaintButton("Shipped", main = true) { send("Marked as shipped.", "done" to true) }
                "photo" -> {
                    PaintButton("Open camera", main = true) { state.shop.flow = Flow.Pick(t.item) }
                    PaintButton("Done") { send("Done.", "done" to true) }
                }
                else -> PaintButton("Done") { send("Done.", "done" to true) }
            }
            t.url?.let { PaintButton("View") { act.shop.open(it) } }
        }
    }
}

// ---------- Stock ----------
private val FILTERS = listOf("listed" to "Listed", "reserved" to "Reserved", "inbox" to "Inbox", "sold" to "Sold", "shipped" to "Shipped", "all" to "All")

@Composable
fun StockScreen(data: AppData, state: AppState, act: Actions) = ShopPage("Stock", data.shop.shop?.takeIf { data.store.linked }?.let { counted(it.listed.size, "item") + " for sale." } ?: "Everything you sell.", data, state) { shop ->
    val ui = state.shop
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FILTERS.chunked(3).forEach { row ->
            Segments(row.map { (id, name) -> "$name ${if (id == "all") shop.items.size else shop.items.count { it.status == id }}" }, row.indexOfFirst { it.first == ui.filter }.takeIf { it >= 0 }, size = 15f) { ui.filter = row[it].first }
        }
    }
    if (shop.inbox.isNotEmpty()) Tile {
        TileTitle("Waiting to be listed")
        Note(shop.inbox.joinToString(", "), Modifier.padding(top = 6.dp))
    }
    Tile(padding = PaddingValues(18.dp, 8.dp)) {
        val rows = shop.items.filter { ui.filter == "all" || it.status == ui.filter }
        if (rows.isEmpty()) Note("Nothing here.", Modifier.padding(vertical = 10.dp))
        rows.forEachIndexed { n, i ->
            val to = data.shop.sentPrice(i.id) ?: shop.newPrice(i)
            OpenRow(i.title, listOfNotNull(i.status.takeIf { ui.filter == "all" }, i.views?.let { counted(it, "view") }, i.likes?.let { counted(it, "like") }).joinToString(", "), shopEuro(i.amount), to?.let { "${shopEuro(it)} from the next run" }.orEmpty(), line = n > 0) { ui.item = i.id }
        }
    }
    Note("Tap an item to change its price or open it on Vinted.", Modifier.fillMaxWidth(), align = TextAlign.Center)
}

@Composable
fun ItemSheet(item: ShopItem, data: AppData, state: AppState, act: Actions) = Sheet(item.title, { state.shop.item = null }) {
    val command = rememberCommand(state, act)
    var price by remember(item.id) { mutableStateOf("") }
    val to = data.shop.sentPrice(item.id) ?: data.shop.shop?.newPrice(item)
    Txt(if (item.isSold) "Sold for ${shopEuro(item.amount)}" else "${shopEuro(item.price)} now", bold = true)
    Note(listOfNotNull(item.status, item.views?.let { counted(it, "view") }, item.likes?.let { counted(it, "like") }, item.cost.takeIf { it > 0 }?.let { "cost ${shopEuro(it)}" }).joinToString(", "), Modifier.padding(top = 2.dp))
    if (to != null) Txt("${shopEuro(to)} from the next run", Modifier.padding(top = 2.dp), bold = true, color = LocalPaint.current.accent)
    if (item.isListed) {
        val value = readPrice(price)
        fun set() { if (value == null) return; state.shop.item = null; command("price ${item.id}", "price", JSONObject().put("item", item.id).put("to", value), "New price for ${item.title} sent. It changes on the next run.") }
        Txt("New price in euros", Modifier.padding(top = 16.dp, bottom = 6.dp), bold = true)
        Row(Modifier.padding(bottom = 3.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            PaintField(price, { t -> price = t.filter { it.isDigit() || it == ',' || it == '.' } }, "Like 12.50", "New price", Modifier.weight(1f), 48.dp, type = KeyboardType.Decimal, onDone = ::set)
            PaintButton("Set price", main = true, height = 48.dp, size = 16f, enabled = value != null, onClick = ::set)
        }
    }
    item.url?.let { PaintButton("Open on Vinted", Modifier.padding(top = 16.dp, bottom = 3.dp).fillMaxWidth(), height = 48.dp, size = 16f) { act.shop.open(it) } }
}

// ---------- Money ----------
@Composable
fun MoneyScreen(data: AppData, state: AppState, act: Actions) = ShopPage("Money", data.shop.shop?.takeIf { data.store.linked }?.let { if (it.sold.isEmpty()) "No sales yet." else "${shopEuro(it.profit)} profit so far." } ?: "What the shop brings in.", data, state) { shop ->
    Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        TileTitle("Profit")
        BigNumber(shopEuro(shop.profit), if (shop.revenue > 0) "${(shop.profit / shop.revenue * 100).toInt()}% of sales" else "", modifier = Modifier.padding(top = 6.dp, bottom = 12.dp))
        ValueRow("Sold", counted(shop.sold.size, "item"), shopEuro(shop.revenue))
        ValueRow("Costs", "Stock and packaging", shopEuro(shop.costs))
        ValueRow("Listed now", counted(shop.listed.size, "item"), shopEuro(shop.listed.sumOf { it.price ?: 0.0 }))
    }
    Tile { TileTitle("Sold per week"); Weeks(shop, data) }
    Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        TileTitle("Best sellers", Modifier.padding(bottom = 10.dp))
        val best = shop.sold.sortedByDescending { it.amount ?: 0.0 }.take(5)
        if (best.isEmpty()) RowNote("Your first sale shows up here.")
        best.forEach { ValueRow(it.title, if (it.cost > 0) "Cost ${shopEuro(it.cost)}" else "", shopEuro(it.amount)) }
    }
    Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
        TileTitle("Costs", Modifier.padding(bottom = 10.dp))
        if (shop.expenses.isEmpty()) RowNote("No costs yet.")
        shop.expenses.reversed().forEach { e -> ValueRow(e.what, runCatching { dayMonth(java.time.LocalDate.parse(e.date.take(10))) }.getOrDefault(e.date), shopEuro(e.amount)) }
    }
}

/** Eight weeks as bars, each with its amount and the Monday it starts on. */
@Composable
private fun Weeks(shop: ShopState, data: AppData) {
    val p = LocalPaint.current
    val weeks = shop.weeks(data.today)
    val most = weeks.maxOf { it.second }
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.spacedBy(5.dp), Alignment.Bottom) {
        weeks.forEach { (monday, sum) ->
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Week of ${dayMonth(monday)}: ${shopEuro(sum)}" }, horizontalAlignment = Alignment.CenterHorizontally) {
                if (sum > 0) Txt("%.0f".format(sum), size = 13f, bold = true, maxLines = 1)
                Box(Modifier.padding(top = 3.dp).fillMaxWidth().height(if (sum > 0) (96 * sum / most).dp.coerceAtLeast(6.dp) else 2.dp).drawBehind { if (sum > 0) plate(4.dp, paintBrush(p), p.paintDeep, null) else drawRect(p.line) })
                Note("${monday.dayOfMonth}/${monday.monthValue}", Modifier.padding(top = 4.dp), 12.5f)
            }
        }
    }
    Note("In euros. The date is the Monday of that week.", Modifier.padding(top = 10.dp))
}

// ---------- Settings ----------
private val MODELS = listOf(Triple("auto", "Auto", "A quick look with Haiku, and Sonnet only when it's needed."), Triple("sonnet", "Sonnet", "Always Sonnet."), Triple("haiku", "Haiku", "Always Haiku, the cheapest."))

@Composable
fun ShopSettings(data: AppData, state: AppState, act: Actions) {
    val command = rememberCommand(state, act)
    val shop = data.shop.shop
    val ui = state.shop
    if (!data.store.linked || data.store.loginExpired) YourLink(data, act)
    else if (shop == null) Notice("Nothing from the PC yet", "What you can set shows up here when the PC is on.")
    else {
        val pending = data.shop.pending
        Tile {
            TileTitle(if (shop.paused) "Shop is paused" else "Shop is open")
            Note(if (shop.paused) "Claude does nothing on Vinted." else "Claude answers buyers, lists items and changes prices.", Modifier.padding(top = 6.dp, bottom = 12.dp))
            if ("pause" in ui.busy || pending.any { it.optString("type") == "pause" }) Note("Sent. The PC still has to pick it up.")
            else PaintButton(if (shop.paused) "Open the shop" else "Pause the shop", Modifier.padding(bottom = 3.dp), shop.paused) { command("pause", "pause", JSONObject().put("paused", !shop.paused), "Sent to the PC.") }
        }
        Tile {
            TileTitle("Runs", Modifier.padding(bottom = 10.dp))
            // What you just picked, also while the PC still has to hear it
            val model = pending.lastOrNull { it.optString("type") == "model" }?.optString("model") ?: shop.runModel
            Segments(MODELS.map { it.second }, MODELS.indexOfFirst { it.first == model }.takeIf { it >= 0 }, enabled = { "model" !in ui.busy }) { i -> command("model", "model", JSONObject().put("model", MODELS[i].first), "Sent to the PC.") }
            MODELS.firstOrNull { it.first == model }?.let { Note(it.third, Modifier.padding(top = 10.dp)) }
            Note("A run you start on this phone never buys anything and stops at $1.50.", Modifier.padding(top = 6.dp))
            if (!shop.apiKeyOk) Txt("The PC can't start runs yet: it has no API key.", Modifier.padding(top = 6.dp), bold = true, color = LocalPaint.current.late)
        }
        Tile {
            TileTitle("Notes to Claude")
            Note("Claude reads them at the start of every run.", Modifier.padding(top = 6.dp, bottom = 10.dp))
            PaintField(ui.note, { ui.note = it }, "Like: bundles get 10% off", "Note to Claude", Modifier.fillMaxWidth(), 76.dp, lines = 2)
            val scope = rememberCoroutineScope()
            PaintButton("Send note", Modifier.padding(top = 12.dp, bottom = 3.dp), true, enabled = ui.note.isNotBlank() && "note" !in ui.busy) {
                val text = ui.note.trim()
                ui.busy += "note"
                // The text stays until it is really sent
                scope.launch { try { val error = act.shop.send("note", JSONObject().put("text", text)); if (error == null) ui.note = ""; state.say(error ?: "Note sent.") } finally { ui.busy -= "note" } }
            }
            if (shop.notes.isNotEmpty()) Spacer(Modifier.height(12.dp))
            shop.notes.take(10).forEach { n -> ValueRow(n.text, listOf(activityDay(n.t, data.today), shopTime(n.t)?.let(Tijd::uur).orEmpty()).filter { it.isNotEmpty() }.joinToString(", "), if (n.read) "read" else "not read", boldValue = false) }
        }
        Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
            TileTitle("Price changes", Modifier.padding(bottom = 10.dp))
            if (shop.priceChanges.isEmpty()) RowNote("None waiting. You change a price in Stock.")
            shop.priceChanges.forEach { ValueRow(it.title, "From the next run", "${shopEuro(it.from)} to ${shopEuro(it.to)}") }
        }
    }
    Tile {
        val on = act.shop.mayNotify()
        TileTitle("Notifications")
        Note((if (on) "They're on. " else "They're off. ") + "You hear when there's something to ship, a purchase to approve, or a run is finished. The phone looks about every 15 minutes.", Modifier.padding(top = 6.dp, bottom = 12.dp))
        PaintButton(if (on) "Change in Android" else "Turn on in Android", Modifier.padding(bottom = 3.dp), !on) { act.shop.notifySettings() }
    }
    if (shop != null) Note("PC last seen ${ago(shop.at, data.now)}. The link and updates are under Dashboard.", Modifier.fillMaxWidth(), align = TextAlign.Center)
}
