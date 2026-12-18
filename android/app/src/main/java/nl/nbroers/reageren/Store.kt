package nl.nbroers.reageren

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.nbroers.reageren.logic.Change
import nl.nbroers.reageren.logic.applyChanges
import nl.nbroers.reageren.logic.objects
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Where the task list lives: the dashboard's Supabase, or a made-up one in the tests. */
interface Remote {
    @Throws(IOException::class, NeedLogin::class) fun read(): JSONArray
    @Throws(IOException::class, NeedLogin::class) fun write(items: JSONArray)
}

/** Writes to a second file first, so a phone that dies halfway never leaves half a file. */
internal fun File.replaceText(text: String) {
    val tmp = File(parentFile, "$name.new")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) { delete(); tmp.renameTo(this) }
}
internal fun File.readOrNull(): String? = try { if (exists()) readText() else null } catch (e: IOException) { null }
private fun array(text: String?) = try { JSONArray(text ?: "[]") } catch (e: Exception) { JSONArray() }

/**
 * The task list with the changes that still wait. A change shows at once and is kept on the phone. Sending always
 * starts from the newest list of the dashboard, so changes made there meanwhile stay.
 */
class TaskQueue(dir: File, private val remote: Remote) {
    private val listFile = File(dir, "tasks.json")
    private val waitFile = File(dir, "changes.json")
    private var known = array(listFile.readOrNull())
    private var changes = array(waitFile.readOrNull()).objects().mapNotNull { Change.from(it) }
    private val sending = Any()

    @Synchronized fun items(): JSONArray = applyChanges(known, changes)
    val waiting: Int @Synchronized get() = changes.size

    @Synchronized fun add(c: Change) { changes = changes + c; save() }
    @Synchronized private fun take() = changes
    @Synchronized private fun store(list: JSONArray, sent: Int) {
        known = list
        changes = changes.drop(sent)
        listFile.replaceText(list.toString())
        save()
    }
    private fun save() = waitFile.replaceText(JSONArray(changes.map { it.toJson() }).toString())
    @Synchronized fun clear() { known = JSONArray(); changes = emptyList(); listFile.delete(); waitFile.delete() }

    /** Fetches the list and sends what waits. false = no connection, everything stays waiting. */
    @Throws(NeedLogin::class)
    fun sync(): Boolean = synchronized(sending) {
        try {
            val fresh = remote.read()
            val todo = take()
            val list = if (todo.isEmpty()) fresh else applyChanges(fresh, todo).also { remote.write(it) }
            store(list, todo.size)
            true
        } catch (e: IOException) { false }
    }
}

/** Everything the screens show, with the last known copy on the phone, so the app also works without a connection. */
object Store {
    data class State(val shared: Shared? = null, val waiting: Int = 0, val offline: Boolean = false, val linked: Boolean = false, val loginExpired: Boolean = false)
    data class Group(val data: JSONObject, val at: Long)

    private val flow = MutableStateFlow(State())
    val state: StateFlow<State> = flow
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var queue: TaskQueue? = null
    private var raw = JSONObject()
    private lateinit var dir: File
    /** Raised after every change on the phone, for the widget. */
    var onChange: (Context) -> Unit = {}

    @Synchronized
    private fun queue(context: Context): TaskQueue {
        queue?.let { return it }
        val app = context.applicationContext
        dir = File(app.filesDir, "store").apply { mkdirs() }
        raw = try { JSONObject(File(dir, "shared.json").readOrNull() ?: "{}") } catch (e: Exception) { JSONObject() }
        return TaskQueue(dir, object : Remote {
            override fun read() = Dash.readTasks(app)
            override fun write(items: JSONArray) = Dash.writeTasks(app, items)
        }).also { queue = it }
    }

    // Canvas check marks that still wait: { id: done }
    private fun canvasWaiting(): JSONObject = try { JSONObject(File(dir, "canvas.json").readOrNull() ?: "{}") } catch (e: Exception) { JSONObject() }
    @Synchronized private fun canvasPut(id: String, done: Boolean?) {
        val o = canvasWaiting()
        if (done == null) o.remove(id) else o.put(id, done)
        File(dir, "canvas.json").replaceText(o.toString())
    }

    @Synchronized
    private fun publish(context: Context, offline: Boolean = flow.value.offline, expired: Boolean = flow.value.loginExpired) {
        val q = queue(context)
        val canvas = canvasWaiting()
        val done = Shared(raw).canvasDone.toMutableSet()
        canvas.keys().forEach { if (canvas.getBoolean(it)) done += it else done -= it }
        val view = JSONObject(raw.toString()).put("todo", q.items()).put("canvasDone", JSONArray(done))
        val linked = Dash.linked(context)
        flow.value = State(if (linked) Shared(view) else null, q.waiting + canvas.length(), offline, linked, expired)
    }

    /** The copy on the phone, straight away. */
    fun load(context: Context) { queue(context); publish(context) }

    fun change(context: Context, c: Change) { queue(context).add(c); publish(context); onChange(context); scope.launch { refreshTasks(context) } }
    fun canvasDone(context: Context, id: String, done: Boolean) { queue(context); canvasPut(id, done); publish(context); onChange(context); scope.launch { refreshTasks(context) } }

    private fun attempt(context: Context, work: () -> Boolean): Boolean {
        val q = queue(context)
        if (!Dash.linked(context)) { publish(context, offline = false, expired = false); return false }
        val ok = try { work() } catch (e: NeedLogin) { publish(context, expired = true); return false } catch (e: IOException) { false }
        publish(context, offline = !ok, expired = false)
        if (!ok && q.waiting > 0) SendLater.schedule(context)
        return ok
    }

    private fun send(context: Context): Boolean {
        val waiting = canvasWaiting()
        for (id in waiting.keys().asSequence().toList()) {
            val done = waiting.getBoolean(id)
            Dash.writeCanvas(context, id, done)
            synchronized(this) {
                val list = Shared(raw).canvasDone.let { if (done) it + id else it - id }
                raw.put("canvasDone", JSONArray(list))
                if (canvasWaiting().opt(id) == done) canvasPut(id, null)
            }
        }
        return queue(context).sync()
    }

    /** Only the tasks (and what waits): every few seconds while the app is on screen. */
    suspend fun refreshTasks(context: Context): Boolean = withContext(Dispatchers.IO) { attempt(context) { send(context) } }

    /** Everything. */
    suspend fun refresh(context: Context): Boolean = withContext(Dispatchers.IO) {
        attempt(context) {
            if (!send(context)) return@attempt false
            val fresh = Dash.read(context) ?: return@attempt false
            synchronized(this@Store) { raw = fresh; File(dir, "shared.json").replaceText(fresh.toString()) }
            true
        }
    }

    /** A file of data/aggregates/: the copy on the phone, fetched again when it's older than an hour. null = nothing yet. */
    @Throws(NeedLogin::class)
    suspend fun aggregate(context: Context, group: String, now: Long = System.currentTimeMillis()): Group? = withContext(Dispatchers.IO) {
        queue(context)
        val file = File(dir, "data-$group.json")
        fun copy() = file.readOrNull()?.let { try { Group(JSONObject(it), file.lastModified()) } catch (e: Exception) { null } }
        if (file.exists() && now - file.lastModified() in 0..3600000L) copy()?.let { return@withContext it }
        try {
            Archief.lees(context, "data/aggregates/$group.json")?.let { JSONObject(it); file.replaceText(it) }
        } catch (e: IOException) { } catch (e: org.json.JSONException) { }
        copy()
    }

    /** After unlinking: nothing of the dashboard or the archive stays on the phone. */
    @Synchronized
    fun forget(context: Context) {
        queue(context).clear()
        raw = JSONObject()
        dir.listFiles()?.forEach { it.delete() }
        publish(context, offline = false, expired = false)
    }
}

/** Sends what waits as soon as there's a connection, also when the app is closed. Filled in with the widget (Widget.kt). */
object SendLater { var schedule: (Context) -> Unit = {} }
