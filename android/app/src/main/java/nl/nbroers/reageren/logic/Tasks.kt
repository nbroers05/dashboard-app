package nl.nbroers.reageren.logic

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * The task list is the dashboard's (`todo.items`, see dashboard/widgets/todo.js):
 * { id, text, done, due?, time?, dur?, rep?, en?, hist?, doneAt? }. Fields the app doesn't know stay untouched.
 * Every change on the phone is a [Change], so it can wait for a connection and be applied to the newest list.
 */
sealed interface Change {
    data class Add(val task: JSONObject) : Change
    /** [due]: the day it was ticked for. Without it a repeating task that was already ticked elsewhere would skip a turn. */
    data class Tick(val id: String, val done: Boolean, val at: Long, val due: LocalDate? = null) : Change
    data class Move(val id: String, val due: LocalDate) : Change
    data class Remove(val id: String) : Change

    fun toJson(): JSONObject = when (this) {
        is Add -> JSONObject().put("kind", "add").put("task", task)
        is Tick -> JSONObject().put("kind", "tick").put("id", id).put("done", done).put("at", at).put("due", due?.toString())
        is Move -> JSONObject().put("kind", "move").put("id", id).put("due", due.toString())
        is Remove -> JSONObject().put("kind", "remove").put("id", id)
    }

    companion object {
        fun from(o: JSONObject): Change? = when (o.optString("kind")) {
            "add" -> o.optJSONObject("task")?.let { Add(it) }
            "tick" -> Tick(o.getString("id"), o.getBoolean("done"), o.getLong("at"), dueDay(o))
            "move" -> Move(o.getString("id"), LocalDate.parse(o.getString("due")))
            "remove" -> Remove(o.getString("id"))
            else -> null
        }
    }
}

fun dueDay(t: JSONObject): LocalDate? = t.optString("due").takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

/** The list with the changes in it; the list that came in stays as it was. */
fun applyChanges(items: JSONArray, changes: List<Change>): JSONArray {
    var list = items.objects().map { JSONObject(it.toString()) }
    for (c in changes) when (c) {
        is Change.Add -> if (list.none { it.optString("id") == c.task.optString("id") }) list = list + JSONObject(c.task.toString())
        is Change.Remove -> list = list.filter { it.optString("id") != c.id }
        is Change.Move -> list.filter { it.optString("id") == c.id }.forEach { it.put("due", c.due.toString()) }
        is Change.Tick -> list.filter { it.optString("id") == c.id }.forEach { tick(it, c) }
    }
    return JSONArray(list)
}

private fun tick(t: JSONObject, c: Change.Tick) {
    if (!c.done) {
        // A repeating task goes back to the day it was ticked for, but only for its own tick
        if (t.has("rep") && !t.optBoolean("done")) {
            if (t.optLong("doneAt") != c.at) return
            t.optJSONArray("hist")?.let { if (it.length() > 0) t.put("due", it.remove(it.length() - 1)) }
        }
        t.put("done", false); t.remove("doneAt"); return
    }
    if (t.optLong("doneAt") == c.at) return   // already in there: sent before, but the answer got lost
    val rep = t.optJSONObject("rep"); val due = dueDay(t)
    if (rep != null && c.due != null && due != c.due) return   // already ticked for that day, here or on the dashboard
    t.put("doneAt", c.at)
    if (rep == null || due == null) { t.put("done", true); return }
    // A repeating task moves on to its next day and remembers the day it was done for
    val hist = t.optJSONArray("hist")?.let { a -> (0 until a.length()).map { a.get(it) } } ?: emptyList()
    t.put("hist", JSONArray((hist + due.toString()).takeLast(60)))
    nextOn(rep, maxOf(due, c.at.day()), false, due)?.let { t.put("due", it.toString()) }
    t.put("done", false)
}

private fun newId() = System.currentTimeMillis().toString(36) + (1..4).map { "0123456789abcdefghijklmnopqrstuvwxyz".random() }.joinToString("")

/** [fallbackDay]: the day that is open in the Planner, for a text without a day in it. */
fun newTask(p: Parsed, fallbackDay: LocalDate?): JSONObject {
    val due = if (p.dayGiven || fallbackDay == null) p.due else fallbackDay
    val text = (if (p.exam) "Exam ${p.text}" else p.text).trim().replaceFirstChar { it.uppercase() }
    return JSONObject().put("id", newId()).put("text", text).put("done", false).apply {
        if (due != null) {
            put("due", due.toString())
            p.time?.let { put("time", it.toString()); p.minutes?.let { m -> put("dur", m) } }
            p.rep?.let { put("rep", it) }
        }
        p.energy?.let { put("en", it) }
    }
}
