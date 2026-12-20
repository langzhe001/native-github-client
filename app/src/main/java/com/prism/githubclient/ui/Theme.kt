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
 * 设计令牌（v0.21.0）：苹果液态玻璃 + 冷静界面（大王指定），
 * 骨架保留 Codex+Claude 混合规格的布局结构与信息密度，只换材质与配色：
 * 冷灰蓝渐变底、半透明玻璃卡（纵向高光渐变+亮描边+轻阴影模拟毛玻璃，
 * 原生无真模糊）、克制冷静的系统蓝主行动、状态色降饱和。
 * 全站颜色/圆角/间距只在此定义，功能屏只引用令牌。
 */
class Palette(val dark: Boolean) {
    val bg = if (dark) Color.rgb(16, 20, 24) else Color.rgb(233, 238, 243)           // 冷静底 #101418 / #E9EEF3
    val bgTop = if (dark) Color.rgb(24, 31, 40) else Color.rgb(244, 248, 251)        // 渐变顶
    val bgBottom = if (dark) Color.rgb(11, 14, 18) else Color.rgb(222, 231, 239)     // 渐变底
    val surface = if (dark) Color.argb(214, 36, 44, 54) else Color.argb(222, 255, 255, 255)
    val surfaceMuted = if (dark) Color.argb(190, 52, 62, 74) else Color.argb(200, 238, 243, 247)
    val text = if (dark) Color.rgb(240, 244, 248) else Color.rgb(20, 28, 38)
    val textDim = if (dark) Color.rgb(176, 188, 200) else Color.rgb(90, 104, 118)
    val textFaint = if (dark) Color.rgb(138, 152, 166) else Color.rgb(130, 144, 158)
    val accent = if (dark) Color.rgb(10, 132, 255) else Color.rgb(0, 110, 230)       // 冷静系统蓝
    val accentSoft = if (dark) Color.argb(64, 10, 132, 255) else Color.argb(36, 0, 122, 255)
    val onAccent = Color.WHITE
    val danger = if (dark) Color.rgb(255, 120, 110) else Color.rgb(200, 60, 50)
    val dangerSoft = if (dark) Color.argb(200, 66, 38, 38) else Color.argb(222, 252, 236, 236)
    val border = if (dark) Color.argb(56, 255, 255, 255) else Color.argb(150, 255, 255, 255)
    val success = if (dark) Color.rgb(120, 200, 150) else Color.rgb(52, 140, 92)
    val successSoft = if (dark) Color.argb(190, 34, 56, 44) else Color.argb(222, 232, 245, 238)
    val amber = if (dark) Color.rgb(220, 184, 110) else Color.rgb(160, 120, 44)
    val amberSoft = if (dark) Color.argb(190, 60, 50, 30) else Color.argb(222, 248, 241, 224)
    // 液态玻璃：半透明底 + 高光描边 + 纵向渐变（原生模拟毛玻璃，无真模糊）
    val glass = if (dark) Color.argb(178, 34, 42, 52) else Color.argb(190, 255, 255, 255)
    val glassStroke = if (dark) Color.argb(92, 255, 255, 255) else Color.argb(200, 255, 255, 255)
    val glassSelected = if (dark) Color.argb(72, 120, 180, 255) else Color.argb(52, 0, 122, 255)
    val glassCardTop = if (dark) Color.argb(226, 48, 58, 70) else Color.argb(238, 255, 255, 255)
    val glassCardBottom = if (dark) Color.argb(206, 30, 38, 48) else Color.argb(214, 246, 250, 253)

    companion object {
        const val R_CARD = 18
        const val R_ROW = 14
        const val R_INPUT = 12
        const val R_BUTTON = 999 // 液态玻璃胶囊按钮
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

/** 液态玻璃面：纵向高光渐变 + 亮描边，模拟毛玻璃折射（无真模糊）。 */
fun Context.glass(p: Palette, radiusDp: Int = Palette.R_CARD): GradientDrawable =
    GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(p.glassCardTop, p.glassCardBottom),
    ).apply {
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(maxOf(1, (resources.displayMetrics.density * 0.75f).toInt()), p.glassStroke)
    }

/** 冷静渐变底：页面背景纵向微渐变，给玻璃卡透光层次。 */
fun Context.bgGradient(p: Palette): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(p.bgTop, p.bgBottom),
)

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
    background = glass(p, Palette.R_CARD)
    elevation = dp(3).toFloat()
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
        background = bgGradient(p)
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
            background = if (danger) rounded(p.dangerSoft, 9) else glass(p, 9)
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
        background = glass(p, Palette.R_CARD)
        elevation = dp(3).toFloat()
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
            background = glass(p, Palette.R_CARD)
            elevation = dp(3).toFloat()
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

/**
 * 全站时间显示（大王规则）：一天内相对时间，超过一天具体日期。
 * 实现在 core.TimeFmt，此处保留旧名供各屏调用。
 */
fun relativeTime(iso: String?, withTime: Boolean = false): String =
    com.prism.githubclient.core.TimeFmt.formatIso(iso, withTime = withTime)
