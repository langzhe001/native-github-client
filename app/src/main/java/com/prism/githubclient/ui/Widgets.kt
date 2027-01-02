package com.prism.githubclient.ui

import android.app.Dialog
import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * 表单通用件：分区标题、输入框、开关行、按钮、横幅、键值行、确认框。
 * 功能屏统一用这套（分组卡 + 令牌字阶/间距），保证结构规整；
 * 公开 API 只增不改，旧签名保持兼容。
 * 密文约定：password 输入框恒掩码、无显示切换、不进日志/状态文案。
 */

fun Context.sectionTitle(p: Palette, text: String): TextView =
    textView(text, 12.5f, p.textFaint, bold = true).apply {
        setPadding(dp(8), dp(22), dp(8), dp(8))
    }

fun Context.fieldLabel(p: Palette, text: String): TextView =
    textView(text, Palette.T_CAPTION, p.textDim).apply { setPadding(0, dp(10), 0, dp(4)) }

/**
 * 输入框。单行（minLines=1）恒单行 + 完成键，防回车塞换行进地址/账号/口令；
 * password 恒掩码并关建议；[uri]/[email] 切对应键盘与自动填充提示。
 */
fun Context.input(
    p: Palette, hint: String, initial: String = "",
    mono: Boolean = false, password: Boolean = false, minLines: Int = 1,
    uri: Boolean = false, email: Boolean = false, autofillHint: String? = null,
): EditText = EditText(this).apply {
    this.hint = hint
    setText(initial)
    setTextColor(p.text)
    setHintTextColor(p.textFaint)
    background = rounded(p.surface, Palette.R_INPUT, p.divider)
    setPadding(dp(16), dp(12), dp(16), dp(12))
    textSize = Palette.T_BODY * ThemeRuntime.settings.textScale
    typeface = themeTypeface(false, mono, false)
    this.minLines = minLines
    val single = minLines <= 1
    isSingleLine = single
    inputType = when {
        password -> InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        minLines > 1 -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        uri -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        email -> InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        else -> InputType.TYPE_CLASS_TEXT
    }
    if (single) imeOptions = EditorInfo.IME_ACTION_DONE
    if (minLines > 1) gravity = Gravity.TOP or Gravity.START
    val hintValue = autofillHint ?: when {
        password -> View.AUTOFILL_HINT_PASSWORD
        email -> View.AUTOFILL_HINT_EMAIL_ADDRESS
        else -> null
    }
    if (hintValue != null) setAutofillHints(hintValue)
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )
}

/** 带标签（+可选说明）的输入组，返回组视图与输入框本身。 */
fun Context.labeledInput(
    p: Palette, label: String, hint: String, initial: String = "",
    mono: Boolean = false, password: Boolean = false,
    uri: Boolean = false, email: Boolean = false,
    helper: String? = null, autofillHint: String? = null,
): Pair<View, EditText> {
    val edit = input(
        p, hint, initial, mono = mono, password = password,
        uri = uri, email = email, autofillHint = autofillHint,
    )
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(fieldLabel(p, label))
        addView(edit)
        if (!helper.isNullOrBlank()) {
            addView(textView(helper, Palette.T_CAPTION, p.textFaint).apply {
                setPadding(0, dp(Palette.SPACE_XS), 0, 0)
            })
        }
    }
    return box to edit
}

/**
 * 开关行：整行可点切换（旧版只有开关本体可点，文字区是死区）。
 * 开关本体点击由其自身消费，不会与整行重复触发。
 */
fun Context.switchRow(p: Palette, label: String, desc: String?, initial: Boolean): Pair<View, Switch> {
    val sw = Switch(this).apply {
        isChecked = initial
        jumpDrawablesToCurrentState() // 初始状态不启动画，防后台线程 Animator 崩溃
        // 蓝色胶囊开关：开=accent 轨道+白拇指，关=muted（深色 divider 近似）轨道
        val checkedState = intArrayOf(android.R.attr.state_checked)
        val uncheckedState = intArrayOf(-android.R.attr.state_checked)
        trackTintList = android.content.res.ColorStateList(
            arrayOf(checkedState, uncheckedState),
            intArrayOf(p.accent, if (p.dark) p.divider else p.surfaceMuted),
        )
        thumbTintList = android.content.res.ColorStateList(
            arrayOf(checkedState, uncheckedState),
            intArrayOf(
                0xFFFFFFFF.toInt(),
                if (p.dark) 0xFFE6E9F0.toInt() else 0xFFFFFFFF.toInt(),
            ),
        )
        contentDescription = label
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(12) }
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        background = rowPressedBg(p)
        isClickable = true
        isFocusable = true
        contentDescription = if (desc.isNullOrBlank()) label else "$label，$desc"
        setOnClickListener { sw.isChecked = !sw.isChecked }
        tag = Palette.PAD_CARD_H
        val texts = LinearLayout(this@switchRow).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(textView(label, 15.5f, p.text, maxLines = 2))
            if (!desc.isNullOrBlank()) {
                addView(textView(desc, 12.5f, p.textFaint, maxLines = 2).apply {
                    setPadding(0, dp(2), 0, 0)
                })
            }
        }
        addView(texts)
        addView(sw)
    }
    return row to sw
}

private fun Context.baseButton(
    label: String, fg: Int, bg: android.graphics.drawable.Drawable,
    bold: Boolean, onClick: () -> Unit,
): Button = Button(this).apply {
    text = label
    isAllCaps = false
    minimumHeight = dp(Palette.TOUCH_MIN_H)
    textSize = Palette.T_BODY * ThemeRuntime.settings.textScale
    typeface = themeTypeface(bold, false, false)
    setTextColor(fg)
    background = bg
    setPadding(dp(16), dp(10), dp(16), dp(10))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }
    setOnClickListener { onClick() }
}

/** 主按钮（雾蓝实底）。MainActivity.primaryButton 为旧入口，新代码可用此件。 */
fun Context.accentButton(p: Palette, label: String, onClick: () -> Unit): Button =
    baseButton(label, p.onAccent, rounded(p.accent, Palette.R_BUTTON), bold = true, onClick)

/** 次按钮（实底面 + 发丝边）。MainActivity.ghostButton 为旧入口。 */
fun Context.outlineButton(p: Palette, label: String, onClick: () -> Unit): Button =
    baseButton(
        label, p.text, rounded(p.surface, Palette.R_BUTTON, p.divider),
        bold = false, onClick,
    )

fun Context.dangerButton(p: Palette, label: String, onClick: () -> Unit): Button =
    baseButton(label, p.danger, rounded(p.dangerSoft, Palette.R_BUTTON), bold = false, onClick)

/** 按钮忙碌态：禁用 + 换文案，防重复提交；恢复时传回原标签。 */
fun setButtonBusy(button: Button, busy: Boolean, busyLabel: String, idleLabel: String) {
    button.isEnabled = !busy
    button.alpha = if (busy) 0.55f else 1f
    button.text = if (busy) busyLabel else idleLabel
}

enum class BannerKind { INFO, SUCCESS, WARNING, DANGER }

/** 状态横幅：柔和底 + 对应语义色文字，错误/警告必须显式可见，不只靠 Toast。 */
fun Context.banner(p: Palette, text: String, kind: BannerKind = BannerKind.INFO): TextView {
    val (bg, fg) = when (kind) {
        BannerKind.INFO -> p.accentSoft to p.text
        BannerKind.SUCCESS -> p.successSoft to p.success
        BannerKind.WARNING -> p.warningSoft to p.warning
        BannerKind.DANGER -> p.dangerSoft to p.danger
    }
    return textView(text, Palette.T_BODY_SMALL, fg).apply {
        background = rounded(bg, Palette.R_ROW)
        setPadding(dp(16), dp(12), dp(16), dp(12))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(Palette.GAP_CARD) }
    }
}

/** 分组卡内的键值行（左标签、右值）；值只放非密信息，密文永不入此行。 */
fun Context.keyValueRow(
    p: Palette, label: String, value: String,
    valueColor: Int = p.text, monoValue: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(56)
    setPadding(dp(16), dp(10), dp(16), dp(10))
    tag = Palette.PAD_CARD_H
    addView(textView(label, Palette.T_BODY, p.textDim, maxLines = 2).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    addView(textView(
        value, Palette.T_BODY, valueColor, mono = monoValue,
        gravity = Gravity.END, maxLines = 2,
    ).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(Palette.SPACE_M) }
    })
}

/** 带标题（+可选说明）的实底内容卡，表单区用。 */
fun Context.sectionCard(p: Palette, title: String, desc: String? = null): LinearLayout =
    card(p).apply {
        addView(textView(title, Palette.T_HEADLINE, p.text, bold = true))
        if (!desc.isNullOrBlank()) {
            addView(spacer(Palette.SPACE_XS))
            addView(textView(desc, Palette.T_BODY_SMALL, p.textDim))
        }
    }

/**
 * 确认弹层（v0.34.0 dsh-Go 式底部弹层，替代系统 AlertDialog）：
 * 悬浮玻璃面（深色已调）+ 顶部抓手 + 标题/说明 + 纵向按钮栈。
 * 签名不变，全站调用自动换骨架。
 */
private fun Context.sheetDialog(p: Palette, content: LinearLayout): Dialog {
    val dialog = Dialog(this)
    val sheet = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = floatingGlass(p, 28)
        elevation = dp(p.barElevationDp).toFloat()
        clipToOutline = true
        setPadding(dp(20), dp(10), dp(20), dp(20))
        addView(View(this@sheetDialog).apply {
            background = rounded(p.textFaint, Palette.R_PILL)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(14)
            }
        })
        addView(content)
    }
    dialog.setContentView(sheet)
    dialog.window?.apply {
        setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT),
        )
        setLayout(
            android.view.WindowManager.LayoutParams.MATCH_PARENT,
            android.view.WindowManager.LayoutParams.WRAP_CONTENT,
        )
        setGravity(Gravity.BOTTOM)
        attributes = attributes.apply {
            width = android.view.WindowManager.LayoutParams.MATCH_PARENT
        }
    }
    // 左右/底部留白，让弹层悬浮而非贴边通栏
    (sheet.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.apply {
        leftMargin = dp(12); rightMargin = dp(12); bottomMargin = dp(12)
    }
    return dialog
}

fun Context.confirm(title: String, message: String, confirmLabel: String = "确认", onConfirm: () -> Unit) {
    val p = palette()
    lateinit var dialog: Dialog
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(textView(title, Palette.T_HEADLINE, p.text, bold = true))
        addView(spacer(Palette.SPACE_S))
        addView(textView(message, Palette.T_BODY_SMALL, p.textDim))
        addView(spacer(Palette.SPACE_L))
        addView(accentButton(p, confirmLabel) {
            dialog.dismiss()
            onConfirm()
        })
        addView(outlineButton(p, "取消") { dialog.dismiss() })
    }
    dialog = sheetDialog(p, content)
    dialog.show()
}

/** 危险操作：必须输入指定文本才放行（同底部弹层骨架）。 */
fun Context.confirmTyped(title: String, message: String, expected: String, confirmLabel: String, onConfirm: () -> Unit) {
    val p = palette()
    val edit = input(p, "输入 $expected")
    lateinit var dialog: Dialog
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(textView(title, Palette.T_HEADLINE, p.text, bold = true))
        addView(spacer(Palette.SPACE_S))
        addView(textView("$message\n\n请输入 $expected 以确认：", Palette.T_BODY_SMALL, p.textDim))
        addView(spacer(Palette.SPACE_M))
        addView(edit)
        addView(spacer(Palette.SPACE_L))
        addView(dangerButton(p, confirmLabel) {
            if (edit.text.toString().trim() == expected) {
                dialog.dismiss()
                onConfirm()
            } else {
                Toast.makeText(this@confirmTyped, "输入不匹配，已取消", Toast.LENGTH_SHORT).show()
            }
        })
        addView(outlineButton(p, "取消") { dialog.dismiss() })
    }
    dialog = sheetDialog(p, content)
    dialog.show()
}

/**
 * 单选弹层（v0.38.0）：同 confirm 底部弹层骨架，选项行带说明，
 * 当前项蓝色对勾；点选即回调并关闭。
 */
fun Context.choiceSheet(
    title: String,
    options: List<Pair<String, String>>,
    selected: Int,
    onPick: (Int) -> Unit,
) {
    val p = palette()
    lateinit var dialog: Dialog
    val content = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(textView(title, Palette.T_HEADLINE, p.text, bold = true))
        addView(spacer(Palette.SPACE_M))
        options.forEachIndexed { index, (label, desc) ->
            addView(LinearLayout(this@choiceSheet).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Palette.ROW_MIN_H)
                setPadding(dp(4), dp(9), dp(4), dp(9))
                isClickable = true
                isFocusable = true
                contentDescription = "$label，$desc"
                setOnClickListener {
                    dialog.dismiss()
                    onPick(index)
                }
                addView(LinearLayout(this@choiceSheet).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView(label, Palette.T_BODY, p.text, maxLines = 1))
                    addView(textView(desc, Palette.T_CAPTION, p.textFaint, maxLines = 2))
                })
                if (index == selected) {
                    addView(textView("✓", 18f, p.accent, bold = true))
                }
            })
        }
        addView(spacer(Palette.SPACE_M))
        addView(outlineButton(p, "取消") { dialog.dismiss() })
    }
    dialog = sheetDialog(p, content)
    dialog.show()
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

/**
 * 后台执行 + 状态文本回显，成功/失败都报。
 * 失败文案只取异常首行并截断，避免把整段响应/敏感串刷进界面。
 */
fun runBg(status: TextView, working: String, work: () -> String, after: (() -> Unit)? = null) {
    status.text = working
    Thread {
        try {
            val msg = work()
            status.post {
                status.text = msg
                after?.invoke()
            }
        } catch (e: Exception) {
            val detail = e.message?.lineSequence()?.firstOrNull()
                ?.take(160)?.takeIf { it.isNotBlank() } ?: "未知错误"
            status.post { status.text = "失败：$detail" }
        }
    }.start()
}
