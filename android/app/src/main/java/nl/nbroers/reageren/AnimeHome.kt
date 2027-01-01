package nl.nbroers.reageren

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.nbroers.reageren.logic.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** How the anime app on the home server is reached, or a made-up one in the tests. IOException = not reachable. */
interface AnimeRemote {
    @Throws(IOException::class) fun get(path: String): HttpResult
    @Throws(IOException::class) fun post(path: String, body: JSONObject): HttpResult
}

/** The real one: the address at home first, then the Tailscale one. Whichever answered last is tried first. */
class HomeRemote(private val addresses: () -> List<String>) : AnimeRemote {
    @Volatile var base: String? = null; private set

    /** Only an address that says it is the anime app gets anything: away from home the same number may be something else. */
    private fun find(): String {
        val all = addresses().map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }
        for (a in all.sortedBy { it != base }) {
            try {
                val r = call("GET", "$a/api/version", null, 2500)
                if (r.code == 200 && JSONObject(r.body).has("version")) { base = a; return a }
            } catch (e: IOException) { } catch (e: org.json.JSONException) { } catch (e: IllegalArgumentException) { } catch (e: ClassCastException) { }
        }
        base = null
        throw IOException("The server can't be reached.")
    }

    override fun get(path: String): HttpResult {
        if (path == "api/version") return call("GET", "${find()}/$path", null)
        val used = base ?: find()
        // The phone may have left home since: look once for the other address
        return try { call("GET", "$used/$path", null) } catch (e: IOException) { call("GET", "${find()}/$path", null) }
    }
    // Never sent twice: a POST that fails may have arrived
    override fun post(path: String, body: JSONObject): HttpResult = try { call("POST", "${base ?: find()}/$path", body.toString()) } catch (e: IOException) { base = null; throw e }

    private fun call(method: String, url: String, body: String?, wait: Int = 8000): HttpResult {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = minOf(wait, 4000)
            // Some answers wait for AniList or Radarr on the server
            c.readTimeout = if (wait < 8000) wait else 60000
            c.instanceFollowRedirects = false
            if (body != null) { c.doOutput = true; c.setRequestProperty("Content-Type", "application/json"); c.outputStream.use { it.write(body.toByteArray()) } }
            val code = c.responseCode
            return HttpResult(code, (if (code < 400) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
        } finally { c.disconnect() }
    }
}

/** An answer of the server that is kept on the phone. */
data class AnimePage(val body: JSONObject, val at: Long)

data class AnimeState(
    /** null = never fetched */
    val library: List<Anime>? = null, val at: Long = 0, val offline: Boolean = false, val waiting: Int = 0,
    val pages: Map<String, AnimePage> = emptyMap(), /** Something the server refused. */ val problem: String? = null, val address: String? = null,
) {
    val mine: Map<Int, Anime> by lazy { library.orEmpty().associateBy { it.id } }
}

/**
 * The list with the changes that still wait, and a copy of everything that was fetched. A change shows at once;
 * sending always starts from the newest list of the server, so what was changed there meanwhile stays.
 */
class AnimeBox(private val dir: File, private val remote: AnimeRemote, private val clock: () -> Long = System::currentTimeMillis) {
    private val listFile = File(dir, "library.json")
    private val waitFile = File(dir, "waiting.json")
    private var known: List<JSONObject>? = null
    private var at = 0L
    private var rev = ""
    private var edits: List<Edit> = emptyList()
    private val pages = HashMap<String, AnimePage>()
    private var offline = false
    private var problem: String? = null
    private var uid = 0L
    private var inFlight = 0L
    private val sending = Any()
    private val flow = MutableStateFlow(AnimeState())
    val state: StateFlow<AnimeState> = flow

    init {
        dir.mkdirs()
        listFile.readOrNull()?.let { text -> runCatching { JSONObject(text) }.getOrNull() }?.let { known = it.optJSONArray("items").objects(); at = it.optLong("at"); rev = it.optString("rev") }
        waitFile.readOrNull()?.let { text -> runCatching { JSONArray(text) }.getOrNull() }?.let { a -> edits = a.objects().mapNotNull { Edit.from(it) } }
        uid = maxOf(clock(), edits.maxOfOrNull { it.uid } ?: 0)
        File(dir, "pages").listFiles()?.forEach { f ->
            runCatching { JSONObject(f.readText()) }.getOrNull()?.let { pages[it.getString("path")] = AnimePage(it.getJSONObject("body"), it.optLong("at")) }
        }
        publish()
    }

    @Synchronized private fun publish() {
        flow.value = AnimeState(known?.let { list -> applyEdits(list, edits, clock(), today()).map { Anime(it) } }, at, offline, edits.size, pages.toMap(), problem, (remote as? HomeRemote)?.base)
    }
    private fun today() = LocalDate.now()
    @Synchronized private fun saveEdits() = waitFile.replaceText(JSONArray(edits.map { it.toJson() }).toString())
    @Synchronized private fun saveList() { known?.let { listFile.replaceText(JSONObject().put("at", at).put("rev", rev).put("items", JSONArray(it)).toString()) } }

    // ---------- Changing ----------
    /**
     * Changes the fields in [patch] of a title; [show] is needed when it isn't on your list yet. A higher episode
     * on its own counts as watching and can never lower the count. Returns how to undo it.
     */
    @Synchronized fun change(id: Int, patch: JSONObject, show: JSONObject? = null): () -> Unit {
        val old = state.value.mine[id]?.json
        val listed = old != null
        if (!listed && show == null) return {}
        val up = patch.length() == 1 && patch.has("ep") && patch.optInt("ep") > (old?.optInt("ep") ?: 0)
        val e = Edit(++uid, id, if (up) Edit.Kind.UP else Edit.Kind.SET, patch, listed = listed, show = if (listed) null else show)
        // A newer choice for the same fields replaces the one still waiting
        val same = patch.keys().asSequence().toSet()
        val replaced = edits.filter { x -> x.id == id && x.uid != inFlight && x.listed == e.listed && x.kind == e.kind && (up || x.patch.keys().asSequence().toSet() == same) }
        edits = edits - replaced.toSet() + e
        problem = null
        saveEdits(); publish()
        return {
            synchronized(this) {
                if (edits.any { it.uid == e.uid } && inFlight != e.uid) edits = edits.filter { it.uid != e.uid } + replaced
                else edits = edits + if (old == null) Edit(++uid, id, Edit.Kind.REMOVE) else restoreEdit(++uid, id, old, patch, today())
                saveEdits(); publish()
            }
        }
    }

    @Synchronized fun remove(id: Int): () -> Unit {
        val old = state.value.mine[id]?.json ?: return {}
        val waiting = edits.filter { it.id == id && it.uid != inFlight }
        val e = Edit(++uid, id, Edit.Kind.REMOVE)
        edits = edits - waiting.toSet() + e
        saveEdits(); publish()
        return {
            synchronized(this) {
                if (edits.any { it.uid == e.uid } && inFlight != e.uid) edits = edits.filter { it.uid != e.uid } + waiting
                // Already gone on the server: it keeps what was removed
                else edits = edits + Edit(++uid, id, Edit.Kind.BACK, listed = false, show = old)
                saveEdits(); publish()
            }
        }
    }

    // ---------- Sending and fetching ----------
    /** Sends what waits and fetches the list when it changed. false = the server isn't reachable. */
    fun sync(): Boolean = synchronized(sending) {
        try {
            val version = remote.get("api/version")
            if (version.code != 200) throw IOException("error ${version.code}")
            val fresh = JSONObject(version.body).optString("rev")
            if (known == null || edits.isNotEmpty() || fresh.isEmpty() || fresh != rev) fetchList()
            send()
            synchronized(this) { offline = false; at = clock(); rev = if (edits.isEmpty()) fresh else ""; saveList(); publish() }
            true
        } catch (e: IOException) { fail() } catch (e: org.json.JSONException) { fail() } finally { inFlight = 0 }
    }
    private fun fail(): Boolean { synchronized(this) { offline = true; saveList(); publish() }; return false }

    private fun fetchList() {
        val r = remote.get("api/library")
        if (r.code != 200) throw IOException("error ${r.code}")
        val list = JSONArray(r.body).objects()
        synchronized(this) { known = list; at = clock() }
    }

    private fun send() {
        val blocked = HashSet<Int>()
        for (e in synchronized(this) { edits }) {
            if (e.id in blocked) continue
            synchronized(this) { if (edits.none { it.uid == e.uid }) null else { inFlight = e.uid; e } } ?: continue
            val server = known.orEmpty().firstOrNull { it.optInt("id") == e.id }
            val call = request(e, server)
            if (call != null) {
                val r = remote.post(call.first, call.second)
                if (r.code == 200) {
                    val answer = JSONObject(r.body)
                    synchronized(this) {
                        val rest = known.orEmpty().filter { it.optInt("id") != e.id }
                        known = if (call.first == "api/delete") rest else rest + answer
                    }
                } else {
                    val why = runCatching { JSONObject(r.body).optString("error") }.getOrNull().orEmpty().ifEmpty { "The server said no (${r.code})." }
                    synchronized(this) { problem = why }
                    // It will never be taken: drop it. Anything else is tried again later, in the same order
                    // A film that Radarr doesn't take stays refused, so it doesn't hold up what comes after
                    val film = r.code == 502 && e.patch.length() == 1 && e.patch.has("sonarr")
                    if (!film && r.code !in listOf(400, 404, 409, 415)) { blocked += e.id; inFlight = 0; continue }
                }
            }
            synchronized(this) { edits = edits.filter { it.uid != e.uid }; inFlight = 0; saveEdits(); saveList(); publish() }
        }
    }

    /** Fetches /api/[path], unless the copy is younger than [age]. An error to show, or null. */
    fun load(path: String, age: Long): String? {
        val have = synchronized(this) { pages[path] }
        if (have != null && clock() - have.at < age && !have.body.optBoolean("busy")) return null
        return try {
            val r = remote.get("api/$path")
            val body = JSONObject(r.body)
            if (r.code != 200) return body.optString("error").ifEmpty { "The server said no (${r.code})." }
            synchronized(this) {
                val page = AnimePage(body, clock())
                pages[path] = page
                val folder = File(dir, "pages").apply { mkdirs() }
                File(folder, "%08x.json".format(path.hashCode())).replaceText(JSONObject().put("path", path).put("at", page.at).put("body", body).toString())
                folder.listFiles()?.sortedByDescending { it.lastModified() }?.drop(60)?.forEach { it.delete() }
                publish()
            }
            null
        } catch (e: IOException) { fail(); "The server can't be reached." } catch (e: org.json.JSONException) { "The server gave an answer that can't be read." }
    }

    /** Something that only works while the server is there. The second value is the error. */
    fun post(path: String, body: JSONObject): Pair<JSONObject?, String?> = try {
        val r = remote.post(path, body)
        val answer = JSONObject(r.body)
        if (r.code == 200) { synchronized(this) { rev = "" }; answer to null } else null to answer.optString("error").ifEmpty { "The server said no (${r.code})." }
    } catch (e: IOException) { null to "The server can't be reached." } catch (e: org.json.JSONException) { null to "The server gave an answer that can't be read." }
}

/** What the anime screens can do outside themselves. MainActivity has [PhoneAnime], the tests a made-up one. */
interface AnimeActions {
    suspend fun sync()
    fun change(id: Int, patch: JSONObject, show: JSONObject? = null): () -> Unit
    fun remove(id: Int): () -> Unit
    suspend fun load(path: String, age: Long): String?
    suspend fun post(path: String, body: JSONObject): Pair<JSONObject?, String?>
    /** At home, away. */
    fun addresses(): Pair<String, String>
    fun setAddresses(home: String, away: String)
    /** The two limits of "Should I start this?": the rating Melchior wants, the hours Balthasar allows. */
    fun limits(): Pair<Double, Double>
    fun setLimits(rating: Double, hours: Double)
    fun open(url: String)
}

/** The anime app of the home server on this phone. */
object AnimeHome {
    const val HOME = "http://192.168.2.211:8585"
    const val AWAY = "http://server:8585"
    const val HOME_KEY = "anime.home"; const val AWAY_KEY = "anime.away"; const val BAR = "anime.bar"; const val HOURS = "anime.hours"
    val KEYS = setOf(HOME_KEY, AWAY_KEY, BAR, HOURS)
    const val JOB = 5

    @Volatile private var box: AnimeBox? = null
    fun box(context: Context): AnimeBox = box ?: synchronized(this) {
        box ?: context.applicationContext.let { app ->
            AnimeBox(File(app.filesDir, "anime"), HomeRemote { listOf(Prefs(app).get(HOME_KEY) ?: HOME, Prefs(app).get(AWAY_KEY) ?: AWAY) }).also { box = it }
        }
    }

    suspend fun sync(context: Context) = withContext(Dispatchers.IO) { box(context).sync(); schedule(context) }

    /** While something waits, the phone tries every quarter of an hour. */
    fun schedule(context: Context) {
        val jobs = context.getSystemService(JobScheduler::class.java) ?: return
        if (box(context).state.value.waiting == 0) jobs.cancel(JOB)
        else if (jobs.getPendingJob(JOB) == null)
            jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, AnimeJob::class.java)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).setPeriodic(15 * 60000L).build())
    }
}

class PhoneAnime(private val app: Context) : AnimeActions {
    override suspend fun sync() = AnimeHome.sync(app)
    override fun change(id: Int, patch: JSONObject, show: JSONObject?): () -> Unit = AnimeHome.box(app).change(id, patch, show).also { soon() }.let { undo -> { undo(); soon() } }
    override fun remove(id: Int): () -> Unit = AnimeHome.box(app).remove(id).also { soon() }.let { undo -> { undo(); soon() } }
    private fun soon() { AnimeHome.schedule(app); appScope.launch { AnimeHome.sync(app) } }
    override suspend fun load(path: String, age: Long) = withContext(Dispatchers.IO) { AnimeHome.box(app).load(path, age) }
    override suspend fun post(path: String, body: JSONObject) = withContext(Dispatchers.IO) { AnimeHome.box(app).post(path, body) }
    override fun addresses() = (Prefs(app).get(AnimeHome.HOME_KEY) ?: AnimeHome.HOME) to (Prefs(app).get(AnimeHome.AWAY_KEY) ?: AnimeHome.AWAY)
    override fun setAddresses(home: String, away: String) {
        Prefs(app).put(AnimeHome.HOME_KEY, home.trim().takeIf { it != AnimeHome.HOME }); Prefs(app).put(AnimeHome.AWAY_KEY, away.trim().takeIf { it != AnimeHome.AWAY }); soon()
    }
    override fun limits() = (Prefs(app).get(AnimeHome.BAR)?.toDoubleOrNull() ?: 8.2) to (Prefs(app).get(AnimeHome.HOURS)?.toDoubleOrNull() ?: 5.0)
    override fun setLimits(rating: Double, hours: Double) { Prefs(app).put(AnimeHome.BAR, rating.toString()); Prefs(app).put(AnimeHome.HOURS, hours.toString()) }
    override fun open(url: String) {
        runCatching { app.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

class AnimeJob : JobService() {
    private var running: kotlinx.coroutines.Job? = null
    override fun onStartJob(params: JobParameters): Boolean {
        val app = applicationContext
        running = appScope.launch {
            AnimeHome.sync(app)
            jobFinished(params, false)
        }
        return true
    }
    override fun onStopJob(params: JobParameters): Boolean { running?.cancel(); return false }
}
