package nl.nbroers.reageren

import android.app.Application
import android.app.NotificationManager
import android.app.job.JobScheduler
import android.content.Context
import android.graphics.BitmapFactory
import androidx.exifinterface.media.ExifInterface
import androidx.test.core.app.ApplicationProvider
import nl.nbroers.reageren.logic.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.IOException

/** The shop without screens: reading, words, notifications and photos. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShopTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = app.getSharedPreferences("reageren", Context.MODE_PRIVATE)
    private val today = d("2026-12-18")
    private val now = at("2026-12-18T15:10")
    private val s = ShopState(ShopSample.raw())
    @Before fun clean() { prefs.edit().clear().commit(); Shop.forget(app); File(app.filesDir, "shoot").deleteRecursively() }

    @Test fun counts() {
        assertEquals(listOf(4, 3, 1, 4), listOf(s.listed.size, s.sold.size, s.toShip, s.openTodos.size))
        assertEquals(53.5, s.revenue, 0.001); assertEquals(16.95, s.costs, 0.001); assertEquals(36.55, s.profit, 0.001)
        assertEquals("newest first", "Price lowered on the jeans", s.activity.first().text); assertEquals("No sales to pick up", s.notes.first().text)
        assertEquals(19.5, s.newPrice(s.items[2])!!, 0.0); assertNull(s.newPrice(s.items[1]))
    }
    @Test fun emptyShop() { val e = ShopState(JSONObject("{}")); assertTrue(e.items.isEmpty()); assertEquals("never", ago(e.runAt, now)); assertFalse(e.pcOnline(now)); assertEquals("Nothing to do for you.", shopSentence(e)); assertEquals(8, e.weeks(today).size) }
    @Test fun nullsAreNotWords() { val i = ShopState(JSONObject("""{"items":[{"id":"a","title":"A","status":"listed","price":null,"url":null}],"control":{"lastRun":{"start":"2026-12-18T15:00:00","end":null,"summary":null}}}""")); assertNull(i.items[0].url); assertEquals("no price", shopEuro(i.items[0].price)); assertEquals("", i.runSummary); assertEquals("10 min ago", ago(i.runAt, now)); assertEquals("", i.runEnd) }
    @Test fun priceChangeByTitleWithoutAnItem() { val old = ShopState(JSONObject("""{"items":[{"id":"a","title":"A"}],"control":{"priceChanges":[{"title":"A","to":5}]}}""")); assertEquals(5.0, old.newPrice(old.items[0])!!, 0.0) }
    @Test fun weeksOfSales() {
        val w = s.weeks(today); assertEquals(d("2026-10-26"), w.first().first); assertEquals(d("2026-12-14") to 12.5, w.last())
        assertEquals(9.0, w.first { it.first == d("2026-12-07") }.second, 0.0); assertEquals(32.0, w.first { it.first == d("2026-11-16") }.second, 0.0); assertEquals(53.5, w.sumOf { it.second }, 0.0)
    }
    @Test fun online() { assertTrue(s.pcOnline(now)); assertFalse(s.pcOnline(now + 5 * 60000)); assertEquals("an hour ago in another zone", "1 hour ago", ago("2026-12-18T13:10:00+00:00", now)) }
    @Test fun words() {
        assertEquals(listOf("€ 14", "€ 6.50", "-€ 3", "no price"), listOf(shopEuro(14.0), shopEuro(6.5), shopEuro(-3.0), shopEuro(null)))
        assertEquals(listOf("just now", "5 min ago", "2 days ago"), listOf("2026-12-18T15:10:00", "2026-12-18T15:05:00", "2026-12-16T15:00:00").map { ago(it, now) })
        assertEquals(listOf("by tomorrow", "by Monday 21 December", "by next week"), listOf("2026-12-19", "2026-12-21", "next week").map { dueWords(it, today) })
        assertEquals(listOf("Today", "Yesterday", "Tuesday 15 December"), listOf("2026-12-18T01:00:00", "2026-12-17", "2026-12-15").map { activityDay(it, today) })
        assertEquals(listOf(12.5, 12.5, null, null, null), listOf("12,50", "12.50", "0", "1.2.3", "").map { readPrice(it) })
    }
    @Test fun sentence() {
        assertEquals("One parcel to send.", shopSentence(s))
        fun with(vararg t: String) = shopSentence(ShopState(ShopSample.raw(t.toList())))
        assertEquals("One purchase to approve.", with(ShopSample.todos[1])); assertEquals("Nothing to do for you.", with()); assertEquals("One thing to do.", with(ShopSample.todos[3]))
        assertEquals("The shop is paused.", shopSentence(ShopState(ShopSample.raw(emptyList(), paused = true))))
    }

    // ---------- Notifications ----------
    @Test fun newsOnlyOnce() {
        assertTrue("the first look only remembers", shopNews(s, ShopSeen(), today).isEmpty())
        val n = shopNews(s, ShopSeen(setOf("t3"), "earlier"), today)
        assertEquals(listOf("Something to ship: Ship the grey hoodie, by Monday 21 December (t1)", "Approval needed: Buy a lot of 3 shirts, € 9 (t2)", "Run finished: Answered 1 buyer, lowered 1 price (null)"), n.map { "${it.title}: ${it.text} (${it.todo})" })
        assertTrue(shopNews(s, ShopSeen(setOf("t1", "t2", "t3", "t4"), s.runEnd), today).isEmpty())
    }
    @Test fun notifiesAndOpensTheRightToDo() {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val shown = shadowOf(app.getSystemService(NotificationManager::class.java))
        Shop.tell(app, ShopState(ShopSample.raw(emptyList())), today); assertEquals(0, shown.size())
        Shop.tell(app, s, today); Shop.tell(app, s, today)
        val links = shown.allNotifications.map { shadowOf(it.contentIntent).savedIntent.data.toString() }.toSet()
        assertEquals(setOf("dashboard://vinted/t1", "dashboard://vinted/t2"), links)
        Shop.tell(app, ShopState(ShopSample.raw(run = "2026-12-18T15:00:00")), today); assertEquals(3, shown.size())
        val kept = prefs.all.keys.toSet(); assertTrue(kept.isNotEmpty()); Prefs(app).cleanUp(); assertEquals("the memory survives a start", kept, prefs.all.keys)
    }
    @Test fun withoutPermissionNothingBreaks() { Shop.tell(app, ShopState(ShopSample.raw(emptyList())), today); Shop.tell(app, s, today); assertEquals(0, shadowOf(app.getSystemService(NotificationManager::class.java)).size()) }
    @Test fun looksEveryQuarter() {
        Shop.schedule(app); Shop.schedule(app)
        val job = app.getSystemService(JobScheduler::class.java).allPendingJobs.single { it.id == Shop.JOB }
        assertEquals(15 * 60000L, job.intervalMillis); assertTrue(job.isPersisted)
        Shop.forget(app); assertTrue(app.getSystemService(JobScheduler::class.java).allPendingJobs.none { it.id == Shop.JOB })
    }
    @Test fun copyOnThePhone() {
        val file = File(app.filesDir, "store/shop.json").apply { parentFile!!.mkdirs(); writeText(ShopSample.raw().toString()) }
        Shop.load(app); assertNull("not linked", Shop.state.value.shop)
        prefs.edit().putString("dash.pw", "x").commit(); Shop.load(app); assertEquals(1, Shop.state.value.shop!!.toShip)
        Shop.forget(app); assertNull(Shop.state.value.shop); assertFalse(file.exists())
        file.writeText("{half"); Shop.load(app); assertNull(Shop.state.value.shop)
    }
    @Test fun links() {
        val t = at("2026-12-18T15:10")
        assertEquals(Link.Vinted(null), parseLink("dashboard://vinted", t)); assertEquals(Link.Vinted("t1"), parseLink("dashboard://vinted/t1", t)); assertEquals(Link.Vinted("a b/c?"), parseLink("dashboard://vinted/" + android.net.Uri.encode("a b/c?"), t))
        assertEquals("a broken one just opens the shop", Link.Vinted(null), parseLink("dashboard://vinted/%zz", t)); assertNull(parseLink("dashboard://vintedx", t))
    }

    // ---------- Photos ----------
    @Test fun draftSurvives() {
        val d = ShopSample.draft("Front", "Back"); d.size = "M"; d.minPrice = "10"; d.notes = "Worn twice"; d.reshootFor = "i2"; d.save()
        val again = Draft.unsent(app).single()
        assertEquals(listOf("M", "10", "Worn twice", "i2", "Front|Back", "true"), listOf(again.size, again.minPrice, again.notes, again.reshootFor, again.shots.joinToString("|") { it.label }, again.shots[1].blurry.toString()))
        Draft.create(app, ItemKind.Shoes); assertEquals("without photos it's cleaned up", 1, Draft.unsent(app).size); assertEquals(1, File(app.filesDir, "shoot").listFiles()!!.size)
    }
    @Test fun photosGoWhereTheyBelong() {
        val d = ShopSample.draft("Back", "Front", "Extra", "Brand label"); assertEquals(listOf("Front", "Back", "Brand label", "Extra"), d.shots.map { it.label })
        val old = d.shots[0].file; val f = d.nextFile(); ShopSample.photo(f); d.add(Shot("Front", f, false, false))
        assertEquals(4, d.shots.size); assertEquals(f, d.shots[0].file); assertFalse(old.exists())
    }
    @Test fun readyForVinted() {
        val raw = File(app.cacheDir, "raw.jpg"); val out = File(app.cacheDir, "out.jpg")
        ShopSample.photo(raw, width = 3000, height = 2000); ExifInterface(raw.path).apply { setAttribute(ExifInterface.TAG_ORIENTATION, "6"); saveAttributes() }
        assertEquals(false to false, Photos.process(raw, out)); assertFalse(raw.exists())
        val b = BitmapFactory.decodeFile(out.path); assertEquals("upright", 1600, b.height); assertTrue(b.width in 1060..1070)
        ShopSample.photo(raw, sharp = false, light = 20); assertEquals(true to true, Photos.process(raw, out))
    }
    @Test fun sendsPhotosThenTellsThePc() {
        val d = ShopSample.draft("Front", "Back"); d.size = "M"; d.minPrice = "10"; d.notes = " Worn twice "; d.reshootFor = "i2"; d.save()
        val log = mutableListOf<String>(); var cmd: JSONObject? = null
        Photos.send(d, { folder, name, jpeg -> assertTrue(jpeg.isNotEmpty()); log += "$folder/$name" }, { cmd = it; log += "tell" }, { a, b -> log += "$a/$b" })
        assertEquals(listOf("0/2", "${d.folder}/1.jpg", "1/2", "${d.folder}/2.jpg", "2/2", "tell"), log); assertFalse(d.dir.exists())
        val c = cmd!!; assertTrue("what the PC takes", Regex("[a-z0-9-]{1,60}").matches(c.getString("folder")))
        assertEquals("""["1.jpg","2.jpg"] ["Front","Back"] Top M 10""", listOf("files", "shots", "kind", "size", "minPrice").joinToString(" ") { c.get(it).toString() }); assertEquals("Worn twice\nReshoot for item i2", c.getString("notes"))
    }
    @Test fun failedSendKeepsThePhotos() {
        val d = ShopSample.draft("Front", "Back"); var told = false
        assertThrows(IOException::class.java) { Photos.send(d, { _, name, _ -> if (name == "2.jpg") throw IOException("offline") }, { told = true }, { _, _ -> }) }
        assertFalse(told); assertEquals(2, Draft.unsent(app).single().shots.size)
    }
}
