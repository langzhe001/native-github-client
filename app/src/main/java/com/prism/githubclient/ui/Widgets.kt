package com.prism.githubclient.ui

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/** 表单通用件：分区标题、输入框、开关行、确认框。功能屏统一用这套，保证结构规整。 */

fun Context.sectionTitle(p: Palette, text: String): TextView =
    textView(text, 16f, p.text, bold = true).apply {
        setPadding(dp(6), dp(20), dp(6), dp(8))
    }

fun Context.fieldLabel(p: Palette, text: String): TextView =
    textView(text, 13f, p.textDim).apply { setPadding(0, dp(10), 0, dp(4)) }

fun Context.input(
    p: Palette, hint: String, initial: String = "",
    mono: Boolean = false, password: Boolean = false, minLines: Int = 1,
): EditText = EditText(this).apply {
    this.hint = hint
    setText(initial)
    setTextColor(p.text)
    setHintTextColor(p.textFaint)
    background = rounded(p.surfaceMuted, Palette.R_INPUT)
    setPadding(dp(14), dp(11), dp(14), dp(11))
    textSize = 15f * ThemeRuntime.settings.textScale
    typeface = themeTypeface(false, mono, false)
    this.minLines = minLines
    inputType = when {
        password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        minLines > 1 -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        else -> InputType.TYPE_CLASS_TEXT
    }
    if (minLines > 1) gravity = Gravity.TOP or Gravity.START
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )
}

fun Context.switchRow(p: Palette, label: String, desc: String?, initial: Boolean): Pair<View, Switch> {
    val sw = Switch(this).apply {
        isChecked = initial
        jumpDrawablesToCurrentState() // 初始状态不启动画，防后台线程 Animator 崩溃
        thumbTintList = android.content.res.ColorStateList.valueOf(p.accent)
        trackTintList = android.content.res.ColorStateList.valueOf(p.accentSoft)
    }
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(8), dp(14), dp(8))
        tag = 16
        val texts = LinearLayout(this@switchRow).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(textView(label, 15f, p.text))
            if (!desc.isNullOrBlank()) addView(textView(desc, 13f, p.textDim))
        }
        addView(texts)
        addView(sw)
    }
    return row to sw
}

fun Context.dangerButton(p: Palette, label: String, onClick: () -> Unit): Button = Button(this).apply {
    text = label
    textSize = 15f * ThemeRuntime.settings.textScale
    typeface = themeTypeface(false, false, false)
    setTextColor(p.danger)
    background = rounded(p.dangerSoft, Palette.R_BUTTON)
    setPadding(dp(16), dp(10), dp(16), dp(10))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { bottomMargin = dp(10) }
    setOnClickListener { onClick() }
}

fun Context.confirm(title: String, message: String, confirmLabel: String = "确认", onConfirm: () -> Unit) {
    AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage(message)
        .setNegativeButton("取消", null)
        .setPositiveButton(confirmLabel) { _, _ -> onConfirm() }
        .show()
}

/** 危险操作：必须输入指定文本才放行。 */
fun Context.confirmTyped(title: String, message: String, expected: String, confirmLabel: String, onConfirm: () -> Unit) {
    val edit = EditText(this).apply {
        hint = "输入 $expected"
        setPadding(dp(20), dp(14), dp(20), dp(14))
    }
    AlertDialog.Builder(this)
        .setTitle(title)
        .setMessage("$message\n\n请输入 $expected 以确认：")
        .setView(edit)
        .setNegativeButton("取消", null)
        .setPositiveButton(confirmLabel) { _, _ ->
            if (edit.text.toString().trim() == expected) onConfirm()
            else Toast.makeText(this, "输入不匹配，已取消", Toast.LENGTH_SHORT).show()
        }
        .show()
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

/** 后台执行 + 状态文本回显，成功/失败都报。 */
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
            status.post { status.text = "失败：${e.message}" }
        }
    }.start()
}
