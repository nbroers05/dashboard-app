package nl.nbroers.reageren

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The private data archive: reads the measurements (data/aggregates/) and adds check-ins (data/self-report/<yyyy-mm>.csv,
 * the same columns as widgets/checkin.js) and phone use (data/phone-days/ and data/phone-use/). The token comes out of the dashboard's vault.json, which the passphrase opens
 * once when linking. After that it is only kept locked with a key of this phone.
 */
object Archief {
    private const val REPO = "nbroers05/dashboard-data"
    private const val API = "https://api.github.com/repos/$REPO/contents/"
    private const val TOKEN = "archief.token"
    private const val WACHTRIJ = "checkin.queue"

    fun heeftToken(context: Context) = Prefs(context).get(TOKEN) != null
    fun vergeet(context: Context) { Prefs(context).put(TOKEN, null); refused = false }
    /** GitHub doesn't take the token any more. */
    @Volatile private var refused = false
    /** The passphrase is needed again for the measurements and check-ins. */
    fun expired(context: Context) = refused || !heeftToken(context)

    /** vault.json ontsleutelen met de wachtzin en het archief-token bewaren. Geeft een foutmelding of null. */
    fun koppel(context: Context, wachtzin: String): String? = try {
        val box = JSONObject(Web.get("https://nbroers05.github.io/Dashboard/vault.json?t=${System.currentTimeMillis()}"))
        val salt = Base64.decode(box.getString("salt"), Base64.DEFAULT)
        val iv = Base64.decode(box.getString("iv"), Base64.DEFAULT)
        val data = Base64.decode(box.getString("data"), Base64.DEFAULT)
        val bits = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(wachtzin.toCharArray(), salt, box.optInt("iter", 600000), 256)).encoded
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(bits, "AES"), GCMParameterSpec(128, iv))
        val payload = JSONObject(String(cipher.doFinal(data)))
        // In de bundel staan de waarden zoals in localStorage: het token als JSON-tekst ("\"github_pat_…\"")
        val raw = payload.optJSONObject("keys")?.optString("data.token").orEmpty()
        val token = if (raw.startsWith("\"")) JSONArray("[$raw]").getString(0) else raw
        if (token.isBlank()) "The login bundle has no archive token."
        else { Prefs(context).put(TOKEN, Vault.seal(token)); refused = false; null }
    } catch (e: javax.crypto.AEADBadTagException) {
        "That passphrase is wrong."
    } catch (e: Exception) {
        "Linking the archive failed (${e.javaClass.simpleName})."
    }

    private fun token(context: Context): String = Prefs(context).get(TOKEN)?.let { Vault.open(it) } ?: run { refused = true; throw NeedLogin() }

    private fun call(context: Context, method: String, path: String, body: String? = null, raw: Boolean = false): HttpResult {
        val c = URL(API + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15000
            c.readTimeout = 20000
            c.setRequestProperty("Authorization", "Bearer ${token(context)}")
            c.setRequestProperty("Accept", if (raw) "application/vnd.github.raw+json" else "application/vnd.github+json")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            c.setRequestProperty("User-Agent", "dashboard-app (telefoon)")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            if (code == 401) refused = true else if (code < 300) refused = false
            val stream = if (code < 400) c.inputStream else c.errorStream
            return HttpResult(code, stream?.bufferedReader()?.use { it.readText() } ?: "")
        } finally {
            c.disconnect()
        }
    }

    /** Bestand als tekst, of null als het niet bestaat. */
    @Throws(IOException::class, NeedLogin::class)
    fun lees(context: Context, path: String): String? {
        val r = call(context, "GET", path, raw = true)
        if (r.code == 404) return null
        if (r.code == 401) throw NeedLogin()
        if (r.code != 200) throw IOException("GitHub error ${r.code}")
        return r.body
    }

    // ---------- Check-in ----------
    private val COLS = listOf("timestamp_utc", "timestamp_local", "source", "collected_at", "id", "mood", "energy", "focus", "stress", "note", "trigger", "prompt_utc", "delay_min", "device")
    /** The files the phone writes: data/<source>/<month>.csv. Every row has its own id. */
    private val FILES = mapOf(
        "self-report" to COLS,
        "phone-days" to listOf("timestamp_utc", "timestamp_local", "source", "collected_at", "id", "date", "minutes", "pickups", "first_utc", "last_utc", "quiet_start_utc", "quiet_end_utc", "looked_min"),
        "phone-use" to listOf("timestamp_utc", "timestamp_local", "source", "collected_at", "id", "date", "app", "minutes"),
    )
    private val JSONObject.file get() = optString("source", "self-report")
    private val AMS = ZoneId.of("Europe/Amsterdam")
    internal fun utc(i: Instant) = DateTimeFormatter.ISO_INSTANT.format(i.truncatedTo(ChronoUnit.SECONDS))
    internal fun lokaal(i: Instant) = ZonedDateTime.ofInstant(i.truncatedTo(ChronoUnit.SECONDS), AMS).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)

    /** One row, the same as checkin.js makes. [prompt] = when the notification was sent (ms), null = filled in by yourself. */
    fun row(waarden: Map<String, Int>, notitie: String, prompt: Long?, nu: Instant = Instant.now()): JSONObject {
        val rij = JSONObject()
            .put("timestamp_utc", utc(nu)).put("timestamp_local", lokaal(nu)).put("source", "self-report").put("collected_at", utc(nu))
            .put("id", UUID.randomUUID().toString()).put("note", notitie.replace(Regex("\\s*\\n\\s*"), " ").trim())
            .put("trigger", if (prompt == null) "manual" else "prompt").put("prompt_utc", prompt?.let { utc(Instant.ofEpochMilli(it)) } ?: "")
            .put("delay_min", prompt?.let { Math.round((nu.toEpochMilli() - it) / 60000.0).toInt().coerceAtLeast(0) } ?: "").put("device", "phone")
        for ((k, v) in waarden) rij.put(k, v)
        return rij
    }

    private val queueLock = Any()
    private fun queue(context: Context): List<JSONObject> = try { JSONArray(Prefs(context).get(WACHTRIJ) ?: "[]").let { a -> (0 until a.length()).map { a.getJSONObject(it) } } } catch (e: Exception) { emptyList() }
    private fun change(context: Context, edit: (List<JSONObject>) -> List<JSONObject>) = synchronized(queueLock) { Prefs(context).putNow(WACHTRIJ, JSONArray(edit(queue(context))).toString()) }

    /** Keeps the check-in on the phone first, then tries to send it. true = it is in the archive. */
    fun checkin(context: Context, waarden: Map<String, Int>, notitie: String, prompt: Long?): Boolean {
        val rij = row(waarden, notitie, prompt)
        change(context) { it + rij }
        SendLater.schedule(context)
        verstuur(context)
        return wachtend(context) == 0
    }
    /** Rows about phone use. A row that already waits isn't added again. */
    fun add(context: Context, rows: List<JSONObject>) {
        if (rows.isEmpty()) return
        change(context) { (it + rows).distinctBy { r -> r.file to r.getString("id") } }
        SendLater.schedule(context)
    }
    fun drop(context: Context, vararg files: String) = change(context) { all -> all.filter { it.file !in files } }

    /** Check-ins that still have to be sent. */
    fun wachtend(context: Context) = queue(context).count { it.file == "self-report" }

    /** Sends what waits (one commit per month file). true = nothing waits any more. */
    @Synchronized
    fun verstuur(context: Context): Boolean {
        val rijen = queue(context)
        if (rijen.isEmpty()) return true
        if (!heeftToken(context)) return false
        for ((where, lijst) in rijen.groupBy { it.file to it.getString("timestamp_local").take(7) }) {
            val (file, maand) = where
            val sent = lijst.map { it.getString("id") }.toSet()
            if (voegToe(context, file, maand, lijst)) change(context) { all -> all.filter { it.file != file || it.getString("id") !in sent } }
        }
        return queue(context).isEmpty()
    }

    private fun esc(v: Any?): String {
        val s = v?.toString() ?: ""
        return if (Regex("[\",\\n\\r]").containsMatchIn(s)) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    /** The file with the new rows in it. null = they were all there already. */
    internal fun merged(tekst: String, wanted: List<String>, rijen: List<JSONObject>): String? {
        if (tekst.isBlank()) return wanted.joinToString(",") + "\n" + rijen.joinToString("\n") { r -> wanted.joinToString(",") { esc(r.opt(it)) } } + "\n"
        val cols = tekst.lineSequence().first().split(",").map { it.trim('"') }.toMutableList()
        for (c in wanted) if (c !in cols) cols += c
        val at = cols.indexOf("id")
        val todo = rijen.filter { r -> r.getString("id").let { id -> if (at == 0) !tekst.contains("\n$id,") else !tekst.contains(",$id,") } }
        if (todo.isEmpty()) return null
        val body = tekst.lines().drop(1).filter { it.isNotBlank() }.joinToString("\n")
        return cols.joinToString(",") + "\n" + (if (body.isNotEmpty()) "$body\n" else "") + todo.joinToString("\n") { r -> cols.joinToString(",") { esc(r.opt(it)) } } + "\n"
    }

    private fun voegToe(context: Context, file: String, maand: String, rijen: List<JSONObject>): Boolean {
        val path = "data/$file/$maand.csv"
        repeat(3) {
            try {
                val cur = call(context, "GET", path)
                val (tekst, sha) = if (cur.code == 200) {
                    val j = JSONObject(cur.body)
                    String(Base64.decode(j.optString("content"), Base64.DEFAULT)) to j.getString("sha")
                } else if (cur.code == 404) "" to null else return false
                val nieuw = merged(tekst, FILES.getValue(file), rijen) ?: return true
                val put = JSONObject().put("message", if (file == "self-report") "Check-in ${rijen.first().getString("timestamp_utc")} (phone)" else "Phone use $maand (phone)")
                    .put("content", Base64.encodeToString(nieuw.toByteArray(), Base64.NO_WRAP))
                if (sha != null) put.put("sha", sha)
                val r = call(context, "PUT", path, put.toString())
                if (r.code in 200..201) return true
                if (r.code != 409 && r.code != 422) return false
            } catch (e: Exception) {
                return false
            }
        }
        return false
    }

    /** Aantal check-ins vandaag (deze maand uit het archief + wat nog in de wachtrij staat). null = geen verbinding. */
    fun checkinsVandaag(context: Context): Int? {
        val vandaag = java.time.LocalDate.now(AMS).toString()
        val tekst = try { lees(context, "data/self-report/${vandaag.take(7)}.csv") } catch (e: Exception) { return null } ?: ""
        val kop = tekst.lineSequence().firstOrNull()?.split(",")?.map { it.trim('"') } ?: emptyList()
        val i = kop.indexOf("timestamp_local")
        val uitArchief = if (i < 0) 0 else tekst.lines().drop(1).count { it.split(",").getOrNull(i)?.startsWith(vandaag) == true }
        return uitArchief + queue(context).count { it.file == "self-report" && it.getString("timestamp_local").startsWith(vandaag) }
    }
}
