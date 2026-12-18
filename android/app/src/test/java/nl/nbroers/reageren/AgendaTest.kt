package nl.nbroers.reageren

import android.Manifest
import android.app.Application
import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowContentResolver

/** A made-up calendar that answers like Android's. */
class FakeCalendar : ContentProvider() {
    data class E(val id: Long, val title: String, var start: Long, var end: Long, val calendar: String = "Own", val access: Int = Calendars.CAL_ACCESS_OWNER, val rrule: String? = null, val allDay: Int = 0, val guests: Int = 0)
    companion object { val all = mutableListOf<E>(); var changed = 0 }
    override fun onCreate() = true
    override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor {
        val c = MatrixCursor(p)
        if ("attendees" in u.path!!) { val id = a!![0].toLong(); repeat(all.first { it.id == id }.guests) { c.addRow(arrayOf<Any>(it)) }; return c }
        val (from, to) = u.pathSegments.takeLast(2).map { it.toLong() }
        all.filter { it.start < to && it.end > from }.sortedBy { it.start }.forEach { e ->
            c.addRow(p!!.map { k -> when (k) {
                Instances.EVENT_ID -> e.id; Instances.TITLE -> e.title; Instances.BEGIN -> e.start; Instances.END -> e.end; Instances.ALL_DAY -> e.allDay
                Instances.CALENDAR_DISPLAY_NAME -> e.calendar; Instances.VISIBLE -> 1; Instances.CALENDAR_ACCESS_LEVEL -> e.access; Instances.RRULE -> e.rrule; else -> null } })
        }
        return c
    }
    override fun getType(u: Uri): String? = null
    override fun insert(u: Uri, v: ContentValues?): Uri? = null
    override fun delete(u: Uri, s: String?, a: Array<String>?): Int { changed++; return if (all.removeIf { it.id == ContentUris.parseId(u) }) 1 else 0 }
    override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<String>?): Int {
        val e = all.firstOrNull { it.id == ContentUris.parseId(u) } ?: return 0
        changed++; e.start = v!!.getAsLong(Events.DTSTART); e.end = v.getAsLong(Events.DTEND); return 1
    }
}

@RunWith(RobolectricTestRunner::class)
class AgendaTest {
    private val context: Application get() = RuntimeEnvironment.getApplication()
    @Before fun calendar() {
        Shadows.shadowOf(context).grantPermissions(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        FakeCalendar.all.clear(); FakeCalendar.changed = 0
        ShadowContentResolver.registerProviderInternal("com.android.calendar", Robolectric.setupContentProvider(FakeCalendar::class.java))
    }
    private fun put(title: String, from: String = "2026-12-18T13:00", to: String = "2026-12-18T14:15", calendar: String = "Own", access: Int = Calendars.CAL_ACCESS_OWNER, rrule: String? = null, guests: Int = 0, allDay: Int = 0): Afspraak {
        FakeCalendar.all += FakeCalendar.E(FakeCalendar.all.size + 1L, title, at(from), at(to), calendar, access, rrule, allDay, guests)
        return Agenda.tussen(context, at("2026-12-01"), at("2027-12-01")).first { it.eventId == FakeCalendar.all.size.toLong() }
    }

    @Test fun onlyYourOwnCanChange() {
        assertTrue(put("Gym").editable)
        assertFalse(put("AH").editable); assertFalse(put("Logbook", calendar = "Canvas").editable); assertFalse(put("Statistics lecture").editable)
        assertFalse(put("Gym", rrule = "FREQ=WEEKLY").editable); assertFalse(put("Race", access = Calendars.CAL_ACCESS_READ).editable)
    }
    @Test fun guests() { assertTrue(Agenda.hasGuests(context, put("Dinner", guests = 2))); assertFalse(Agenda.hasGuests(context, put("Gym", guests = 1))); assertFalse(Agenda.hasGuests(context, put("Run"))) }
    @Test fun moveKeepsTime() { assertTrue(Agenda.move(context, put("Gym"), d("2026-12-20"))); assertEquals(at("2026-12-20T13:00") to at("2026-12-20T14:15"), FakeCalendar.all[0].let { it.start to it.end }) }
    @Test fun moveAcrossClockChange() {
        Agenda.move(context, put("Gym", "2027-03-27T13:00", "2027-03-27T14:15"), d("2027-03-28"))
        assertEquals(at("2027-03-28T13:00") to at("2027-03-28T14:15"), FakeCalendar.all[0].let { it.start to it.end })
    }
    @Test fun movePastMidnight() {
        Agenda.move(context, put("Party", "2026-12-18T22:00", "2026-12-19T02:00"), d("2026-12-20"))
        assertEquals(at("2026-12-20T22:00") to at("2026-12-21T02:00"), FakeCalendar.all[0].let { it.start to it.end })
    }
    @Test fun deleteOnlyThatOne() { val a = put("Gym"); put("Run"); assertTrue(Agenda.delete(context, a)); assertEquals(listOf("Run"), FakeCalendar.all.map { it.title }) }
    @Test fun fixedOnesNeverChange() { val a = put("AH"); assertFalse(Agenda.move(context, a, d("2026-12-20"))); assertFalse(Agenda.delete(context, a)); assertEquals(0, FakeCalendar.changed) }
    @Test fun withoutPermission() { val a = put("Gym"); Shadows.shadowOf(context).denyPermissions(Manifest.permission.WRITE_CALENDAR); assertFalse(Agenda.delete(context, a)); assertEquals(0, FakeCalendar.changed) }
}
