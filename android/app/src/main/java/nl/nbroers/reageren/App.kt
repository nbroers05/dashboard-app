package nl.nbroers.reageren

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import nl.nbroers.reageren.logic.*
import nl.nbroers.reageren.ui.*
import org.json.JSONObject
import java.time.LocalDate

/** Everything the screens show. */
data class AppData(
    val now: Long, val store: Store.State = Store.State(), val events: List<Afspraak> = emptyList(), val calendar: Boolean = true,
    val weather: Weer? = null, val checkins: Int? = null, val update: String? = null, val version: String = "", val crash: String? = null,
    val phone: Phone.State = Phone.State(), val shop: Shop.State = Shop.State(), val anime: AnimeState = AnimeState(),
) {
    val today: LocalDate get() = now.day()
    val shared: Shared? get() = store.shared
    val part: Part get() = dayPart(now, weather?.zonOp, weather?.zonOnder)
    val pay: PaySummary? by lazy { shared?.wage?.let { paySummary(events, it, now) } }
}

/** What the screens can do outside themselves. MainActivity has the real one, the tests a made-up one. */
interface Actions {
    fun change(c: Change)
    fun canvas(id: String, done: Boolean)
    fun askCalendar()
    /** Android's own pages: the switch for phone use, and everything about this app. */
    fun phoneSwitch()
    fun appInfo()
    suspend fun hasGuests(e: Afspraak): Boolean
    suspend fun move(e: Afspraak, to: LocalDate): Boolean
    suspend fun delete(e: Afspraak): Boolean
    /** An error to show, or null when it worked. */
    suspend fun link(passphrase: String): String?
    fun unlink()
    fun checkUpdate()
    fun installUpdate()
    fun clearCrash()
    suspend fun saveCheckin(values: Map<String, Int>, note: String, prompt: Long?): Sent
    suspend fun aggregate(group: String): Store.Group?
    /** Asks for the calendar if needed. false = not allowed. */
    suspend fun mayChange(): Boolean
    val shop: ShopActions
    val anime: AnimeActions
}
/** LATER: waits for a connection. LINK: waits until the phone is linked again. */
enum class Sent { YES, LATER, LINK }

/** The tabs of every space (see Spaces.kt), and the pages behind them. */
enum class Screen { TODAY, PLANNER, DATA, SHOP, STOCK, MONEY, ANIME_WEEK, ANIME_LIST, ANIME_SEASON, ANIME_MORE, ANIME_SHOW, PAY, SETTINGS }

/** Where a link from a notification or the widget goes. */
sealed interface Link {
    data object Today : Link
    data object Add : Link
    /** [prompt]: when the notification was sent, in ms */
    data class Checkin(val prompt: Long?) : Link
    /** [todo]: which to-do to show, null = just the shop */
    data class Vinted(val todo: String?) : Link
}
fun parseLink(uri: String, now: Long): Link? {
    val where = uri.removePrefix("dashboard://").takeIf { it != uri }?.trimEnd('/') ?: return null
    return when {
        where == "today" -> Link.Today
        where == "add" -> Link.Add
        where == "checkin" || where.startsWith("checkin-") -> Link.Checkin(where.substringAfter("-", "").toLongOrNull()?.takeIf { it in 1..now / 1000 }?.let { it * 1000 })
        where == "vinted" -> Link.Vinted(null)
        where.startsWith("vinted/") -> Link.Vinted(runCatching { java.net.URLDecoder.decode(where.removePrefix("vinted/"), "UTF-8") }.getOrNull()?.takeIf { it.isNotBlank() })
        else -> null
    }
}

/** Where you are in the app. Lives as long as the app is open, also when the screen turns. */
class AppState(today: LocalDate, start: Space = SPACES.first(), private val remember: (Space) -> Unit = {}) {
    var space by mutableStateOf(start); private set
    var screen by mutableStateOf(start.home); private set
    /** The tab that a page behind it goes back to. */
    var from by mutableStateOf(start.home); private set
    /** The list with the spaces is open. */
    var switching by mutableStateOf(false)
    /** Which part of Settings you see. */
    var section by mutableStateOf(start)
    val shop = ShopUi()
    val anime = AnimeUi(today)
    var draft by mutableStateOf("")
    var message by mutableStateOf(""); private set
    var undo by mutableStateOf<(() -> Unit)?>(null); private set
    var day by mutableStateOf(today)
    var month by mutableStateOf(false)
    var laterOpen by mutableStateOf<Boolean?>(null)
    var open by mutableStateOf<PlanItem?>(null)
    /** Ticked here just now, so it stays visible to untick. */
    var kept by mutableStateOf(emptySet<String>())
    var checkin by mutableStateOf(false)
    var prompt: Long? = null
    /** The widget's New task: the keyboard opens at once. */
    var typing by mutableStateOf(false)
    val data = DataState()
    /** A deleted appointment: gone from the screen, really deleted after 6 seconds. */
    var hidden by mutableStateOf<String?>(null); private set
    private var pending: (() -> Unit)? = null

    fun go(to: Screen) {
        finish()
        if (spaceOf(screen) != null) from = screen
        if (to == Screen.SETTINGS) section = space
        spaceOf(to)?.let { if (it != space) { space = it; remember(it) } }
        screen = to; draft = ""; switching = false; shop.flow = null; shop.item = null; shop.focus = null; say("")
    }
    fun back() {
        if (screen == Screen.ANIME_SHOW && anime.shows.size > 1) { anime.shows = anime.shows.dropLast(1); return }
        go(if (spaceOf(screen) == null) from else space.home)
    }
    /** The page of one anime; another one opened from there goes on top. */
    fun openAnime(id: Int) {
        if (screen != Screen.ANIME_SHOW) { go(Screen.ANIME_SHOW); anime.shows = listOf(id) } else anime.shows = anime.shows.filter { it != id } + id
    }
    fun say(text: String, undo: (() -> Unit)? = null) { message = text; this.undo = undo }
    fun deleteLater(key: String, run: () -> Unit) {
        finish()
        hidden = key; pending = run
        say("Deleted.") { hidden = null; pending = null }
    }
    /** Do now what was still waiting for Undo. */
    fun finish() { pending?.let { pending = null; undo = null; it() } }
    fun shown() { hidden = null }
}

@Composable
fun DashboardApp(data: AppData, state: AppState, act: Actions, scope: CoroutineScope = rememberCoroutineScope()) {
    val evening = data.part == Part.EVENING
    // A new day while the app is open: the planner moves along if it stood on today
    var known by remember { mutableStateOf(data.today) }
    LaunchedEffect(data.today) { if (state.day == known) state.day = data.today; known = data.today }
    // The line of the shop is fresh when you look at it
    LaunchedEffect(state.space, state.switching) { if (state.switching || state.space.id == "vinted") act.shop.refresh() }
    LaunchedEffect(state.space, state.switching) { if (state.switching || state.space.id == "anime") act.anime.sync() }
    LaunchedEffect(state.space, data.store.linked) { if (state.space.id == "vinted" && data.store.linked) act.shop.askNotifyOnce() }
    LaunchedEffect(state.message) { if (state.message.isNotEmpty()) { delay(6000); state.finish(); state.say("") } }
    BackHandler(state.screen != state.space.home) { state.back() }
    val shown = if (state.hidden == null) data else data.copy(events = data.events.filter { PlanItem(it, null).key != state.hidden })
    PaintedTheme(evening) {
        val flow = state.shop.flow
        if (flow != null) ShootFlow(flow, data, state, act, scope)
        else Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    key(state.screen) {
                        when (val screen = state.screen) {
                            Screen.PAY -> PayScreen(shown) { state.back() }
                            Screen.SETTINGS -> SettingsScreen(shown, state, act)
                            Screen.ANIME_SHOW -> AnimeShowScreen(shown, state, act)
                            else -> state.space.tabs.first { it.screen == screen }.content(shown, state, act)
                        }
                    }
                }
                DockArea {
                    if (state.message.isNotEmpty() && state.draft.isBlank()) MessageBar(state)
                    if (data.shared != null && (state.screen == Screen.TODAY || state.screen == Screen.PLANNER)) AddTask(data, state, act)
                    val tabs = state.space.tabs
                    val on = if (spaceOf(state.screen) != null) state.screen else state.from
                    Dock(tabs.map { it.name to it.icon }, tabs.indexOfFirst { it.screen == on }) { state.go(tabs[it].screen) }
                }
            }
            state.open?.let { item -> BackHandler { state.open = null }; AppointmentSheet(item, data, state, act, scope) }
            state.shop.item?.let { id -> data.shop.shop?.items?.firstOrNull { it.id == id } }?.let { item -> BackHandler { state.shop.item = null }; ItemSheet(item, data, state, act) }
            state.anime.picker?.let { BackHandler { state.anime.picker = null }; PickerSheet(it, state) }
            if (state.checkin) { BackHandler { state.checkin = false }; CheckinSheet(state, act, scope) }
            if (state.switching) { BackHandler { state.switching = false }; Switcher(data, state) }
        }
    }
}

/** What just happened, with Undo. On every screen, also when nothing is linked. */
@Composable
private fun MessageBar(state: AppState) {
    val p = LocalPaint.current
    Row(Modifier.padding(start = 2.dp, bottom = 4.dp).heightIn(min = 44.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Txt(state.message, Modifier.weight(1f, false), color = p.onDock)
        state.undo?.let { u -> TextButton("Undo", color = p.onDock, bold = true) { state.say(""); u() } }
    }
}

/** The field above the bar: shows what it understood while you type. */
@Composable
private fun AddTask(data: AppData, state: AppState, act: Actions) {
    val p = LocalPaint.current
    val keyboard = LocalSoftwareKeyboardController.current
    val day = if (state.screen == Screen.PLANNER) state.day else data.today
    val task = remember(state.draft, day, data.today) { if (state.draft.isBlank()) null else newTask(parseWords(state.draft, data.today), day) }
    val offline = data.store.offline
    fun add() {
        val t = task?.takeIf { it.optString("text").isNotBlank() } ?: return
        act.change(Change.Add(t))
        state.draft = ""
        keyboard?.hide()
        val due = dueDay(t)
        if (due != null && due > data.today) state.laterOpen = true
        if (state.screen == Screen.PLANNER && due != null) state.day = due
        state.say(if (offline) "Added. It's sent when you're online again." else "Added. It is on your dashboard too.") { act.change(Change.Remove(t.optString("id"))) }
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(state.typing) { if (state.typing) { focus.requestFocus(); keyboard?.show(); state.typing = false } }
    if (task != null) {
        Column(Modifier.padding(start = 2.dp, end = 2.dp, bottom = 10.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
            Txt(task.optString("text").ifBlank { "Give it a name" }, bold = true, color = p.onDock, maxLines = 2)
            Txt(whenWords(task, data.today), color = p.onDock)
        }
    }
    Row(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        PaintField(state.draft, { state.draft = it; if (it.isNotEmpty()) { state.finish(); state.say("") } },
            if (state.screen == Screen.PLANNER && day != data.today) "New for ${longDay(day)}" else "New task, like: dentist Tuesday 14:00", "New task", Modifier.weight(1f).focusRequester(focus), onDone = ::add)
        PaintButton("Add", main = true, height = 47.dp, size = 16f, padding = 18.dp, onClick = ::add)
    }
}

/** "Tuesday 22 December at 14:00, 30 min, every week" */
fun whenWords(t: JSONObject, today: LocalDate): String {
    val due = dueDay(t) ?: return "no date"
    return listOfNotNull(dayWords(due, today) + (taskTime(t)?.let { " at $it" } ?: ""), t.optInt("dur").takeIf { it > 0 }?.let { if (it < 60) "$it min" else hoursText(it) }, repeatText(t.optJSONObject("rep")),
        t.optString("en").takeIf { it.isNotEmpty() }?.let { if (it == "med") "medium energy" else "$it energy" }).joinToString(", ")
}
