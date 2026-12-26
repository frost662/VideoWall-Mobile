package com.frost662.videowall

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.TextView

class Palette(
    val dark: Boolean,
    val bgTop: Int,
    val bgBottom: Int,
    val cardTop: Int,
    val cardBottom: Int,
    val gloss: Int,
    val stroke: Int,
    val text: Int,
    val subText: Int,
    val accentStart: Int,
    val accentEnd: Int,
    val chipFill: Int,
)

private val DARK = Palette(
    dark = true,
    bgTop = 0xFF0E1224.toInt(),
    bgBottom = 0xFF05060D.toInt(),
    cardTop = 0xFF2B3660.toInt(),
    cardBottom = 0xFF131930.toInt(),
    gloss = 0x4DFFFFFF,
    stroke = 0x33FFFFFF,
    text = 0xFFF2F4FF.toInt(),
    subText = 0xFF9AA3C7.toInt(),
    accentStart = 0xFF7C5CFF.toInt(),
    accentEnd = 0xFF3EC7FF.toInt(),
    chipFill = 0x1FFFFFFF,
)

private val LIGHT = Palette(
    dark = false,
    bgTop = 0xFFF4F7FF.toInt(),
    bgBottom = 0xFFD9E3FF.toInt(),
    cardTop = 0xFFFFFFFF.toInt(),
    cardBottom = 0xFFE8EEFF.toInt(),
    gloss = 0xB3FFFFFF.toInt(),
    stroke = 0x221A2550,
    text = 0xFF1A1F36.toInt(),
    subText = 0xFF5B6485.toInt(),
    accentStart = 0xFF6A4DFF.toInt(),
    accentEnd = 0xFF2BB3F5.toInt(),
    chipFill = 0x142A3A7A,
)

fun isDarkMode(context: Context): Boolean = when (Prefs(context).themeMode) {
    1 -> false
    2 -> true
    else -> (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
}

fun paletteFor(context: Context): Palette = if (isDarkMode(context)) DARK else LIGHT

fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

fun applyWindow(activity: Activity, p: Palette) {
    val window = activity.window
    window.statusBarColor = p.bgTop
    window.navigationBarColor = p.bgBottom
    if (Build.VERSION.SDK_INT >= 23) {
        val decor = window.decorView
        val flags = decor.systemUiVisibility
        if (p.dark) {
            decor.systemUiVisibility = flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        } else {
            decor.systemUiVisibility = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }
}

fun backgroundDrawable(p: Palette): Drawable =
    GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.bgTop, p.bgBottom))

/** Glossy card: a vertical gradient with a bright sheen fading out from the top. */
fun cardDrawable(context: Context, p: Palette): Drawable {
    val radius = context.dp(20f).toFloat()
    val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.cardTop, p.cardBottom))
    base.cornerRadius = radius
    base.setStroke(context.dp(1f), p.stroke)
    val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.gloss, 0x00FFFFFF))
    sheen.cornerRadius = radius
    return LayerDrawable(arrayOf<Drawable>(base, sheen))
}

fun pillDrawable(context: Context, p: Palette, selected: Boolean): Drawable {
    val radius = context.dp(18f).toFloat()
    return if (selected) {
        val base = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(p.accentStart, p.accentEnd))
        base.cornerRadius = radius
        val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x66FFFFFF, 0x00FFFFFF))
        sheen.cornerRadius = radius
        RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), LayerDrawable(arrayOf<Drawable>(base, sheen)), null)
    } else {
        val base = GradientDrawable()
        base.cornerRadius = radius
        base.setColor(p.chipFill)
        base.setStroke(context.dp(1f), p.stroke)
        RippleDrawable(ColorStateList.valueOf(0x33808080), base, null)
    }
}

fun label(
    context: Context,
    p: Palette,
    text: String,
    sizeSp: Float,
    bold: Boolean = false,
    color: Int = p.text,
): TextView {
    val tv = TextView(context)
    tv.text = text
    tv.textSize = sizeSp
    tv.setTextColor(color)
    if (bold) tv.typeface = Typeface.DEFAULT_BOLD
    return tv
}

fun stylePill(context: Context, pill: TextView, p: Palette, selected: Boolean) {
    pill.background = pillDrawable(context, p, selected)
    pill.setTextColor(if (selected) 0xFFFFFFFF.toInt() else p.text)
}

fun pillButton(
    context: Context,
    p: Palette,
    text: String,
    primary: Boolean,
    padDp: Float = 16f,
    onClick: () -> Unit,
): TextView {
    val pill = TextView(context)
    pill.text = text
    pill.textSize = 15f
    pill.gravity = Gravity.CENTER
    pill.typeface = Typeface.DEFAULT_BOLD
    val padV = context.dp(12f)
    val padH = context.dp(padDp)
    pill.setPadding(padH, padV, padH, padV)
    stylePill(context, pill, p, primary)
    pill.isClickable = true
    pill.setOnClickListener { onClick() }
    return pill
}
