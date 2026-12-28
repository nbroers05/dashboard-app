package nl.nbroers.reageren.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import nl.nbroers.reageren.AppData
import nl.nbroers.reageren.AppState
import nl.nbroers.reageren.SPACES
import nl.nbroers.reageren.Screen

/** Top left on every main page: where you are, and the way to the other spaces. */
@Composable
fun SpaceButton(state: AppState) = PaintButton("", label = "${state.space.name}, change space", icon = { color ->
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) { Txt(state.space.name, size = 16f, bold = true, color = color); PathIcon(Icons.DOWN, color, size = 18.dp, stroke = 3f) }
}) { state.switching = true }

@Composable
fun Gear(state: AppState) = IconButton(Icons.GEAR, "Settings", stroke = 0f) { state.go(Screen.SETTINGS) }

/** The spaces, each with one line about how things are there. The caller handles the back key. */
@Composable
fun Switcher(data: AppData, state: AppState) {
    val p = LocalPaint.current
    val top = max(40.dp, WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 12.dp) + 54.dp
    Box(Modifier.fillMaxSize().drawBehind { drawRect(p.backdrop) }.clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close") { state.switching = false }.padding(start = 14.dp, end = 14.dp, top = top)) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().tile(p).clickable(remember { MutableInteractionSource() }, null) { }.semantics { paneTitle = "Spaces" }.padding(14.dp, 14.dp, 14.dp, 17.dp), Arrangement.spacedBy(12.dp)) {
            SPACES.forEach { s ->
                val here = s == state.space
                val line = s.status(data)
                PaintButton("", Modifier.fillMaxWidth(), here, 64.dp, label = "${s.name}, $line", selected = here, padding = 16.dp, icon = { color ->
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                        Txt(s.name, size = 17.4f, bold = true, color = color)
                        Txt(line, Modifier.weight(1f), 15f, color = color, align = TextAlign.End, maxLines = 2)
                    }
                }) { if (here) state.switching = false else state.go(s.home) }
            }
        }
    }
}
