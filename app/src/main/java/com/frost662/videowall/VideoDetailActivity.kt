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

/** Opened by tapping a video card: preview, set as wallpaper, reorder or remove. */
class VideoDetailActivity : Activity() {

    companion object {
        const val EXTRA_ID = "video_id"
    }

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette
    private lateinit var videoId: String
    private lateinit var infoText: TextView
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

        val pad = dp(16f)
        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        column.setPadding(pad, pad, pad, pad * 2)

        // Header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(pillButton(this, palette, "Back", false) { finish() }, wrap())
        val title = label(this, palette, "Video", 22f, bold = true)
        title.setPadding(dp(14f), 0, 0, 0)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        column.addView(header, matchWrap())

        // Preview
        val cover = ImageView(this)
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
        cover.setBackgroundColor(0x33808080)
        cover.clipToOutline = true
        val radius = dp(22f).toFloat()
        cover.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        val coverFrame = RatioFrame(this, 1.25f)
        coverFrame.addView(cover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        column.addView(coverFrame, matchWrap(top = dp(16f)))
        LibraryFiles.loadThumbInto(this, item, cover, main)

        column.addView(label(this, palette, item.name, 19f, bold = true), matchWrap(top = dp(14f)))
        infoText = label(this, palette, info(), 13f, color = palette.subText)
        column.addView(infoText, matchWrap(top = dp(4f)))

        // Wallpaper choice
        column.addView(sectionTitle("Set as wallpaper"), matchWrap(top = dp(18f), bottom = dp(6f)))
        val setCard = card()
        setCard.addView(label(this, palette, "Play from this video", 15f, bold = true), matchWrap())
        setCard.addView(
            label(this, palette, "Starts with this video, then continues through the playlist.", 12f, color = palette.subText),
            matchWrap(top = dp(2f), bottom = dp(10f))
        )
        setCard.addView(pillButton(this, palette, "Set from this video", true) { choose(false) }, matchWrap())

        setCard.addView(
            label(this, palette, "Play only this video", 15f, bold = true),
            matchWrap(top = dp(18f))
        )
        setCard.addView(
            label(this, palette, "Loops this video and ignores the rest of the playlist.", 12f, color = palette.subText),
            matchWrap(top = dp(2f), bottom = dp(10f))
        )
        setCard.addView(pillButton(this, palette, "Set only this video", false) { choose(true) }, matchWrap())
        column.addView(setCard, matchWrap())

        // Organize
        column.addView(sectionTitle("Playlist"), matchWrap(top = dp(18f), bottom = dp(6f)))
        val orderCard = card()
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(pillButton(this, palette, "Move earlier", false, 8f) { move(-1) }, weightedParams(6))
        row.addView(pillButton(this, palette, "Move later", false, 8f) { move(1) }, weightedParams(0))
        orderCard.addView(row, matchWrap())
        orderCard.addView(
            pillButton(this, palette, "Remove from library", false) { remove() },
            matchWrap(top = dp(10f))
        )
        column.addView(orderCard, matchWrap())

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.background = backgroundDrawable(palette)
        scroll.addView(column)
        setContentView(scroll)
    }

    private fun choose(only: Boolean) {
        val item = prefs.items.find { it.id == videoId } ?: return
        prefs.wallpaperId = item.id
        prefs.wallpaperOnly = only
        Toast.makeText(
            this,
            if (only) "Playing only \"${item.name}\"" else "Starting from \"${item.name}\"",
            Toast.LENGTH_SHORT
        ).show()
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
        return "Position ${pos + 1} of ${items.size} · $size · $duration"
    }

    private fun card(): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.background = cardDrawable(this, palette)
        val p = dp(16f)
        c.setPadding(p, p, p, p)
        return c
    }

    private fun sectionTitle(text: String): TextView =
        label(this, palette, text.uppercase(), 12f, bold = true, color = palette.subText)

    private fun weightedParams(rightMarginDp: Int): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            rightMargin = if (rightMarginDp > 0) dp(rightMarginDp.toFloat()) else 0
        }

    private fun wrap(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

    private fun matchWrap(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply {
                topMargin = top
                bottomMargin = bottom
            }
}
