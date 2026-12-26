package com.frost662.videowall

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/** Saves the playlist (content URIs) and the user's settings in SharedPreferences. */
class PlaylistStore(context: Context) {

    val prefs: SharedPreferences =
        context.getSharedPreferences("videowall", Context.MODE_PRIVATE)

    var items: List<String>
        get() {
            val raw = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
            return try {
                val arr = JSONArray(raw)
                List(arr.length()) { arr.getString(it) }
            } catch (e: Exception) {
                emptyList()
            }
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { arr.put(it) }
            prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
        }

    var muted: Boolean
        get() = prefs.getBoolean(KEY_MUTED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_MUTED, value).apply()
        }

    /** true = fill the screen and crop edges, false = stretch to the screen. */
    var fillMode: Boolean
        get() = prefs.getBoolean(KEY_FILL, true)
        set(value) {
            prefs.edit().putBoolean(KEY_FILL, value).apply()
        }

    companion object {
        private const val KEY_ITEMS = "items"
        private const val KEY_MUTED = "muted"
        private const val KEY_FILL = "fill"
    }
}
