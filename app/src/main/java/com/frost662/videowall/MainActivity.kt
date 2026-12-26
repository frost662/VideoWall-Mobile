package com.frost662.videowall

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette
    private lateinit var adapter: LibraryAdapter
    private lateinit var countText: TextView
    private lateinit var emptyText: TextView
    private lateinit var statusText: TextView
    private val thumbs = LruCache<String, Bitmap>(40)
    private val main = Handler(Looper.getMainLooper())
    private var shownDark = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        palette = paletteFor(this)
        shownDark = palette.dark
        applyWindow(this, palette)

        val pad = dp(16f)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = backgroundDrawable(palette)
        root.setPadding(pad, pad, pad, pad)

        // Header: title, library summary and settings button
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.addView(label(this, palette, "VideoWall", 26f, bold = true))
        countText = label(this, palette, "", 13f, color = palette.subText)
        titles.addView(countText)

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(
            titles,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        header.addView(
            pillButton(this, palette, "Settings", false) {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Playlist cards
        adapter = LibraryAdapter()
        val list = ListView(this)
        list.divider = ColorDrawable(0x00000000)
        list.dividerHeight = dp(12f)
        list.isVerticalScrollBarEnabled = false
        list.clipToPadding = false
        list.setPadding(0, dp(12f), 0, dp(12f))
        list.adapter = adapter

        emptyText = label(
            this, palette,
            "No videos yet.\nTap \"Add videos\" to build your playlist.",
            15f, color = palette.subText
        )
        emptyText.gravity = Gravity.CENTER

        val listHolder = FrameLayout(this)
        listHolder.addView(
            list,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        listHolder.addView(
            emptyText,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        )

        statusText = label(this, palette, "", 13f, color = palette.subText)
        statusText.visibility = View.GONE

        // Bottom actions
        val bottom = LinearLayout(this)
        bottom.orientation = LinearLayout.HORIZONTAL
        val addButton = pillButton(this, palette, "Add videos", true) { pickVideos() }
        val setButton = pillButton(this, palette, "Set wallpaper", false) { setAsWallpaper() }
        bottom.addView(
            addButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8f) }
        )
        bottom.addView(
            setButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        root.addView(header)
        root.addView(
            listHolder,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(12f) }
        )
        root.addView(
            statusText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8f) }
        )
        root.addView(
            bottom,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12f) }
        )
        setContentView(root)

        migrateLegacy()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        // Theme may have changed in Settings; rebuild the screen if so.
        if (isDarkMode(this) != shownDark) {
            recreate()
            return
        }
        refresh()
    }

    private fun pickVideos() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivityForResult(intent, REQ_PICK)
    }

    @Deprecated("Deprecated in Activity; kept for a simple, dependency-free build")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK || data == null) return

        val picked = mutableListOf<Uri>()
        val clip = data.clipData
        if (clip != null) {
            for (i in 0 until clip.itemCount) {
                picked.add(clip.getItemAt(i).uri)
            }
        } else {
            data.data?.let { picked.add(it) }
        }
        importVideos(picked)
    }

    /** Copies picked videos into app storage in the background, then adds them to the library. */
    private fun importVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        setStatus("Copying ${uris.size} video(s) into your library...")
        val ctx = applicationContext
        LibraryFiles.background {
            val imported = uris.mapNotNull { LibraryFiles.importUri(ctx, it) }
            main.post {
                prefs.items = prefs.items + imported
                setStatus("")
                if (imported.size < uris.size) {
                    toast("${uris.size - imported.size} video(s) could not be copied")
                }
                refresh()
            }
        }
    }

    /** Copies older-build items (content:// URIs) into app storage so they survive deletion. */
    private fun migrateLegacy() {
        val legacy = prefs.items.filter { !it.isCached }
        if (legacy.isEmpty()) return
        val ctx = applicationContext
        LibraryFiles.background {
            val converted = legacy.associate { old ->
                old.path to LibraryFiles.importUri(ctx, Uri.parse(old.path))
            }
            main.post {
                prefs.items = prefs.items.map { item ->
                    if (item.isCached) item else (converted[item.path] ?: item)
                }
                refresh()
            }
        }
    }

    private fun removeAt(position: Int) {
        val current = prefs.items.toMutableList()
        val item = current.getOrNull(position) ?: return
        current.removeAt(position)
        prefs.items = current
        val ctx = applicationContext
        LibraryFiles.background { LibraryFiles.delete(ctx, item) }
        refresh()
    }

    private fun moveItem(position: Int, delta: Int) {
        val current = prefs.items.toMutableList()
        val target = position + delta
        if (target !in current.indices) return
        val tmp = current[position]
        current[position] = current[target]
        current[target] = tmp
        prefs.items = current
        refresh()
    }

    private fun refresh() {
        val items = prefs.items
        adapter.submit(items)
        val total = items.sumOf { it.sizeBytes }
        countText.text = if (items.isEmpty()) {
            "Your library is empty"
        } else {
            "${items.size} video(s) · ${LibraryFiles.formatSize(total)}"
        }
        emptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun bindThumb(view: ImageView, item: VideoItem) {
        view.tag = item.id
        val cached = thumbs.get(item.id)
        if (cached != null) {
            view.setImageBitmap(cached)
            return
        }
        view.setImageBitmap(null)
        val ctx = applicationContext
        LibraryFiles.background {
            val bmp = LibraryFiles.thumbnail(ctx, item)
            main.post {
                if (bmp != null) thumbs.put(item.id, bmp)
                if (bmp != null && view.tag == item.id) view.setImageBitmap(bmp)
            }
        }
    }

    private fun smallParams(ctx: Context): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { rightMargin = ctx.dp(6f) }

    private fun setStatus(text: String) {
        statusText.text = text
        statusText.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun setAsWallpaper() {
        if (prefs.items.isEmpty()) {
            toast("Add at least one video first")
            return
        }
        val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).putExtra(
            WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT,
            ComponentName(this, VideoWallpaperService::class.java)
        )
        try {
            startActivity(intent)
        } catch (e: Exception) {
            startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER))
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** Card list: thumbnail, name, size and duration, and Up / Down / Remove buttons. */
    private inner class LibraryAdapter : BaseAdapter() {

        private var items: List<VideoItem> = emptyList()

        fun submit(list: List<VideoItem>) {
            items = list
            notifyDataSetChanged()
        }

        override fun getCount(): Int = items.size

        override fun getItem(position: Int): Any? = items[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = items[position]
            val ctx: Context = this@MainActivity

            val card = LinearLayout(ctx)
            card.orientation = LinearLayout.HORIZONTAL
            card.gravity = Gravity.CENTER_VERTICAL
            card.background = cardDrawable(ctx, palette)
            val inner = ctx.dp(12f)
            card.setPadding(inner, inner, inner, inner)

            val thumbSize = ctx.dp(76f)
            val radius = ctx.dp(14f).toFloat()
            val thumb = ImageView(ctx)
            thumb.scaleType = ImageView.ScaleType.CENTER_CROP
            thumb.setBackgroundColor(0x33808080)
            thumb.clipToOutline = true
            thumb.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            card.addView(thumb, LinearLayout.LayoutParams(thumbSize, thumbSize))
            bindThumb(thumb, item)

            val column = LinearLayout(ctx)
            column.orientation = LinearLayout.VERTICAL
            column.setPadding(ctx.dp(14f), 0, 0, 0)

            val title = label(ctx, palette, "${position + 1}. ${item.name}", 16f, bold = true)
            title.maxLines = 1
            title.ellipsize = TextUtils.TruncateAt.END
            column.addView(title)

            val meta = if (item.isCached) {
                "${LibraryFiles.formatSize(item.sizeBytes)} · ${LibraryFiles.formatDuration(item.durationMs)}"
            } else {
                "Not cached - tap Remove and add it again"
            }
            column.addView(label(ctx, palette, meta, 12f, color = palette.subText))

            val actions = LinearLayout(ctx)
            actions.orientation = LinearLayout.HORIZONTAL
            actions.setPadding(0, ctx.dp(8f), 0, 0)
            actions.addView(pillButton(ctx, palette, "Up", false, 12f) { moveItem(position, -1) }, smallParams(ctx))
            actions.addView(pillButton(ctx, palette, "Down", false, 12f) { moveItem(position, 1) }, smallParams(ctx))
            actions.addView(pillButton(ctx, palette, "Remove", false, 12f) { removeAt(position) }, smallParams(ctx))
            column.addView(actions)

            card.addView(column, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            return card
        }
    }

    companion object {
        private const val REQ_PICK = 1
    }
}
