package nl.nbroers.reageren.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import nl.nbroers.reageren.*
import nl.nbroers.reageren.logic.ServerKind

/** One page, with a part for every space. The gear opens the part of the space you are in. */
@Composable
fun SettingsScreen(data: AppData, state: AppState, act: Actions) {
    Page("Settings", "Dashboard ${data.version}.", if (LocalPaint.current.evening) Art.WATER else Art.SHADE, corner = { PaintButton("Back") { state.back() } }) {
        Segments(SPACES.map { it.name }, SPACES.indexOf(state.section)) { state.section = SPACES[it] }
        state.section.settings(data, state, act)
    }
}

/** The link with the dashboard. Every space uses it. */
@Composable
fun YourLink(data: AppData, act: Actions) =
    if (data.store.linked && !data.store.loginExpired && !data.store.archiveExpired) Linked(data.store.waiting, act) else Link(act, data.store.linked && !data.store.loginExpired)

@Composable
fun DashboardSettings(data: AppData, state: AppState, act: Actions) {
    YourLink(data, act)
    Tile {
        TileTitle("Your calendar")
        Note(if (data.calendar) "Dashboard reads it, and only changes an appointment when you move or delete it yourself." else "Not allowed yet, so there are no shifts or appointments.", Modifier.padding(top = 6.dp))
        if (!data.calendar) PaintButton("Allow", Modifier.padding(top = 12.dp, bottom = 3.dp), true) { act.askCalendar() }
    }
    PhoneUse(data, act)
    if (data.store.linked) ServerMessages(act)
    Tile {
        TileTitle("Version ${data.version}")
        Note(when (Updater.state) {
            "checking" -> "Looking for a new version."; "latest" -> "This is the newest one."; "downloading" -> "Downloading, ${Updater.progress}%."
            "available" -> "Version ${data.update.orEmpty()} is ready."; else -> "Looks for a new version when you open the app."
        }, Modifier.padding(top = 6.dp, bottom = 12.dp))
        if (data.update != null) PaintButton("Install", Modifier.padding(bottom = 3.dp), true) { act.installUpdate() } else PaintButton("Check now", Modifier.padding(bottom = 3.dp)) { act.checkUpdate() }
        Updater.error?.let { Txt(it, Modifier.padding(top = 10.dp), color = LocalPaint.current.late) }
    }
    val crash = data.crash ?: return
    val clipboard = LocalClipboardManager.current
    Tile {
        TileTitle("It crashed once")
        Note(crash.lineSequence().take(3).joinToString("\n"), Modifier.padding(top = 6.dp, bottom = 12.dp), 14f)
        Row(Modifier.padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) { PaintButton("Copy all of it", main = true) { clipboard.setText(AnnotatedString(crash)) }; PaintButton("Clear") { act.clearCrash() } }
    }
}

@Composable
private fun ServerMessages(act: Actions) = Tile {
    val context = LocalContext.current
    var on by remember { mutableStateOf(ServerKind.values().filter { Server.isOn(context, it) }.toSet()) }
    TileTitle("Server messages")
    Note("From your home server, looked at about every 15 minutes.", Modifier.padding(top = 6.dp, bottom = 4.dp))
    ServerKind.values().forEach { kind ->
        val isOn = kind in on
        Line()
        Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt(kind.label, bold = true)
                Note(kind.about)
            }
            PaintButton(if (isOn) "On" else "Off", Modifier.padding(bottom = 3.dp), isOn, label = "${kind.label}: ${if (isOn) "on" else "off"}", selected = isOn) {
                Server.setOn(context, kind, !isOn)
                on = if (isOn) on - kind else on + kind
            }
        }
    }
    if (on.isNotEmpty() && !act.shop.mayNotify()) {
        Note("Notifications are off for Dashboard, so nothing shows yet.", Modifier.padding(top = 6.dp))
        PaintButton("Allow notifications", Modifier.padding(top = 10.dp, bottom = 3.dp), true) { act.shop.notifySettings() }
    }
}

@Composable
private fun PhoneUse(data: AppData, act: Actions) = Tile {
    var help by remember { mutableStateOf(false) }
    val upTo = data.phone.upTo
    TileTitle("Phone use")
    if (data.phone.allowed) {
        Note("It's on. " + when { !data.store.linked -> "It starts when this phone is linked."; upTo == null -> "The first days are on their way."; upTo >= data.today.minusDays(1) -> "Collected up to and including yesterday."; else -> "Collected up to and including ${dayMonth(upTo)}." }, Modifier.padding(top = 6.dp))
        TextButton("Turn off in Android", Modifier.padding(top = 4.dp)) { act.phoneSwitch() }
        return@Tile
    }
    Note("How long you use your phone and which apps, how often you pick it up, and an estimate of your sleep. It goes to your own data, and never what you do in an app.", Modifier.padding(top = 6.dp))
    Note("Android shows a list of apps: pick Dashboard and turn it on.", Modifier.padding(top = 6.dp))
    PaintButton("Turn on", Modifier.padding(top = 12.dp, bottom = 3.dp), true) { act.phoneSwitch() }
    TextButton("Android says it's restricted", Modifier.padding(top = 4.dp)) { help = !help }
    if (help) {
        Note("Android does that with apps from outside the Play Store. Open the app info, tap the three dots at the top right and choose Allow restricted settings. Then tap Turn on again.", Modifier.padding(top = 2.dp))
        PaintButton("Open app info", Modifier.padding(top = 12.dp, bottom = 3.dp)) { act.appInfo() }
    }
}

@Composable
private fun Link(act: Actions, onlyData: Boolean) = Tile {
    val scope = rememberCoroutineScope()
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun link() {
        if (pass.isBlank() || busy) return
        busy = true; error = null
        scope.launch { error = act.link(pass); if (error == null) pass = ""; busy = false }
    }
    TileTitle("Your dashboard")
    Note((if (onlyData) "Your tasks still come in, but your data and check-ins need the passphrase again. " else "") + "Type the passphrase of your dashboard. It isn't stored on this phone.", Modifier.padding(top = 6.dp, bottom = 10.dp))
    PaintField(pass, { pass = it }, "Passphrase", "Passphrase", Modifier.fillMaxWidth(), password = true, onDone = ::link)
    PaintButton(if (busy) "Linking, this takes a few seconds" else "Link", Modifier.padding(top = 12.dp, bottom = 3.dp), true, enabled = !busy && pass.isNotBlank()) { link() }
    error?.let { Txt(it, Modifier.padding(top = 10.dp), bold = true, color = LocalPaint.current.late) }
}

@Composable
private fun Linked(waiting: Int, act: Actions) = Tile {
    var sure by remember { mutableStateOf(false) }
    TileTitle("Your dashboard")
    Note("This phone is linked.", Modifier.padding(top = 6.dp))
    if (!sure) TextButton("Unlink this phone", Modifier.padding(top = 4.dp)) { sure = true }
    else {
        Txt("Your tasks and data disappear from this phone, not from your dashboard." + if (waiting > 0) " What still waits for a connection ($waiting) is lost." else "", Modifier.padding(vertical = 10.dp))
        Row(Modifier.padding(bottom = 3.dp), Arrangement.spacedBy(8.dp)) { PaintButton("Keep it", main = true) { sure = false }; PaintButton("Unlink") { sure = false; act.unlink() } }
    }
}
