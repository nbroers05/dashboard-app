package nl.nbroers.reageren

import android.content.Context
import android.util.Base64
import nl.nbroers.reageren.logic.Wage
import nl.nbroers.reageren.logic.objects
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The dashboard's Supabase (since 0.4.0), separate from the planner's. Logging in works like in the dashboard
 * (sync.js): the password is PBKDF2-SHA256(passphrase, "dashboard-supabase-v1:<url>", 600,000 rounds), 32 bytes base64.
 * The passphrase itself is never stored; only that derived password, encrypted with a key of the device.
 * In it: the status the dashboard prepares for the phone (_phone.status), the AH wage (_phone.wage), the tasks
 * (todo.items), the home server (_server.status, see Server.kt; _server.canvas, the same Canvas list read by the server), the Vinted shop (_vinted.state, _vinted.cmd.* and the photo folder vinted-inbox, see Shop.kt), the exams (exams.list) and the Canvas check marks (dashboard_canvas_done). Store.kt keeps copies of it.
 */
object Dash {
    const val URL = "https://pakweewdaxaaxupdpfyu.supabase.co"
    private const val KEY = "sb_publishable_htAR8KMBf2SJaQJ-qY9AUw_hxtzTaDR"
    private const val EMAIL = "broersnoah@gmail.com"
    private const val PW = "dash.pw"
    private var access: String? = null
    private var expires = 0L
    private var userId: String? = null
    private const val WRONG_PASSPHRASE = "That passphrase is wrong."

    fun linked(context: Context) = Prefs(context).get(PW) != null

    private fun call(method: String, path: String, body: String?, extra: Map<String, String> = emptyMap(), auth: Boolean = true, context: Context? = null): HttpResult {
        val headers = HashMap(extra)
        headers["apikey"] = KEY
        if (auth) headers["Authorization"] = "Bearer ${token(context!!)}"
        val r = Web.call(method, "$URL$path", headers, body)
        return r
    }

    /** Passphrase → password, log in once to check. Returns an error message or null. Takes a few seconds. */
    fun link(context: Context, wachtzin: String): String? {
        val spec = PBEKeySpec(wachtzin.toCharArray(), "dashboard-supabase-v1:$URL".toByteArray(), 600000, 256)
        val bits = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        val pw = Base64.encodeToString(bits, Base64.NO_WRAP).trimEnd('=')
        return try {
            val r = login(pw)
            when {
                r == null -> {
                    Prefs(context).put(PW, Vault.seal(pw))
                    // The same passphrase also opens the login bundle with the archive token (Data tab); if that fails, the rest still works
                    Archief.koppel(context, wachtzin)?.let { "Your tasks are linked, but your data isn't yet. Try it again in a minute." }
                }
                else -> r
            }
        } catch (e: IOException) {
            "No connection to Supabase."
        }
    }

    fun unlink(context: Context) {
        Prefs(context).put(PW, null)
        Archief.vergeet(context)
        synchronized(this) { access = null; expires = 0; userId = null }
    }

    @Synchronized
    private fun login(pw: String): String? {
        val body = JSONObject().put("email", EMAIL).put("password", pw).toString()
        val r = Web.call("POST", "$URL/auth/v1/token?grant_type=password", mapOf("apikey" to KEY), body)
        if (r.code == 200) {
            val j = JSONObject(r.body)
            access = j.getString("access_token")
            expires = System.currentTimeMillis() + j.getLong("expires_in") * 1000 - 60000
            userId = j.optJSONObject("user")?.optString("id")
            return null
        }
        return if (r.code == 400) WRONG_PASSPHRASE else "Logging in failed (error ${r.code})."
    }

    @Synchronized
    @Throws(IOException::class, NeedLogin::class)
    private fun token(context: Context): String {
        access?.let { if (System.currentTimeMillis() < expires) return it }
        val pw = Prefs(context).get(PW)?.let { Vault.open(it) } ?: throw NeedLogin()
        val fout = login(pw)
        if (fout != null) { if (fout == WRONG_PASSPHRASE) throw NeedLogin(); throw IOException(fout) }
        return access!!
    }

    @Throws(IOException::class, NeedLogin::class)
    private fun rest(context: Context, method: String, path: String, body: String? = null, prefer: String? = null): String {
        val extra = if (prefer != null) mapOf("Prefer" to prefer) else emptyMap()
        var r = call(method, "/rest/v1/$path", body, extra, context = context)
        if (r.code == 401) { synchronized(this) { access = null }; r = call(method, "/rest/v1/$path", body, extra, context = context) }
        if (r.code !in 200..299) throw IOException("Supabase error ${r.code}")
        return r.body
    }

    // ---------- Reading ----------
    /** Everything the app needs, as one object (see Shared). null = not linked. */
    @Throws(IOException::class, NeedLogin::class)
    fun read(context: Context): JSONObject? {
        if (!linked(context)) return null
        val rows = JSONArray(rest(context, "GET", "dashboard_settings?select=key,value&key=in.(%22_phone.status%22,%22_phone.wage%22,%22todo.items%22,%22exams.list%22,%22_server.canvas%22)")).objects()
        val done = JSONArray(rest(context, "GET", "dashboard_canvas_done?select=item_id,done&done=eq.true")).objects()
        fun value(key: String) = rows.firstOrNull { it.optString("key") == key }?.opt("value")
        return JSONObject().put("status", value("_phone.status")).put("wage", value("_phone.wage")).put("todo", value("todo.items") ?: JSONArray())
            .put("serverCanvas", value("_server.canvas")).put("exams", value("exams.list")).put("canvasDone", JSONArray(done.map { it.getString("item_id") }))
    }

    /** Only the tasks, for the live view (asked every few seconds while the app is on screen). */
    @Throws(IOException::class, NeedLogin::class)
    fun readTasks(context: Context): JSONArray {
        val rows = JSONArray(rest(context, "GET", "dashboard_settings?select=value&key=eq.todo.items"))
        return if (rows.length() == 0) JSONArray() else rows.getJSONObject(0).optJSONArray("value") ?: JSONArray()
    }

    /** How the home server is doing, written by the server bridge. null = it never reported. */
    @Throws(IOException::class, NeedLogin::class)
    fun serverStatus(context: Context): JSONObject? =
        JSONArray(rest(context, "GET", "dashboard_settings?select=value&key=eq._server.status")).objects().firstOrNull()?.optJSONObject("value")

    // ---------- Writing ----------
    /** Check off a Canvas assignment (same table as the dashboard; newest wins). */
    @Throws(IOException::class, NeedLogin::class)
    fun writeCanvas(context: Context, id: String, done: Boolean) {
        token(context)
        val row = JSONObject().put("user_id", userId).put("item_id", id).put("done", done).put("changed_at", System.currentTimeMillis())
        rest(context, "POST", "dashboard_canvas_done?on_conflict=user_id,item_id", JSONArray().put(row).toString(), "resolution=merge-duplicates,return=minimal")
    }

    @Throws(IOException::class, NeedLogin::class)
    fun writeSetting(context: Context, key: String, value: Any) {
        token(context)
        val row = JSONObject().put("user_id", userId).put("key", key).put("value", value).put("updated_at", java.time.Instant.now().toString())
        rest(context, "POST", "dashboard_settings?on_conflict=user_id,key", JSONArray().put(row).toString(), "resolution=merge-duplicates,return=minimal")
    }

    // ---------- The Vinted shop ----------
    /** The shop as the PC last wrote it, or null when there's nothing yet. */
    @Throws(IOException::class, NeedLogin::class)
    fun shopState(context: Context): JSONObject? =
        JSONArray(rest(context, "GET", "dashboard_settings?select=value&key=eq._vinted.state")).objects().firstOrNull()?.optJSONObject("value")

    /** Commands the PC hasn't handled yet, newest last. */
    @Throws(IOException::class, NeedLogin::class)
    fun shopWaiting(context: Context): List<JSONObject> =
        JSONArray(rest(context, "GET", "dashboard_settings?select=key,value&key=like." + URLEncoder.encode("_vinted.cmd.*", "UTF-8") + "&order=key")).objects().mapNotNull { it.optJSONObject("value") }

    @Throws(IOException::class, NeedLogin::class)
    fun shopCommand(context: Context, type: String, data: JSONObject) {
        val id = "%d-%04x".format(java.util.Locale.ROOT, System.currentTimeMillis(), (0..0xffff).random())
        writeSetting(context, "_vinted.cmd.$id", data.put("type", type).put("t", java.time.OffsetDateTime.now().withNano(0).toString()))
    }

    /** One photo to <user id>/<folder>/<name>; the PC picks it up and deletes it. */
    @Throws(IOException::class, NeedLogin::class)
    fun shopPhoto(context: Context, folder: String, name: String, jpeg: ByteArray) {
        fun put(): HttpResult { val t = token(context); return Web.send("POST", "$URL/storage/v1/object/vinted-inbox/$userId/$folder/$name", mapOf("apikey" to KEY, "Authorization" to "Bearer $t", "x-upsert" to "true"), jpeg, "image/jpeg") }
        var r = put()
        if (r.code == 401) { synchronized(this) { access = null }; r = put() }
        if (r.code !in 200..299) throw IOException("Supabase error ${r.code}")
    }

    /** Write the whole to-do list (like sync.js: whole list, newest wins), then ping the dashboard so it updates at once. */
    @Throws(IOException::class, NeedLogin::class)
    fun writeTasks(context: Context, items: JSONArray) {
        writeSetting(context, "todo.items", items)
        val t = token(context)
        // Supabase Realtime broadcast (same channel as sync.js since dashboard 1.10.0). Only a ping, no data; if it fails the
        // dashboard still picks the change up on its next round.
        try {
            val msg = JSONObject().put("topic", "dash-sync-$userId").put("event", "changed")
                .put("payload", JSONObject().put("keys", JSONArray().put("todo.items")).put("from", "phone"))
            Web.call("POST", "$URL/realtime/v1/api/broadcast", mapOf("apikey" to KEY, "Authorization" to "Bearer $t"),
                JSONObject().put("messages", JSONArray().put(msg)).toString())
        } catch (e: IOException) { }
    }
}

/** What the dashboard has for the phone. [raw] is also the copy that is kept on the phone. */
class Shared(val raw: JSONObject) {
    data class Canvas(val id: String, val title: String, val course: String, val due: Long, val allDay: Boolean)
    data class Exam(val id: String, val course: String, val at: Long)

    val tasks: List<JSONObject> = raw.optJSONArray("todo").objects()
    val canvas: List<Canvas> = newest(raw.optJSONObject("status")?.optJSONObject("canvas"), raw.optJSONObject("serverCanvas"))?.optJSONArray("items").objects()
        .map { Canvas(it.optString("id"), it.optString("title"), it.optString("course"), it.optLong("due"), it.optBoolean("allDay")) }
    val canvasDone: Set<String> = raw.optJSONArray("canvasDone")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet()
    val exams: List<Exam> = raw.optJSONArray("exams").objects().map { Exam(it.optString("id"), it.optString("course"), it.optLong("at")) }
    val wage: Wage? = raw.optJSONObject("wage")?.let { Wage(it) }?.takeIf { it.hourly > 0 }

    /** Canvas comes from the dashboard (only while the PC is on) and from the home server: the one read last wins. */
    private fun newest(pc: JSONObject?, server: JSONObject?): JSONObject? =
        if (server?.optJSONArray("items") != null && (pc == null || server.optLong("at") > pc.optLong("at"))) server else pc

    /** How many check-ins the dashboard counted that day. */
    fun checkins(day: LocalDate): Int = raw.optJSONObject("status")?.optJSONObject("checkin")?.let { if (it.optString("day") == day.toString()) it.optInt("count") else 0 } ?: 0
}
