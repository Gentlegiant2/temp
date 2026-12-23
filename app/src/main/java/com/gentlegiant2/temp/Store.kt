package com.gentlegiant2.temp

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class Store(context: Context) {
    private val prefs = context.getSharedPreferences("p", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) = prefs.edit().putBoolean("enabled", value).apply()

    private fun all() = JSONObject(prefs.getString("profiles", "{}")!!)

    fun packages(): List<String> = all().keys().asSequence().toList()

    fun profile(pkg: String): Profile? = all().optJSONObject(pkg)?.let { profileFrom(it) }

    fun save(pkg: String, p: Profile) {
        prefs.edit().putString("profiles", all().put(pkg, p.toJson()).toString()).apply()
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

    fun watch(listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs.registerOnSharedPreferenceChangeListener(listener)

    companion object { const val TAG = "temp-alerts" }
}
