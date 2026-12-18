package nl.nbroers.reageren.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import nl.nbroers.reageren.Actions
import nl.nbroers.reageren.AppState
import nl.nbroers.reageren.Sent

private val SCALES = listOf(Triple("mood", "Mood", "1 low, 5 high"), Triple("energy", "Energy", "1 low, 5 high"), Triple("focus", "Focus", "1 low, 5 high"), Triple("stress", "Stress", "1 calm, 5 a lot"))

@Composable
fun CheckinSheet(state: AppState, act: Actions, scope: CoroutineScope) {
    var picks by remember { mutableStateOf(emptyMap<String, Int>()) }
    var note by remember { mutableStateOf("") }
    Sheet("How are you right now?", { state.checkin = false }) {
        SCALES.forEach { (key, name, ends) ->
            Row(Modifier.padding(bottom = 7.dp), verticalAlignment = Alignment.CenterVertically) { Txt(name, Modifier.weight(1f), bold = true); Note(ends, size = 15f) }
            Segments(List(5) { "${it + 1}" }, picks[key]?.minus(1), Modifier.padding(bottom = 16.dp), 48.dp, 17f, label = { "$name ${it + 1}" }) { picks = picks + (key to it + 1) }
        }
        Txt("Note, if you want", Modifier.padding(bottom = 6.dp), bold = true)
        PaintField(note, { note = it }, "", "Note", Modifier.fillMaxWidth(), 48.dp)
        PaintButton("Save check-in", Modifier.padding(top = 16.dp, bottom = 3.dp).fillMaxWidth(), true, 50.dp, 16f, enabled = picks.size == 4) {
            state.checkin = false
            val prompt = state.prompt
            state.prompt = null
            scope.launch { state.say("Check-in saved." + when (act.saveCheckin(picks, note, prompt)) { Sent.YES -> ""; Sent.LATER -> " It's sent when you're online again."; Sent.LINK -> " Link your dashboard again in Settings to send it." }) }
        }
    }
}
