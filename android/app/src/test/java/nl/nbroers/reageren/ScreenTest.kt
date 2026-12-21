package nl.nbroers.reageren

import androidx.compose.runtime.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import nl.nbroers.reageren.logic.Change
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Uses the screens like a person: tap, type, look. Every step that matters is also saved as a picture. */
abstract class AppTest : Shots() {
    val act = FakeActions()
    val state = AppState(d("2026-12-18"))
    var data by mutableStateOf(Sample.data())
    fun show(name: String? = null, d: AppData = data, go: Screen = Screen.TODAY) {
        data = d; if (go != Screen.TODAY) state.go(go)
        rule.setContent { DashboardApp(data, state, act) }
        name?.let { snap(it) }
    }
    fun tap(text: String) = rule.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction()).performScrollTo().performClick().also { rule.waitForIdle() }
    fun tapDock(text: String) = rule.onNode((hasText(text) or hasContentDescription(text)) and hasClickAction()).performClick().also { rule.waitForIdle() }
    fun sees(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    fun type(text: String) { rule.onNodeWithContentDescription("New task").performTextInput(text); rule.waitForIdle() }
}

class TodayTest : AppTest() {
    @Test fun day() { show("today-day"); assertTrue(sees("€ 1,506")); assertTrue(sees("Dry on the way there. Rain around 21:30.")) }
    @Test fun evening() { show("today-evening", Sample.data("2026-12-18T22:10", true)); assertTrue(sees("Nothing left for today.")) }
    @Test fun morning() = show("today-morning", Sample.data("2026-12-18T09:10"))
    @Test fun addTask() {
        show(); type("dentist Tuesday 14:00"); snap("today-typing")
        assertTrue(sees("Tuesday 22 December at 14:00"))
        tapDock("Add")
        assertEquals("""Dentist 2026-12-22 14:00""", (act.changes.single() as Change.Add).task.let { "${it.getString("text")} ${it.getString("due")} ${it.getString("time")}" })
        assertTrue(sees("Added. It is on your dashboard too.")); snap("today-added")
        tapDock("Undo"); assertTrue(act.changes.last() is Change.Remove); assertFalse(sees("Added."))
    }
    @Test fun emptyAddDoesNothing() { show(); tapDock("Add"); type("   "); tapDock("Add"); assertTrue(act.changes.isEmpty()) }
    @Test fun tick() { show(); tap("Post the parcel"); assertEquals("p" to true, (act.changes.single() as Change.Tick).let { it.id to it.done }); tap("Logbook week 7"); assertEquals(listOf("canvas c1 true"), act.log) }
    @Test fun laterFolds() { show(); assertFalse(sees("Laundry")); tap("Tomorrow and later"); assertTrue(sees("Laundry")); assertTrue(sees("Sunday 20 December")) }
    @Test fun notLinked() { show("today-notlinked", AppData(at("2026-12-18T15:10"), calendar = false)); assertFalse("nothing to add to", sees("Add")); tap("Allow"); assertEquals(listOf("calendar"), act.log); tap("Link"); assertEquals(Screen.SETTINGS, state.screen) }
    @Test fun offline() { show("today-offline", Sample.data().let { it.copy(store = it.store.copy(waiting = 2, offline = true), update = "1.1.0") }); assertTrue(sees("2 changes waiting for a connection.")); tap("Install"); assertEquals(listOf("install"), act.log) }
    @Test fun noPayday() { show(d = Sample.data().let { d -> d.copy(events = d.events.filter { it.titel != "Salary" }) }); assertTrue(sees("See your hours")); tap("See your hours"); assertTrue(sees("No pay day in your calendar")); snap("pay-nopayday") }
    @Test fun checkin() {
        show(); tap("Check-in"); snap("checkin")
        rule.onNodeWithText("Save check-in").assertIsNotEnabled()
        listOf("Mood 4", "Energy 2", "Focus 3").forEach { tap(it) }
        rule.onNodeWithText("Save check-in").assertIsNotEnabled()
        tap("Stress 1"); snap("checkin-filled"); tap("Save check-in")
        assertEquals(listOf("checkin {energy=2, focus=3, mood=4, stress=1}  null"), act.log); assertTrue(sees("Check-in saved."))
    }
    @Test fun checkinWithoutALink() {
        act.sent = Sent.LINK; show(); rule.runOnUiThread { state.checkin = true }; rule.waitForIdle()
        listOf("Mood 4", "Energy 2", "Focus 3", "Stress 1").forEach { tap(it) }; tap("Save check-in")
        assertTrue(sees("Link your dashboard again in Settings to send it."))
    }
    @Test fun goodNames() { show(); rule.onAllNodes(hasClickAction()).fetchSemanticsNodes().forEach { n ->
        val c = n.config; assertTrue("a button without a name", c.contains(SemanticsProperties.Text) || c.contains(SemanticsProperties.ContentDescription) || c.contains(SemanticsProperties.EditableText)) } }
}

class PlannerTest : AppTest() {
    @Test fun week() { show("planner-day", go = Screen.PLANNER); assertTrue(sees("Three things planned, from 10:15 to 21:30.")); assertTrue(sees("in 17 days")) }
    @Test fun evening() = show("planner-evening", Sample.data("2026-12-18T22:10", true), Screen.PLANNER)
    @Test fun month() { show(go = Screen.PLANNER); tap("Month"); rule.onNode(hasContentDescription("Sunday 20 December", substring = true)).performClick(); snap("planner-month"); assertTrue(sees("December 2026")); tap("Month forward"); assertTrue(sees("January 2027")) }
    @Test fun typedTaskLandsOnTheChosenDay() { show(go = Screen.PLANNER); rule.onNode(hasContentDescription("Saturday 19 December", substring = true)).performClick(); type("cake"); tapDock("Add"); assertEquals("2026-12-19", (act.changes.single() as Change.Add).task.getString("due")) }
    @Test fun moveAndUndo() {
        show(go = Screen.PLANNER); tap("Gym"); snap("planner-sheet")
        tap("Move to Sunday 20 December"); assertEquals(listOf("move Gym from 13:00 to 2026-12-20"), act.log); assertTrue(sees("Moved to Sunday 20 December."))
        tapDock("Undo"); assertEquals("move Gym from 13:00 to 2026-12-18", act.log.last())
    }
    @Test fun deleteWaitsForUndo() {
        rule.mainClock.autoAdvance = true
        show(go = Screen.PLANNER); tap("Gym"); rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Delete this appointment").performClick(); rule.mainClock.advanceTimeBy(1000)
        assertTrue(act.log.isEmpty()); assertFalse("gone from the screen", sees("13:00 to 14:15"))
        rule.onNodeWithText("Undo").performClick(); rule.mainClock.advanceTimeBy(8000)
        assertTrue(act.log.isEmpty()); assertTrue(sees("13:00 to 14:15"))
    }
    @Test fun deleteHappensAfterSixSeconds() { show(go = Screen.PLANNER); tap("Gym"); rule.mainClock.autoAdvance = false; rule.onNodeWithText("Delete this appointment").performClick(); rule.mainClock.advanceTimeBy(7000); assertEquals(listOf("delete Gym"), act.log) }
    @Test fun deleteHappensWhenYouLeave() { show(go = Screen.PLANNER); tap("Gym"); rule.mainClock.autoAdvance = false; rule.onNodeWithText("Delete this appointment").performClick(); rule.mainClock.advanceTimeBy(500); rule.runOnUiThread { state.finish() }; rule.mainClock.advanceTimeBy(500); assertEquals(listOf("delete Gym"), act.log) }
    @Test fun deleteWithoutALinkCanBeUndone() {
        show(d = data.copy(store = Store.State()), go = Screen.PLANNER); tap("Gym"); tap("Delete this appointment")
        assertTrue(sees("Deleted.")); snap("planner-notlinked"); tapDock("Undo"); assertTrue(sees("Gym")); rule.runOnUiThread { state.finish() }; assertTrue(act.log.isEmpty())
    }
    @Test fun deleteNotAllowed() { act.may = false; show(go = Screen.PLANNER); tap("Gym"); tap("Delete this appointment"); assertTrue(sees("That didn't work.")); assertTrue(sees("Gym")); assertTrue(act.log.isEmpty()) }
    @Test fun fixedOnes() { show(go = Screen.PLANNER); tap("Appie"); assertTrue(sees("This comes in by itself")); assertFalse(sees("Delete this")) }
    @Test fun busyDay() {
        val s = JSONObject(Sample.shared().raw.toString()); s.getJSONArray("todo").put(JSONObject("""{"id":"d","text":"Dentist","done":false,"due":"2026-12-18","time":"13:30","dur":30}"""))
        show("planner-busy", Sample.data().let { d -> d.copy(store = d.store.copy(shared = Shared(s)), events = d.events + ev("Birthday", "2026-12-18", "2026-12-19", allDay = true) + Sample.own("Phone call", "2026-12-18T14:00", "2026-12-18T14:10")) }, Screen.PLANNER)
        tap("Dentist, 13:30"); tap("Delete this task"); assertEquals("d", (act.changes.single() as Change.Remove).id)
        tapDock("Undo"); assertTrue(act.changes.last() is Change.Add)
    }
    @Test fun noCalendar() = show("planner-nocalendar", Sample.data().copy(calendar = false, events = emptyList()), Screen.PLANNER)
}

class GuestTest : AppTest() {
    @Test fun othersInvited() { rule.setContent { DashboardApp(data, state, FakeActions(guests = true)) }; rule.runOnUiThread { state.go(Screen.PLANNER) }; tap("Gym"); assertTrue(sees("Other people are invited")); assertFalse(sees("Delete this")) }
}

class SettingsTest : AppTest() {
    @Test fun phoneUseOff() { show("settings-phone-off", Sample.data().copy(phone = Phone.State(false)), Screen.SETTINGS); assertTrue(sees("never what you do in an app")); tap("Turn on"); assertEquals(listOf("phone"), act.log); tap("Android says it's restricted"); assertTrue(sees("Allow restricted settings")); tap("Open app info"); assertEquals(listOf("phone", "info"), act.log); snap("settings-phone-help") }
    @Test fun phoneUseOn() { show("settings-phone-on", Sample.data().copy(phone = Phone.State(true, d("2026-12-17"))), Screen.SETTINGS); assertTrue(sees("It's on. Collected up to and including yesterday.")); assertFalse(sees("Turn on")); tap("Turn off in Android"); assertEquals(listOf("phone"), act.log) }
    @Test fun phoneUseOnFirstDay() { show(null, Sample.data().copy(phone = Phone.State(true)), Screen.SETTINGS); assertTrue(sees("It's on. The first days are on their way.")) }
    @Test fun linking() {
        show("settings-link", AppData(at("2026-12-18T15:10"), version = "1.0.0"), Screen.SETTINGS)
        rule.onNodeWithContentDescription("Passphrase").performTextInput("wrong"); tap("Link"); assertTrue(sees("That passphrase is wrong.")); assertFalse("never readable", sees("wrong one"))
    }
    @Test fun unlinkAsksFirst() { show("settings", Sample.data().copy(crash = "crash\nline 1\nline 2\nline 3"), Screen.SETTINGS); tap("Unlink this phone"); assertTrue(act.log.isEmpty()); tap("Keep it"); tap("Unlink this phone"); tap("Unlink"); assertEquals(listOf("unlink"), act.log) }
    @Test fun backGoesWhereYouWere() { show(go = Screen.DATA); rule.runOnUiThread { state.go(Screen.PAY) }; tap("Back"); assertEquals(Screen.DATA, state.screen) }
}
