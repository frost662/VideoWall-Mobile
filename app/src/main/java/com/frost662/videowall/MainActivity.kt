package com.frost662.videowall

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette
    private lateinit var adapter: LibraryAdapter
    private lateinit var countText: TextView
    private lateinit var emptyText: TextView
    private lateinit var statusText: TextView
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
        val logo = ImageView(this)
        logo.setImageResource(R.drawable.logo_round)
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        header.addView(logo, LinearLayout.LayoutParams(dp(44f), dp(44f)).apply { rightMargin = dp(12f) })
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(
            pillButton(this, palette, "Settings", false) {
                startActivity(Intent(this, SettingsActivity::class.java))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Playlist grid of covers
        adapter = LibraryAdapter()
        val grid = GridView(this)
        grid.numColumns = 2
        grid.horizontalSpacing = dp(12f)
        grid.verticalSpacing = dp(16f)
        grid.isVerticalScrollBarEnabled = false
        grid.clipToPadding = false
        grid.setPadding(0, dp(8f), 0, dp(12f))
        grid.selector = ColorDrawable(0x00000000)
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, position, _ -> openDetail(position) }

        emptyText = label(
            this, palette,
            "No videos yet.\nTap \"Add videos\" to build your playlist.",
            15f, color = palette.subText
        )
        emptyText.gravity = Gravity.CENTER

        val gridHolder = FrameLayout(this)
        gridHolder.addView(
            grid,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        gridHolder.addView(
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
        val setButton = pillButton(this, palette, "Set wallpaper", false) {
            // Play the whole playlist from the first video.
            prefs.wallpaperId = null
            prefs.wallpaperOnly = false
            openWallpaperChooser(this)
        }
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
            gridHolder,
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

    private fun openDetail(position: Int) {
        val item = prefs.items.getOrNull(position) ?: return
        startActivity(Intent(this, VideoDetailActivity::class.java).putExtra(VideoDetailActivity.EXTRA_ID, item.id))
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

    private fun refresh() {
        val items = prefs.items
        adapter.submit(items)
        val total = items.sumOf { it.sizeBytes }
        countText.text = if (items.isEmpty()) {
            "Your library is empty"
        } else {
            "${items.size} video(s) · ${LibraryFiles.formatSize(total)} · tap a cover to set it"
        }
        emptyText.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
    }

    private fun setStatus(text: String) {
        statusText.text = text
        statusText.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    /** Grid of covers: preview, number, duration badge, and title under each. */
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

            val cell = LinearLayout(ctx)
            cell.orientation = LinearLayout.VERTICAL

            val frame = RatioFrame(ctx, 1.5f)
            val radius = ctx.dp(18f).toFloat()
            val cover = ImageView(ctx)
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            cover.setBackgroundColor(0x33808080)
            cover.clipToOutline = true
            cover.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radius)
                }
            }
            frame.addView(cover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            LibraryFiles.loadThumbInto(ctx, item, cover, main)

            val number = label(ctx, palette, "${position + 1}", 12f, bold = true)
            stylePill(ctx, number, palette, true)
            number.gravity = Gravity.CENTER
            number.setPadding(ctx.dp(8f), ctx.dp(3f), ctx.dp(8f), ctx.dp(3f))
            frame.addView(
                number,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.START)
                    .apply {
                        topMargin = ctx.dp(8f)
                        leftMargin = ctx.dp(8f)
                    }
            )

            val duration = label(ctx, palette, LibraryFiles.formatDuration(item.durationMs), 11f, bold = true)
            duration.setTextColor(0xFFFFFFFF.toInt())
            duration.background = GradientDrawable().apply {
                cornerRadius = ctx.dp(10f).toFloat()
                setColor(0xAA000000.toInt())
            }
            duration.setPadding(ctx.dp(7f), ctx.dp(2f), ctx.dp(7f), ctx.dp(2f))
            frame.addView(
                duration,
                FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.END)
                    .apply {
                        bottomMargin = ctx.dp(8f)
                        rightMargin = ctx.dp(8f)
                    }
            )
            cell.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val title = label(ctx, palette, item.name, 14f, bold = true)
            title.maxLines = 2
            title.ellipsize = TextUtils.TruncateAt.END
            cell.addView(
                title,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { topMargin = ctx.dp(8f) }
            )

            val meta = if (item.isCached) LibraryFiles.formatSize(item.sizeBytes) else "Not cached - re-add it"
            cell.addView(
                label(ctx, palette, meta, 12f, color = palette.subText),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            return cell
        }
    }

    companion object {
        private const val REQ_PICK = 1
    }
}
