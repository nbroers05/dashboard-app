package nl.nbroers.reageren

import android.app.AppOpsManager
import android.app.Application
import android.app.job.JobScheduler
import android.app.usage.UsageEvents.Event
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import androidx.test.core.app.ApplicationProvider
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowUsageStatsManager

@RunWith(RobolectricTestRunner::class)
class PhoneUseTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences("reageren", Context.MODE_PRIVATE)
    private val stats = shadowOf(app.getSystemService(UsageStatsManager::class.java))
    private fun allow(yes: Boolean) = shadowOf(app.getSystemService(AppOpsManager::class.java)).setMode(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), app.packageName, if (yes) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED)
    private fun event(t: String, type: Int, pkg: String = "android", screen: String? = null) =
        stats.addEvent(ShadowUsageStatsManager.EventBuilder.buildEvent().setTimeStamp(at(t)).setEventType(type).setPackage(pkg).setClass(screen).build())
    private fun use(from: String, to: String, pkg: String = "com.chat") {
        event(from, Event.SCREEN_INTERACTIVE); event(from, Event.KEYGUARD_HIDDEN); event(from, Event.ACTIVITY_RESUMED, pkg, "a")
        event(to, Event.ACTIVITY_PAUSED, pkg, "a"); event(to, Event.SCREEN_NON_INTERACTIVE); event(to, Event.KEYGUARD_SHOWN)
    }
    private fun queue() = JSONArray(prefs.getString("checkin.queue", "[]")).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }
    private val now = at("2026-12-20T12:00")

    @Before fun clean() {
        prefs.edit().clear().putString("dash.pw", "x").putString("archief.token", "x").commit(); allow(true)
        shadowOf(app.packageManager).installPackage(PackageInfo().apply { packageName = "com.chat"; applicationInfo = ApplicationInfo().apply { packageName = "com.chat"; name = "Chat, the app"; nonLocalizedLabel = "Chat, the app" } })
        use("2026-12-17T10:00", "2026-12-17T10:10"); use("2026-12-18T21:00", "2026-12-18T23:30"); use("2026-12-19T07:30", "2026-12-19T07:40", "gone.app"); use("2026-12-19T23:50", "2026-12-20T00:20"); use("2026-12-20T09:00", "2026-12-20T09:15")
    }

    @Test fun fullDaysWaitToBeSent() {
        Phone.gather(app, now)
        val days = queue().filter { it.getString("source") == "phone-days" }
        assertEquals("the first day is only half there", listOf("2026-12-18", "2026-12-19"), days.map { it.getString("date") })
        val d = days[1]
        assertEquals(listOf<Any>("20.0", "2", "2026-12-19T06:30:00Z", "2026-12-19T23:20:00Z", "2026-12-18T22:30:00Z", "2026-12-19T06:30:00Z", "0.0"),
            listOf("minutes", "pickups", "first_utc", "last_utc", "quiet_start_utc", "quiet_end_utc", "looked_min").map { d.get(it).toString() })
        assertEquals("2026-12-19T00:00:00+01:00", d.getString("timestamp_local"))
        val apps = queue().filter { it.getString("source") == "phone-use" }
        assertEquals(listOf("2026-12-18 Chat, the app 150.0", "2026-12-19 gone.app 10.0", "2026-12-19 Chat, the app 10.0"), apps.map { "${it.getString("date")} ${it.getString("app")} ${it.get("minutes")}" })
        assertEquals("every row has its own id", queue().size, queue().map { it.getString("id") }.toSet().size)
    }
    @Test fun nothingTwice() {
        Phone.gather(app, now); val n = queue().size; Phone.gather(app, now); assertEquals(n, queue().size)
        prefs.edit().remove("usage.done").commit(); Phone.gather(app, now); assertEquals("also when it stopped halfway", n, queue().size)
        use("2026-12-20T22:00", "2026-12-20T22:10"); Phone.gather(app, at("2026-12-21T06:00")); assertEquals(listOf("2026-12-18", "2026-12-19", "2026-12-20"), queue().filter { it.getString("source") == "phone-days" }.map { it.getString("date") })
    }
    @Test fun totalsForTheDashboard() {
        val r = Phone.gather(app, now)!!
        assertEquals("""{"2026-12-18":"23:30","2026-12-19":"00:20"}""", r.getJSONObject("lastUse").toString())
        assertEquals(35, r.getJSONObject("screenPhone").getInt("2026-12-20")); assertFalse("no app names", r.toString().contains("hat")); assertEquals(now, r.getLong("at"))
    }
    @Test fun totalsOfOlderDaysStay() {
        prefs.edit().putString("usage.rhythm", """{"lastUse":{"2026-12-01":"22:00","2026-12-10":"22:10"},"screenPhone":{"2026-12-10":100}}""").commit()
        val r = Phone.gather(app, now)!!
        assertEquals("22:10", r.getJSONObject("lastUse").getString("2026-12-10")); assertFalse("two weeks is enough", r.getJSONObject("lastUse").has("2026-12-01")); assertEquals(100, r.getJSONObject("screenPhone").getInt("2026-12-10"))
    }
    @Test fun notAllowedOrNotLinked() {
        allow(false); assertFalse(Phone.allowed(app)); assertNull(Phone.gather(app, now)); assertTrue(queue().isEmpty())
        allow(true); assertTrue(Phone.allowed(app)); prefs.edit().remove("dash.pw").commit(); assertNull(Phone.gather(app, now)); assertTrue(queue().isEmpty())
    }
    @Test fun anEmptyLogIsTriedAgain() {
        assertNull(Phone.gather(app, at("2027-03-01T12:00"))); assertNull(prefs.getString("usage.done", null))
    }
    @Test fun doesntCountAsACheckin() {
        Phone.gather(app, now); assertEquals(0, Archief.wachtend(app))
    }
    @Test fun unlinkForgetsIt() {
        Phone.gather(app, now); Archief.checkin(app, mapOf("mood" to 1), "", null); Phone.forget(app)
        assertEquals(listOf("self-report"), queue().map { it.getString("source") }); assertTrue(prefs.all.keys.none { it.startsWith("usage.") })
    }
    @Test fun survivesTheCleanUp() { Phone.gather(app, now); Prefs(app).cleanUp(); assertEquals("2026-12-19", prefs.getString("usage.done", null)) }
    @Test fun looksEveryFewHours() {
        Phone.schedule(app); Phone.schedule(app); val job = app.getSystemService(JobScheduler::class.java).allPendingJobs.single(); assertTrue(job.isPeriodic); assertTrue(job.isPersisted)
    }
    @Test fun addsToTheFile() {
        fun r(id: String, app: String) = JSONObject().put("id", id).put("app", app)
        val cols = listOf("id", "app")
        val one = Archief.merged("", cols, listOf(r("1", "Chat, the app")))!!
        assertEquals("id,app\n1,\"Chat, the app\"\n", one)
        assertEquals("a column more stays", "id,extra,app\n1,x,a\n2,,b\n", Archief.merged("id,extra,app\n1,x,a\n", cols, listOf(r("1", "a"), r("2", "b"))))
        assertNull("nothing new", Archief.merged(one, cols, listOf(r("1", "Chat, the app"))))
    }
}
