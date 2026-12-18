package nl.nbroers.reageren.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import nl.nbroers.reageren.Actions
import nl.nbroers.reageren.AppData
import nl.nbroers.reageren.AppState
import nl.nbroers.reageren.Screen
import nl.nbroers.reageren.Updater
import nl.nbroers.reageren.logic.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A tile that says what is wrong and what you can do about it. */
@Composable
fun Notice(title: String, text: String, button: String? = null, onClick: () -> Unit = {}) = Tile {
    TileTitle(title)
    Note(text, Modifier.padding(top = 6.dp))
    if (button != null) PaintButton(button, Modifier.padding(top = 12.dp), main = true, onClick = onClick)
}

@Composable
fun TodayScreen(data: AppData, state: AppState, act: Actions) {
    val art = when (data.part) { Part.MORNING -> Art.FIELD; Part.AFTERNOON -> Art.CLOUDS; Part.EVENING -> Art.WATER }
    val title = data.today.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK))
    Page(title, if (data.calendar) headline(data.events, data.weather, data.now) else "Good to see you.", art, 208.dp, { IconButton(Icons.GEAR, "Settings", stroke = 0f) { state.go(Screen.SETTINGS) } }) {
        if (data.update != null) Notice("Version ${data.update} is ready", Updater.error ?: "It installs over this one. Everything stays.", if (Updater.state == "downloading") "Downloading, ${Updater.progress}%" else "Install") { act.installUpdate() }
        if (!data.store.linked) Notice("Link your dashboard", "Your tasks, deadlines and pay come from there. You need your passphrase once.", "Link") { state.go(Screen.SETTINGS) }
        else if (data.store.loginExpired) Notice("Link your dashboard again", "The link doesn't work any more, so nothing is sent.", "Link") { state.go(Screen.SETTINGS) }

        if (!data.calendar) Notice("Your calendar", "Show your shifts and appointments here and in the planner.", "Allow") { act.askCalendar() }
        else NextTile(nextUp(data.events, data.weather, data.now))

        val shared = data.shared
        if (shared != null) {
            val rows = todoRows(shared, data.now, state.kept)
            val (today, later) = rows.partition { it.today }
            Tile(padding = PaddingValues(18.dp, 16.dp, 18.dp, 8.dp)) {
                TileTitle("Today", Modifier.padding(bottom = 10.dp))
                today.forEach { TodoTick(it, state, act) }
                if (today.all { it.done }) RowNote("Nothing left for today.")
                if (data.store.waiting > 0 && data.store.offline) RowNote(if (data.store.waiting == 1) "1 change waiting for a connection." else "${data.store.waiting} changes waiting for a connection.")
            }
            val open = state.laterOpen ?: (data.part == Part.EVENING && later.size <= 8)
            Tile(padding = PaddingValues(18.dp, 8.dp)) {
                Fold("Tomorrow and later", later.count { !it.done }.toString(), open) { state.laterOpen = !open }
                if (open) {
                    later.forEach { TodoTick(it, state, act) }
                    if (later.isEmpty()) RowNote("Nothing yet.")
                }
            }
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
            Tile(Modifier.weight(2f).fillMaxHeight(), onClick = { state.prompt = null; state.checkin = true }, padding = PaddingValues(16.dp, 12.dp, 10.dp, 12.dp)) {
                TileLink { Txt("Check-in", bold = true); Note(data.checkins?.let { "$it done today" } ?: "How are you?", size = 15f) }
            }
            Tile(Modifier.weight(3f).fillMaxHeight(), ah = true, onClick = { state.go(Screen.PAY) }, padding = PaddingValues(16.dp, 8.dp, 10.dp, 8.dp)) {
                val pay = data.pay
                TileLink {
                    if (pay == null) { Txt("AH pay", bold = true); Note("See your hours", size = 15f) }
                    else { BigNumber(euro(pay.pay.gross, false), size = 36f); Txt("AH pay, ${dayMonth(pay.pay.period.payday)}", Modifier.padding(top = 2.dp), size = 15f) }
                }
            }
        }
    }
}

fun dayMonth(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.UK))

/** A line of text as the last row of a list. */
@Composable
fun RowNote(text: String) { Line(); Note(text, Modifier.padding(top = 10.dp, bottom = 12.dp)) }

@Composable
private fun ColumnScope.TileLink(content: @Composable ColumnScope.() -> Unit) = Row(Modifier.weight(1f).heightIn(min = 44.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f), content = content)
    PathIcon(Icons.RIGHT, LocalPaint.current.ink)
}

@Composable
private fun NextTile(next: NextUp?) {
    if (next == null) return Tile { TileTitle("Nothing planned"); Note("Your calendar is empty for the coming weeks.", Modifier.padding(top = 6.dp)) }
    Tile(ah = next.ah) {
        TileTitle(next.title)
        BigNumber(next.big, next.bigSub, modifier = Modifier.padding(top = 6.dp), unitBold = next.ah)
        if (next.note.isNotEmpty()) if (next.ah) Txt(next.note, Modifier.padding(top = 8.dp)) else Note(next.note, Modifier.padding(top = 8.dp))
    }
}

/** A title you tap to open what's under it. */
@Composable
fun Fold(title: String, right: String, open: Boolean, onClick: () -> Unit) {
    val p = LocalPaint.current
    Row(Modifier.fillMaxWidth().semantics { stateDescription = if (open) "Open" else "Closed" }.clickable(role = Role.Button, onClick = onClick).heightIn(min = 44.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Txt(title, Modifier.weight(1f), 17.6f, true)
        Txt(right, color = p.muted)
        PathIcon(if (open) Icons.UP else Icons.DOWN, p.muted)
    }
}

@Composable
fun TodoTick(row: TodoRow, state: AppState, act: Actions) = TickRow(row.name, row.sub, row.late, row.done) { done ->
    val now = System.currentTimeMillis()
    if (row.canvas) { state.kept += row.id; act.canvas(row.id, done) } else act.change(Change.Tick(row.id, done, now, row.day))
    // A repeating task jumps to its next day, so it is gone from here: say so
    if (!row.canvas && done && row.repeats) state.say("Done. It comes back next time.") { act.change(Change.Tick(row.id, false, now)) }
}
