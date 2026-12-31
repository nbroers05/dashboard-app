package nl.nbroers.reageren

import android.app.Application
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** The messages from the home server. */
@RunWith(RobolectricTestRunner::class)
class ServerTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences("reageren", Context.MODE_PRIVATE)
    private val notes get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private fun status(vararg events: Pair<String, String>) = JSONObject().put("events", org.json.JSONArray(
        events.map { (id, kind) -> JSONObject().put("id", id).put("soort", kind).put("titel", "Title $id").put("tekst", "Text $id") }))

    @Before fun clean() {
        prefs.edit().clear().commit()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        app.getSystemService(NotificationManager::class.java).cancelAll()
    }

    @Test fun reading() {
        val e = serverEvents(status("a" to "film", "b" to "episode", "c" to "problem", "d" to "other"))
        assertEquals(listOf("a", "b", "c"), e.map { it.id })
        assertEquals("New film: Title a", e[0].title); assertEquals("Title c", e[2].title)
        assertTrue(serverEvents(null).isEmpty()); assertTrue(serverEvents(JSONObject("{}")).isEmpty())
    }
    @Test fun onlyProblemsAreOnAtFirst() = assertEquals(listOf(ServerKind.PROBLEM), ServerKind.values().filter { Server.isOn(app, it) })

    @Test fun everyEventOnce() {
        val s = status("a" to "film", "p" to "problem")
        Server.tell(app, s); Server.tell(app, s)
        assertEquals(1, notes.allNotifications.size)
        app.getSystemService(NotificationManager::class.java).cancelAll()
        Server.tell(app, s)
        assertEquals(0, notes.allNotifications.size)
    }
    @Test fun switchingOnDoesNotBringOldNews() {
        Server.tell(app, status("a" to "film"))
        Server.setOn(app, ServerKind.FILM, true)
        Server.tell(app, status("a" to "film"))
        assertEquals(0, notes.allNotifications.size)
        Server.tell(app, status("a" to "film", "b" to "film"))
        assertEquals(1, notes.allNotifications.size)
    }
    @Test fun switchedOff() {
        Server.setOn(app, ServerKind.PROBLEM, false)
        Server.tell(app, status("p" to "problem"))
        assertEquals(0, notes.allNotifications.size)
    }
    @Test fun rememberedListStaysShort() = assertEquals(300, serverSeen((1..400).map { "$it" }, emptyList()).size)
    @Test fun scheduleAndForget() {
        val jobs = app.getSystemService(JobScheduler::class.java)
        Server.schedule(app); assertNotNull(jobs.getPendingJob(Server.JOB))
        Server.setOn(app, ServerKind.TIP, true); Prefs(app).cleanUp(); assertTrue("cleanUp keeps the switch", Server.isOn(app, ServerKind.TIP))
        Server.forget(app); assertNull(jobs.getPendingJob(Server.JOB)); assertFalse(Server.isOn(app, ServerKind.TIP))
    }
}
