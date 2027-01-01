package com.prism.githubclient.ui

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.core.ThemeSettingsLogic

/**
 * 主题设置页（v0.23.0，我的→主题）：顶部实时预览示意 + 分组选项卡。
 * 每项带小预览缩略/图标 + 蓝色对勾，点选立即生效并持久化（SharedPreferences），
 * 重启保留；深色/纯黑、液态玻璃、文本缩放、配色全站适配。
 */
fun MainActivity.themeSettingsView(): View {
    val (scroll, col) = scrollColumn(p)
    val s = p.settings

    col.addView(pageHeader(p, "主题", "外观、底栏、玻璃、配色、字体与文本缩放，改动立即生效。"))
    col.addView(themePreview())
    col.addView(textView(
        "当前：${ThemeSettingsLogic.summary(s)} · 底栏${ThemeSettingsLogic.barLabel(s.bar)} · 字体${ThemeSettingsLogic.fontLabel(s.font)} · " +
            "文本${ThemeSettingsLogic.scaleLabel(s.textScale)}，改动立即生效并保存，重启保留。",
        13f, p.textFaint,
    ).apply { setPadding(dp(6), dp(2), dp(6), dp(2)) })

    // ---- 外观 ----
    col.addView(groupedSection(p, "外观", R.drawable.ic_theme, listOf(
        optionRow(
            thumb = modeThumb(half = true), title = "自动",
            subtitle = "跟随系统深浅", selected = s.mode == ThemeSettingsLogic.Mode.AUTO,
        ) { applyTheme(s.copy(mode = ThemeSettingsLogic.Mode.AUTO)) },
        optionRow(
            thumb = modeThumb(darkSide = false), title = "浅色",
            subtitle = "浅灰底 · 白色分组卡", selected = s.mode == ThemeSettingsLogic.Mode.LIGHT,
        ) { applyTheme(s.copy(mode = ThemeSettingsLogic.Mode.LIGHT)) },
        optionRow(
            thumb = modeThumb(darkSide = true), title = "深色",
            subtitle = "深灰底 · 深色分组卡", selected = s.mode == ThemeSettingsLogic.Mode.DARK,
        ) { applyTheme(s.copy(mode = ThemeSettingsLogic.Mode.DARK)) },
    )))
    col.addView(groupedSection(p, "深色背景", R.drawable.ic_moon, listOf(
        optionRow(
            iconRes = R.drawable.ic_circle, title = "标准深色",
            subtitle = "深灰背景（仅深色时生效）", selected = s.black == ThemeSettingsLogic.BlackMode.STANDARD,
        ) { applyTheme(s.copy(black = ThemeSettingsLogic.BlackMode.STANDARD)) },
        optionRow(
            iconRes = R.drawable.ic_circle_fill, title = "纯黑模式",
            subtitle = "纯黑背景，省电更沉浸（仅深色时生效）",
            selected = s.black == ThemeSettingsLogic.BlackMode.PURE,
        ) { applyTheme(s.copy(black = ThemeSettingsLogic.BlackMode.PURE)) },
    )))

    // ---- 底栏 ----
    col.addView(groupedSection(p, "底栏", R.drawable.ic_bar, listOf(
        optionRow(
            thumb = barThumb(floating = true), title = "悬浮",
            subtitle = "悬浮胶囊，选中浅灰胶囊+蓝色图标",
            selected = s.bar == ThemeSettingsLogic.BarStyle.FLOATING,
        ) { applyTheme(s.copy(bar = ThemeSettingsLogic.BarStyle.FLOATING)) },
        optionRow(
            thumb = barThumb(floating = false), title = "固定",
            subtitle = "贴底通栏，选中蓝色图标文字",
            selected = s.bar == ThemeSettingsLogic.BarStyle.FIXED,
        ) { applyTheme(s.copy(bar = ThemeSettingsLogic.BarStyle.FIXED)) },
    )))

    // ---- 液态玻璃 ----
    col.addView(groupedSection(p, "液态玻璃", R.drawable.ic_glass, listOf(
        optionRow(
            thumb = glassThumb(0), title = "无",
            subtitle = "纯色卡面，最扁平清晰", selected = s.glass == ThemeSettingsLogic.Glass.NONE,
        ) { applyTheme(s.copy(glass = ThemeSettingsLogic.Glass.NONE)) },
        optionRow(
            thumb = glassThumb(1), title = "标准",
            subtitle = "轻微透光 + 高光描边", selected = s.glass == ThemeSettingsLogic.Glass.STANDARD,
        ) { applyTheme(s.copy(glass = ThemeSettingsLogic.Glass.STANDARD)) },
        optionRow(
            thumb = glassThumb(2), title = "极致",
            subtitle = "更透、边更亮、阴影更浮", selected = s.glass == ThemeSettingsLogic.Glass.EXTREME,
        ) { applyTheme(s.copy(glass = ThemeSettingsLogic.Glass.EXTREME)) },
    )))

    // ---- 配色风格 ----
    col.addView(groupedSection(p, "配色风格", R.drawable.ic_drop, listOf(
        optionRow(
            thumb = colorThumb(ThemeSettingsLogic.ColorStyle.VIVID), title = "鲜明",
            subtitle = "系统蓝主色", selected = s.color == ThemeSettingsLogic.ColorStyle.VIVID,
        ) { applyTheme(s.copy(color = ThemeSettingsLogic.ColorStyle.VIVID)) },
        optionRow(
            thumb = colorThumb(ThemeSettingsLogic.ColorStyle.SOFT), title = "柔和",
            subtitle = "降饱和蓝灰主色", selected = s.color == ThemeSettingsLogic.ColorStyle.SOFT,
        ) { applyTheme(s.copy(color = ThemeSettingsLogic.ColorStyle.SOFT)) },
        optionRow(
            thumb = colorThumb(ThemeSettingsLogic.ColorStyle.MONO), title = "黑白",
            subtitle = "无彩色主色，极简", selected = s.color == ThemeSettingsLogic.ColorStyle.MONO,
        ) { applyTheme(s.copy(color = ThemeSettingsLogic.ColorStyle.MONO)) },
    )))

    // ---- 字体 ----
    col.addView(groupedSection(p, "字体", R.drawable.ic_font, listOf(
        optionRow(
            thumb = fontThumb(ThemeSettingsLogic.Font.DEFAULT), title = "默认",
            subtitle = "系统无衬线", selected = s.font == ThemeSettingsLogic.Font.DEFAULT,
        ) { applyTheme(s.copy(font = ThemeSettingsLogic.Font.DEFAULT)) },
        optionRow(
            thumb = fontThumb(ThemeSettingsLogic.Font.SERIF), title = "衬线",
            subtitle = "系统衬线，阅读感", selected = s.font == ThemeSettingsLogic.Font.SERIF,
        ) { applyTheme(s.copy(font = ThemeSettingsLogic.Font.SERIF)) },
        optionRow(
            thumb = fontThumb(ThemeSettingsLogic.Font.MONO), title = "等宽",
            subtitle = "系统等宽，代码感", selected = s.font == ThemeSettingsLogic.Font.MONO,
        ) { applyTheme(s.copy(font = ThemeSettingsLogic.Font.MONO)) },
    )))

    // ---- 文本缩放 ----
    col.addView(groupedSection(p, "文本缩放", R.drawable.ic_text, ThemeSettingsLogic.TEXT_SCALES.map { (label, scale) ->
        optionRow(
            thumb = scaleThumb(scale), title = label,
            subtitle = "全站字号 ×$scale", selected = s.textScale == scale,
        ) { applyTheme(s.copy(textScale = scale)) }
    }))

    col.addView(groupedSection(p, "重置", R.drawable.ic_theme, listOf(
        navRow(p, R.drawable.ic_theme, "恢复默认主题", "回到默认外观、底栏、配色与字体", danger = true) {
            applyTheme(ThemeSettingsLogic.DEFAULT)
        },
    )))
    return scroll
}

/** 选项行：预览缩略/图标 + 标题 + 副标题 + 蓝色对勾。 */
private fun MainActivity.optionRow(
    thumb: View? = null, iconRes: Int? = null, title: String,
    subtitle: String, selected: Boolean, onClick: () -> Unit,
): View {
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(9), dp(16), dp(9))
        isClickable = true
        setOnClickListener { onClick() }
        tag = 16 + 38 + 12
    }
    val thumbBox = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(12) }
    }
    if (thumb != null) thumbBox.addView(thumb)
    else if (iconRes != null) thumbBox.addView(ImageView(this).apply {
        setImageResource(iconRes)
        setColorFilter(p.textDim)
        layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
    })
    row.addView(thumbBox)
    row.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(title, 16f, p.text))
        addView(textView(subtitle, 13f, p.textFaint))
    })
    if (selected) {
        row.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_check)
            setColorFilter(p.accent)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        })
    }
    return row
}

/** 顶部预览示意：迷你页眉 + 分组卡两行 + 底栏，随当前设置实时变。 */
private fun MainActivity.themePreview(): View {
    val phone = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(p.bg, 24, p.border)
        elevation = dp(p.cardElevationDp).toFloat()
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
    phone.addView(textView("预览", 20f, p.text, bold = true))
    phone.addView(spacer(10))
    val mini = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = glass(p, Palette.R_CARD)
        elevation = dp(p.cardElevationDp).toFloat()
    }
    listOf(
        Triple(R.drawable.ic_book, "仓库", "128"),
        Triple(R.drawable.ic_bell, "通知", "3"),
    ).forEachIndexed { i, (icon, label, value) ->
        if (i > 0) mini.addView(View(this).apply {
            setBackgroundColor(p.divider)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx(),
            ).apply { leftMargin = dp(60) }
        })
        mini.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(14), dp(10))
            addView(LinearLayout(this@themePreview).apply {
                gravity = Gravity.CENTER
                background = rounded(p.iconChipBg, 9)
                layoutParams = LinearLayout.LayoutParams(dp(32), dp(32))
                    .apply { rightMargin = dp(12) }
                addView(ImageView(this@themePreview).apply {
                    setImageResource(icon)
                    setColorFilter(p.accent)
                    layoutParams = LinearLayout.LayoutParams(dp(19), dp(19))
                })
            })
            addView(textView(label, 16f, p.text).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            })
            addView(textView(value, 15f, p.textFaint))
            addView(textView(" ›", 20f, p.textFaint))
        })
    }
    phone.addView(mini)
    phone.addView(spacer(12))
    // 迷你底栏：悬浮胶囊 / 固定通栏随设置变
    val floating = p.settings.bar == ThemeSettingsLogic.BarStyle.FLOATING
    val bar = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        background = if (floating) {
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(p.glassCardTop, p.barBg),
            ).apply {
                cornerRadius = dp(28).toFloat()
                setStroke(hairlinePx(), p.glassStroke)
            }
        } else rounded(p.barBg, 10, p.divider)
        elevation = dp(p.barElevationDp).toFloat()
        setPadding(dp(6), dp(6), dp(6), dp(6))
        if (floating) layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(14); rightMargin = dp(14) }
    }
    listOf(R.drawable.ic_book to false, R.drawable.ic_search to true, R.drawable.ic_person to false)
        .forEach { (icon, sel) ->
            bar.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                if (sel && floating) background = rounded(p.barSelected, Palette.R_PILL)
                addView(ImageView(this@themePreview).apply {
                    setImageResource(icon)
                    setColorFilter(if (sel) p.accent else p.textFaint)
                    layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                })
            })
        }
    phone.addView(bar)
    return phone
}

// ---- 小预览缩略 ----
private fun MainActivity.thumbBox(bg: Int, radiusDp: Int = 10): LinearLayout =
    LinearLayout(this).apply {
        gravity = Gravity.CENTER
        background = rounded(bg, radiusDp, p.divider)
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
    }

private fun MainActivity.modeThumb(half: Boolean = false, darkSide: Boolean = false): View {
    val light = ThemeSettingsLogic.tokens(
        p.settings.copy(mode = ThemeSettingsLogic.Mode.LIGHT), false,
    )
    val darkT = ThemeSettingsLogic.tokens(
        p.settings.copy(mode = ThemeSettingsLogic.Mode.DARK), true,
    )
    if (!half) {
        val t = if (darkSide) darkT else light
        return thumbBox(t.bg).apply {
            addView(View(this@modeThumb).apply {
                background = rounded(t.surface, 5, t.divider)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(16))
            })
        }
    }
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        addView(View(this@modeThumb).apply {
            background = GradientDrawable().apply {
                setColor(light.bg)
                cornerRadii = floatArrayOf(
                    dp(10).toFloat(), dp(10).toFloat(), 0f, 0f,
                    0f, 0f, dp(10).toFloat(), dp(10).toFloat(),
                )
                setStroke(hairlinePx(), p.divider)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
        })
        addView(View(this@modeThumb).apply {
            background = GradientDrawable().apply {
                setColor(darkT.bg)
                cornerRadii = floatArrayOf(
                    0f, 0f, dp(10).toFloat(), dp(10).toFloat(),
                    dp(10).toFloat(), dp(10).toFloat(), 0f, 0f,
                )
                setStroke(hairlinePx(), p.divider)
            }
            layoutParams = LinearLayout.LayoutParams(0, dp(38), 1f)
        })
    }
}

private fun MainActivity.barThumb(floating: Boolean): View = thumbBox(p.bg).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
    setPadding(dp(5), dp(5), dp(5), if (floating) dp(6) else 0)
    addView(View(this@barThumb).apply {
        background = rounded(p.barBg, if (floating) 9 else 2, p.divider)
        layoutParams = LinearLayout.LayoutParams(
            if (floating) dp(26) else dp(36), dp(11),
        )
    })
}

private fun MainActivity.glassThumb(level: Int): View {
    val alpha = when (level) { 0 -> 255; 1 -> 200; else -> 130 }
    return thumbBox(p.accentSoft).apply {
        addView(View(this@glassThumb).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    ThemeSettingsLogic.withAlpha(p.surface, alpha),
                    ThemeSettingsLogic.withAlpha(p.surface, (alpha * 0.75f).toInt()),
                ),
            ).apply {
                cornerRadius = dp(8).toFloat()
                if (level > 0) setStroke(hairlinePx(), p.glassStroke)
            }
            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
        })
    }
}

private fun MainActivity.colorThumb(style: ThemeSettingsLogic.ColorStyle): View {
    val t = ThemeSettingsLogic.tokens(p.settings.copy(color = style), p.dark)
    return thumbBox(p.surfaceMuted).apply {
        addView(View(this@colorThumb).apply {
            background = rounded(t.accent, Palette.R_PILL)
            layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
        })
    }
}

private fun MainActivity.fontThumb(font: ThemeSettingsLogic.Font): View =
    thumbBox(p.surfaceMuted).apply {
        addView(TextView(this@fontThumb).apply {
            text = "Aa"
            textSize = 16f
            setTextColor(p.text)
            typeface = when (font) {
                ThemeSettingsLogic.Font.DEFAULT -> Typeface.DEFAULT_BOLD
                ThemeSettingsLogic.Font.SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
                ThemeSettingsLogic.Font.MONO -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
        })
    }

private fun MainActivity.scaleThumb(scale: Float): View =
    thumbBox(p.surfaceMuted).apply {
        addView(TextView(this@scaleThumb).apply {
            text = "A"
            textSize = 15f * scale
            setTextColor(p.text)
            typeface = Typeface.DEFAULT_BOLD
        })
    }
