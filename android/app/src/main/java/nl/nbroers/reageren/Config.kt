package nl.nbroers.reageren

import android.content.Context

/** Settings, on this device. The file is still called "reageren": that's where 0.9.0 keeps the link with the dashboard. */
class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("reageren", Context.MODE_PRIVATE)

    fun get(key: String): String? = p.getString(key, null)
    fun put(key: String, value: String?) = p.edit().putString(key, value).apply()
    /** Waits until it is written: the app is about to stop. */
    fun putNow(key: String, value: String) { p.edit().putString(key, value).commit() }

    /** 0.9.0 also kept the planner login and the settings of Reply here. Only what this app uses stays. */
    fun cleanUp() {
        val old = p.all.keys - setOf("dash.pw", "archief.token", "checkin.queue", "sun", CRASH, SPACE) - Phone.KEYS - Shop.KEYS - Server.KEYS - AnimeHome.KEYS
        if (old.isNotEmpty()) p.edit().apply { old.forEach { remove(it) } }.apply()
    }
}
