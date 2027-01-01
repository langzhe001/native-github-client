package com.prism.githubclient.ui

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prism.githubclient.core.ThemeSettingsLogic

/**
 * 设计令牌：DSH Go 设置页截图在本客户端的落点（公开 API 只增不改）。
 * - 雾蓝柔渐变底（浅 #DFEAFB -> #F3F6FC / 深 #242C3B -> #161A22）、
 *   白色 24dp 大圆角分组卡、分区小标题、彩色圆形图标片（[Palette.chipColors]）、
 *   蓝色强调（浅鲜明 #3565D6 / 深 #7AA2E0；柔和/黑白档仍由用户在主题页自选）；
 * - 液态玻璃只用于悬浮层（悬浮底栏/顶栏胶囊/弹窗/悬浮按钮，见 [floatingGlass]），
 *   内容区分组卡/列表行一律实底白卡（见 [glass]），页面底走真实渐变
 *   （见 [bgGradient]，玻璃「无」时令牌层退化为纯色）；
 * - 分区小标题（12.5sp 粗体弱色、无图标）、行内彩色图标片+标题/副标题+
 *   右侧值/箭头、发丝分隔线左侧缩进对齐文字、20sp 页眉、中文文案、无 emoji。
 * 颜色令牌由 core.ThemeSettingsLogic 按用户主题设置推导（模式/纯黑/底栏/
 * 液态玻璃/字体/文本缩放/配色）；字阶/间距/圆角令牌见 [Palette] companion，
 * 新代码引用令牌，不再散写魔法数。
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

    // ---- 语义别名（新代码用这些名字，旧字段保留兼容） ----
    /** 内容区实底面（分组卡/列表），永不半透明。 */
    val contentSurface: Int = surface
    /** 悬浮层玻璃面（底栏/顶栏胶囊/弹窗），半透明由玻璃档位决定。 */
    val floatingBg: Int = glass
    val floatingStroke: Int = glassStroke
    val floatingSelected: Int = glassSelected
    /** 行/控件按压态底色。 */
    val pressed: Int = surfaceMuted
    val warning: Int = amber
    val warningSoft: Int = amberSoft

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

    /**
     * 彩色图标片配色（DSH 设置页行图标）：8 组身份色，seed 确定性取模
     * （navRow 传 iconRes，同一图标恒同色）。浅色粉彩底+饱和前景，
     * 深色压暗实底+提亮前景；黑白配色档全部中性（surfaceMuted/textDim）。
     * 返回 (底色, 前景色)。
     */
    fun chipColors(seed: Int): Pair<Int, Int> {
        if (settings.color == ThemeSettingsLogic.ColorStyle.MONO) {
            return surfaceMuted to textDim
        }
        return when (((seed % 8) + 8) % 8) {
            0 -> if (dark) Color.rgb(46, 60, 95) to Color.rgb(169, 198, 255)
                 else Color.rgb(220, 232, 255) to Color.rgb(53, 101, 214) // 蓝 #DCE8FF/#3565D6
            1 -> if (dark) Color.rgb(59, 51, 88) to Color.rgb(196, 181, 253)
                 else Color.rgb(230, 222, 255) to Color.rgb(107, 79, 196) // 紫 #E6DEFF/#6B4FC4
            2 -> if (dark) Color.rgb(74, 46, 61) to Color.rgb(249, 168, 201)
                 else Color.rgb(255, 224, 234) to Color.rgb(194, 67, 123) // 粉 #FFE0EA/#C2437B
            3 -> if (dark) Color.rgb(74, 52, 40) to Color.rgb(255, 179, 138)
                 else Color.rgb(255, 227, 214) to Color.rgb(198, 90, 46) // 珊瑚 #FFE3D6/#C65A2E
            4 -> if (dark) Color.rgb(74, 61, 34) to Color.rgb(245, 214, 123)
                 else Color.rgb(255, 240, 204) to Color.rgb(154, 107, 18) // 琥珀 #FFF0CC/#9A6B12
            5 -> if (dark) Color.rgb(39, 68, 53) to Color.rgb(143, 214, 172)
                 else Color.rgb(217, 240, 225) to Color.rgb(46, 125, 82) // 绿 #D9F0E1/#2E7D52
            6 -> if (dark) Color.rgb(35, 66, 62) to Color.rgb(126, 221, 210)
                 else Color.rgb(211, 242, 238) to Color.rgb(23, 126, 115) // 青绿 #D3F2EE/#177E73
            else -> if (dark) Color.rgb(38, 64, 79) to Color.rgb(142, 208, 245)
                 else Color.rgb(214, 238, 255) to Color.rgb(31, 111, 168) // 青 #D6EEFF/#1F6FA8
        }
    }

    companion object {
        // 圆角（dp）
        const val R_CARD = 24
        const val R_ROW = 16
        const val R_INPUT = 12
        const val R_CHIP = 12
        const val R_BAR = 32
        const val R_BUTTON = 999
        const val R_PILL = 999
        // 间距（dp）
        const val PAD_PAGE = 16
        const val PAD_CARD_H = 16
        const val PAD_CARD_TOP = 14
        const val PAD_CARD_BOTTOM = 13
        const val GAP_CARD = 14
        const val SPACE_XS = 4
        const val SPACE_S = 8
        const val SPACE_M = 12
        const val SPACE_L = 16
        const val SPACE_XL = 24
        // 行与触摸目标（dp）
        const val ROW_MIN_H = 56
        const val TOUCH_MIN_H = 48
        const val ICON_CHIP = 36
        const val ICON = 20
        const val ICON_GAP = 12
        // 字阶（sp，实际渲染再乘用户文本缩放）
        const val T_DISPLAY = 28f
        const val T_TITLE = 20f
        const val T_HEADLINE = 16f
        const val T_BODY = 15.5f
        const val T_BODY_SMALL = 13.5f
        const val T_CAPTION = 13f
        const val T_LABEL = 14f
        const val T_BADGE = 11f
        const val T_MINI_TITLE = 12.5f
    }
}

/** 主题设置持久化（SharedPreferences，重启保留）。 */
object ThemeStore {
    private const val PREFS = "theme_settings"

    fun load(ctx: Context): ThemeSettingsLogic.Settings {
        // 主题降级误报回归防线（v0.31.2）：读取永不外抛——单键类型损坏只丢该键，
        // 整体读取异常才回默认；调用方把系统栏与主题分开容错后，这里不再误报降级。
        return runCatching {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val map = ThemeSettingsLogic.toMap(ThemeSettingsLogic.DEFAULT).keys
                .associateWith { runCatching { prefs.getString(it, null) }.getOrNull() }
            ThemeSettingsLogic.fromMap(map)
        }.getOrDefault(ThemeSettingsLogic.DEFAULT)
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
 * 内容卡面：实底白卡（深色石板面）24dp 大圆角 + divider 发丝描边
 * （玻璃只用悬浮层，内容区保可读性）。
 * 玻璃档位不改变内容卡，只影响底栏/顶栏/弹窗等悬浮层。
 * 名字保留兼容全站调用；新代码可用 [contentCardBg] 表意。
 */
fun Context.glass(p: Palette, radiusDp: Int = Palette.R_CARD): GradientDrawable =
    rounded(p.contentSurface, radiusDp, p.divider)

/** 内容卡面（实底），[glass] 的表意别名。 */
fun Context.contentCardBg(p: Palette, radiusDp: Int = Palette.R_CARD): GradientDrawable =
    glass(p, radiusDp)

/**
 * 悬浮层液态玻璃面：半透明雾蓝白 + 顶部高光 + 高光描边，
 * 只给悬浮底栏/顶栏胶囊/弹窗/悬浮按钮用；玻璃档「无」时退化为实底+发丝边。
 * 协调者钩子：MainActivity.bottomBar() 可改用 floatingGlass(p, Palette.R_BAR)
 * 替换其内联渐变（本切片不改 MainActivity）。
 */
fun Context.floatingGlass(p: Palette, radiusDp: Int = Palette.R_BAR): GradientDrawable {
    val topAlpha = ThemeSettingsLogic.alphaOf(p.barBg) // 与底同 alpha，渐变无硬边（审查修正：+24 会使深色标准档顶层不透明）
    val top = ThemeSettingsLogic.withAlpha(p.glassCardTop, topAlpha)
    return GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(top, p.barBg),
    ).apply {
        cornerRadius = dp(radiusDp).toFloat()
        // 深色描边已在令牌层降 alpha；此处统一发丝宽，避免亮边框感
        if (p.settings.glass == ThemeSettingsLogic.Glass.NONE) {
            setStroke(hairlinePx(), p.divider)
        } else {
            setStroke(hairlinePx(), p.floatingStroke)
        }
    }
}

/**
 * 页面底：雾蓝柔渐变 bgTop -> bgBottom（浅 #DFEAFB -> #F3F6FC，
 * 深 #242C3B -> #161A22）。玻璃「无」/纯黑时令牌层 bgTop == bgBottom，
 * 自然退化为纯色，无需此处分支。
 */
fun Context.bgGradient(p: Palette): GradientDrawable = GradientDrawable(
    GradientDrawable.Orientation.TOP_BOTTOM,
    intArrayOf(p.bgTop, p.bgBottom),
)

/** 行按压态背景：常态透明、按压/聚焦雾灰，圆角与所在分组卡对齐裁剪。 */
fun Context.rowPressedBg(p: Palette, radiusDp: Int = Palette.R_CARD): StateListDrawable =
    StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_pressed),
            rounded(p.pressed, radiusDp),
        )
        addState(
            intArrayOf(android.R.attr.state_focused),
            rounded(p.pressed, radiusDp),
        )
        addState(intArrayOf(), rounded(Color.TRANSPARENT, radiusDp))
    }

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
    text: String, sizeSp: Float = Palette.T_BODY, color: Int, bold: Boolean = false,
    mono: Boolean = false, gravity: Int = Gravity.START, serif: Boolean = false,
    maxLines: Int = 0,
): TextView = TextView(this).apply {
    this.text = text
    setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * ThemeRuntime.settings.textScale)
    setTextColor(color)
    this.gravity = gravity
    typeface = themeTypeface(bold, mono, serif)
    setLineSpacing(0f, 1.3f)
    if (maxLines > 0) {
        this.maxLines = maxLines
        ellipsize = TextUtils.TruncateAt.END
    }
}

/** 大标题页眉：28sp 粗体。 */
fun Context.bigTitle(p: Palette, text: String): TextView =
    textView(text, Palette.T_DISPLAY, p.text, bold = true)

fun Context.card(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = glass(p, Palette.R_CARD)
    elevation = dp(p.cardElevationDp).toFloat()
    clipToOutline = true
    setPadding(
        dp(Palette.PAD_CARD_H), dp(Palette.PAD_CARD_TOP),
        dp(Palette.PAD_CARD_H), dp(Palette.PAD_CARD_BOTTOM),
    )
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
    textView(label, Palette.T_BADGE, fg, gravity = Gravity.CENTER, maxLines = 1).apply {
        background = rounded(bg, Palette.R_PILL)
        setPadding(dp(7), dp(2), dp(7), dp(2))
    }

/**
 * 分组列表行：彩色图标片 + 标题（15.5sp）+ 副标题 + 右侧值 + 弱色箭头（DSH 行形态）。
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
        isFocusable = true
        background = rowPressedBg(p)
        contentDescription = listOfNotNull(
            title,
            subtitle?.takeIf { it.isNotBlank() },
            trailing?.takeIf { it.isNotBlank() },
        ).joinToString("，")
        setOnClickListener { onClick() }
        tag = if (iconRes != null) {
            Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
        } else {
            Palette.PAD_CARD_H
        }
    }
    if (iconRes != null) {
        // 彩色图标片：按 iconRes 确定性取身份色；危险行覆盖为 dangerSoft/danger。
        val (chipBg, chipFg) = if (danger) p.dangerSoft to p.danger else p.chipColors(iconRes)
        row.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(chipBg, Palette.R_CHIP)
            layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
                .apply { rightMargin = dp(Palette.ICON_GAP) }
            addView(ImageView(this@navRow).apply {
                setImageResource(iconRes)
                setColorFilter(chipFg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
            })
        })
    }
    row.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(
            title, Palette.T_BODY, if (danger) p.danger else p.text, maxLines = 2,
        ))
        if (!subtitle.isNullOrBlank()) {
            addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, maxLines = 2))
        }
    })
    if (!trailing.isNullOrBlank()) {
        row.addView(textView(
            trailing, Palette.T_BODY, p.textFaint, maxLines = 1,
        ).apply { setPadding(dp(8), 0, dp(4), 0) })
    }
    row.addView(textView("›", 20f, p.textFaint).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    })
    return row
}

/** 分组容器：一张大圆角卡装多行，行间发丝分隔线左侧缩进对齐文字。 */
fun Context.groupCard(p: Palette, rows: List<View>): LinearLayout {
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(p, Palette.R_CARD)
        elevation = dp(p.cardElevationDp).toFloat()
        clipToOutline = true
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    rows.forEachIndexed { i, r ->
        if (i > 0) {
            // 分隔线缩进对齐下一行文字（旧实现取上一行 tag，混排图标/无图标行时错位）
            val inset = (r.tag as? Int) ?: Palette.PAD_CARD_H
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

/**
 * 分区小标题：12.5sp 粗体弱色（分组白卡上方，DSH 设置页形态）。
 * iconRes 参数保留兼容调用方，但不再渲染图标。
 */
@Suppress("UNUSED_PARAMETER")
fun Context.groupLabel(p: Palette, text: String, iconRes: Int? = null): View =
    textView(text, Palette.T_MINI_TITLE, p.textFaint, bold = true).apply {
        setPadding(dp(8), dp(22), dp(8), dp(8))
    }

/** 空状态：居中柔和文案。 */
fun Context.emptyState(p: Palette, text: String): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    setPadding(dp(24), dp(48), dp(24), dp(48))
    addView(textView(text, Palette.T_BODY, p.textFaint, gravity = Gravity.CENTER))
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

// ---------------------------------------------------------------- v0.34.0 结构原语
// dsh-Go 页面骨架：大标题页眉（标题+副题）→ 分组段（小标签+一张分组卡装行）
// → 分段控件（胶囊轨道，选中实底）。页面重排统一用这套，不再散堆卡片+按钮。

/** 把视图从旧父容器摘下（重建头部时复用持久视图前必须先摘，否则 addView 崩）。 */
fun View.detachFromParent() {
    (parent as? android.view.ViewGroup)?.removeView(this)
}

/** 页眉：20sp 粗标题 + 13sp 副题，左对齐，底部留白与首组拉开。 */
fun Context.pageHeader(p: Palette, title: String, subtitle: String? = null): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(4), dp(14), dp(4), dp(4))
        addView(textView(title, Palette.T_TITLE, p.text, bold = true))
        if (!subtitle.isNullOrBlank()) {
            addView(textView(subtitle, Palette.T_CAPTION, p.textDim).apply {
                setPadding(0, dp(3), 0, 0)
            })
        }
    }

/** 分组段：分组标签 + 一张分组卡（行间发丝线），dsh 设置页骨架。 */
fun Context.groupedSection(
    p: Palette, label: String, iconRes: Int?, rows: List<View>,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    addView(groupLabel(p, label, iconRes))
    addView(groupCard(p, rows))
}

/**
 * 分段控件：surfaceMuted 胶囊轨道 + 选中项白胶囊（深色 accentSoft）粗体字。
 * 容器持久、点击只重建自身子项
 * （removeAllViews 先行），杜绝持久视图重复 addView 的崩溃类。
 */
fun Context.segmentedControl(
    p: Palette, labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
): View {
    val track = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = rounded(p.surfaceMuted, Palette.R_PILL, p.divider)
        setPadding(dp(4), dp(4), dp(4), dp(4))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    fun render(sel: Int) {
        track.removeAllViews()
        labels.forEachIndexed { idx, label ->
            val on = idx == sel
            track.addView(textView(
                label, Palette.T_LABEL, if (on) p.text else p.textDim,
                bold = on, gravity = Gravity.CENTER, maxLines = 1,
            ).apply {
                background = if (on) {
                    rounded(if (p.dark) p.accentSoft else p.surface, Palette.R_PILL, p.divider)
                } else null
                elevation = if (on) dp(1).toFloat() else 0f
                setPadding(dp(10), dp(8), dp(10), dp(8))
                isClickable = true
                isFocusable = true
                contentDescription = label
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                setOnClickListener {
                    if (idx != sel) {
                        render(idx)
                        onSelect(idx)
                    }
                }
            })
        }
    }
    // selected=-1 表示整行未选中（多行分段的非当前行），不强制选中首项
    render(if (selected in labels.indices) selected else -1)
    return track
}

/** 主视觉卡：白色实底面（深色石板面）24dp 大圆角 + divider 发丝描边，页首总览用。 */
fun Context.heroCard(p: Palette): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    background = rounded(p.surface, Palette.R_CARD, p.divider)
    elevation = dp(p.cardElevationDp).toFloat()
    clipToOutline = true
    setPadding(dp(18), dp(16), dp(18), dp(16))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(Palette.GAP_CARD) }
}
