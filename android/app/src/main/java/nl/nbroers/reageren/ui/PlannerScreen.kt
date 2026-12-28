package nl.nbroers.reageren.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import nl.nbroers.reageren.*
import nl.nbroers.reageren.logic.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private fun LocalDate.text(pattern: String) = format(DateTimeFormatter.ofPattern(pattern, Locale.UK))
private const val FAILED = "That didn't work. Is the calendar allowed in Settings?"

/** First Monday and number of days that the month view shows. */
fun monthGrid(day: LocalDate): Pair<LocalDate, Int> {
    val first = day.withDayOfMonth(1).monday()
    val last = day.withDayOfMonth(day.lengthOfMonth()).monday().plusDays(6)
    return first to ChronoUnit.DAYS.between(first, last).toInt() + 1
}

@Composable
fun PlannerScreen(data: AppData, state: AppState, act: Actions) {
    val items = remember(data.events, data.shared) { planItems(data.events, data.shared) }
    val day = state.day
    val sentence = weekSentence(items, day.monday()).let { if (day.monday() == data.today.monday()) it else it.replace("this week", "that week") }
    Page("Planner", if (data.calendar) sentence else "Your days in one place.", if (LocalPaint.current.evening) Art.WATER else Art.SHADE, menu = { SpaceButton(state) }) {
        if (!data.calendar) Notice("Your calendar", "Show your shifts and appointments here.", "Allow") { act.askCalendar() }
        DayPicker(data, state, items)
        Tile {
            TileTitle(longDay(day) + if (day == data.today) ", today" else "")
            Note(daySummary(items, day), Modifier.padding(top = 4.dp))
            Timeline(layoutDay(items, day, data.now), day, data.now) { state.open = it }
        }
        val shared = data.shared ?: return@Page
        val rows = todoRows(shared, data.now, state.kept).filter { (if (day == data.today) it.today else it.day == day) && !(it.timed && !it.done && it.day == day) }
        Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
            TileTitle("To do this day", Modifier.padding(bottom = 10.dp))
            // The day is already on top, so only what comes after it
            rows.forEach { TodoTick(if (it.today) it else it.copy(sub = it.sub.substringAfter(", ", "").replaceFirstChar { c -> c.uppercase() }), state, act) }
            if (rows.isEmpty()) RowNote("Nothing yet. Type it below and it lands on this day.")
        }
        val list = deadlines(shared, data.now)
        Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
            TileTitle("Deadlines", Modifier.padding(bottom = 10.dp))
            list.forEach { ValueRow(it.name, it.date, it.left, bold = true, valueColor = if (it.late) LocalPaint.current.late else LocalPaint.current.ink) }
            if (list.isEmpty()) RowNote("No deadlines or exams.")
        }
    }
}

@Composable
private fun DayPicker(data: AppData, state: AppState, items: List<PlanItem>) {
    val p = LocalPaint.current
    val day = state.day; val month = state.month
    val (first, count) = if (month) monthGrid(day) else day.monday() to 7
    val last = first.plusDays(6)
    Tile(padding = PaddingValues(12.dp, 12.dp, 12.dp, 10.dp)) {
        Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            TileTitle(if (month) day.text("MMMM yyyy") else "${first.dayOfMonth}${if (first.month == last.month) "" else first.text(" MMM")} to ${last.text("d MMM")}", Modifier.weight(1f).padding(start = 6.dp))
            val what = if (month) "Month" else "Week"
            IconButton(Icons.LEFT, "$what back") { state.day = if (month) day.minusMonths(1) else day.minusDays(7) }
            IconButton(Icons.RIGHT, "$what forward") { state.day = if (month) day.plusMonths(1) else day.plusDays(7) }
            PaintButton(if (month) "Week" else "Month") { state.month = !month }
        }
        Row { listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEach { Txt(it, Modifier.weight(1f).clearAndSetSemantics { }, 14f, color = p.muted, align = TextAlign.Center) } }
        for (week in 0 until count / 7) Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(4.dp)) {
            for (i in 0..6) DayButton(first.plusDays(week * 7L + i), day, data.today, month, items) { state.day = it }
        }
        Note("Blue stripe: Appie. Dot: anything else.", Modifier.padding(start = 6.dp, top = 8.dp), 14f)
    }
}

@Composable
private fun RowScope.DayButton(d: LocalDate, chosen: LocalDate, now: LocalDate, month: Boolean, items: List<PlanItem>, onPick: (LocalDate) -> Unit) {
    val p = LocalPaint.current
    val here = items.filter { it.on(d) }.sortedWith(compareBy({ !it.allDay }, { it.start }))
    val on = d == chosen; val today = d == now
    Column(
        Modifier.weight(1f)
            .semantics { contentDescription = longDay(d) + (if (today) ", today" else "") + ", " + if (here.isEmpty()) "nothing planned" else here.joinToString(", ") { it.name } }
            .clip(RoundedCornerShape(8.dp)).selectable(on, role = Role.Button) { onPick(d) }
            .drawBehind {
                val r = CornerRadius(8.dp.toPx()); val w = 2.dp.toPx()
                if (on) drawRoundRect(paintBrush(p), cornerRadius = r) else if (today) drawRoundRect(p.accent, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), r, Stroke(w))
            }.heightIn(min = if (month) 48.dp else 58.dp),
        Arrangement.spacedBy(5.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Txt("${d.dayOfMonth}", Modifier.clearAndSetSemantics { }, 18f, on || today, if (on) p.onPaint else if (month && d.month != chosen.month) p.muted else p.ink)
        Row(Modifier.height(6.dp), Arrangement.spacedBy(3.dp)) {
            here.take(3).forEach { Box(Modifier.size(if (it.ah) 14.dp else 6.dp, 6.dp).background(if (on) p.onPaint else if (it.ah) p.ah else p.muted, RoundedCornerShape(3.dp))) }
        }
    }
}

@Composable
private fun Timeline(l: DayLayout, day: LocalDate, now: Long, onOpen: (PlanItem) -> Unit) {
    val p = LocalPaint.current
    if (l.allDay.isNotEmpty()) Column(Modifier.padding(top = 12.dp), Arrangement.spacedBy(6.dp)) {
        l.allDay.forEach { EventBlock(it, "${it.name}, all day", "", Modifier.fillMaxWidth().heightIn(min = 44.dp), onOpen) }
    }
    if (l.timed.isEmpty()) return
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.padding(top = 22.dp, bottom = 8.dp).fillMaxWidth().height(((l.lastHour - l.firstHour) * HOUR_DP).dp)) {
        val labels = (52 * scale).dp
        val wide = maxWidth - labels
        val nowHour = if (now.day() == day) Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).let { it.hour + it.minute / 60f } else null
        for (h in l.firstHour..l.lastHour) {
            val y = ((h - l.firstHour) * HOUR_DP).dp
            Box(Modifier.offset(labels, y).size(wide, 1.dp).background(p.line))
            if (nowHour == null || kotlin.math.abs(h - nowHour) >= 0.45f * scale) Txt("%02d:00".format(h), Modifier.offset(y = y - (9 * scale).dp), 14f, color = p.muted)
        }
        for (e in l.timed) {
            val gap = if (e.columns > 1) 2.dp else 0.dp
            val place = e.item.event?.let { if (it.isAH) "Leave at ${Tijd.uur(it.leaveAt)}" else it.plek.lineSequence().firstOrNull().orEmpty() }.orEmpty()
            val line = "${Tijd.uur(e.item.start)} to ${Tijd.uur(e.item.end)}" + if (place.isEmpty()) "" else ". $place."
            val tall = e.height >= 48 * scale
            EventBlock(e.item, if (tall) e.item.name else "${e.item.name}, ${Tijd.uur(e.item.start)}", if (tall) line else "",
                Modifier.offset(labels + wide / e.columns * e.column, (e.top + 1).dp).size(wide / e.columns - gap, (e.height - 2).dp), onOpen)
        }
        if (nowHour != null) {
            val y = ((nowHour - l.firstHour) * HOUR_DP).dp
            Box(Modifier.offset(y = y - 1.dp).fillMaxWidth().height(2.dp).background(p.accent))
            Txt(Tijd.uur(now), Modifier.offset(y = y - (10 * scale).dp).background(p.accent, RoundedCornerShape(4.dp)).padding(horizontal = 4.dp), 14f, true, if (p.evening) p.page else Color.White)
        }
    }
}

@Composable
private fun EventBlock(item: PlanItem, title: String, line: String, modifier: Modifier, onOpen: (PlanItem) -> Unit) {
    val p = LocalPaint.current
    val grey = item.event?.let { !it.editable && !it.isAH } ?: false
    val ink = if (item.ah) p.onAh else if (grey) p.ink else p.onPaint
    Column(
        modifier.drawBehind {
            boxShadow(5.dp, 2.dp, 3.dp, Color(0x44000000))
            if (item.ah) plate(5.dp, Brush.verticalGradient(listOf(Color(0xFF35C6F5), p.ah)), null, Color(0x55FFFFFF))
            else if (grey) plate(5.dp, buttonBrush(p), p.border, p.edge) else plate(5.dp, paintBrush(p), null, Color(0x55FFFFFF))
        }.clip(RoundedCornerShape(5.dp)).clickable(role = Role.Button) { onOpen(item) }.padding(8.dp, 4.dp),
        if (line.isEmpty()) Arrangement.Center else Arrangement.Top,
    ) {
        Txt(title, size = 16.8f, bold = true, color = ink, maxLines = 1)
        if (line.isNotEmpty()) Txt(line, size = 15f, color = ink)
    }
}

/** What you tapped in the day view: move it, delete it, or read why you can't. */
@Composable
fun AppointmentSheet(item: PlanItem, data: AppData, state: AppState, act: Actions, scope: CoroutineScope) {
    val e = item.event; val task = item.task
    val guests by produceState<Boolean?>(if (e?.editable == true) null else false, item) { if (e?.editable == true) value = act.hasGuests(e) }
    val day = item.start.day()
    fun moveTo(to: LocalDate) {
        state.open = null
        val done = "Moved to ${longDay(to)}."
        if (task != null) {
            val id = task.optString("id")
            act.change(Change.Move(id, to)); state.say(done) { act.change(Change.Move(id, day)) }
        } else scope.launch {
            if (act.move(e!!, to)) state.say(done) { scope.launch { act.move(e.movedTo(to), day) } } else state.say(FAILED)
        }
    }
    fun delete() {
        state.open = null
        if (task != null) { act.change(Change.Remove(task.optString("id"))); state.say("Deleted.") { act.change(Change.Add(task)) } }
        // Ask for the calendar now: later, when it is really deleted, the app can already be closed
        else scope.launch {
            if (!act.mayChange()) state.say(FAILED)
            else state.deleteLater(item.key) { scope.launch { if (!act.delete(e!!)) { state.shown(); state.say(FAILED) } } }
        }
    }
    Sheet(item.name, { state.open = null }) {
        Txt(longDay(day) + if (item.allDay) ", all day" else ", ${Tijd.uur(item.start)} to ${Tijd.uur(item.end)}", size = 18f, bold = true)
        val extra = if (e == null) "" else if (e.isAH) "Leave at ${Tijd.uur(e.leaveAt)}" else e.plek
        if (extra.isNotBlank()) Txt(extra, Modifier.padding(top = 6.dp))
        Note(when { e == null -> "Your own task"; e.isAH -> "Work calendar"; e.isCollege -> "School timetable"; e.editable -> "Your own appointment"; else -> e.agenda }, Modifier.padding(top = 6.dp))
        if (e == null || (e.editable && guests == false)) {
            Txt("Move to", Modifier.padding(top = 18.dp, bottom = 8.dp), bold = true)
            Row(Modifier.padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) {
                (1L..5L).map { data.today.plusDays(it) }.filter { it != day }.take(4).forEach { to ->
                    PaintButton(to.text("EEE d"), Modifier.weight(1f), height = 48.dp, padding = 4.dp, label = "Move to ${longDay(to)}") { moveTo(to) }
                }
            }
            TextButton(if (task != null) "Delete this task" else "Delete this appointment", Modifier.padding(top = 10.dp)) { delete() }
        } else if (guests != null) {
            Spacer(Modifier.height(14.dp)); Line()
            Note(when {
                e.isAH || e.isCollege -> "This comes in by itself, so you can't change it here."
                guests == true -> "Other people are invited, so change this one in your calendar. Then they hear about it."
                else -> "It repeats or it isn't yours. Change this one in your calendar."
            }, Modifier.padding(top = 12.dp))
        }
    }
}
