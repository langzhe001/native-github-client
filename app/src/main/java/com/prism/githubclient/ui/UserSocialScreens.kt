package com.prism.githubclient.ui

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.GpgKeyInfo
import com.prism.githubclient.api.SshKeyInfo
import com.prism.githubclient.api.acceptRepoInvitation
import com.prism.githubclient.api.addEmails
import com.prism.githubclient.api.addGpgKey
import com.prism.githubclient.api.addSocialAccounts
import com.prism.githubclient.api.addSshKey
import com.prism.githubclient.api.addSshSigningKey
import com.prism.githubclient.api.blockedUsers
import com.prism.githubclient.api.declineRepoInvitation
import com.prism.githubclient.api.deleteEmails
import com.prism.githubclient.api.deleteGpgKey
import com.prism.githubclient.api.deleteSocialAccounts
import com.prism.githubclient.api.deleteSshKey
import com.prism.githubclient.api.deleteSshSigningKey
import com.prism.githubclient.api.myEmails
import com.prism.githubclient.api.myGpgKeys
import com.prism.githubclient.api.myPackages
import com.prism.githubclient.api.myRepoInvitations
import com.prism.githubclient.api.mySocialAccounts
import com.prism.githubclient.api.mySshKeys
import com.prism.githubclient.api.mySshSigningKeys
import com.prism.githubclient.api.setEmailVisibility
import com.prism.githubclient.api.socialAccountsOf
import com.prism.githubclient.api.unblockUser
import com.prism.githubclient.api.userBilling
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.UserSocialLogic

/**
 * 用户与社交长尾 UI（v0.19.0）：枢纽页 / 封锁 / 邮箱 / 社交账号 /
 * SSH·GPG·签名密钥 / 仓库邀请 / Packages / 账单用量。
 * 敏感页（邮箱/密钥/账单/邀请）数据不进页面缓存（API 层 requestRaw），
 * 密钥只显指纹与必要字段；写入一律二次确认，明文不落盘。
 */

/**
 * 分段选择行（本批新屏共用；IssueTailScreens 亦在用，签名保持不变）。
 * 实现收敛到地基 segmentedControl（持久安全、自身重建）；
 * selected=-1 表示本行无选中（多行分段时未选中行传 -1）。
 */
internal fun MainActivity.socialSegmentRow(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
): View = segmentedControl(p, labels, selected, onSelect)

/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.userFieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

/** 分组卡内的信息行：标题 + 副标题（不可点，与 navRow 同缩进）。 */
private fun MainActivity.userInfoRow(
    title: String, subtitle: String? = null, monoSubtitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H
    minimumHeight = dp(Palette.ROW_MIN_H)
    addView(textView(title, Palette.T_BODY, p.text, maxLines = 2))
    if (!subtitle.isNullOrBlank()) {
        addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, mono = monoSubtitle))
    }
}

private fun MainActivity.userStatusRow(status: TextView): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(10))
        addView(status)
    }

/** 跳 github.com 官方页（系统浏览器，登录态在用户自己浏览器内，不带 Token）。 */
internal fun MainActivity.openGithubWeb(path: String) {
    val url = if (path.startsWith("https://github.com/")) path
    else "https://github.com/" + path.trimStart('/')
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        .onFailure { toast("无法打开浏览器") }
}

/** 用户与社交枢纽（我的页入口）。 */
fun MainActivity.userSocialHubView(login: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "用户与社交", "@$login · 账号、安全与发现"))
    col.addView(groupedSection(p, "账号与安全", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_person, "封锁名单", "已封锁用户 · 解封") {
            push("封锁名单") { blockedUsersView() }
        },
        navRow(p, R.drawable.ic_note, "邮箱与可见性", "增删邮箱 · 主邮箱公开/私密") {
            push("邮箱与可见性") { emailsView() }
        },
        navRow(p, R.drawable.ic_person, "社交账号链接", "资料页展示的外部账号") {
            push("社交账号链接") { socialAccountsView(login, isSelf = true) }
        },
        navRow(p, R.drawable.ic_key, "SSH 认证密钥", "git 操作用的公钥 · 只显指纹") {
            push("SSH 认证密钥") { sshKeysView(signing = false) }
        },
        navRow(p, R.drawable.ic_key, "GPG 密钥", "提交签名验证 · 只显指纹") {
            push("GPG 密钥") { gpgKeysView() }
        },
        navRow(p, R.drawable.ic_key, "SSH 签名密钥", "提交/标签签名 · 只显指纹") {
            push("SSH 签名密钥") { sshKeysView(signing = true) }
        },
        navRow(p, R.drawable.ic_key, "撤销应用授权", "撤销本应用 OAuth token/授权", danger = true) {
            push("撤销应用授权") { revokeAppView() }
        },
    )))
    col.addView(groupedSection(p, "协作与用量", R.drawable.ic_issue, listOf(
        navRow(p, R.drawable.ic_bell, "仓库邀请", "接受 / 拒绝别人发来的邀请") {
            push("仓库邀请") { repoInvitationsView() }
        },
        navRow(p, R.drawable.ic_book, "我的 Packages", "按类型查看已发布的包") {
            push("我的 Packages") { myPackagesView() }
        },
        navRow(p, R.drawable.ic_health, "账单用量", "Actions / Packages / 存储只读") {
            push("账单用量") { billingView(login) }
        },
        navRow(p, R.drawable.ic_bell, "订阅的仓库", "watch 列表 · 静音 / 取消订阅") {
            push("订阅的仓库") { subscriptionsView() }
        },
        navRow(p, R.drawable.ic_issue, "我的 Issue", "跨仓：指派 / 创建 / 提及 / 订阅") {
            push("我的 Issue") { myIssuesView() }
        },
        navRow(p, R.drawable.ic_tag, "自定义 Lists", "Star 列表分组管理") {
            push("自定义 Lists") { userListsView() }
        },
    )))
    col.addView(groupedSection(p, "发现", R.drawable.ic_search, listOf(
        navRow(p, R.drawable.ic_search, "全站动态与 Feed", "公开事件 · Feed 类型") {
            push("全站动态") { publicEventsView() }
        },
        navRow(p, R.drawable.ic_search, "趋势近似", "search 口径，非官方 Trending") {
            push("趋势近似") { trendingView() }
        },
        navRow(p, R.drawable.ic_person, "赞助与成就", "赞助只读 · 成就跳网页") {
            push("赞助与成就") { sponsorView(login) }
        },
    )))
    col.addView(banner(
        p, "邮箱、密钥、账单、邀请数据不进页面缓存、不落盘；密钥只显示指纹。",
    ))
    return scroll
}

// ---------------------------------------------------------------- 封锁名单

fun MainActivity.blockedUsersView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "封锁名单", "已封锁用户 · 解封"))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val users = api.blockedUsers()
            val inner = LinearLayout(this@blockedUsersView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (users.isEmpty()) {
                inner.addView(emptyState(p, "没有封锁任何用户"))
            } else {
                val rows = mutableListOf<View>()
                for (u in users) {
                    rows.add(navRow(
                        p, R.drawable.ic_person, "@${u.login}",
                        u.name?.takeIf { it.isNotBlank() },
                    ) { push("@${u.login}") { userProfileView(u.login) } })
                    rows.add(navRow(
                        p, R.drawable.ic_person, "解除封锁 @${u.login}",
                        "对方将可与你互动",
                    ) {
                        confirm("解除封锁", "解除对 @${u.login} 的封锁？对方将可与你互动。", "解封") {
                            runBg(status, "处理中…", {
                                api.unblockUser(u.login)
                                "已解除封锁 @${u.login}"
                            }) { load() }
                        }
                    })
                }
                inner.addView(groupedSection(
                    p, "已封锁 ${users.size}", R.drawable.ic_person, rows,
                ))
            }
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 邮箱与可见性（敏感）

fun MainActivity.emailsView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "邮箱与可见性", "增删邮箱 · 主邮箱公开/私密"))
    col.addView(banner(
        p,
        "邮箱数据不进缓存、不落盘。添加后需到邮箱点验证链接；" +
            "主邮箱与已验证邮箱的删除可能被服务端拒绝，无权限时如实报错。",
    ))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val emails = api.myEmails()
            val inner = LinearLayout(this@emailsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (emails.isEmpty()) {
                inner.addView(emptyState(p, "暂无邮箱"))
            } else {
                val rows = mutableListOf<View>()
                for (e in emails) {
                    rows.add(userInfoRow(
                        e.email,
                        listOfNotNull(
                            if (e.primary) "主邮箱" else null,
                            if (e.verified) "已验证" else "未验证",
                            when (e.visibility) {
                                "public" -> "公开显示"
                                "private" -> "私密"
                                else -> null
                            },
                        ).joinToString("  ·  "),
                    ))
                    if (!e.primary) {
                        rows.add(navRow(
                            p, R.drawable.ic_note, "删除此邮箱",
                            e.email, danger = true,
                        ) {
                            confirm(
                                "删除邮箱",
                                "删除 ${e.email}？删除后该邮箱不再关联此账号。",
                                "删除",
                            ) {
                                runBg(status, "删除中…", {
                                    api.deleteEmails(listOf(e.email))
                                    "已删除 ${e.email}"
                                }) { load() }
                            }
                        })
                    }
                }
                inner.addView(groupedSection(p, "邮箱", R.drawable.ic_note, rows))
            }
            inner.addView(groupedSection(p, "主邮箱可见性", R.drawable.ic_note, listOf(
                userInfoRow("公开资料显示", "控制主邮箱是否在公开资料中显示。"),
                navRow(p, R.drawable.ic_note, "设为公开显示", "任何人都能在资料页看到") {
                    confirm("主邮箱可见性", "把主邮箱设为公开显示？任何人都能在资料页看到。", "设为公开") {
                        runBg(status, "处理中…", {
                            api.setEmailVisibility("public")
                            "主邮箱已设为公开"
                        }) { load() }
                    }
                },
                navRow(p, R.drawable.ic_note, "设为私密", "公开资料不再显示") {
                    confirm("主邮箱可见性", "把主邮箱设为私密？公开资料不再显示。", "设为私密") {
                        runBg(status, "处理中…", {
                            api.setEmailVisibility("private")
                            "主邮箱已设为私密"
                        }) { load() }
                    }
                },
            )))
            val emailInput = input(p, "新邮箱地址", email = true)
            inner.addView(groupedSection(p, "添加邮箱", R.drawable.ic_note, listOf(
                userFieldRow("新邮箱地址", emailInput),
            )))
            inner.addView(primaryButton("添加邮箱") {
                val email = emailInput.text.toString().trim()
                val err = UserSocialLogic.validateEmail(email)
                if (err != null) {
                    status.text = err
                    return@primaryButton
                }
                confirm(
                    "添加邮箱",
                    "添加 $email？服务端会向该邮箱发送验证邮件，验证前不能设为主邮箱。",
                    "添加",
                ) {
                    runBg(status, "添加中…", {
                        api.addEmails(listOf(email))
                        "已添加，请到邮箱完成验证"
                    }) {
                        emailInput.setText("")
                        load()
                    }
                }
            })
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 社交账号链接

fun MainActivity.socialAccountsView(login: String, isSelf: Boolean): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "社交账号链接", "@$login · 资料页展示的外部账号"))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val accounts = if (isSelf) api.mySocialAccounts() else api.socialAccountsOf(login)
            val inner = LinearLayout(this@socialAccountsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (accounts.isEmpty()) {
                inner.addView(emptyState(p, "暂无社交账号链接"))
            } else {
                val rows = mutableListOf<View>()
                for (a in accounts) {
                    rows.add(userInfoRow(a.provider, a.url))
                    if (isSelf) {
                        rows.add(navRow(
                            p, R.drawable.ic_note, "删除此链接",
                            a.url, danger = true,
                        ) {
                            confirm("删除社交链接", "删除 ${a.url}？", "删除") {
                                runBg(status, "删除中…", {
                                    api.deleteSocialAccounts(listOf(a.url))
                                    "已删除"
                                }) { load() }
                            }
                        })
                    }
                }
                inner.addView(groupedSection(p, "已链接账号", R.drawable.ic_note, rows))
            }
            if (isSelf) {
                val urlInput = input(p, "https://…", uri = true)
                inner.addView(groupedSection(p, "添加链接", R.drawable.ic_note, listOf(
                    userInfoRow(
                        "https 账号页链接",
                        "只接受 https 账号页链接；服务端按域名识别平台，识别不了会报错。",
                    ),
                    userFieldRow("链接", urlInput),
                )))
                inner.addView(primaryButton("添加链接") {
                    val url = urlInput.text.toString().trim()
                    val err = UserSocialLogic.validateSocialUrl(url)
                    if (err != null) {
                        status.text = err
                        return@primaryButton
                    }
                    confirm("添加社交链接", "添加 $url 到公开资料？", "添加") {
                        runBg(status, "添加中…", {
                            api.addSocialAccounts(listOf(url))
                            "已添加"
                        }) {
                            urlInput.setText("")
                            load()
                        }
                    }
                })
            }
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- SSH 密钥（认证/签名共用，敏感）

fun MainActivity.sshKeysView(signing: Boolean): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, if (signing) "SSH 签名密钥" else "SSH 认证密钥",
        if (signing) "提交/标签签名 · 只显指纹" else "git 操作用的公钥 · 只显指纹",
    ))
    col.addView(banner(
        p,
        if (signing) {
            "SSH 签名密钥用于提交/标签签名验证。只显示指纹，公钥全文不展示、不落盘；私钥绝不能粘贴到这里。"
        } else {
            "SSH 认证密钥用于 git 操作。只显示指纹，公钥全文不展示、不落盘；私钥绝不能粘贴到这里。"
        },
        BannerKind.WARNING,
    ))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun keyRows(k: SshKeyInfo, reload: () -> Unit): List<View> = listOf(
        userInfoRow(
            k.title.ifBlank { "（无标题）" },
            listOfNotNull(
                k.fingerprint,
                listOfNotNull(
                    k.createdAt?.let { "添加于 ${relativeTime(it)}" },
                    k.lastUsed?.let { "最近使用 ${relativeTime(it)}" },
                    if (k.readOnly == true) "只读" else null,
                ).joinToString("  ·  ").takeIf { it.isNotBlank() },
            ).joinToString("\n"),
            monoSubtitle = true,
        ),
        navRow(
            p, R.drawable.ic_key, "删除此密钥",
            k.title.ifBlank { "（无标题）" }, danger = true,
        ) {
            confirm(
                "删除密钥",
                "删除「${k.title}」？使用这把钥匙的设备将立即失去" +
                    if (signing) "签名资格。" else " git 访问权限。",
                "删除",
            ) {
                runBg(status, "删除中…", {
                    if (signing) api.deleteSshSigningKey(k.id) else api.deleteSshKey(k.id)
                    "已删除密钥"
                }) { reload() }
            }
        },
    )

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val keys = if (signing) api.mySshSigningKeys() else api.mySshKeys()
            val inner = LinearLayout(this@sshKeysView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (keys.isEmpty()) {
                inner.addView(emptyState(p, "暂无密钥"))
            } else {
                inner.addView(groupedSection(
                    p, "密钥 ${keys.size}", R.drawable.ic_key,
                    keys.flatMap { keyRows(it) { load() } },
                ))
            }
            val titleInput = input(p, "标题，如 我的笔记本")
            val keyInput = input(p, "粘贴公钥（.pub 文件内容，单行）", mono = true, minLines = 3)
            inner.addView(groupedSection(p, "添加公钥", R.drawable.ic_key, listOf(
                userFieldRow("标题", titleInput),
                userFieldRow("公钥", keyInput),
            )))
            inner.addView(primaryButton("添加密钥") {
                val title = titleInput.text.toString().trim()
                val key = keyInput.text.toString().trim()
                val err = UserSocialLogic.validateKeyTitle(title)
                    ?: UserSocialLogic.validateSshPublicKey(key)
                if (err != null) {
                    status.text = err
                    return@primaryButton
                }
                val fp = UserSocialLogic.sshFingerprint(key) ?: "未知"
                confirm(
                    "添加密钥",
                    "添加「$title」？\n指纹：$fp\n请核对指纹与本机 ssh-keygen -lf 一致。",
                    "添加",
                ) {
                    runBg(status, "添加中…", {
                        if (signing) api.addSshSigningKey(title, key)
                        else api.addSshKey(title, key)
                        "已添加密钥"
                    }) {
                        keyInput.setText("")
                        load()
                    }
                }
            })
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- GPG 密钥（敏感）

fun MainActivity.gpgKeysView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "GPG 密钥", "提交签名验证 · 只显指纹"))
    col.addView(banner(
        p,
        "GPG 公钥用于提交签名验证。只显示指纹与能力，公钥全文与邮箱明细不展示、不落盘；私钥绝不能粘贴到这里。",
        BannerKind.WARNING,
    ))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val keys = api.myGpgKeys()
            val inner = LinearLayout(this@gpgKeysView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (keys.isEmpty()) {
                inner.addView(emptyState(p, "暂无 GPG 密钥"))
            } else {
                inner.addView(groupedSection(
                    p, "密钥 ${keys.size}", R.drawable.ic_key,
                    keys.flatMap { gpgKeyRows(it, status) { load() } },
                ))
            }
            val nameInput = input(p, "名称（可空）")
            val keyInput = input(
                p, "粘贴 PGP 公钥块（BEGIN PGP PUBLIC KEY BLOCK）",
                mono = true, minLines = 6,
            )
            inner.addView(groupedSection(p, "添加 GPG 公钥", R.drawable.ic_key, listOf(
                userFieldRow("名称", nameInput),
                userFieldRow("公钥块", keyInput),
            )))
            inner.addView(primaryButton("添加 GPG 密钥") {
                val name = nameInput.text.toString().trim()
                val key = keyInput.text.toString().trim()
                val err = UserSocialLogic.validateGpgPublicKey(key)
                if (err != null) {
                    status.text = err
                    return@primaryButton
                }
                confirm(
                    "添加 GPG 密钥",
                    "添加这把 GPG 公钥？添加后用对应私钥签名的提交会显示已验证。",
                    "添加",
                ) {
                    runBg(status, "添加中…", {
                        api.addGpgKey(name.ifBlank { null }, key)
                        "已添加 GPG 密钥"
                    }) {
                        keyInput.setText("")
                        load()
                    }
                }
            })
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.gpgKeyRows(
    k: GpgKeyInfo,
    status: TextView,
    reload: () -> Unit,
): List<View> = listOf(
    userInfoRow(
        k.name?.takeIf { it.isNotBlank() } ?: k.keyId ?: "GPG 密钥 #${k.id}",
        listOfNotNull(
            k.fingerprint,
            listOfNotNull(
                if (k.canSign) "可签名" else null,
                if (k.canEncryptComms) "可加密通信" else null,
                if (k.canCertify) "可认证" else null,
                if (k.emailCount > 0) "关联邮箱 ${k.emailCount} 个" else null,
                k.createdAt?.let { "添加于 ${relativeTime(it)}" },
                k.expiresAt?.let { "到期 ${relativeTime(it)}" },
            ).joinToString("  ·  ").takeIf { it.isNotBlank() },
        ).joinToString("\n"),
        monoSubtitle = true,
    ),
    navRow(
        p, R.drawable.ic_key, "删除此密钥",
        k.name?.takeIf { it.isNotBlank() } ?: k.keyId, danger = true,
    ) {
        confirm(
            "删除 GPG 密钥",
            "删除这把 GPG 公钥？之后用它签名的提交将不再显示已验证。",
            "删除",
        ) {
            runBg(status, "删除中…", {
                api.deleteGpgKey(k.id)
                "已删除 GPG 密钥"
            }) { reload() }
        }
    },
)

// ---------------------------------------------------------------- 仓库邀请

fun MainActivity.repoInvitationsView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "仓库邀请", "接受 / 拒绝别人发来的邀请"))
    col.addView(userStatusRow(status))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val invitations = api.myRepoInvitations()
            val inner = LinearLayout(this@repoInvitationsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (invitations.isEmpty()) {
                inner.addView(emptyState(p, "暂无待处理的仓库邀请"))
            } else {
                val rows = mutableListOf<View>()
                for (inv in invitations) {
                    rows.add(userInfoRow(
                        inv.repoFullName,
                        listOfNotNull(
                            inv.inviter.takeIf { it.isNotBlank() }?.let { "邀请人 @$it" },
                            "权限：${UserSocialLogic.invitationPermissionLabel(inv.permission)}",
                            inv.createdAt?.let { relativeTime(it) },
                            if (inv.expired) "已过期" else null,
                        ).joinToString("  ·  "),
                    ))
                    rows.add(navRow(
                        p, R.drawable.ic_check, "接受邀请",
                        inv.repoFullName,
                    ) {
                        confirm(
                            "接受邀请",
                            "接受加入 ${inv.repoFullName}（${UserSocialLogic.invitationPermissionLabel(inv.permission)}）？",
                            "接受",
                        ) {
                            runBg(status, "处理中…", {
                                api.acceptRepoInvitation(inv.id)
                                "已接受，可在仓库列表看到"
                            }) { load() }
                        }
                    })
                    rows.add(navRow(
                        p, R.drawable.ic_bell, "拒绝邀请",
                        inv.repoFullName, danger = true,
                    ) {
                        confirm("拒绝邀请", "拒绝加入 ${inv.repoFullName}？", "拒绝") {
                            runBg(status, "处理中…", {
                                api.declineRepoInvitation(inv.id)
                                "已拒绝邀请"
                            }) { load() }
                        }
                    })
                }
                inner.addView(groupedSection(
                    p, "待处理 ${invitations.size}", R.drawable.ic_bell, rows,
                ))
            }
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 我的 Packages

fun MainActivity.myPackagesView(): View {
    val (scroll, col) = scrollColumn(p)
    var typeIdx = 0
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        val type = UserSocialLogic.PACKAGE_TYPES[typeIdx]
        async(holder) {
            val packages = api.myPackages(type)
            val inner = LinearLayout(this@myPackagesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (packages.isEmpty()) {
                inner.addView(emptyState(p, "暂无 $type 包"))
            } else {
                inner.addView(groupedSection(
                    p, "$type 包 ${packages.size}", R.drawable.ic_book,
                    packages.map { pkg ->
                        userInfoRow(
                            pkg.name,
                            listOfNotNull(
                                pkg.packageType,
                                when (pkg.visibility) {
                                    "public" -> "公开"
                                    "private" -> "私密"
                                    else -> pkg.visibility
                                },
                                pkg.versionCount?.let { "版本 $it" },
                                pkg.repoFullName,
                                pkg.updatedAt?.let { "更新于 ${relativeTime(it)}" },
                            ).joinToString("  ·  "),
                        )
                    },
                ))
            }
            inner
        }
    }

    fun renderHead() {
        // head 常驻、只重建子视图；类型分两行，未选中行传 -1
        head.removeAllViews()
        val types = UserSocialLogic.PACKAGE_TYPES
        for (chunkStart in types.indices step 3) {
            val chunk = types.subList(chunkStart, minOf(chunkStart + 3, types.size))
            val selectedInChunk = if (typeIdx in chunkStart until chunkStart + chunk.size) {
                typeIdx - chunkStart
            } else -1
            head.addView(segmentedControl(p, chunk, selectedInChunk) { idx ->
                typeIdx = chunkStart + idx
                renderHead()
                load()
            })
        }
    }
    renderHead()
    col.addView(pageHeader(p, "我的 Packages", "按类型查看已发布的包"))
    col.addView(head)
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 账单用量只读（敏感）

fun MainActivity.billingView(login: String): View {
    val (scroll, col) = scrollColumn(p)
    val kinds = listOf(
        "actions" to "Actions",
        "packages" to "Packages",
        "shared-storage" to "共享存储",
        "usage" to "用量明细",
    )
    var kindIdx = 0
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun renderValue(v: Json): String = when (v) {
        is Json.Num -> v.longValue?.toString() ?: v.raw
        is Json.Str -> v.value
        is Json.Bool -> if (v.value) "是" else "否"
        Json.Null -> "无"
        is Json.Arr -> "${v.items.size} 项"
        is Json.Obj -> "${v.map.size} 项"
    }

    fun load() {
        holder.removeAllViews()
        val kind = kinds[kindIdx].first
        async(holder) {
            val data = api.userBilling(login, kind)
            val inner = LinearLayout(this@billingView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (data.map.isEmpty()) {
                inner.addView(emptyState(p, "暂无用量数据（或当前令牌无权查看）"))
            }
            val scalarRows = mutableListOf<View>()
            for ((key, value) in data.map) {
                when (value) {
                    is Json.Obj -> inner.addView(groupedSection(
                        p, UserSocialLogic.billingLabel(key), R.drawable.ic_health,
                        value.map.map { (subKey, subValue) ->
                            keyValueRow(
                                p, UserSocialLogic.billingLabel(subKey),
                                renderValue(subValue),
                            )
                        },
                    ))
                    is Json.Arr -> {
                        inner.addView(groupLabel(
                            p,
                            "${UserSocialLogic.billingLabel(key)}（${value.items.size} 项）",
                            R.drawable.ic_health,
                        ))
                        for (item in value.items.take(50)) {
                            val obj = item as? Json.Obj
                            if (obj == null) {
                                inner.addView(groupedSection(
                                    p, UserSocialLogic.billingLabel(key),
                                    R.drawable.ic_health,
                                    listOf(userInfoRow(renderValue(item))),
                                ))
                            } else {
                                inner.addView(groupedSection(
                                    p, UserSocialLogic.billingLabel(key),
                                    R.drawable.ic_health,
                                    obj.map.map { (subKey, subValue) ->
                                        keyValueRow(
                                            p,
                                            UserSocialLogic.billingLabel(subKey),
                                            renderValue(subValue),
                                        )
                                    },
                                ))
                            }
                        }
                    }
                    else -> scalarRows.add(keyValueRow(
                        p, UserSocialLogic.billingLabel(key), renderValue(value),
                    ))
                }
            }
            if (scalarRows.isNotEmpty()) {
                inner.addView(groupedSection(
                    p, "用量", R.drawable.ic_health, scalarRows,
                ))
            }
            inner.addView(banner(
                p, "只读用量，不进缓存。付款方式、套餐变更无公开 API，需到网页处理。",
            ))
            inner.addView(groupedSection(p, "网页管理", R.drawable.ic_health, listOf(
                navRow(p, R.drawable.ic_health, "到网页管理账单") {
                    openGithubWeb("settings/billing")
                },
            )))
            inner
        }
    }

    fun renderHead() {
        // head 常驻、只重建子视图，holder 不参与重挂
        head.removeAllViews()
        head.addView(segmentedControl(p, kinds.map { it.second }, kindIdx) { idx ->
            kindIdx = idx
            renderHead()
            load()
        })
    }
    renderHead()
    col.addView(pageHeader(p, "账单用量", "@$login · Actions / Packages / 存储只读"))
    col.addView(head)
    col.addView(holder)
    load()
    return scroll
}
