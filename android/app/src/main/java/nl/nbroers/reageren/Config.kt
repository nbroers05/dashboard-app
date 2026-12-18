package nl.nbroers.reageren

import android.content.Context

/** Settings, on this device. The file is still called "reageren": that's where 0.9.0 keeps the link with the dashboard. */
class Prefs(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("reageren", Context.MODE_PRIVATE)

    fun get(key: String): String? = p.getString(key, null)
    fun put(key: String, value: String?) = p.edit().putString(key, value).apply()
}
