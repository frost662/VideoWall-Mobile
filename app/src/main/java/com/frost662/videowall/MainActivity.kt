package com.frost662.videowall

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var store: PlaylistStore
    private lateinit var adapter: ArrayAdapter<String>
    private val displayNames = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = PlaylistStore(this)

        val pad = (16 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(pad, pad, pad, pad)

        val addButton = Button(this)
        addButton.text = "Add videos"
        addButton.setOnClickListener { pickVideos() }

        val setButton = Button(this)
        setButton.text = "Set as live wallpaper"
        setButton.setOnClickListener { setAsWallpaper() }

        val clearButton = Button(this)
        clearButton.text = "Clear playlist"
        clearButton.setOnClickListener {
            store.items = emptyList()
            refresh()
        }

        val muteBox = CheckBox(this)
        muteBox.text = "Mute video"
        muteBox.isChecked = store.muted
        muteBox.setOnCheckedChangeListener { _, checked -> store.muted = checked }

        val fillBox = CheckBox(this)
        fillBox.text = "Fill screen (crop edges) instead of stretching"
        fillBox.isChecked = store.fillMode
        fillBox.setOnCheckedChangeListener { _, checked -> store.fillMode = checked }

        val label = TextView(this)
        label.text = "Playlist (long-press a video to remove it)"

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, displayNames)
        val list = ListView(this)
        list.adapter = adapter
        list.setOnItemLongClickListener { _, _, position, _ ->
            removeAt(position)
            true
        }

        root.addView(addButton)
        root.addView(setButton)
        root.addView(clearButton)
        root.addView(muteBox)
        root.addView(fillBox)
        root.addView(label)
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        setContentView(root)
        refresh()
    }

    private fun pickVideos() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        startActivityForResult(intent, REQ_PICK)
    }

    @Deprecated("Deprecated in Activity, kept for a simple, dependency-free build")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return

        val picked = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) picked.add(clip.getItemAt(i).uri)
        } else {
            data.data?.let { picked.add(it) }
        }

        var permissionFailed = false
        for (uri in picked) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (e: SecurityException) {
                permissionFailed = true
            }
        }
        if (permissionFailed) {
            toast("Some videos may not be available after a restart")
        }

        store.items = store.items + picked.map { it.toString() }
        refresh()
    }

    private fun removeAt(position: Int) {
        val current = store.items.toMutableList()
        if (position in current.indices) {
            current.removeAt(position)
            store.items = current
            refresh()
        }
    }

    private fun refresh() {
        displayNames.clear()
        store.items.forEach { displayNames.add(displayName(Uri.parse(it))) }
        adapter.notifyDataSetChanged()
    }

    private fun displayName(uri: Uri): String {
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) return cursor.getString(0)
                }
        } catch (e: Exception) {
            // Fall through to the URI path below.
        }
        return uri.lastPathSegment ?: uri.toString()
    }

    private fun setAsWallpaper() {
        if (store.items.isEmpty()) {
            toast("Add at least one video first")
            return
        }
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
        intent.putExtra(
            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            ComponentName(this, VideoWallpaperService::class.java)
        )
        startActivity(intent)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val REQ_PICK = 1
    }
}
