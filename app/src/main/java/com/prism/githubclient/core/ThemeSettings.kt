package com.prism.githubclient.core

/**
 * 主题设置纯逻辑（v0.23.0）：模式/纯黑/底栏/液态玻璃/字体/文本缩放/配色，
 * 以及由设置推导的全站设计令牌（ARGB Int，不依赖 Android，可 JVM 单测）。
 * 视觉规格借鉴 FlClash 截图布局（clean-room，不抄代码）：
 * 浅灰底 #F2F2F7、白色大圆角分组卡、发丝分隔线、悬浮胶囊底栏、蓝色对勾。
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
            ColorStyle.VIVID -> if (dark) rgb(10, 132, 255) else rgb(0, 122, 255)
            ColorStyle.SOFT -> if (dark) rgb(122, 162, 224) else rgb(94, 140, 199)
            ColorStyle.MONO -> if (dark) rgb(245, 245, 247) else rgb(28, 28, 28)
        }
        val onAccent = if (s.color == ColorStyle.MONO && dark) rgb(0, 0, 0) else rgb(255, 255, 255)

        return if (!dark) {
            val surfaceBase = rgb(255, 255, 255)
            Tokens(
                dark = false, pureBlack = false,
                bg = rgb(242, 242, 247), // #F2F2F7
                bgTop = when (s.glass) {
                    Glass.NONE -> rgb(242, 242, 247)
                    Glass.STANDARD -> rgb(237, 243, 250)
                    Glass.EXTREME -> rgb(230, 239, 250)
                },
                bgBottom = when (s.glass) {
                    Glass.NONE -> rgb(242, 242, 247)
                    Glass.STANDARD -> rgb(218, 228, 240)
                    Glass.EXTREME -> rgb(202, 219, 238)
                },
                surface = withAlpha(surfaceBase, cardAlpha),
                surfaceMuted = rgb(242, 242, 247),
                text = rgb(28, 28, 28),
                textDim = rgb(99, 99, 102),
                textFaint = rgb(142, 142, 147),
                accent = accent,
                accentSoft = withAlpha(accent, if (s.color == ColorStyle.MONO) 22 else 30),
                onAccent = onAccent,
                danger = rgb(215, 40, 40),
                dangerSoft = rgb(253, 236, 236),
                border = argb(38, 60, 60, 67),
                divider = rgb(229, 229, 234),
                success = rgb(36, 138, 72),
                successSoft = rgb(232, 245, 238),
                amber = rgb(160, 110, 20),
                amberSoft = rgb(250, 243, 226),
                glass = withAlpha(surfaceBase, barAlpha),
                glassStroke = argb(strokeAlpha, 255, 255, 255),
                glassSelected = rgb(233, 233, 238),
                glassCardTop = withAlpha(surfaceBase, minOf(255, cardAlpha + 34)),
                glassCardBottom = withAlpha(
                    if (s.glass == Glass.NONE) surfaceBase else rgb(238, 244, 250), cardAlpha,
                ),
                barBg = withAlpha(surfaceBase, barAlpha),
                barSelected = rgb(233, 233, 238),
                iconChipBg = withAlpha(accent, if (s.color == ColorStyle.MONO) 18 else 26),
            )
        } else {
            val bgBase = if (pure) rgb(0, 0, 0) else rgb(28, 28, 28)
            val surfaceBase = if (pure) rgb(22, 22, 24) else rgb(44, 44, 46)
            val mutedBase = if (pure) rgb(28, 28, 28) else rgb(58, 58, 60)
            Tokens(
                dark = true, pureBlack = pure,
                bg = bgBase,
                bgTop = when {
                    pure -> rgb(0, 0, 0)
                    s.glass == Glass.NONE -> bgBase
                    s.glass == Glass.STANDARD -> rgb(42, 50, 62)
                    else -> rgb(48, 58, 74)
                },
                bgBottom = when {
                    pure -> rgb(0, 0, 0)
                    s.glass == Glass.NONE -> bgBase
                    else -> rgb(18, 22, 28)
                },
                surface = withAlpha(surfaceBase, cardAlpha),
                surfaceMuted = mutedBase,
                text = rgb(245, 245, 247),
                textDim = rgb(174, 174, 178),
                textFaint = rgb(142, 142, 147),
                accent = accent,
                accentSoft = withAlpha(accent, 52),
                onAccent = onAccent,
                danger = rgb(255, 105, 97),
                dangerSoft = rgb(66, 38, 38),
                border = argb(52, 255, 255, 255),
                divider = if (pure) rgb(38, 38, 40) else rgb(56, 56, 58),
                success = rgb(110, 205, 145),
                successSoft = rgb(34, 56, 44),
                amber = rgb(224, 186, 110),
                amberSoft = rgb(60, 50, 30),
                glass = withAlpha(surfaceBase, barAlpha),
                glassStroke = argb(strokeAlpha, 255, 255, 255),
                glassSelected = if (pure) rgb(36, 38, 44) else rgb(62, 68, 80),
                // 顶部高光：与底同 alpha 的微提亮石板色，渐变无硬边（旧 rgb(84,94,108) 不透明）
                glassCardTop = withAlpha(
                    if (s.glass == Glass.NONE) surfaceBase
                    else if (pure) rgb(34, 36, 42) else rgb(58, 64, 76),
                    barAlpha,
                ),
                glassCardBottom = withAlpha(surfaceBase, cardAlpha),
                barBg = withAlpha(if (pure) rgb(18, 18, 20) else surfaceBase, barAlpha),
                barSelected = if (pure) rgb(36, 38, 44) else rgb(62, 68, 80),
                iconChipBg = withAlpha(accent, 44),
            )
        }
    }
}
