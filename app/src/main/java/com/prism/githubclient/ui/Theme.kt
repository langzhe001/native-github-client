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
 * 设计令牌（v0.9.0）：大王选定混合规格。
 * 配色 ChatGPT/Codex 风（黑白灰中性色、发丝线、克制，无陶土橙主导）；
 * 布局结构与样式参照 Claude 风 B 套（分组行、层级间距收紧、衬线标题）；
 * 底栏苹果液态玻璃悬浮栏（半透明底+高光描边+轻阴影模拟毛玻璃）。
 * 全站颜色/圆角/间距只在此定义，功能屏只引用令牌。
 */
class Palette(val dark: Boolean) {
    val bg = if (dark) Color.rgb(20, 20, 20) else Color.rgb(247, 247, 248)           // #141414 / #F7F7F8
    val surface = if (dark) Color.rgb(33, 33, 33) else Color.WHITE                    // #212121
    val surfaceMuted = if (dark) Color.rgb(47, 47, 47) else Color.rgb(240, 240, 240)  // #2F2F2F / #F0F0F0
    val text = if (dark) Color.rgb(245, 245, 245) else Color.rgb(13, 13, 13)          // #F5F5F5 / #0D0D0D
    val textDim = if (dark) Color.rgb(180, 180, 180) else Color.rgb(93, 93, 93)       // #B4B4B4 / #5D5D5D
    val textFaint = if (dark) Color.rgb(138, 138, 138) else Color.rgb(138, 138, 138)  // #8A8A8A
    val accent = if (dark) Color.rgb(245, 245, 245) else Color.rgb(13, 13, 13)        // 主行动：白/黑
    val accentSoft = if (dark) Color.rgb(47, 47, 47) else Color.rgb(236, 236, 236)    // #2F2F2F / #ECECEC
    val onAccent = if (dark) Color.rgb(13, 13, 13) else Color.WHITE
    val danger = if (dark) Color.rgb(229, 115, 106) else Color.rgb(192, 57, 43)       // #E5736A / #C0392B
    val dangerSoft = if (dark) Color.rgb(61, 38, 36) else Color.rgb(251, 234, 234)
    val border = if (dark) Color.rgb(51, 51, 51) else Color.rgb(230, 230, 230)        // 发丝线 #333 / #E6E6E6
    val success = if (dark) Color.rgb(134, 184, 138) else Color.rgb(74, 124, 78)
    val successSoft = if (dark) Color.rgb(36, 50, 38) else Color.rgb(234, 243, 234)
    val amber = if (dark) Color.rgb(204, 170, 102) else Color.rgb(154, 116, 40)
    val amberSoft = if (dark) Color.rgb(56, 48, 30) else Color.rgb(246, 240, 222)
    // 液态玻璃底栏：半透明底 + 高光描边（原生模拟毛玻璃，无真模糊）
    val glass = if (dark) Color.argb(199, 38, 38, 38) else Color.argb(209, 255, 255, 255)
    val glassStroke = if (dark) Color.argb(71, 255, 255, 255) else Color.argb(140, 255, 255, 255)
    val glassSelected = if (dark) Color.argb(46, 255, 255, 255) else Color.argb(20, 13, 13, 13)

    companion object {
        const val R_CARD = 14
        const val R_ROW = 12
        const val R_INPUT = 10
        const val R_BUTTON = 12
        const val R_PILL = 999
        const val PAD_PAGE = 16
        const val GAP_CARD = 8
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
        if (stroke != null) setStroke(maxOf(1, (resources.displayMetrics.density * 0.75f).toInt()), stroke)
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
    textView(text, 25f, p.text, serif = true)

fun Context.card(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(p.surface, Palette.R_CARD, p.border)
    elevation = 0f
    setPadding(dp(14), dp(12), dp(14), dp(11))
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
        setPadding(dp(7), dp(2), dp(7), dp(2))
    }

/** 分组列表行：图标 + 标题 + 副标题 + 右箭头（详情/设置统一形态）。 */
fun Context.navRow(
    p: Palette, iconRes: Int?, title: String, subtitle: String? = null,
    trailing: String? = null, danger: Boolean = false, onClick: () -> Unit,
): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14), dp(11), dp(12), dp(11))
        isClickable = true
        setOnClickListener { onClick() }
    }
    if (iconRes != null) {
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(if (danger) p.dangerSoft else p.surfaceMuted, 9)
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply { rightMargin = dp(12) }
            addView(ImageView(this@navRow).apply {
                setImageResource(iconRes)
                setColorFilter(if (danger) p.danger else p.textDim)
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
        background = rounded(p.surface, Palette.R_CARD, p.border)
        elevation = 0f
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    rows.forEachIndexed { i, r ->
        if (i > 0) box.addView(View(this).apply {
            setBackgroundColor(p.border)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
            ).apply { leftMargin = dp(14); rightMargin = dp(14) }
        })
        box.addView(r)
    }
    return box
}

/** 分区小标题（分组上方）。 */
fun Context.groupLabel(p: Palette, text: String): TextView =
    textView(text, 13f, p.textFaint, bold = true).apply {
        setPadding(dp(2), dp(16), 0, dp(7))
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
            background = rounded(p.surface, Palette.R_CARD, p.border)
            setPadding(dp(14), dp(13), dp(14), dp(13))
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
