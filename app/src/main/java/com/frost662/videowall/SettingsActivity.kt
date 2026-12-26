package com.frost662.videowall

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

class SettingsActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var palette: Palette

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        palette = paletteFor(this)
        applyWindow(this, palette)

        val column = LinearLayout(this)
        column.orientation = LinearLayout.VERTICAL
        val pad = dp(16f)
        column.setPadding(pad, pad, pad, pad * 2)

        // Header
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(pillButton(this, palette, "Back", false) { finish() }, wrap())
        val title = label(this, palette, "Settings", 22f, bold = true)
        title.setPadding(dp(14f), 0, 0, 0)
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        column.addView(header, matchWrap())

        section(column, "Appearance") { c ->
            choice(c, "Theme", listOf("System", "Light", "Dark"), prefs.themeMode) { i ->
                prefs.themeMode = i
                recreate()
            }
        }

        section(column, "Display") { c ->
            choice(
                c,
                "Video fit",
                listOf("Fill (crop edges)", "Stretch"),
                if (prefs.scaleFill) 0 else 1,
                hint = "Fill keeps proportions and crops the edges. Stretch fills the screen and may distort the video."
            ) { i ->
                prefs.scaleFill = i == 0
            }
        }

        section(column, "Playback") { c ->
            choice(c, "Order", listOf("In order", "Shuffle"), if (prefs.shuffle) 1 else 0) { i ->
                prefs.shuffle = i == 1
            }
            choice(
                c,
                "Switch videos",
                listOf("When a video ends", "On a timer"),
                if (prefs.timerMode) 1 else 0
            ) { i ->
                prefs.timerMode = i == 1
            }
            val minutes = listOf(5, 15, 30, 60)
            val minuteIndex = minutes.indexOf(prefs.timerMinutes).let { if (it < 0) 1 else it }
            choice(
                c,
                "Timer length",
                listOf("5 min", "15 min", "30 min", "60 min"),
                minuteIndex,
                hint = "Used when videos switch on a timer."
            ) { i ->
                prefs.timerMinutes = minutes[i]
            }
            val speeds = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
            val speedIndex = speeds.indexOfFirst { abs(it - prefs.speed) < 0.01f }.let { if (it < 0) 2 else it }
            choice(
                c,
                "Playback speed",
                listOf("0.5x", "0.75x", "1x", "1.25x", "1.5x", "2x"),
                speedIndex,
                hint = "Makes the wallpaper video play slower or faster. Pitch changes with speed."
            ) { i ->
                prefs.speed = speeds[i]
            }
        }

        section(column, "Audio") { c ->
            val levels = listOf(0, 25, 50, 100)
            val levelIndex = levels.indexOf(prefs.volume).let { if (it < 0) 3 else it }
            choice(
                c,
                "Volume",
                listOf("Muted", "25%", "50%", "100%"),
                levelIndex
            ) { i ->
                prefs.volume = levels[i]
            }
        }

        section(column, "Power") { c ->
            choice(
                c,
                "Pause when hidden",
                listOf("On", "Off"),
                if (prefs.pauseWhenHidden) 0 else 1,
                hint = "Pauses when the screen is off or another app covers the wallpaper."
            ) { i ->
                prefs.pauseWhenHidden = i == 0
            }
            choice(
                c,
                "Pause on low battery",
                listOf("On", "Off"),
                if (prefs.pauseLowBattery) 0 else 1,
                hint = "Pauses when the battery is 20% or lower and the phone is not charging."
            ) { i ->
                prefs.pauseLowBattery = i == 0
            }
        }

        section(column, "Library") { c ->
            val items = prefs.items
            val total = items.sumOf { it.sizeBytes }
            c.addView(
                label(
                    this,
                    palette,
                    "${items.size} video(s), ${LibraryFiles.formatSize(total)}. Copies are stored in the app, so the wallpaper keeps working if the originals are deleted.",
                    13f,
                    color = palette.subText
                ),
                matchWrap(bottom = dp(12f))
            )
            c.addView(pillButton(this, palette, "Clear library", false) { clearLibrary() }, wrap())
        }

        val scroll = ScrollView(this)
        scroll.isFillViewport = true
        scroll.background = backgroundDrawable(palette)
        scroll.addView(column)
        setContentView(scroll)
    }

    private fun section(column: LinearLayout, title: String, build: (LinearLayout) -> Unit) {
        column.addView(
            label(this, palette, title.uppercase(), 12f, bold = true, color = palette.subText),
            matchWrap(top = dp(18f), bottom = dp(6f))
        )
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = cardDrawable(this, palette)
        val p = dp(16f)
        card.setPadding(p, p, p, p)
        build(card)
        column.addView(card, matchWrap())
    }

    private fun choice(
        card: LinearLayout,
        title: String,
        options: List<String>,
        selected: Int,
        hint: String? = null,
        onSelect: (Int) -> Unit,
    ) {
        card.addView(label(this, palette, title, 15f, bold = true), matchWrap())
        if (hint != null) {
            card.addView(label(this, palette, hint, 12f, color = palette.subText), matchWrap(top = dp(4f)))
        }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val pills = mutableListOf<TextView>()
        options.forEachIndexed { i, text ->
            val pill = pillButton(this, palette, text, i == selected, 8f) {
                pills.forEachIndexed { j, other -> stylePill(this, other, palette, j == i) }
                onSelect(i)
            }
            pills.add(pill)
            val params = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            params.rightMargin = if (i < options.size - 1) dp(6f) else 0
            row.addView(pill, params)
        }
        card.addView(row, matchWrap(top = dp(8f), bottom = dp(14f)))
    }

    private fun clearLibrary() {
        val old = prefs.clearAll()
        val ctx = applicationContext
        LibraryFiles.background { old.forEach { LibraryFiles.delete(ctx, it) } }
        Toast.makeText(this, "Library cleared", Toast.LENGTH_SHORT).show()
        recreate()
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
