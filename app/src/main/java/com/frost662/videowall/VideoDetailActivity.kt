package com.frost662.videowall

import android.app.Activity
import android.graphics.Outline
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Minimal video screen: preview, wallpaper mode, set button, and reorder/remove. */
class VideoDetailActivity : Activity() {

    companion object {
        const val EXTRA_ID = "video_id"
    }

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette
    private lateinit var videoId: String
    private lateinit var infoText: TextView
    private var onlyThisVideo = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        palette = paletteFor(this)
        applyWindow(this, palette)

        val item = prefs.items.find { it.id == intent.getStringExtra(EXTRA_ID) }
        if (item == null) {
            Toast.makeText(this, "That video is no longer in your library", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        videoId = item.id
        onlyThisVideo = prefs.wallpaperOnly

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val pad = dp(20f)
        column.setPadding(pad, pad, pad, pad)

        // Back
        column.addView(
            pillButton(this, palette, "Back", false) { finish() },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        // Preview
        val cover = ImageView(this)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        cover.setBackgroundColor(0x33808080)
        cover.clipToOutline = true
        val radius = dp(24f).toFloat()
        cover.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        val coverFrame = RatioFrame(this, 1.25f)
        coverFrame.addView(
            cover,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        column.addView(coverFrame, matchWrap(top = dp(16f)))
        LibraryFiles.loadThumbInto(this, item, cover, main)

        column.addView(label(this, palette, item.name, 18f, bold = true), matchWrap(top = dp(16f)))
        infoText = label(this, palette, info(), 13f, color = palette.subText)
        column.addView(infoText, matchWrap(top = dp(4f)))

        // Mode: whole playlist or only this video
        val modes = LinearLayout(this)
        modes.orientation = LinearLayout.HORIZONTAL
        val modePills = mutableListOf<TextView>()
        listOf("Playlist", "Only this video").forEachIndexed { i, text ->
            val pill = pillButton(this, palette, text, (i == 1) == onlyThisVideo, 10f) {
                onlyThisVideo = i == 1
                modePills.forEachIndexed { j, p -> stylePill(this, p, palette, j == i) }
            }
            modePills.add(pill)
            modes.addView(pill, weightedParams(if (i == 0) 8 else 0))
        }
        column.addView(modes, matchWrap(top = dp(24f)))

        // Primary action
        column.addView(
            pillButton(this, palette, "Set as wallpaper", true) { choose() },
            matchWrap(top = dp(12f))
        )

        // Secondary actions
        val actions = LinearLayout(this)
        actions.orientation = LinearLayout.HORIZONTAL
        actions.addView(pillButton(this, palette, "Earlier", false, 8f) { move(-1) }, weightedParams(8))
        actions.addView(pillButton(this, palette, "Later", false, 8f) { move(1) }, weightedParams(8))
        actions.addView(pillButton(this, palette, "Remove", false, 8f) { remove() }, weightedParams(0))
        column.addView(actions, matchWrap(top = dp(12f)))

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.background = backgroundDrawable(palette)
        scroll.addView(column)
        setContentView(scroll)
    }

    private fun choose() {
        val item = prefs.items.find { it.id == videoId } ?: return
        prefs.wallpaperId = item.id
        prefs.wallpaperOnly = onlyThisVideo
        openWallpaperChooser(this)
    }

    private fun move(delta: Int) {
        val list = prefs.items.toMutableList()
        val pos = list.indexOfFirst { it.id == videoId }
        val target = pos + delta
        if (pos < 0 || target !in list.indices) return
        val tmp = list[pos]
        list[pos] = list[target]
        list[target] = tmp
        prefs.items = list
        infoText.text = info()
    }

    private fun remove() {
        val removed = prefs.removeItem(videoId) ?: return
        val app = applicationContext
        LibraryFiles.background { LibraryFiles.delete(app, removed) }
        finish()
    }

    private fun info(): String {
        val items = prefs.items
        val pos = items.indexOfFirst { it.id == videoId }
        val item = items.getOrNull(pos) ?: return ""
        val size = LibraryFiles.formatSize(item.sizeBytes)
        val duration = LibraryFiles.formatDuration(item.durationMs)
        return "${pos + 1} of ${items.size} · $size · $duration"
    }

    private fun weightedParams(rightMarginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = if (rightMarginDp > 0) dp(rightMarginDp.toFloat()) else 0
        }

    private fun matchWrap(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply {
                topMargin = top
                bottomMargin = bottom
            }
}
