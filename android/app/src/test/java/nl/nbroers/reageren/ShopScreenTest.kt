package nl.nbroers.reageren

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

abstract class ShopBase : AppTest() {
    init { data = ShopSample.data() }
    @Before fun noDrafts() { File(rule.activity.filesDir, "shoot").deleteRecursively() }
    fun sent() = act.log.filter { it != "ask notifications" }
    fun evening(shop: Shop.State = ShopSample.shop()) = ShopSample.data(shop, "2026-12-18T22:10")
}

class SpaceTest : ShopBase() {
    @Test fun switching() {
        show(); assertFalse("one bar at a time", sees("Stock")); tapDock("Dashboard, change space"); snap("switcher")
        assertTrue(sees("Next: Appie, 17:00 to 21:30")); assertTrue(sees("1 to ship")); assertTrue("fresh numbers", act.shop.refreshed > 0)
        tapDock("Vinted, 1 to ship"); assertEquals(Screen.SHOP, state.screen); assertFalse(state.switching)
        listOf("Home", "Stock", "Money").forEach { assertTrue(it, sees(it)) }; listOf("Planner", "New task").forEach { assertFalse(it, sees(it)) }
        rule.onAllNodesWithContentDescription("New task").assertCountEquals(0)
        rule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).assertCountEquals(3)
        tapDock("Vinted, change space"); snap("switcher-vinted"); tapDock("Dashboard, Next: Appie, 17:00 to 21:30"); assertEquals(Screen.TODAY, state.screen); assertTrue(sees("Planner"))
    }
    @Test fun switcherInTheEvening() { show(d = evening()); tapDock("Dashboard, change space"); snap("switcher-evening") }
    @Test fun choosingWhereYouAreJustCloses() { show(go = Screen.PLANNER); tapDock("Dashboard, change space"); tapDock("Dashboard, Next: Appie, 17:00 to 21:30"); assertFalse(state.switching); assertEquals(Screen.PLANNER, state.screen) }
    @Test fun onEveryMainPage() { show(); SPACES.flatMap { s -> s.tabs.map { s to it } }.forEach { (s, t) -> rule.runOnUiThread { state.go(t.screen) }; rule.waitForIdle(); rule.onNodeWithContentDescription("${s.name}, change space").assertIsDisplayed(); assertEquals(s, state.space) } }
    @Test fun statusWhenThereIsNothing() {
        show(d = AppData(at("2026-12-18T15:10"), calendar = false)); tapDock("Dashboard, change space"); assertTrue(sees("Your calendar is off")); assertTrue(sees("Not linked yet")); snap("switcher-notlinked")
        rule.runOnUiThread { data = Sample.data() }; rule.waitForIdle(); assertTrue(sees("Nothing from the PC yet"))
    }
    @Test fun remembersTheSpace() {
        val kept = mutableListOf<String>(); val s = AppState(d("2026-12-18"), spaceNamed("vinted")) { kept += it.id }
        assertEquals(Screen.SHOP, s.screen); s.go(Screen.STOCK); s.go(Screen.SETTINGS); assertTrue(kept.isEmpty()); assertEquals("vinted", s.section.id); s.back(); assertEquals(Screen.STOCK, s.screen); s.back(); assertEquals(Screen.SHOP, s.screen)
        s.go(Screen.TODAY); assertEquals(listOf("dashboard"), kept); assertEquals("dashboard", spaceNamed("gone").id); assertEquals("dashboard", spaceNamed(null).id)
    }
    @Test fun backInVintedGoesHome() { state.go(Screen.MONEY); show(); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertEquals(Screen.SHOP, state.screen) }
}

class ShopHomeTest : ShopBase() {
    @Test fun day() { show("vinted-home", go = Screen.SHOP); listOf("One parcel to send.", "Shop is open", "PC online", "€ 53.50", "€ 36.55", "by Monday 21 December, Grey hoodie", "Answered 1 buyer").forEach { assertTrue(it, sees(it)) } }
    @Test fun eveningAndPcOff() { show("vinted-home-evening", evening(), Screen.SHOP); assertTrue(sees("PC off, seen 7 hours ago")) }
    @Test fun buttonsOfAToDo() {
        show(go = Screen.SHOP); tap("Shipped"); assertTrue(sees("Marked as shipped.")); tap("Approve"); tap("No"); tap("View")
        assertEquals(listOf("todo done=true id=t1", "todo decision=approved id=t2", "todo decision=rejected id=t2", "open https://www.vinted.nl/items/x"), sent())
        tap("Open camera"); assertEquals("i2", (state.shop.flow as Flow.Pick).reshootFor)
    }
    @Test fun aSecondTapDoesNotSendTwice() {
        act.shop.gate = CompletableDeferred(); show(go = Screen.SHOP); tap("Shipped"); assertFalse(sees("Shipped")); assertTrue(sees("Sent. The PC still has to pick it up.")); tap("Start run"); rule.onNodeWithText("Run asked").assertIsNotEnabled()
        act.shop.gate!!.complete(Unit); rule.waitForIdle(); assertEquals(2, sent().size); assertTrue(sees("Asked for a run. The PC starts it within a minute."))
    }
    @Test fun waitingForThePc() {
        show("vinted-home-waiting", ShopSample.data(ShopSample.shop("""{"type":"todo","id":"t1"}""", """{"type":"run"}""", """{"type":"price","item":"i2","to":10}""")), Screen.SHOP)
        assertTrue(sees("Waiting for the PC: a to-do, a run, a new price.")); assertFalse(sees("Shipped")); rule.onNodeWithText("Run asked").assertIsNotEnabled()
    }
    @Test fun notSent() { act.shop.error = "Not sent, there's no connection. Try it again."; show(go = Screen.SHOP); tap("Shipped"); assertTrue(sees("Not sent, there's no connection.")); assertTrue(sees("Shipped")) }
    @Test fun activityAndDone() { show(go = Screen.SHOP); assertFalse(sees("number 1")); tap("Show 4 more"); assertTrue(sees("number 1")); assertTrue(sees("You: Listed the flannel shirt")); tap("Open on Vinted"); assertEquals("open https://www.vinted.nl/items/i1", sent().last()); assertFalse(sees("Ship the wool scarf")) }
    @Test fun doneFolds() { show(go = Screen.SHOP); rule.onNode(hasText("Done") and hasStateDescription("Closed")).performScrollTo().performClick(); rule.waitForIdle(); assertTrue(sees("Ship the wool scarf")) }
    @Test fun nothingToDo() { show("vinted-home-quiet", ShopSample.data(ShopSample.shop(raw = ShopSample.raw(emptyList(), paused = true))), Screen.SHOP); assertTrue(sees("The shop is paused.")); assertTrue(sees("Nothing now.")) }
    @Test fun notLinked() { show("vinted-notlinked", AppData(at("2026-12-18T15:10")), Screen.SHOP); tap("Link"); assertEquals(Screen.SETTINGS, state.screen); assertTrue(sees("Type the passphrase")) }
    @Test fun offline() { show("vinted-offline", ShopSample.data(ShopSample.shop().copy(offline = true)), Screen.SHOP); assertTrue(sees("This is how the shop was 1 min ago.")); assertTrue(sees("Shop is open")) }
    @Test fun nothingYet() { show(d = ShopSample.data(Shop.State()), go = Screen.STOCK); assertTrue(sees("Nothing from the PC yet")) }
    @Test fun fromANotification() { state.go(Screen.SHOP); state.shop.focus = "t3"; show("vinted-focus"); val b = rule.onNodeWithText("Open camera").getUnclippedBoundsInRoot(); val bar = rule.onNodeWithText("Stock").getUnclippedBoundsInRoot(); assertTrue("its buttons are above the bar: $b, $bar", b.bottom < bar.top) }
    @Test fun goodNames() { show(go = Screen.SHOP); listOf(Screen.SHOP, Screen.STOCK, Screen.MONEY).forEach { s -> rule.runOnUiThread { state.go(s) }; rule.waitForIdle(); rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n -> val c = n.config; assertTrue("a button without a name", c.contains(SemanticsProperties.Text) || c.contains(SemanticsProperties.ContentDescription) || c.contains(SemanticsProperties.EditableText)) } } }
}

class StockTest : ShopBase() {
    @Test fun filters() { show("vinted-stock", go = Screen.STOCK); assertTrue(sees("4 items for sale.")); assertTrue(sees("€ 19.50 from the next run")); assertFalse(sees("Grey hoodie")); tap("Sold 1"); assertTrue(sees("Grey hoodie")); assertTrue(sees("€ 12.50")); tap("Inbox 0"); assertTrue(sees("Nothing here.")); tap("All 7"); snap("vinted-stock-all"); assertTrue(sees("shipped, 60 views, 4 likes")) }
    @Test fun inTheEvening() = show("vinted-stock-evening", evening(), Screen.STOCK)
    @Test fun newPrice() {
        show(go = Screen.STOCK); tap("Straight jeans"); snap("vinted-price"); rule.onNodeWithText("Set price").assertIsNotEnabled()
        rule.onNodeWithContentDescription("New price").performTextInput("abc10,50"); tap("Set price")
        assertEquals("price item=i2 to=10.5", sent().single()); assertNull(state.shop.item); assertTrue(sees("New price for Straight jeans sent."))
    }
    @Test fun openOnVinted() { show(go = Screen.STOCK); tap("Sold 1"); tap("Grey hoodie"); assertFalse("sold is sold", sees("Set price")); tap("Open on Vinted"); assertEquals("open https://www.vinted.nl/items/i1", sent().single()); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle(); assertNull(state.shop.item); assertEquals(Screen.STOCK, state.screen) }
}

class ShopMoneyTest : ShopBase() {
    @Test fun numbers() { show("vinted-money", go = Screen.MONEY); listOf("€ 36.55 profit so far.", "68% of sales", "Best sellers", "Packing bags", "2 December", "Cost € 10").forEach { assertTrue(it, sees(it)) }; rule.onNodeWithContentDescription("Week of 14 December: € 12.50").assertExists() }
    @Test fun nothingSold() { show("vinted-money-empty", ShopSample.data(ShopSample.shop(raw = org.json.JSONObject("""{"at":"2026-12-18T15:09:00"}"""))), Screen.MONEY); assertTrue(sees("Your first sale shows up here.")); assertTrue(sees("No costs yet.")) }
}

class ShopSettingsTest : ShopBase() {
    @Test fun gearOpensThePartOfTheSpace() {
        show(go = Screen.SHOP); tap("Settings"); snap("settings-vinted"); assertTrue(sees("Notes to Claude")); assertFalse(sees("Phone use")); assertTrue(sees("€ 22 to € 19.50"))
        tap("Dashboard"); assertTrue(sees("Phone use")); assertTrue(sees("Version 1.0.0")); assertFalse(sees("Notes to Claude")); tap("Back"); assertEquals(Screen.SHOP, state.screen)
        rule.runOnUiThread { state.go(Screen.TODAY) }; tap("Settings"); assertTrue(sees("Phone use"))
    }
    @Test fun steering() {
        show(go = Screen.SHOP); tap("Settings"); tap("Pause the shop"); tap("Sonnet"); rule.onNodeWithContentDescription("Note to Claude").performScrollTo().performTextInput("Smile"); tap("Send note"); tap("Change in Android")
        assertEquals(listOf("pause paused=true", "model model=sonnet", "note text=Smile", "notifications"), sent()); assertEquals("", state.shop.note)
    }
    @Test fun aNoteThatFailsStays() { act.shop.error = "Not sent, there's no connection."; show(go = Screen.SHOP); tap("Settings"); rule.onNodeWithContentDescription("Note to Claude").performScrollTo().performTextInput("Smile"); tap("Send note"); assertEquals("Smile", state.shop.note); assertTrue(sees("Not sent")) }
    @Test fun pausedAndWaiting() { act.shop.notify = false; show("settings-vinted-evening", evening(ShopSample.shop("""{"type":"model","model":"haiku"}""", raw = ShopSample.raw(paused = true))), Screen.SHOP); tap("Settings"); snap("settings-vinted-evening"); assertTrue(sees("Open the shop")); assertTrue(sees("Always Haiku, the cheapest.")); assertTrue(sees("They're off.")) }
    @Test fun notLinked() { show(d = AppData(at("2026-12-18T15:10")), go = Screen.SHOP); tap("Settings"); assertTrue(sees("Type the passphrase")); assertFalse(sees("Pause")) }
}

class ShootTest : ShopBase() {
    private var sharp = true
    private fun open(allowed: Boolean = true) {
        shadowOf(rule.activity.application).run { if (allowed) grantPermissions(android.Manifest.permission.CAMERA) else denyPermissions(android.Manifest.permission.CAMERA) }
        state.go(Screen.SHOP); rule.setContent { CompositionLocalProvider(LocalCamera provides { FakeCamera { sharp } }) { DashboardApp(data, state, act) } }
    }
    private fun shoot(times: Int = 1) = repeat(times) { val before = draft().shots.size + version(); tapDock("Take the photo"); rule.waitUntil(8000) { state.shop.flow !is Flow.Shoot || rule.onAllNodes(hasContentDescription("Take the photo") and isEnabled()).fetchSemanticsNodes().isNotEmpty() && draft().shots.size + version() != before } }
    /** The page's Back: one of the photos is called Back too. */
    private fun leave() { rule.onAllNodes(hasText("Back") and hasClickAction())[0].performClick(); rule.waitForIdle() }
    private fun draft() = when (val f = state.shop.flow) { is Flow.Shoot -> f.draft; is Flow.Review -> f.draft; else -> error("no draft") }
    private fun version() = draft().dir.listFiles()?.maxOfOrNull { it.nameWithoutExtension.toIntOrNull() ?: 0 } ?: 0

    @Test fun fromCameraToPc() {
        open(); tap("Shoot item"); snap("shoot-kind"); tap("Trousers"); snap("shoot-camera"); assertTrue(sees("Shot 1 of 6: Front")); assertTrue(sees("Hold it flat"))
        shoot(2); assertTrue(sees("Shot 3 of 6")); assertFalse("a label isn't shot from above", sees("Hold it flat")); snap("shoot-closeup")
        sharp = false; shoot(); assertTrue(sees("This one looks blurry.")); snap("shoot-blurry"); sharp = true; shoot(); shoot(2)
        assertTrue("only the shot you may skip is left", sees("Shot 6 of 6")); tapDock("Done"); assertTrue(state.shop.flow is Flow.Review); snap("shoot-review")
        assertEquals(listOf("Front", "Back", "Brand label", "Size label", "Detail"), draft().shots.map { it.label })
        tap("Photo 2, Back"); snap("shoot-chosen"); tap("Make cover"); tap("Photo 3, Brand label"); tap("Delete")
        rule.onNodeWithContentDescription("Size").performScrollTo().performTextInput("W32"); rule.onNodeWithContentDescription("Lowest price").performTextInput("€ 9,50"); rule.onNodeWithContentDescription("Notes").performScrollTo().performTextInput("Worn twice")
        assertEquals("kept at once", "W32", Draft.load(draft().dir)!!.size)
        tapDock("Send 4 photos to the PC"); assertEquals("photos Back|Front|Size label|Detail W32 9,50 Worn twice", sent().single()); assertNull(state.shop.flow); assertTrue(sees("Photos sent.")); assertFalse(sees("Not sent yet"))
    }
    @Test fun failedSendStays() {
        open(); val d = ShopSample.draft("Front", "Back", "Detail"); rule.runOnUiThread { state.shop.flow = Flow.Review(d) }; act.shop.error = "Not sent (offline). The photos stay on this phone, so try it again."
        rule.waitForIdle(); snap("shoot-review-faults"); tapDock("Send 3 photos to the PC"); assertTrue(sees("Not sent (offline).")); snap("shoot-notsent"); leave(); assertTrue(sees("Not sent yet")); snap("vinted-drafts"); tap("Look at them and send"); assertEquals(3, draft().shots.size)
    }
    @Test fun sendingInTheBackground() {
        open(); val d = ShopSample.draft("Front", "Back"); act.shop.gate = CompletableDeferred(); rule.runOnUiThread { state.shop.flow = Flow.Review(d) }; tapDock("Send 2 photos to the PC"); assertTrue(sees("Sending 1 of 2")); rule.onNodeWithText("More photos").assertIsNotEnabled()
        leave(); assertTrue(sees("Sending 1 of 2")); act.shop.gate!!.complete(Unit); rule.waitForIdle(); assertTrue(sees("Photos sent.")); assertEquals(1, sent().size)
    }
    @Test fun leavingWithoutPhotosLeavesNothing() { open(); tap("Shoot item"); tap("Shoes"); val dir = draft().dir; assertTrue(sees("Shot 1 of 7")); tapDock("Skip"); assertTrue(sees("Shot 2 of 7")); tapDock("Close"); assertNull(state.shop.flow); assertFalse(dir.exists()) }
    @Test fun cameraNotAllowed() { open(false); assertFalse("only asks at the camera", state.shop.flow is Flow.Shoot); tap("Shoot item"); tap("Top"); assertTrue(sees("Taking photos needs the camera.")); snap("shoot-notallowed"); rule.onNodeWithContentDescription("Take the photo").assertIsNotEnabled() }
    @Test fun aNotificationClosesTheCamera() { open(); tap("Shoot item"); rule.runOnUiThread { state.go(Screen.TODAY) }; rule.waitForIdle(); assertNull(state.shop.flow); assertTrue(sees("Planner")) }
}

/** Everything on one long picture. */
@Config(sdk = [34], qualifiers = "w412dp-h2300dp-xxhdpi")
class ShopTall : ShopBase() {
    @Test fun home() = show("vinted-home-tall", go = Screen.SHOP)
    @Test fun money() = show("vinted-money-tall", go = Screen.MONEY)
    @Test fun moneyEvening() = show("vinted-money-evening", evening(), Screen.MONEY)
    @Test fun settings() { show(go = Screen.SHOP); tap("Settings"); snap("settings-vinted-tall") }
}

@Config(sdk = [34], qualifiers = "w360dp-h740dp-xhdpi", fontScale = 1.5f)
class ShopLarge : ShopBase() {
    @Test fun home() = show("large-vinted", go = Screen.SHOP)
    @Test fun stock() = show("large-vinted-stock", go = Screen.STOCK)
    @Test fun money() = show("large-vinted-money", go = Screen.MONEY)
    @Test fun switcher() { show(); tapDock("Dashboard, change space"); snap("large-switcher") }
    @Test fun settings() { show(go = Screen.SHOP); tap("Settings"); snap("large-settings-vinted") }
}
