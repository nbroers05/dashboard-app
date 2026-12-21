package nl.nbroers.reageren

import androidx.compose.ui.test.*
import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.math.sin

/** Made-up measurements for every file of the archive. [checkins]: how many were filled in. */
fun madeUpFiles(checkins: Int, without: Set<String> = emptySet()): Map<String, JSONObject> {
    val end = LocalDate.of(2026, 12, 17)
    val files = MEASURES.filter { !it.monthly && it.id != "ah" }.groupBy { it.source }.mapValues { (_, list) ->
        JSONObject().put("daily", JSONObject().apply {
            list.forEachIndexed { k, m ->
                put(m.key, JSONObject().apply {
                    if (m.id !in without) (0L..349L).forEach { n ->
                        val wave = 1 + 0.3 * sin(n * 1.7 + k) + 0.1 * sin(n * 0.05)
                        val base = when { m.range != null -> m.range!!.second.toDouble(); m.id == "steps" -> 7700.0; m.id == "sleep" -> 7.1; m.format == Fmt.HOURS -> 3.0 + k % 4; m.format == Fmt.PERCENT -> 60.0; else -> 1.0 + k * 2 }
                        val v = if (m.range != null) base + (wave - 1) * (m.range!!.third - m.range!!.first) else base * wave
                        put(end.minusDays(n).toString(), if (m.id == "checkins") (if (n < checkins) 1 else 0) else if (m.sum && m.format == Fmt.WHOLE) v.toInt() else v / m.scale)
                    }
                })
            }
        })
    }.toMutableMap()
    fun top(vararg names: String) = JSONArray(names.mapIndexed { i, n -> JSONArray(listOf(n, 100 - i)) })
    files.getValue("computer").put("monthly", JSONObject().put("2026-12", JSONObject().put("apps", top("Firefox", "Claude", "Steam")).put("ff_sites", top("letterboxd.com", "youtube.com", "canvas.eur.nl")).put("notif_apps", top("WhatsApp", "Vinted", "Gmail"))))
    files["money"] = JSONObject().put("monthly", JSONObject().apply { (1..10).forEach { put("2026-%02d".format(it), JSONObject().put("in", 700 + it * 20).put("out", 600 + it * 15).put("cats", JSONObject().put("Boodschappen", JSONArray(listOf(0, 140 + it))))) } })
    return files
}

abstract class DataBase : AppTest() {
    init { act.groups = madeUpFiles(130) }
    fun open(name: String? = null, d: AppData = data) = show(name, d, Screen.DATA)
}

class DataTest : DataBase() {
    @Test fun week() { open("data-week"); assertTrue(sees("You slept")); assertTrue(sees("7 days before")) }
    @Test fun monthInTheEvening() { state.data.span = Span.MONTH; state.data.metric = "steps"; open("data-month", Sample.data("2026-12-18T22:10", true)) }
    @Test fun lastUse() { state.data.metric = "phoneLast"; state.data.open = setOf("computer"); open("data-phonelast"); assertTrue(sees("Pickups")) }
    @Test fun estimatedSleep() {
        act.groups.getValue("body").getJSONObject("daily").put("sleep_estimated", JSONObject().put("2026-12-16", 1)); open("data-estimated")
        assertTrue(sees("a night, estimated")); assertTrue(sees("You slept about")); assertTrue(sees("the time that you left your phone and PC alone"))
    }
    @Test fun phoneUseIsOff() {
        act.groups = madeUpFiles(130, setOf("sleep", "phone", "pickups", "phoneLast")); state.data.metric = "phone"; open("data-phoneoff", data.copy(phone = Phone.State(false)))
        assertTrue(sees("Turn on phone use in Settings")); tap("Open Settings"); assertEquals(Screen.SETTINGS, state.screen)
    }
    @Test fun phoneUseJustStarted() { act.groups = madeUpFiles(130, setOf("phone")); state.data.metric = "phone"; open(d = data.copy(phone = Phone.State(true))); assertTrue(sees("within a few hours")) }
    @Test fun dots() { state.data.metric = "mood"; open("data-mood") }
    @Test fun year() { state.data.metric = "steps"; open(); tap("2026"); snap("data-year"); assertTrue(sees("Highest in")) }
    @Test fun tapABar() {
        open(); rule.onNode(hasContentDescription("Wednesday 16 December", substring = true)).performClick(); snap("data-bar")
        assertTrue(sees("Sleep, Wednesday 16 December")); assertTrue(sees("Tap it again"))
        rule.onNode(hasContentDescription("Wednesday 16 December", substring = true)).performClick(); assertFalse(sees("Tap it again"))
    }
    @Test fun allNumbers() { open(); assertFalse(sees("Friday 11 December")); tap("Show all the numbers"); assertTrue(sees("Friday 11 December")); tap("Hide the numbers"); assertFalse(sees("Friday 11 December")) }
    @Test fun money() { open(); tap("Money"); tap("Money out"); assertTrue(sees("this year")); assertTrue(sees("Nothing newer than 31 October.")); rule.onNodeWithText("7 days").assertIsNotEnabled(); snap("data-money") }
    @Test fun ahHours() { open(); tap("AH hours"); snap("data-ah"); assertTrue(sees("Pay period to 3 Jan")); tap("Your pay: € 1,506 gross"); assertEquals(Screen.PAY, state.screen); tap("Back"); assertEquals(Screen.DATA, state.screen) }
    @Test fun closedBelow120() { act.groups = madeUpFiles(119); open(); assertTrue(sees("After 120 check-ins")); tap("Mood"); assertTrue(sees("You have 119.")); assertFalse(sees("Show all the numbers")); snap("data-closed"); tap("Check-ins"); assertTrue(sees("Check-ins filled in")) }
    @Test fun skipsWhatHasNoData() { act.groups = madeUpFiles(130, setOf("sleep", "phone")); open("data-nosleep"); assertTrue(sees("You walked")); assertTrue(sees("No data yet")); tap("Sleep"); assertTrue(sees("Turn on phone use in Settings")) }
    @Test fun expired() { open("data-expired", data.copy(store = data.store.copy(archiveExpired = true))); assertTrue("what is here stays", sees("You slept")); assertTrue(sees("Link your dashboard again")); tap("Link"); assertEquals(Screen.SETTINGS, state.screen); assertTrue("a place to type it", sees("Type the passphrase")) }
    @Test fun notHereYet() { act.groups = emptyMap(); state.data.metric = "steps"; open("data-offline"); assertTrue(sees("It comes when you're online.")) }
    @Test fun notLinked() { open(d = AppData(at("2026-12-18T15:10"))); assertTrue(sees("Not linked")) }
    @Test fun everythingOpens() { open(); GROUPS.forEach { rule.onNode(hasText(it.second) and hasStateDescription("Closed")).performScrollTo().performClick() }; rule.waitForIdle(); MEASURES.forEach { assertTrue(it.name, sees(it.name)) } }
}

@Config(sdk = [34], qualifiers = "w412dp-h2500dp-xxhdpi")
class DataTall : DataBase() {
    @Test fun all() { state.data.open = setOf("work", "computer"); open("data-tall") }
}

/** Large letters, as some people set their phone. */
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.5f)
class LargeLetters : DataBase() {
    @Test fun today() = show("large-today")
    @Test fun planner() = show("large-planner", go = Screen.PLANNER)
    @Test fun pay() = show("large-pay", go = Screen.PAY)
    @Test fun figures() = open("large-data")
}
