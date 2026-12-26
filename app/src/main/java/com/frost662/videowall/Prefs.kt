package com.frost662.videowall

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** One video in the library. [path] is an absolute file path in app storage. */
data class VideoItem(
    val id: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val durationMs: Long,
) {
    /** False only for items from older builds that still point at the original content:// file. */
    val isCached: Boolean get() = !path.startsWith("content://")
}

class Prefs(context: Context) {

    val sp: SharedPreferences = context.getSharedPreferences("videowall", Context.MODE_PRIVATE)

    var items: List<VideoItem>
        get() {
            val raw = sp.getString(KEY_LIBRARY, null)
            if (raw != null) {
                return try {
                    parseItems(raw)
                } catch (e: Exception) {
                    emptyList()
                }
            }
            // Older builds stored a plain list of content URIs. Keep them so they still play;
            // MainActivity copies them into app storage in the background.
            val legacy = sp.getString(KEY_LEGACY, null) ?: return emptyList()
            val migrated = try {
                val arr = JSONArray(legacy)
                List(arr.length()) { i ->
                    VideoItem(UUID.randomUUID().toString(), "Video ${i + 1}", arr.getString(i), 0L, 0L)
                }
            } catch (e: Exception) {
                emptyList()
            }
            items = migrated
            return migrated
        }
        set(value) {
            val arr = JSONArray()
            value.forEach { v ->
                arr.put(
                    JSONObject()
                        .put("id", v.id)
                        .put("name", v.name)
                        .put("path", v.path)
                        .put("size", v.sizeBytes)
                        .put("duration", v.durationMs)
                )
            }
            sp.edit().putString(KEY_LIBRARY, arr.toString()).apply()
        }

    /** true = fill the screen and crop edges, false = stretch to the screen. */
    var scaleFill: Boolean
        get() = sp.getBoolean("fill", true)
        set(value) {
            sp.edit().putBoolean("fill", value).apply()
        }

    var muted: Boolean
        get() = sp.getBoolean("muted", false)
        set(value) {
            sp.edit().putBoolean("muted", value).apply()
        }

    /** true = pick the next video at random, false = keep playlist order. */
    var shuffle: Boolean
        get() = sp.getBoolean("shuffle", false)
        set(value) {
            sp.edit().putBoolean("shuffle", value).apply()
        }

    /** true = switch videos every [timerMinutes], false = switch when a video ends. */
    var timerMode: Boolean
        get() = sp.getBoolean("timer", false)
        set(value) {
            sp.edit().putBoolean("timer", value).apply()
        }

    var timerMinutes: Int
        get() = sp.getInt("timerMinutes", 15)
        set(value) {
            sp.edit().putInt("timerMinutes", value).apply()
        }

    /** true = pause when the screen is off or the wallpaper is covered. */
    var pauseWhenHidden: Boolean
        get() = sp.getBoolean("pauseHidden", true)
        set(value) {
            sp.edit().putBoolean("pauseHidden", value).apply()
        }

    /** 0 = follow system, 1 = light, 2 = dark. */
    var themeMode: Int
        get() = sp.getInt("theme", 0)
        set(value) {
            sp.edit().putInt("theme", value).apply()
        }

    private fun parseItems(raw: String): List<VideoItem> {
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            VideoItem(
                o.getString("id"),
                o.getString("name"),
                o.getString("path"),
                o.optLong("size", 0L),
                o.optLong("duration", 0L)
            )
        }
    }

    companion object {
        private const val KEY_LIBRARY = "library_v2"
        private const val KEY_LEGACY = "items"
    }
}
