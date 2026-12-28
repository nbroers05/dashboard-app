package nl.nbroers.reageren

import android.app.Application
import android.app.job.JobScheduler
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

class WidgetTest : Shots() {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private fun view(d: AppData, height: Int = 300): View = Widget.views(app, d, height).apply(app, FrameLayout(app))
    private fun View.text(id: Int) = findViewById<TextView>(id).let { if (it.visibility == View.VISIBLE) it.text.toString() else null }
    private fun View.shown(id: Int) = findViewById<View>(id).visibility == View.VISIBLE

    @Composable private fun On(d: AppData, height: Int) = Box(Modifier.background(Color(0xFF7F9A62)).padding(16.dp)) {
        AndroidView({ FrameLayout(it).apply { addView(Widget.views(it, d, height).apply(it, this), ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) } }, Modifier.fillMaxWidth().height(height.dp))
    }
    @Test fun looks() = shot("widget") {
        Column { On(Sample.data(), 290); On(Sample.data("2026-12-18T22:10", true), 240); On(AppData(at("2026-12-18T15:10")), 160) }
    }
    @Test fun nextAndTwoTasks() {
        val v = view(Sample.data())
        assertEquals("Next: Appie, 17:00 to 21:30", v.text(R.id.title)); assertEquals("leave home", v.text(R.id.unit)); assertEquals("Dry", v.text(R.id.sky)); assertEquals("16:35", v.findViewById<View>(R.id.number).contentDescription)
        assertEquals("Logbook week 7" to "4 days late", v.text(R.id.name1) to v.text(R.id.sub1)); assertEquals("Reading assignment chapter 5", v.text(R.id.name2)); assertNull(v.text(R.id.empty))
        assertEquals("Logbook week 7 is done", v.findViewById<View>(R.id.tick1).contentDescription)
    }
    @Test fun lessRoomFewerTasks() {
        assertFalse(view(Sample.data(), 250).shown(R.id.row2)); assertTrue(view(Sample.data(), 250).shown(R.id.row1))
        val small = view(Sample.data(), 110); assertFalse(small.shown(R.id.row1)); assertFalse(small.shown(R.id.buttons)); assertNotNull(small.text(R.id.title))
    }
    @Test fun whenThereIsNothing() {
        val v = view(Sample.data("2026-12-18T22:10", true)); assertEquals("Nothing left for today.", v.text(R.id.empty)); assertEquals("Next: Film night, tomorrow", v.text(R.id.title))
        assertEquals("Link your dashboard in the app.", view(AppData(at("2026-12-18T15:10"))).text(R.id.empty)); assertEquals("Nothing planned", view(AppData(at("2026-12-18T15:10"))).text(R.id.title))
        assertEquals("Open the app to show your calendar", view(AppData(at("2026-12-18T15:10"), calendar = false)).text(R.id.title))
    }
    @Test fun icon() = shot("icon") {
        Row(Modifier.background(Color(0xFF7F9A62)).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            val d = app.getDrawable(R.mipmap.ic_app) as android.graphics.drawable.AdaptiveIconDrawable
            Image(d.toBitmap(288, 288).asImageBitmap(), null, Modifier.size(96.dp))
            Image(d.monochrome!!.toBitmap(432, 432).asImageBitmap(), null, Modifier.size(96.dp).clip(RoundedCornerShape(30.dp)).background(Color(0xFFC9D8F5)))
        }
    }
}

@RunWith(RobolectricTestRunner::class)
class PhoneTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences("reageren", Context.MODE_PRIVATE)
    @Before fun clean() { prefs.edit().clear().commit(); Store.forget(app) }

    @Test fun tickOnTheWidgetWaitsInTheStore() {
        prefs.edit().putString("dash.pw", "x").commit(); Store.load(app)
        Store.change(app, Change.Add(JSONObject("""{"id":"a b/c?","text":"Parcel","done":false,"due":"2026-12-18"}""")))
        fun done() = Store.state.value.shared!!.tasks.single().optBoolean("done")
        assertFalse(done())
        WidgetProvider().onReceive(app, Widget.tickIntent(app, TodoRow("a b/c?", "x", "", false, false, false, null, true)))
        val end = System.currentTimeMillis() + 5000
        while (!done() && System.currentTimeMillis() < end) Thread.sleep(20)
        assertTrue(done()); assertEquals("both wait for a connection", 2, Store.state.value.waiting)
    }
    private fun jobs() = app.getSystemService(JobScheduler::class.java).allPendingJobs.size
    @Test fun everyChangeHasAJobAtOnce() {
        prefs.edit().putString("dash.pw", "x").commit(); Store.load(app); assertEquals(0, jobs())
        Store.canvasDone(app, "c1", true); assertEquals(1, jobs())
        app.getSystemService(JobScheduler::class.java).cancelAll()
        Store.change(app, Change.Remove("x")); assertEquals(1, jobs())
    }
    @Test fun nothingNewNothingRedrawn() {
        prefs.edit().putString("dash.pw", "x").putString("archief.token", "x").commit(); Store.load(app); val first = Store.state.value; Store.load(app); assertSame(first, Store.state.value)
    }
    @Test fun widgetNeverWaitsTooLong() {
        val start = System.currentTimeMillis()
        assertFalse(kotlinx.coroutines.runBlocking { within(200) { Thread.sleep(2500) } })
        assertTrue(System.currentTimeMillis() - start < 1500)
        assertTrue(kotlinx.coroutines.runBlocking { within(2000) { } })
    }
    @Test fun expiredArchiveKeepsTheCopy() {
        prefs.edit().putString("dash.pw", "x").commit(); Store.load(app)
        assertTrue("no token", Store.state.value.archiveExpired)
        prefs.edit().putString("archief.token", "can't be opened").commit()
        val file = Store.dir.apply { mkdirs() }.resolve("data-body.json"); file.writeText("""{"a":1}"""); file.setLastModified(System.currentTimeMillis() - 7200000)
        assertEquals(1, kotlinx.coroutines.runBlocking { Store.aggregate(app, "body") }!!.data.getInt("a"))
        assertTrue("a token that doesn't work", Store.state.value.archiveExpired)
    }
    @Test fun checkinIsKeptWhileAnotherIsBeingSent() {
        val ready = java.util.concurrent.CountDownLatch(1); val stop = java.util.concurrent.CountDownLatch(1)
        val sending = kotlin.concurrent.thread { synchronized(Archief) { ready.countDown(); stop.await() } }
        ready.await()
        val saving = kotlin.concurrent.thread { Archief.checkin(app, mapOf("mood" to 1), "", null) }
        val end = System.currentTimeMillis() + 2000
        while (Archief.wachtend(app) == 0 && System.currentTimeMillis() < end) Thread.sleep(10)
        val kept = Archief.wachtend(app); stop.countDown(); sending.join(); saving.join()
        assertEquals(1, kept)
    }
    @Test fun sunsetIsRemembered() {
        prefs.edit().putString("sun", "${at("2026-12-17T08:44")} ${at("2026-12-17T16:31")}").commit()
        val w = WeerBron.known(app); assertEquals(Part.EVENING, dayPart(at("2026-12-18T17:00"), w?.zonOp, w?.zonOnder))
    }
    @Test fun oneJobSendsLater() {
        SendLater.schedule(app); SendLater.schedule(app)
        val jobs = app.getSystemService(JobScheduler::class.java).allPendingJobs
        assertEquals(1, jobs.size); assertTrue(jobs[0].isPersisted)
    }
    @Test fun links() {
        val now = at("2026-12-18T15:10"); val sent = now / 1000 - 300
        assertEquals(Link.Today, parseLink("dashboard://today", now)); assertEquals(Link.Add, parseLink("dashboard://add", now)); assertEquals(Link.Checkin(null), parseLink("dashboard://checkin", now))
        assertEquals(Link.Checkin(sent * 1000), parseLink("dashboard://checkin-$sent", now))
        assertEquals("a time in the future", Link.Checkin(null), parseLink("dashboard://checkin-${now / 1000 + 3600}", now)); assertEquals("letters", Link.Checkin(null), parseLink("dashboard://checkin-12ab", now))
        assertEquals("too many digits", Link.Checkin(null), parseLink("dashboard://checkin-99999999999999999999999", now)); assertNull(parseLink("dashboard://other", now)); assertNull(parseLink("https://checkin", now))
    }
    @Test fun checkinRow() {
        val now = Instant.parse("2026-12-18T14:10:20Z"); val values = mapOf("mood" to 4, "energy" to 2, "focus" to 3, "stress" to 1)
        val r = Archief.row(values, " one\n two ", now.minusSeconds(300).toEpochMilli(), now)
        assertEquals(listOf("prompt", "2026-12-18T14:05:20Z", 5, "one two", "phone", 4), listOf("trigger", "prompt_utc", "delay_min", "note", "device", "mood").map { r.get(it) })
        assertEquals("2026-12-18T15:10:20+01:00", r.getString("timestamp_local"))
        val m = Archief.row(values, "", null, now); assertEquals(listOf("manual", "", ""), listOf("trigger", "prompt_utc", "delay_min").map { m.get(it) })
    }
    @Test fun checkinWaitsWithoutALink() {
        assertFalse(Archief.checkin(app, mapOf("mood" to 1), "", null)); assertFalse(Archief.checkin(app, mapOf("mood" to 2), "", null)); assertEquals(2, Archief.wachtend(app))
    }
    @Test fun upgradeFrom090() {
        val waiting = JSONArray().put(JSONObject().put("id", "1").put("timestamp_local", "2026-12-18T10:00:00+01:00")).toString()
        prefs.edit().putString("dash.pw", "sealed").putString("archief.token", "sealed2").putString("checkin.queue", waiting).putString("auth.refresh", "old").putString("outbox", "[]").putString("diag", "x").putBoolean("app.com.whatsapp", true).putBoolean("groups", true).putString("status.error", "x").commit()
        Prefs(app).cleanUp(); Store.load(app)
        assertTrue(Store.state.value.linked); assertEquals(1, Archief.wachtend(app)); assertTrue(Archief.heeftToken(app))
        assertEquals(setOf("dash.pw", "archief.token", "checkin.queue"), prefs.all.keys)
        prefs.edit().putString(CRASH, "x").putString("sun", "1 2").putString(SPACE, "vinted").commit(); Prefs(app).cleanUp(); assertEquals("the last space survives a start", "vinted", prefs.getString(SPACE, null)); assertEquals("x", prefs.getString(CRASH, null)); assertEquals("1 2", prefs.getString("sun", null))
    }
}

/** The whole app on a pretend phone: nothing linked, no calendar, no internet. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34])
class StartTest {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createEmptyComposeRule()
    @Test fun starts() {
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("dashboard://checkin"), ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        androidx.test.core.app.ActivityScenario.launch<MainActivity>(intent).use { s ->
            rule.waitForIdle()
            assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("How are you right now?")).fetchSemanticsNodes().isNotEmpty())
            s.onActivity { it.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
            assertTrue(rule.onAllNodes(androidx.compose.ui.test.hasText("Link your dashboard")).fetchSemanticsNodes().isNotEmpty())
            s.recreate(); rule.waitForIdle()
            assertTrue("turning the phone doesn't open the check-in again", rule.onAllNodes(androidx.compose.ui.test.hasText("How are you right now?")).fetchSemanticsNodes().isEmpty())
        }
    }
    private fun launched(uri: String?, look: () -> Unit) {
        val intent = android.content.Intent(if (uri == null) android.content.Intent.ACTION_MAIN else android.content.Intent.ACTION_VIEW, uri?.let(android.net.Uri::parse), ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        androidx.test.core.app.ActivityScenario.launch<MainActivity>(intent).use { rule.waitForIdle(); look() }
    }
    private fun at(space: String) = rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("$space, change space")).fetchSemanticsNodes().isNotEmpty()
    @Test fun opensOnTheSpaceUsedLast() {
        // Only looks at the screen: AndroidX keeps the pretend phone of an earlier test for the model, so its settings can't be read here
        launched(null) { assertTrue(at("Dashboard")) }
        launched("dashboard://vinted/t1") { assertTrue(at("Vinted")) }
        launched(null) { assertTrue(at("Vinted")) }
        launched("dashboard://today") { assertTrue(at("Dashboard")) }
        launched(null) { assertTrue(at("Dashboard")) }
    }
}
