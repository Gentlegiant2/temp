package com.gentlegiant2.temp

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** sound: null = keep the app's own, "" = silent, otherwise a URI. vibration: null = keep the app's own. */
data class Profile(val sound: String?, val vibration: LongArray?)

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("p", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    private fun all() = JSONObject(prefs.getString("profiles", "{}")!!)

    fun packages(): List<String> = all().keys().asSequence().toList()

    fun profile(pkg: String): Profile? {
        val o = all().optJSONObject(pkg) ?: return null
        val v = o.optJSONArray("vibration")
        return Profile(
            if (o.has("sound")) o.getString("sound") else null,
            v?.let { a -> LongArray(a.length()) { a.getLong(it) } },
        )
    }

    fun save(pkg: String, p: Profile) {
        val o = JSONObject()
        p.sound?.let { o.put("sound", it) }
        p.vibration?.let { v -> o.put("vibration", JSONArray().apply { v.forEach { put(it) } }) }
        prefs.edit().putString("profiles", all().put(pkg, o).toString()).apply()
    }

    fun delete(pkg: String) {
        prefs.edit().putString("profiles", all().apply { remove(pkg) }.toString()).apply()
    }

    val log: String get() = prefs.getString("log", "")!!

    /** Records what was played. Never records notification text. */
    fun record(who: String, what: String) {
        Log.i(TAG, "$who: $what")
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  $who: $what"
        val lines = (listOf(line) + log.lines()).filter { it.isNotBlank() }.take(40)
        prefs.edit().putString("log", lines.joinToString("\n")).apply()
    }

    companion object { const val TAG = "temp-alerts" }
}
