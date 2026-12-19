package com.prism.githubclient.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 设计令牌（v0.7.0）：Muse 设计语言 + FlClash 首页组织方式。
 * 暖白/深灰底、陶土橙单一强调色、大圆角、底色分层轻阴影、衬线大标题。
 * 全站颜色/圆角/间距只在此定义，功能屏只引用令牌。
 */
class Palette(val dark: Boolean) {
    val bg = if (dark) Color.rgb(38, 38, 36) else Color.rgb(250, 249, 245)          // #262624 / #FAF9F5
    val surface = if (dark) Color.rgb(48, 48, 46) else Color.WHITE                    // #30302E
    val surfaceMuted = if (dark) Color.rgb(58, 58, 55) else Color.rgb(243, 241, 234)  // #3A3A37 / #F3F1EA
    val text = if (dark) Color.rgb(240, 238, 230) else Color.rgb(61, 57, 41)          // #F0EEE6 / #3D3929
    val textDim = if (dark) Color.rgb(184, 180, 166) else Color.rgb(115, 112, 95)     // #B8B4A6 / #73705F
    val textFaint = if (dark) Color.rgb(138, 135, 120) else Color.rgb(163, 160, 142)  // #8A8778 / #A3A08E
    val accent = if (dark) Color.rgb(224, 138, 109) else Color.rgb(217, 119, 87)      // #E08A6D / #D97757
    val accentSoft = if (dark) Color.rgb(69, 51, 43) else Color.rgb(247, 232, 225)    // #45332B / #F7E8E1
    val onAccent = Color.rgb(255, 247, 242)                                           // #FFF7F2
    val danger = if (dark) Color.rgb(224, 138, 123) else Color.rgb(188, 91, 76)       // #E08A7B / #BC5B4C
    val dangerSoft = if (dark) Color.rgb(68, 48, 44) else Color.rgb(248, 233, 229)    // #44302C / #F8E9E5
    val border = if (dark) Color.rgb(62, 62, 58) else Color.rgb(234, 231, 220)        // #3E3E3A / #EAE7DC
    val success = if (dark) Color.rgb(147, 188, 150) else Color.rgb(94, 140, 97)      // #93BC96 / #5E8C61
    val successSoft = if (dark) Color.rgb(46, 59, 46) else Color.rgb(231, 239, 228)
    val amber = if (dark) Color.rgb(217, 179, 106) else Color.rgb(185, 138, 47)
    val amberSoft = if (dark) Color.rgb(64, 56, 31) else Color.rgb(246, 238, 221)

    companion object {
        const val R_CARD = 20
        const val R_ROW = 16
        const val R_INPUT = 16
        const val R_PILL = 999
        const val PAD_PAGE = 20
        const val GAP_CARD = 11
    }
}

fun Context.palette(): Palette {
    val dark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    return Palette(dark)
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radiusDp: Int = Palette.R_ROW, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(dp(1), stroke)
    }

fun Context.textView(
    text: String, sizeSp: Float = 15f, color: Int, bold: Boolean = false,
    mono: Boolean = false, gravity: Int = Gravity.START, serif: Boolean = false,
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
    setTextColor(color)
    this.gravity = gravity
    typeface = when {
        mono -> Typeface.MONOSPACE
        serif -> Typeface.create(Typeface.SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        bold -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        else -> Typeface.DEFAULT
    }
    setLineSpacing(0f, 1.3f)
}

/** 大标题：系统衬线（不打包字体）。 */
fun Context.bigTitle(p: Palette, text: String): TextView =
    textView(text, 27f, p.text, serif = true)

fun Context.card(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(p.surface, Palette.R_CARD)
    elevation = dp(2).toFloat()
    setPadding(dp(17), dp(15), dp(17), dp(14))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(Palette.GAP_CARD) }
}

fun Context.scrollColumn(p: Palette): Pair<ScrollView, LinearLayout> {
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Palette.PAD_PAGE), dp(10), dp(Palette.PAD_PAGE), dp(28))
    }
    val scroll = ScrollView(this).apply {
        setBackgroundColor(p.bg)
        isFillViewport = true
        addView(col)
    }
    return scroll to col
}

fun Context.spacer(hDp: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(1, dp(hDp))
}

/** 状态胶囊（私有/公开/预发布等）。 */
fun Context.badge(p: Palette, label: String, bg: Int = p.surfaceMuted, fg: Int = p.textDim): TextView =
    textView(label, 11f, fg).apply {
        background = rounded(bg, Palette.R_PILL)
        setPadding(dp(9), dp(3), dp(9), dp(3))
    }

/** 分组列表行：图标 + 标题 + 副标题 + 右箭头（详情/设置统一形态）。 */
fun Context.navRow(
    p: Palette, iconRes: Int?, title: String, subtitle: String? = null,
    trailing: String? = null, danger: Boolean = false, onClick: () -> Unit,
): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(16), dp(13), dp(14), dp(13))
        isClickable = true
        setOnClickListener { onClick() }
    }
    if (iconRes != null) {
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(if (danger) p.dangerSoft else p.accentSoft, 12)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(13) }
            addView(ImageView(this@navRow).apply {
                setImageResource(iconRes)
                setColorFilter(if (danger) p.danger else p.accent)
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
            })
        })
    }
    row.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(title, 15f, if (danger) p.danger else p.text, bold = false))
        if (!subtitle.isNullOrBlank()) addView(textView(subtitle, 12.5f, p.textFaint))
    })
    if (!trailing.isNullOrBlank()) {
        row.addView(textView(trailing, 13f, p.textFaint).apply { setPadding(0, 0, dp(6), 0) })
    }
    row.addView(textView("›", 20f, p.textFaint))
    return row
}

/** 分组容器：一张卡装多行，行间柔和分隔线。 */
fun Context.groupCard(p: Palette, rows: List<View>): LinearLayout {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(p.surface, Palette.R_CARD)
        elevation = dp(2).toFloat()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    rows.forEachIndexed { i, r ->
        if (i > 0) box.addView(View(this).apply {
            setBackgroundColor(p.border)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { leftMargin = dp(16); rightMargin = dp(16) }
        })
        box.addView(r)
    }
    return box
}

/** 分区小标题（分组上方）。 */
fun Context.groupLabel(p: Palette, text: String): TextView =
    textView(text, 13f, p.textFaint, bold = true).apply {
        setPadding(dp(4), dp(14), 0, dp(8))
    }

/** 空状态：居中柔和文案。 */
fun Context.emptyState(p: Palette, text: String): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    setPadding(dp(24), dp(48), dp(24), dp(48))
    addView(textView(text, 15f, p.textFaint, gravity = Gravity.CENTER))
}

/** 加载骨架：三张占位卡（无缓存首载用）。 */
fun Context.skeleton(p: Palette): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    repeat(3) {
        addView(LinearLayout(this@skeleton).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(p.surface, Palette.R_CARD)
            setPadding(dp(17), dp(16), dp(17), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(Palette.GAP_CARD) }
            addView(View(this@skeleton).apply {
                background = rounded(p.surfaceMuted, 6)
                layoutParams = LinearLayout.LayoutParams(dp(160), dp(16))
            })
            addView(spacer(10))
            addView(View(this@skeleton).apply {
                background = rounded(p.surfaceMuted, 6)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(12)
                )
            })
            addView(spacer(8))
            addView(View(this@skeleton).apply {
                background = rounded(p.surfaceMuted, 6)
                layoutParams = LinearLayout.LayoutParams(dp(110), dp(12))
            })
        })
    }
}

/** 语言色点颜色（GitHub linguist 常用色，柔和版）。 */
fun languageColor(lang: String?): Int = when (lang) {
    "Kotlin" -> Color.rgb(169, 123, 255)
    "Java" -> Color.rgb(176, 114, 25)
    "TypeScript" -> Color.rgb(49, 120, 198)
    "JavaScript" -> Color.rgb(220, 196, 60)
    "Python" -> Color.rgb(53, 114, 165)
    "Go" -> Color.rgb(0, 173, 216)
    "Rust" -> Color.rgb(222, 165, 132)
    "C", "C++" -> Color.rgb(243, 75, 125)
    "HTML" -> Color.rgb(227, 76, 38)
    "CSS" -> Color.rgb(86, 61, 124)
    "Shell" -> Color.rgb(137, 224, 81)
    "Vue" -> Color.rgb(65, 184, 131)
    "Dart" -> Color.rgb(0, 180, 171)
    "Swift" -> Color.rgb(240, 81, 56)
    else -> Color.rgb(163, 160, 142)
}

/** ISO 时间转相对时间（x 分钟前/昨天/x 天前），解析失败回原样截断。 */
fun relativeTime(iso: String?): String {
    if (iso.isNullOrBlank()) return ""
    return try {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val diff = System.currentTimeMillis() - fmt.parse(iso)!!.time
        val min = diff / 60_000
        when {
            min < 1 -> "刚刚"
            min < 60 -> "$min 分钟前"
            min < 60 * 24 -> "${min / 60} 小时前"
            min < 60 * 24 * 30 -> "${min / (60 * 24)} 天前"
            else -> iso.take(10)
        }
    } catch (_: Exception) {
        iso.take(10)
    }
}
