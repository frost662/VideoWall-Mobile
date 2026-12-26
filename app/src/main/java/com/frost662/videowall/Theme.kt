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

/**
 * Glass theme: translucent panels with a thin light border on a soft gradient.
 * Buttons are solid and flat (no neon gradients).
 */
class Palette(
    val dark: Boolean,
    val bgTop: Int,
    val bgBottom: Int,
    val glassTop: Int,
    val glassBottom: Int,
    val sheen: Int,
    val stroke: Int,
    val pillFill: Int,
    val text: Int,
    val subText: Int,
    val primary: Int,
    val onPrimary: Int,
)

private val DARK = Palette(
    dark = true,
    bgTop = 0xFF161B33.toInt(),
    bgBottom = 0xFF07080F.toInt(),
    glassTop = 0x2EFFFFFF,
    glassBottom = 0x14FFFFFF,
    sheen = 0x1FFFFFFF,
    stroke = 0x33FFFFFF,
    pillFill = 0x1FFFFFFF,
    text = 0xFFF3F5FF.toInt(),
    subText = 0xFF9AA2C2.toInt(),
    primary = 0xFFF3F5FF.toInt(),
    onPrimary = 0xFF111426.toInt(),
)

private val LIGHT = Palette(
    dark = false,
    bgTop = 0xFFEEF2FF.toInt(),
    bgBottom = 0xFFF8FAFF.toInt(),
    glassTop = 0xB3FFFFFF.toInt(),
    glassBottom = 0x80FFFFFF.toInt(),
    sheen = 0x66FFFFFF,
    stroke = 0x331A2550,
    pillFill = 0x99FFFFFF.toInt(),
    text = 0xFF111426.toInt(),
    subText = 0xFF5A6285.toInt(),
    primary = 0xFF111426.toInt(),
    onPrimary = 0xFFFFFFFF.toInt(),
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

/** Glass panel: translucent gradient, thin border, and a light sheen at the top. */
fun cardDrawable(context: Context, p: Palette): Drawable {
    val radius = context.dp(22f).toFloat()
    val base = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.glassTop, p.glassBottom))
    base.cornerRadius = radius
    base.setStroke(context.dp(1f), p.stroke)
    val sheen = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(p.sheen, 0x00FFFFFF))
    sheen.cornerRadius = radius
    return LayerDrawable(arrayOf<Drawable>(base, sheen))
}

/** Solid primary pill when [selected], otherwise a glass pill. */
fun pillDrawable(context: Context, p: Palette, selected: Boolean): Drawable {
    val radius = context.dp(16f).toFloat()
    return if (selected) {
        val base = GradientDrawable()
        base.cornerRadius = radius
        base.setColor(p.primary)
        RippleDrawable(ColorStateList.valueOf(0x33808080), base, null)
    } else {
        val base = GradientDrawable()
        base.cornerRadius = radius
        base.setColor(p.pillFill)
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
    pill.setTextColor(if (selected) p.onPrimary else p.text)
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
    val padV = context.dp(13f)
    val padH = context.dp(padDp)
    pill.setPadding(padH, padV, padH, padV)
    stylePill(context, pill, p, primary)
    pill.isClickable = true
    pill.setOnClickListener { onClick() }
    return pill
}
