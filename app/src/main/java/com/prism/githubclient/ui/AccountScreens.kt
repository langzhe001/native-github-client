package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.core.TimeFmt

/**
 * 多账号管理（v0.15.0）：账号列表/添加/切换/移除。
 * 令牌 Keystore 信封加密分账号存保险库；缓存/雷达/下载按账号隔离，
 * 移除账号清其令牌、页面缓存、雷达文件与下载记录（二次确认）。
 */
fun MainActivity.accountsView(): View {
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val vault = tokenStoreRef.vault()
    col.addView(pageHeader(
        p, "账号管理",
        "可保存多个账号一键切换；每个账号的页面缓存、更新雷达、下载记录互相隔离。" +
            "令牌加密存本机，不上传任何第三方。",
    ))
    if (vault.accounts.isEmpty()) {
        col.addView(emptyState(p, "暂无已保存账号"))
    }
    // 全部账号收进一个分组：每账号一行（头像/名称/当前徽标 + 切换/移除）
    val accountRows = mutableListOf<View>()
    for (account in vault.accounts) {
        val isActive = account.id == vault.activeId
        accountRows.add(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(4))
            tag = Palette.PAD_CARD_H
            val row = LinearLayout(this@accountsView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(textView(
                account.login.firstOrNull()?.uppercase() ?: "G", 15f, p.onAccent,
                bold = true, gravity = Gravity.CENTER,
            ).apply {
                background = rounded(p.accent, Palette.R_PILL)
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
                    .apply { rightMargin = dp(12) }
            })
            row.addView(LinearLayout(this@accountsView).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                addView(textView("@${account.login}", 16f, p.text, bold = true))
                addView(textView(
                    account.kindLabel +
                        if (account.addedAt > 0) " · 加入 ${TimeFmt.format(account.addedAt)}" else "",
                    13f, p.textDim,
                ))
            })
            if (isActive) row.addView(badge(p, "当前账号", p.successSoft, p.success))
            addView(row)
            addView(spacer(8))
            if (!isActive) {
                addView(primaryButton("切换到 @${account.login}") {
                    switchAccount(account.login)
                })
            }
            addView(dangerButton(p, "移除 @${account.login}") {
                confirm(
                    "移除账号",
                    "移除 @${account.login}？将删除本机该账号的令牌、页面缓存、" +
                        "更新雷达配置与下载记录，GitHub 侧授权不受影响（撤销请到网页设置）。",
                    "移除",
                ) { removeAccountFlow(account.login) }
            })
        })
    }
    if (accountRows.isNotEmpty()) {
        col.addView(groupedSection(p, "已保存账号（${vault.accounts.size}）", R.drawable.ic_person, accountRows))
    }
    col.addView(groupedSection(p, "添加", R.drawable.ic_person, listOf(
        navRow(
            p, R.drawable.ic_person, "添加账号",
            "设备码或 PAT 登录，验证成功后自动切换为当前账号；原账号保留可随时切回。",
        ) { showLogin(addAccount = true) },
    )))
    return scroll
}
