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
import com.prism.githubclient.core.ThemeSettingsLogic

/**
 * 设计令牌（v0.23.0）：按 FlClash 截图样式重做（clean-room 借鉴布局，不抄代码）——
 * 浅灰底 #F2F2F7、白色 20dp 大圆角分组卡、分区标题（小图标+灰色粗字）、
 * 行内图标+文字+右侧值/箭头/蓝色对勾、发丝分隔线左侧缩进对齐文字、
 * 悬浮胶囊底栏（白底圆角、选中浅灰胶囊+蓝色图标文字）、大标题页眉。
 * 全部令牌由 core.ThemeSettingsLogic 按用户主题设置推导（模式/纯黑/底栏/
 * 液态玻璃/字体/文本缩放/配色），全站只引用令牌，逻辑零改动。
 */

/** 当前主题运行时状态：textView 等无 Palette 参数的通用件读它取字体与缩放。 */
object ThemeRuntime {
    var settings: ThemeSettingsLogic.Settings = ThemeSettingsLogic.DEFAULT
}

class Palette(
    val settings: ThemeSettingsLogic.Settings,
    systemDark: Boolean,
) {
    private val t = ThemeSettingsLogic.tokens(settings, systemDark)
    val dark: Boolean = t.dark
    val pureBlack: Boolean = t.pureBlack
    val bg = t.bg
    val bgTop = t.bgTop
    val bgBottom = t.bgBottom
    val surface = t.surface
    val surfaceMuted = t.surfaceMuted
    val text = t.text
    val textDim = t.textDim
    val textFaint = t.textFaint
    val accent = t.accent
    val accentSoft = t.accentSoft
    val onAccent = t.onAccent
    val danger = t.danger
    val dangerSoft = t.dangerSoft
    val border = t.border
    val divider = t.divider
    val success = t.success
    val successSoft = t.successSoft
    val amber = t.amber
    val amberSoft = t.amberSoft
    val glass = t.glass
    val glassStroke = t.glassStroke
    val glassSelected = t.glassSelected
    val glassCardTop = t.glassCardTop
    val glassCardBottom = t.glassCardBottom
    val barBg = t.barBg
    val barSelected = t.barSelected
    val iconChipBg = t.iconChipBg

    /** 玻璃档位 -> 卡片阴影高度（无玻璃最扁平，极致最浮）。 */
    val cardElevationDp: Int = when (settings.glass) {
        ThemeSettingsLogic.Glass.NONE -> 1
        ThemeSettingsLogic.Glass.STANDARD -> 2
        ThemeSettingsLogic.Glass.EXTREME -> 5
    }
    val barElevationDp: Int = when (settings.glass) {
        ThemeSettingsLogic.Glass.NONE -> 4
        ThemeSettingsLogic.Glass.STANDARD -> 12
        ThemeSettingsLogic.Glass.EXTREME -> 18
    }

    companion object {
        const val R_CARD = 20
        const val R_ROW = 14
        const val R_INPUT = 12
        const val R_BUTTON = 999
        const val R_PILL = 999
        const val PAD_PAGE = 16
        const val GAP_CARD = 12
        const val ROW_MIN_H = 54
    }
}

/** 主题设置持久化（SharedPreferences，重启保留）。 */
object ThemeStore {
    private const val PREFS = "theme_settings"

    fun load(ctx: Context): ThemeSettingsLogic.Settings {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val map = ThemeSettingsLogic.toMap(ThemeSettingsLogic.DEFAULT).keys
            .associateWith { runCatching { prefs.getString(it, null) }.getOrNull() }
        return ThemeSettingsLogic.fromMap(map)
    }

    fun save(ctx: Context, s: ThemeSettingsLogic.Settings) {
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        ThemeSettingsLogic.toMap(s).forEach { (k, v) -> e.putString(k, v) }
        e.apply()
    }
}

fun Context.systemDark(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES

/** 按已保存的主题设置 + 系统深浅生成令牌，并同步运行时状态。 */
fun Context.palette(): Palette {
    val s = ThemeStore.load(this)
    ThemeRuntime.settings = s
    return Palette(s, systemDark())
}

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

/** 发丝线粗细（约 0.5dp，至少 1px）。 */
fun Context.hairlinePx(): Int = maxOf(1, (resources.displayMetrics.density * 0.5f).toInt())

fun Context.rounded(color: Int, radiusDp: Int = Palette.R_ROW, stroke: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        if (stroke != null) setStroke(hairlinePx(), stroke)
    }

/**
 * 卡面：无玻璃=纯色白卡；标准/极致=纵向高光渐变+高光描边模拟液态玻璃
 * （原生无真模糊，靠透明度与描边出质感，档位越高越透、边越亮）。
 */
fun Context.glass(p: Palette, radiusDp: Int = Palette.R_CARD): GradientDrawable {
    if (p.settings.glass == ThemeSettingsLogic.Glass.NONE) {
        return rounded(p.surface, radiusDp)
    }
    // 三段高光渐变模拟折射：顶部亮边 -> 中段透光 -> 底部冷色收光
    return GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(p.glassCardTop, p.surface, p.glassCardBottom),
    ).apply {
        setColors(
            intArrayOf(p.glassCardTop, p.surface, p.glassCardBottom),
            floatArrayOf(0f, 0.38f, 1f),
        )
        cornerRadius = dp(radiusDp).toFloat()
        val strokeW = if (p.settings.glass == ThemeSettingsLogic.Glass.EXTREME) {
            maxOf(1, (resources.displayMetrics.density * 1.1f).toInt())
        } else hairlinePx()
        setStroke(strokeW, p.glassStroke)
    }
}

/** 页面底：无玻璃=纯色浅灰，玻璃档带极轻纵向渐变给卡面透光层次。 */
fun Context.bgGradient(p: Palette): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(p.bgTop, p.bgBottom),
)

/** 当前字体档对应的 Typeface（等宽参数优先，其次用户字体档）。 */
fun themeTypeface(bold: Boolean, mono: Boolean, serif: Boolean): Typeface {
    val style = if (bold) Typeface.BOLD else Typeface.NORMAL
    return when {
        mono -> Typeface.create(Typeface.MONOSPACE, style)
        ThemeRuntime.settings.font == ThemeSettingsLogic.Font.MONO ->
            Typeface.create(Typeface.MONOSPACE, style)
        ThemeRuntime.settings.font == ThemeSettingsLogic.Font.SERIF ->
            Typeface.create(Typeface.SERIF, style)
        else -> Typeface.create(Typeface.DEFAULT, style)
    }
}

fun Context.textView(
    text: String, sizeSp: Float = 15f, color: Int, bold: Boolean = false,
    mono: Boolean = false, gravity: Int = Gravity.START, serif: Boolean = false,
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * ThemeRuntime.settings.textScale)
    setTextColor(color)
    this.gravity = gravity
    typeface = themeTypeface(bold, mono, serif)
    setLineSpacing(0f, 1.3f)
}

/** 大标题页眉：28sp 粗体（FlClash 式大标题）。 */
fun Context.bigTitle(p: Palette, text: String): TextView =
    textView(text, 28f, p.text, bold = true)

fun Context.card(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = glass(p, Palette.R_CARD)
    elevation = dp(p.cardElevationDp).toFloat()
    setPadding(dp(16), dp(14), dp(16), dp(13))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(Palette.GAP_CARD) }
}

fun Context.scrollColumn(p: Palette): Pair<ScrollView, LinearLayout> {
    val col = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(Palette.PAD_PAGE), dp(6), dp(Palette.PAD_PAGE), dp(32))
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

/**
 * 分组列表行：图标片 + 标题 + 副标题 + 右侧值 + 箭头（FlClash 行形态）。
 * tag 记分隔线左缩进（对齐文字起始），供 groupCard 用。
 */
fun Context.navRow(
    p: Palette, iconRes: Int?, title: String, subtitle: String? = null,
    trailing: String? = null, danger: Boolean = false, onClick: () -> Unit,
): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(10), dp(14), dp(10))
        isClickable = true
        setOnClickListener { onClick() }
        tag = if (iconRes != null) 16 + 32 + 12 else 16
    }
    if (iconRes != null) {
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(if (danger) p.dangerSoft else p.iconChipBg, 9)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { rightMargin = dp(12) }
            addView(ImageView(this@navRow).apply {
                setImageResource(iconRes)
                setColorFilter(if (danger) p.danger else p.accent)
                layoutParams = LinearLayout.LayoutParams(dp(19), dp(19))
            })
        })
    }
    row.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(title, 16f, if (danger) p.danger else p.text))
        if (!subtitle.isNullOrBlank()) addView(textView(subtitle, 13f, p.textFaint))
    })
    if (!trailing.isNullOrBlank()) {
        row.addView(textView(trailing, 15f, p.textFaint).apply { setPadding(dp(8), 0, dp(4), 0) })
    }
    row.addView(textView("›", 20f, p.textFaint))
    return row
}

/** 分组容器：一张大圆角卡装多行，行间发丝分隔线左侧缩进对齐文字。 */
fun Context.groupCard(p: Palette, rows: List<View>): LinearLayout {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(p, Palette.R_CARD)
        elevation = dp(p.cardElevationDp).toFloat()
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    rows.forEachIndexed { i, r ->
        if (i > 0) {
            val inset = (rows[i - 1].tag as? Int) ?: 16
            box.addView(View(this).apply {
                setBackgroundColor(p.divider)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx()
                ).apply { leftMargin = dp(inset) }
            })
        }
        box.addView(r)
    }
    return box
}

/** 分区标题：小图标 + 灰色粗字（分组卡上方）。 */
fun Context.groupLabel(p: Palette, text: String, iconRes: Int? = null): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(18), dp(6), dp(8))
        if (iconRes != null) {
            addView(ImageView(this@groupLabel).apply {
                setImageResource(iconRes)
                setColorFilter(p.textFaint)
                layoutParams = LinearLayout.LayoutParams(dp(16), dp(16))
                    .apply { rightMargin = dp(6) }
            })
        }
        addView(textView(text, 14f, p.textDim, bold = true))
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
            elevation = dp(p.cardElevationDp).toFloat()
            setPadding(dp(16), dp(14), dp(16), dp(14))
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
