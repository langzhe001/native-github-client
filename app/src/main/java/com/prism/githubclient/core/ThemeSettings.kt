package com.prism.githubclient.core

/**
 * 主题设置纯逻辑（v0.23.0）：模式/纯黑/底栏/液态玻璃/字体/文本缩放/配色，
 * 以及由设置推导的全站设计令牌（ARGB Int，不依赖 Android，可 JVM 单测）。
 * 视觉规格对齐 DSH Go 设置页截图（clean-room，不抄代码）：
 * 雾蓝柔渐变底（#DFEAFB -> #F3F6FC）、白色 24dp 大圆角分组卡、
 * 分区小标题、彩色圆形图标片、蓝色强调（鲜明 #3565D6）；深色为雾蓝石板
 * （#242C3B -> #161A22，卡面 #272D3A），纯黑档保持纯黑底。
 */
object ThemeSettingsLogic {

    enum class Mode { AUTO, LIGHT, DARK }
    enum class BlackMode { STANDARD, PURE }
    enum class BarStyle { FLOATING, FIXED }
    enum class Glass { NONE, STANDARD, EXTREME }
    enum class Font { DEFAULT, SERIF, MONO }
    enum class ColorStyle { VIVID, SOFT, MONO }

    data class Settings(
        val mode: Mode = Mode.AUTO,
        val black: BlackMode = BlackMode.STANDARD,
        val bar: BarStyle = BarStyle.FLOATING,
        val glass: Glass = Glass.STANDARD,
        val font: Font = Font.DEFAULT,
        val textScale: Float = 1.0f,
        val color: ColorStyle = ColorStyle.VIVID,
    )

    val DEFAULT = Settings()

    /** 文本缩放档位（标签 to 比例）。 */
    val TEXT_SCALES: List<Pair<String, Float>> = listOf(
        "小" to 0.85f, "较小" to 0.925f, "标准" to 1.0f, "较大" to 1.125f, "大" to 1.25f,
    )

    fun clampScale(v: Float): Float =
        TEXT_SCALES.minByOrNull { kotlin.math.abs(it.second - v) }?.second ?: 1.0f

    fun scaleLabel(v: Float): String =
        TEXT_SCALES.firstOrNull { it.second == clampScale(v) }?.first ?: "标准"

    // ---- 持久化（Map 形态，Android 侧落 SharedPreferences） ----
    fun toMap(s: Settings): Map<String, String> = mapOf(
        "mode" to s.mode.name,
        "black" to s.black.name,
        "bar" to s.bar.name,
        "glass" to s.glass.name,
        "font" to s.font.name,
        "textScale" to s.textScale.toString(),
        "color" to s.color.name,
    )

    fun fromMap(m: Map<String, String?>): Settings = Settings(
        mode = enumOr(m["mode"], Mode.AUTO),
        black = enumOr(m["black"], BlackMode.STANDARD),
        bar = enumOr(m["bar"], BarStyle.FLOATING),
        glass = enumOr(m["glass"], Glass.STANDARD),
        font = enumOr(m["font"], Font.DEFAULT),
        textScale = clampScale(m["textScale"]?.toFloatOrNull() ?: 1.0f),
        color = enumOr(m["color"], ColorStyle.VIVID),
    )

    private inline fun <reified T : Enum<T>> enumOr(name: String?, fallback: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: fallback

    // ---- 标签（设置页行右侧值 / 我的页摘要） ----
    fun modeLabel(m: Mode) = when (m) { Mode.AUTO -> "自动"; Mode.LIGHT -> "浅色"; Mode.DARK -> "深色" }
    fun blackLabel(b: BlackMode) = when (b) { BlackMode.STANDARD -> "标准"; BlackMode.PURE -> "纯黑" }
    fun barLabel(b: BarStyle) = when (b) { BarStyle.FLOATING -> "悬浮"; BarStyle.FIXED -> "固定" }
    fun glassLabel(g: Glass) = when (g) { Glass.NONE -> "无"; Glass.STANDARD -> "标准"; Glass.EXTREME -> "极致" }
    fun fontLabel(f: Font) = when (f) { Font.DEFAULT -> "默认"; Font.SERIF -> "衬线"; Font.MONO -> "等宽" }
    fun colorLabel(c: ColorStyle) = when (c) { ColorStyle.VIVID -> "鲜明"; ColorStyle.SOFT -> "柔和"; ColorStyle.MONO -> "黑白" }

    fun summary(s: Settings): String =
        "${modeLabel(s.mode)} · ${colorLabel(s.color)} · ${glassLabel(s.glass)}玻璃"

    /** 是否深色：自动跟随系统，手动档直接定。 */
    fun resolveDark(s: Settings, systemDark: Boolean): Boolean = when (s.mode) {
        Mode.AUTO -> systemDark
        Mode.LIGHT -> false
        Mode.DARK -> true
    }

    /** 纯黑只在深色时生效。 */
    fun isPureBlack(s: Settings, systemDark: Boolean): Boolean =
        resolveDark(s, systemDark) && s.black == BlackMode.PURE

    // ---- 设计令牌 ----
    data class Tokens(
        val dark: Boolean,
        val pureBlack: Boolean,
        val bg: Int, val bgTop: Int, val bgBottom: Int,
        val surface: Int, val surfaceMuted: Int,
        val text: Int, val textDim: Int, val textFaint: Int,
        val accent: Int, val accentSoft: Int, val onAccent: Int,
        val danger: Int, val dangerSoft: Int,
        val border: Int, val divider: Int,
        val success: Int, val successSoft: Int,
        val amber: Int, val amberSoft: Int,
        val glass: Int, val glassStroke: Int, val glassSelected: Int,
        val glassCardTop: Int, val glassCardBottom: Int,
        val barBg: Int, val barSelected: Int,
        val iconChipBg: Int,
    )

    private fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        (a shl 24) or (r shl 16) or (g shl 8) or b

    private fun rgb(r: Int, g: Int, b: Int): Int = argb(255, r, g, b)

    /** 同色换透明度。 */
    fun withAlpha(color: Int, alpha: Int): Int =
        (alpha.coerceIn(0, 255) shl 24) or (color and 0x00FFFFFF)

    fun alphaOf(color: Int): Int = (color ushr 24) and 0xFF

    fun tokens(s: Settings, systemDark: Boolean): Tokens {
        val dark = resolveDark(s, systemDark)
        val pure = dark && s.black == BlackMode.PURE
        // 液态玻璃收敛（大王纠正）：玻璃只用悬浮层（底栏/顶栏/弹窗/悬浮按钮），
        // 内容区卡片/列表实底冷静配色保可读性；玻璃档位只调悬浮层透明度与高光边。
        val cardAlpha = 255
        // 深色玻璃单独调（v0.34.0 真机反馈难看）：旧档深色 alpha 202/152 太透、
        // 白描边 170/235 太亮、顶部高光面不透明浅灰蓝形成硬色带。
        // 深色改为更实（232/208）、描边降到白 36/58 的发丝高光；浅色保持原档。
        val barAlpha = when {
            s.glass == Glass.NONE -> 255
            dark && s.glass == Glass.STANDARD -> 232
            dark -> 208
            s.glass == Glass.STANDARD -> 202
            else -> 152
        }
        val strokeAlpha = when {
            s.glass == Glass.NONE -> 0
            dark && s.glass == Glass.STANDARD -> 36
            dark -> 58
            s.glass == Glass.STANDARD -> 170
            else -> 235
        }

        val accent = when (s.color) {
            // DSH 蓝：浅色鲜明 #3565D6 / 柔和 #4B67B4 / 黑白墨色 #1E232E；
            // 深色提亮保对比：鲜明 #7AA2E0 / 柔和 #97B1F0 / 黑白取正文色 #E6E9F0。
            ColorStyle.VIVID -> if (dark) rgb(122, 162, 224) else rgb(53, 101, 214)
            ColorStyle.SOFT -> if (dark) rgb(151, 177, 240) else rgb(75, 103, 180)
            ColorStyle.MONO -> if (dark) rgb(230, 233, 240) else rgb(32, 32, 32)
        }
        val onAccent = if (s.color == ColorStyle.MONO && dark) rgb(0, 0, 0) else rgb(255, 255, 255)

        return if (!dark) {
            val surfaceBase = rgb(255, 255, 255)
            Tokens(
                dark = false, pureBlack = false,
                bg = rgb(233, 239, 249), // #E9EFF9
                // 雾蓝柔渐变 #DFEAFB -> #F3F6FC；玻璃「无」时退化为纯色 bg
                // （bgTop == bgBottom == bg，单测锁定）。
                bgTop = if (s.glass == Glass.NONE) rgb(233, 239, 249) else rgb(223, 234, 251),
                bgBottom = if (s.glass == Glass.NONE) rgb(233, 239, 249) else rgb(243, 246, 252),
                surface = withAlpha(surfaceBase, cardAlpha), // #FFFFFF 分组白卡
                surfaceMuted = rgb(231, 237, 247), // #E7EDF7
                text = rgb(30, 35, 46), // #1E232E 墨色
                textDim = rgb(79, 85, 98), // #4F5562
                textFaint = rgb(124, 132, 150), // #7C8496
                accent = accent,
                // 实底柔蓝 #DEE8FF（黑白档中性 #E7EBF4），不再用强调色 alpha 叠底。
                accentSoft = if (s.color == ColorStyle.MONO) rgb(231, 235, 244) else rgb(222, 232, 255),
                onAccent = onAccent,
                danger = rgb(194, 67, 59), // #C2433B
                dangerSoft = rgb(255, 226, 224), // #FFE2E0
                border = argb(38, 30, 35, 46), // 墨色 #1E232E 低 alpha
                divider = rgb(225, 231, 242), // #E1E7F2
                success = rgb(46, 125, 82), // #2E7D52
                successSoft = rgb(217, 240, 225), // #D9F0E1
                amber = rgb(147, 97, 35), // #936123
                amberSoft = rgb(249, 233, 206), // #F9E9CE
                // 悬浮玻璃/底栏：白底按玻璃档 alpha；选中态与图标片实底柔蓝 #DEE8FF。
                glass = withAlpha(surfaceBase, barAlpha),
                glassStroke = argb(strokeAlpha, 255, 255, 255),
                glassSelected = rgb(222, 232, 255), // #DEE8FF
                glassCardTop = withAlpha(surfaceBase, minOf(255, cardAlpha + 34)),
                glassCardBottom = withAlpha(
                    if (s.glass == Glass.NONE) surfaceBase else rgb(243, 246, 252), cardAlpha,
                ),
                barBg = withAlpha(surfaceBase, barAlpha),
                barSelected = rgb(222, 232, 255), // #DEE8FF
                iconChipBg = rgb(222, 232, 255), // #DEE8FF（彩色片走 Palette.chipColors）
            )
        } else {
            val bgBase = if (pure) rgb(0, 0, 0) else rgb(29, 34, 44) // #1D222C
            val surfaceBase = if (pure) rgb(28, 31, 38) else rgb(39, 45, 58) // #1C1F26 / #272D3A
            val mutedBase = if (pure) rgb(38, 43, 54) else rgb(49, 57, 73) // #262B36 / #313949
            Tokens(
                dark = true, pureBlack = pure,
                bg = bgBase,
                // 雾蓝石板渐变 #242C3B -> #161A22；玻璃「无」退化纯色 bg，纯黑恒黑。
                bgTop = when {
                    pure -> rgb(0, 0, 0)
                    s.glass == Glass.NONE -> bgBase
                    else -> rgb(36, 44, 59) // #242C3B
                },
                bgBottom = when {
                    pure -> rgb(0, 0, 0)
                    s.glass == Glass.NONE -> bgBase
                    else -> rgb(22, 26, 34) // #161A22
                },
                surface = withAlpha(surfaceBase, cardAlpha),
                surfaceMuted = mutedBase,
                text = rgb(230, 233, 240), // #E6E9F0
                textDim = rgb(182, 187, 197), // #B6BBC5
                textFaint = rgb(154, 158, 169), // #9A9EA9
                accent = accent,
                accentSoft = rgb(46, 60, 95), // #2E3C5F 实底
                onAccent = onAccent,
                danger = rgb(255, 105, 97),
                dangerSoft = rgb(66, 38, 38),
                border = argb(52, 255, 255, 255),
                divider = if (pure) rgb(42, 48, 60) else rgb(57, 65, 82), // #2A303C / #394152
                success = rgb(110, 205, 145),
                successSoft = rgb(34, 56, 44),
                amber = rgb(224, 186, 110),
                amberSoft = rgb(60, 50, 30),
                // 深色玻璃 alpha/描边沿用 v0.34 调校（232/208、白描边 36/58），只换色。
                glass = withAlpha(surfaceBase, barAlpha),
                glassStroke = argb(strokeAlpha, 255, 255, 255),
                glassSelected = rgb(46, 60, 95), // #2E3C5F
                // 顶部高光：与底同 alpha 的微提亮石板色，渐变无硬边（旧 rgb(84,94,108) 不透明）
                glassCardTop = withAlpha(
                    if (s.glass == Glass.NONE) surfaceBase
                    else if (pure) rgb(38, 43, 54) else rgb(49, 57, 73),
                    barAlpha,
                ),
                glassCardBottom = withAlpha(surfaceBase, cardAlpha),
                barBg = withAlpha(if (pure) rgb(20, 23, 29) else surfaceBase, barAlpha),
                barSelected = rgb(46, 60, 95), // #2E3C5F
                iconChipBg = rgb(46, 60, 95), // #2E3C5F（彩色片走 Palette.chipColors）
            )
        }
    }
}
