package nl.nbroers.reageren

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import nl.nbroers.reageren.ui.*
import org.junit.Test

class PaintedShots : Shots() {
    @Composable private fun Parts(evening: Boolean) = PaintedTheme(evening) {
        Column {
            Box(Modifier.weight(1f)) {
                Page("Friday", "Appie at 17:00, and dry until 21:30.", if (evening) Art.WATER else Art.CLOUDS, 208.dp, { IconButton(Icons.GEAR, "Settings", stroke = 0f) {} }) {
                    Tile(ah = true) { TileTitle("Next: Appie, 17:00 to 21:30"); BigNumber("16:35", "leave home", unitBold = true); Txt("Dry on the way there. Rain around 21:30.") }
                    Tile { TileTitle("Today", Modifier.padding(bottom = 10.dp)); TickRow("Logbook week 7", "4 days late", true, false) {}; TickRow("Post the parcel", "", false, true) {}; ValueRow("Your shifts", "49 h", "€ 247.50") }
                    Segments(listOf("7 days", "30 days", "2026"), 0) {}
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { PaintButton("Month") {}; PaintButton("Add", main = true) {}; PaintButton("Off", enabled = false) {}; TextButton("Undo") {} }
                }
            }
            DockArea { PaintField("", {}, "New task, like: dentist Tuesday 14:00", "New task", Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)); Dock(listOf("Today" to Icons.TODAY, "Planner" to Icons.PLANNER, "Data" to Icons.DATA), 0) {} }
        }
    }
    @Test fun day() = shot("parts-day") { Parts(false) }
    @Test fun evening() = shot("parts-evening") { Parts(true) }
    @Test fun bigText() = shot("parts-big") { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) { Parts(false) } }
}
