package nl.nbroers.reageren.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nl.nbroers.reageren.*
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What you picked on the Data screen, and the files that are here. Lives as long as the app is open. */
class DataState {
    /** null = not picked yet: the first favourite with data */
    var metric by mutableStateOf<String?>(null)
    var span by mutableStateOf(Span.WEEK)
    var bar by mutableStateOf<Int?>(null)
    var list by mutableStateOf(false)
    var open by mutableStateOf(emptySet<String>())
    val files = mutableStateMapOf<String, Store.Group>()
    /** Asked for, whether or not something came back. */
    val asked = mutableStateMapOf<String, Boolean>()
    fun pick(id: String) { metric = id; bar = null }
    fun clear() { files.clear(); asked.clear() }
}

private const val CHART = 168
/** What comes from phone use (Settings). */
private val PHONE = setOf("phone", "pickups", "phoneLast", "sleep")

@Composable
fun DataScreen(data: AppData, state: AppState, act: Actions) {
    val s = state.data
    val today = data.today
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val linked = data.store.linked
    // Only what is on the screen: the files of the favourites, the picked one and the groups you opened
    val need = remember(s.metric, s.open) {
        (FAVOURITES + listOfNotNull(s.metric)).filter { it != "ah" }.map { measure(it).source }.plus(s.open.flatMap(::sourcesOf)).distinct()
    }
    LaunchedEffect(need, linked, today) {
        if (linked) for (source in need) {
            act.aggregate(source)?.let { s.files[source] = it }
            s.asked[source] = true
        }
    }
    val ah = remember(data.events, today) { ahData(data.events, data.now) }
    fun file(m: Measure): JSONObject? = if (m.id == "ah") ah else s.files[m.source]?.data
    val closed = s.files["checkins"]?.data?.let { !checkinsOpen(it) } ?: true
    // The first favourite with data; one whose file is still on its way goes first, so the chart doesn't jump
    val picked = s.metric ?: FAVOURITES.firstOrNull { id -> measure(id).let { m -> !(m.closed && closed) && file(m).let { f -> if (f == null) linked && s.asked[m.source] != true else series(m, f, Span.WEEK, today).total != null } } } ?: "steps"

    Page("Data", sentence(s, today), if (LocalPaint.current.evening) Art.WATER else Art.SEA, menu = { SpaceButton(state) }, scroll = scroll) {
        if (!linked) Notice("Not linked", "Your data comes from your dashboard. Link this phone once.", "Link") { state.go(Screen.SETTINGS) }
        else if (data.store.archiveExpired) Notice("Link your dashboard again", "The link doesn't work any more, so nothing new comes in.", "Link") { state.go(Screen.SETTINGS) }
        Chart(data, state, measure(picked), file(measure(picked)), closed)
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FAVOURITES.chunked(2).forEach { pair ->
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                    pair.forEach { id ->
                        val m = measure(id)
                        val (number, unit) = numberOf(m, file(m), s, today, closed)
                        Tile(Modifier.weight(1f).fillMaxHeight().semantics { selected = picked == id }, chosen = picked == id, onClick = { s.pick(id) }, padding = PaddingValues(15.dp, 13.dp)) {
                            Txt(m.name, bold = true)
                            if (number.isNotEmpty()) BigNumber(number, size = 34f, modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
                            Note(unit, if (number.isEmpty()) Modifier.padding(top = 6.dp) else Modifier, 15f)
                        }
                    }
                }
            }
        }
        Tile(padding = PaddingValues(12.dp, 14.dp, 12.dp, 8.dp)) {
            TileTitle("Everything", Modifier.padding(start = 6.dp, bottom = 8.dp))
            GROUPS.forEach { (id, name) ->
                val open = id in s.open
                val all = MEASURES.filter { it.group == id }
                Line()
                val lead = all.firstOrNull { !(it.closed && closed) && file(it)?.let { f -> shown(it, f, s.span, today) } != null }
                Column(Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                    Fold(name, if (open || lead == null) "" else "${lead.name} ${shown(lead, file(lead)!!, s.span, today)!!.first}", open) { s.open = if (open) s.open - id else s.open + id }
                }
                if (open) {
                    all.forEach { m ->
                        val (number, unit) = numberOf(m, file(m), s, today, closed)
                        PickRow(m.name, number, unit, picked == m.id) { s.pick(m.id); scope.launch { scroll.animateScrollTo(0) } }
                    }
                    topLists(id, today.year) { s.files[it]?.data }.forEach { (title, names) ->
                        Line()
                        Column(Modifier.padding(10.dp, 9.dp)) { Note(title, size = 15f); Txt(names) }
                    }
                }
            }
        }
        val at = s.files.values.minOfOrNull { it.at }
        Note(if (at != null && at.day() < today) "Fetched on ${longDay(at.day())}. New data comes when you're online." else "Up to and including yesterday", Modifier.fillMaxWidth(), align = TextAlign.Center)
    }
}

private fun sentence(s: DataState, today: LocalDate): String {
    val body = s.files["body"]?.data
    fun week(id: String) = measure(id).let { m -> body?.let { series(m, it, Span.WEEK, today) }?.takeIf { it.total != null && it.upTo == null }?.let { say(m, it.total!!) } }
    return week("sleep")?.let { "You slept ${if (estimated(measure("sleep"), body!!, Span.WEEK, today)) "about " else ""}$it a night this past week." } ?: week("steps")?.let { "You walked $it steps a day this past week." } ?: "Everything you measure, in one place."
}

/** The number and what comes after it. No number = only a text. */
private fun numberOf(m: Measure, file: JSONObject?, s: DataState, today: LocalDate, closed: Boolean): Pair<String, String> {
    if (file == null) return "" to if (s.asked[m.source] == true) "Not here yet" else "Loading"
    if (m.closed && closed) return "" to "After $CHECKINS_NEEDED check-ins"
    return shown(m, file, s.span, today) ?: ("" to "No data yet")
}

@Composable
private fun PickRow(name: String, number: String, unit: String, on: Boolean, onClick: () -> Unit) {
    val p = LocalPaint.current
    Line()
    Row(Modifier.fillMaxWidth().selectable(on, role = Role.Button, onClick = onClick).drawBehind { if (on) drawRect(p.accent, size = Size(4.dp.toPx(), size.height)) }.heightIn(min = 48.dp).padding(10.dp, 4.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Txt(name, Modifier.weight(1f))
        if (number.isNotEmpty()) Txt(number, bold = true)
        Note(unit, if (number.isNotEmpty()) Modifier.offset(x = (-6).dp) else Modifier, 15f)
    }
}

private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE", Locale.UK)

@Composable
private fun Chart(data: AppData, state: AppState, m: Measure, file: JSONObject?, closed: Boolean) {
    val s = state.data; val today = data.today
    val span = if (m.monthly) Span.YEAR else s.span
    Tile {
        Segments(listOf("7 days", "30 days", "${today.year}"), span.ordinal, Modifier.padding(bottom = 14.dp), enabled = { !m.monthly || it == 2 }) { s.span = Span.entries[it]; s.bar = null }
        val x = if (file == null) null else remember(m, file, span, today) { series(m, file, span, today) }
        val total = x?.total
        if (x == null || total == null || (m.closed && closed)) {
            TileTitle(m.name)
            val text = when {
                file == null -> if (!data.store.linked) "Link this phone to see it." else if (s.asked[m.source] == true) "This isn't on your phone yet. It comes when you're online." else "Loading"
                m.closed && closed -> "Your answers stay closed until there are $CHECKINS_NEEDED check-ins, so they can't steer what you fill in. You have ${checkinCount(file)}."
                m.id == "ah" && !data.calendar -> "Your shifts come from your calendar. Allow it in Settings."
                m.id in PHONE && !data.phone.allowed -> "Turn on phone use in Settings and it fills up by itself."
                m.id in PHONE && file.optJSONObject("daily")?.optJSONObject(m.key)?.length() in listOf(null, 0) -> "It's on. The first days show up here within a few hours."
                else -> "No data yet."
            }
            Note(text, Modifier.padding(top = 6.dp, bottom = 4.dp))
            if (m.id == "ah") AhPay(data, state)
            if (file != null && m.id in PHONE && !data.phone.allowed) PaintButton("Open Settings", Modifier.padding(top = 12.dp, bottom = 3.dp), true) { state.go(Screen.SETTINGS) }
            return@Tile
        }
        val bar = s.bar?.takeIf { it in x.values.indices }
        fun label(i: Int) = if (span == Span.YEAR) monthName(x.labels[i]) + if (x.labels[i].month == today.month) ", so far" else "" else longDay(x.labels[i])
        val guess = estimated(m, file!!, span, today)
        val number = if (bar == null) say(m, total) else x.values[bar]?.let { say(m, it) }
        Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
            TileTitle(if (bar == null) m.name else "${m.name}, ${label(bar)}", Modifier.padding(bottom = 6.dp))
            BigNumber(number ?: "No data", when { number == null -> ""; m.monthly -> if (bar == null) "this year" else ""; bar == null -> unitFor(m, number) + if (guess) ", estimated" else ""; span != Span.YEAR -> ""; m.sum -> "that month"; else -> m.unit }, unitSize = 16f)
            val old = x.upTo?.let { "Nothing newer than ${dayMonth(it)}${if (it.year != today.year) " ${it.year}" else ""}." }
            Note(if (bar != null) "Tap it again for the whole period." else listOfNotNull(x.note.ifEmpty { null }, if (guess) "Estimated from the time that you left your phone and PC alone." else null, old).joinToString(" "), Modifier.padding(top = 8.dp, bottom = 18.dp))
        }
        Plot(m, x, span, bar, ::label) { s.bar = if (s.bar == it) null else it }
        if (m.id == "ah") AhPay(data, state)
        TextButton(if (s.list) "Hide the numbers" else "Show all the numbers", Modifier.padding(top = 4.dp)) { s.list = !s.list }
        if (s.list) x.values.forEachIndexed { i, v -> ValueRow(label(i), "", v?.let { say(m, it) } ?: "no data", boldValue = v != null) }
    }
}

@Composable
private fun Plot(m: Measure, x: Series, span: Span, bar: Int?, label: (Int) -> String, onPick: (Int) -> Unit) {
    val p = LocalPaint.current
    val r = m.range
    val top = topOf(m, x.values.filterNotNull().maxOrNull() ?: 0.0)
    val gap = if (span == Span.MONTH) 2.dp else 8.dp
    val scale = LocalDensity.current.fontScale
    val side = ((if (m.format == Fmt.CLOCK) 48 else 38) * scale).dp
    Box(Modifier.fillMaxWidth().height(CHART.dp)) {
        listOf(if (r != null) r.third.toDouble() else top, if (r != null) r.second.toDouble() else top / 2, if (r != null) r.first.toDouble() else 0.0).forEachIndexed { i, v ->
            val y = (CHART / 2 * i).dp
            Box(Modifier.padding(end = side).offset(y = y).fillMaxWidth().height(1.dp).background(p.line))
            Txt(tickText(m, v), Modifier.align(Alignment.TopEnd).offset(y = y - (9 * scale).dp).width(side - 5.dp).clearAndSetSemantics { }, 14f, color = p.muted, maxLines = 1)
        }
        Row(Modifier.padding(end = side).fillMaxSize(), Arrangement.spacedBy(gap)) {
            x.values.forEachIndexed { i, v ->
                val colour = if (bar == null || bar == i) p.accent else if (r != null) p.muted else p.bar
                Box(Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = "${label(i)}, ${v?.let { say(m, it) } ?: "no data"}" }.selectable(bar == i, role = Role.Button) { onPick(i) }, Alignment.BottomCenter) {
                    if (v == null) return@Box
                    if (r != null) {
                        val dot: Dp = if (span == Span.MONTH) 9.dp else 14.dp
                        val part = ((v - r.first) / (r.third - r.first)).coerceIn(0.0, 1.0).toFloat()
                        Box(Modifier.offset(y = -(CHART.dp * part - dot / 2)).requiredSize(dot).background(colour, CircleShape))
                    } else if (v > 0) {
                        val c = if (span == Span.MONTH) 3.dp else 4.dp
                        Box(Modifier.fillMaxWidth().height(maxOf(CHART.dp * (v / top).toFloat(), 2.dp)).background(colour, RoundedCornerShape(topStart = c, topEnd = c)))
                    }
                }
            }
        }
    }
    Row(Modifier.padding(top = 12.dp, end = side).clearAndSetSemantics { }, Arrangement.spacedBy(gap)) {
        x.labels.forEachIndexed { i, d ->
            val text = when (span) { Span.YEAR -> monthName(d).take(1); Span.WEEK -> d.format(SHORT_DAY).take(2); Span.MONTH -> if (i % 7 == 1) "${d.dayOfMonth}" else "" }
            Box(Modifier.weight(1f), Alignment.Center) { if (text.isNotEmpty()) Txt(text, Modifier.wrapContentWidth(unbounded = true), 14f, color = p.muted, maxLines = 1) }
        }
    }
}

/** Under the AH hours: this week, the pay period and the way to the pay. */
@Composable
private fun AhPay(data: AppData, state: AppState) {
    val pay = data.pay
    if (pay != null) {
        Spacer(Modifier.height(14.dp)); Line()
        Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(12.dp)) {
            listOf("This week" to (pay.weekDone to pay.weekPlanned), "Pay period to ${shortDay(pay.pay.period.end.minusDays(1))}" to (pay.periodDone to pay.periodPlanned)).forEach { (name, v) ->
                Column(Modifier.weight(1f)) { Note(name, size = 15f); Txt("${hoursText(v.first)} + ${hoursText(v.second)} planned", bold = true) }
            }
        }
    }
    PaintButton(if (pay == null) "Your pay" else "Your pay: ${euro(pay.pay.gross, false)} gross", Modifier.padding(top = 12.dp, bottom = 3.dp).fillMaxWidth(), height = 48.dp) { state.go(Screen.PAY) }
}
