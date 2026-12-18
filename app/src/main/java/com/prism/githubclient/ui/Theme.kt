package com.prism.githubclient.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** 主题：深蓝玻璃语义令牌（参考 apple-design 间距/层级，非克隆 iOS 设置页）。 */
class Palette(dark: Boolean) {
    val bg = if (dark) Color.rgb(11, 18, 32) else Color.rgb(242, 245, 250)
    val surface = if (dark) Color.rgb(22, 32, 52) else Color.WHITE
    val surfaceMuted = if (dark) Color.rgb(30, 43, 68) else Color.rgb(232, 238, 247)
    val text = if (dark) Color.rgb(235, 241, 250) else Color.rgb(18, 28, 45)
    val textDim = if (dark) Color.rgb(150, 166, 190) else Color.rgb(95, 112, 135)
    val accent = Color.rgb(47, 111, 237)
    val danger = Color.rgb(220, 53, 69)
    val border = if (dark) Color.rgb(43, 58, 84) else Color.rgb(214, 224, 238)
    val success = Color.rgb(35, 160, 90)
}

fun Context.palette(): Palette {
    val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    return Palette(dark)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radiusDp: Int = 14, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

fun Context.textView(
    text: String, sizeSp: Float = 15f, color: Int, bold: Boolean = false,
    mono: Boolean = false, gravity: Int = Gravity.START,
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    this.gravity = gravity
    typeface = when {
        mono -> Typeface.MONOSPACE
        bold -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        else -> Typeface.DEFAULT
    }
    setLineSpacing(0f, 1.25f)
}

fun Context.card(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(p.surface, 16, p.border)
    setPadding(dp(16), dp(14), dp(16), dp(14))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(12) }
}

fun Context.scrollColumn(p: Palette): Pair<ScrollView, LinearLayout> {
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(24))
    }
    val scroll = ScrollView(this).apply {
        setBackgroundColor(p.bg)
        addView(col)
    }
    return scroll to col
}

fun Context.spacer(hDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(1, dp(hDp))
}
