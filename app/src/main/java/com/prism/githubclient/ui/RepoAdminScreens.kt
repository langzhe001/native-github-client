package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Collaborator
import com.prism.githubclient.api.DeployKey
import com.prism.githubclient.api.Environment
import com.prism.githubclient.api.Invitation
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.SecretInfo
import com.prism.githubclient.api.SecretNames
import com.prism.githubclient.api.VariableInfo
import com.prism.githubclient.api.Webhook
import com.prism.githubclient.api.addCollaborator
import com.prism.githubclient.api.addDeployKey
import com.prism.githubclient.api.branchProtection
import com.prism.githubclient.api.collaborators
import com.prism.githubclient.api.createEnvVariable
import com.prism.githubclient.api.createOrUpdateEnvironment
import com.prism.githubclient.api.createPages
import com.prism.githubclient.api.createWebhook
import com.prism.githubclient.api.deleteBranchProtection
import com.prism.githubclient.api.deleteDeployKey
import com.prism.githubclient.api.deleteEnvSecret
import com.prism.githubclient.api.deleteEnvVariable
import com.prism.githubclient.api.deleteEnvironment
import com.prism.githubclient.api.deleteInvitation
import com.prism.githubclient.api.deletePages
import com.prism.githubclient.api.deleteWebhook
import com.prism.githubclient.api.deployKeys
import com.prism.githubclient.api.envSecrets
import com.prism.githubclient.api.envVariables
import com.prism.githubclient.api.environments
import com.prism.githubclient.api.invitations
import com.prism.githubclient.api.pagesBuilds
import com.prism.githubclient.api.pagesInfo
import com.prism.githubclient.api.latestPagesBuild
import com.prism.githubclient.api.requestPagesBuild
import com.prism.githubclient.api.pingWebhook
import com.prism.githubclient.api.putEnvSecret
import com.prism.githubclient.api.removeCollaborator
import com.prism.githubclient.api.updateBranchProtection
import com.prism.githubclient.api.updateEnvVariable
import com.prism.githubclient.api.updateInvitation
import com.prism.githubclient.api.updatePages
import com.prism.githubclient.api.updateWebhook
import com.prism.githubclient.api.webhooks
import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * 仓库高级设置屏（1b 第二批）：协作者/邀请、分支保护、Pages、Webhook、
 * Deploy Keys、环境及环境级 Secrets/Variables。
 *
 * 明文纪律：Webhook secret 与环境 Secret 只进密码输入框，保存即清空、
 * 不回显（编辑 Webhook 时 secret 框永远为空，留空表示不修改）；
 * 含 secret 输入的屏设 FLAG_SECURE。危险/削弱保护的操作经 confirm。
 */

// ---- DSH 分组骨架小件（本文件私有） ----

/** 分组卡内的表单行：一行装一组字段，内边距对齐 navRow。 */
private fun MainActivity.adminFormRow(build: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        build()
    }

/** 分组卡内列表项之间的发丝分隔线（左缩进对齐文字，与 groupCard 一致）。 */
private fun MainActivity.adminDivider(): View = View(this).apply {
    setBackgroundColor(p.divider)
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx(),
    ).apply { leftMargin = dp(Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP) }
}

/** 分组卡内的说明/空状态行。 */
private fun MainActivity.adminTextRow(text: String, color: Int): View =
    textView(text, Palette.T_BODY, color).apply {
        setPadding(dp(16), dp(14), dp(16), dp(14))
        tag = Palette.PAD_CARD_H
    }

/** 彩色图标片（36dp / r12，身份色与 navRow 同源）。 */
private fun MainActivity.adminChip(iconRes: Int): View = LinearLayout(this).apply {
    gravity = Gravity.CENTER
    background = rounded(p.chipColors(iconRes).first, Palette.R_CHIP)
    layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
        .apply { rightMargin = dp(Palette.ICON_GAP) }
    addView(ImageView(this@adminChip).apply {
        setImageResource(iconRes)
        setColorFilter(p.chipColors(iconRes).second)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
    })
}

/** 不可点的分组行：彩色图标片 + 标题/副标题 + 右侧值（无假箭头）。 */
private fun MainActivity.adminChipRow(
    iconRes: Int, title: String, subtitle: String? = null,
    trailing: String? = null, titleColor: Int? = null, monoTitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(Palette.ROW_MIN_H)
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
    addView(adminChip(iconRes))
    addView(LinearLayout(this@adminChipRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(title, Palette.T_BODY, titleColor ?: p.text, mono = monoTitle, maxLines = 2))
        if (!subtitle.isNullOrBlank()) {
            addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, maxLines = 2))
        }
    })
    if (!trailing.isNullOrBlank()) {
        addView(textView(trailing, Palette.T_BODY, p.textFaint, maxLines = 1).apply {
            setPadding(dp(8), 0, dp(4), 0)
        })
    }
}

fun MainActivity.repoAdminView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "高级设置",
        "${repo.fullName} · 多为管理员权限，普通协作者可能只能查看或被拒绝（403/404）。",
    ))
    col.addView(groupedSection(p, "访问与保护", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_person, "协作者与邀请", "添加/移除协作者，处理待接受邀请与权限") {
            push("协作者与邀请") { collaboratorsView(repo) }
        },
        navRow(p, R.drawable.ic_check, "分支保护", "PR 评审、状态检查、禁止强推/删除等规则") {
            push("分支保护") { branchProtectionView(repo) }
        },
        navRow(p, R.drawable.ic_person, "仓库团队", "有权访问本仓库的组织团队与权限") {
            push("仓库团队") { repoTeamsView(repo) }
        },
    )))
    col.addView(groupedSection(p, "发布与集成", R.drawable.ic_play, listOf(
        navRow(p, R.drawable.ic_book, "GitHub Pages", "启用/停用站点、发布源、自定义域名、构建记录") {
            push("GitHub Pages") { pagesView(repo) }
        },
        navRow(p, R.drawable.ic_bell, "Webhook", "事件推送地址、secret、ping 测试") {
            push("Webhook") { webhooksView(repo) }
        },
        navRow(p, R.drawable.ic_key, "Deploy Keys", "给服务器/CI 用的仓库级 SSH 公钥") {
            push("Deploy Keys") { deployKeysView(repo) }
        },
        navRow(p, R.drawable.ic_folder, "环境", "部署环境与环境级 Secrets/Variables") {
            push("环境") { environmentsView(repo) }
        },
    )))
    col.addView(groupedSection(p, "工具", R.drawable.ic_search, listOf(
        navRow(p, R.drawable.ic_search, "Autolinks", "前缀自动外链，如 TICKET-123") {
            push("Autolinks") { autolinksView(repo) }
        },
        navRow(p, R.drawable.ic_repo, "Fork 同步与服务端合并", "同步上游分支、服务端合并分支") {
            push("同步与合并") { mergeToolsView(repo) }
        },
    )))
    return scroll
}

// ---- 通用小件 ----

/** 循环选择：点按钮在选项间轮换，当前值写在按钮文案里（不藏选项）。 */
private class CycleChoice(
    val options: List<Pair<String, String>>,
    initialValue: String? = null,
) {
    var index: Int = options.indexOfFirst { it.first == initialValue }.coerceAtLeast(0)
    val value: String get() = options[index].first
    val label: String get() = options[index].second
    fun advance() { index = (index + 1) % options.size }
    fun select(v: String) {
        val i = options.indexOfFirst { it.first == v }
        if (i >= 0) index = i
    }
}

private fun cycleText(prefix: String, choice: CycleChoice): String =
    "$prefix：${choice.label}（点击切换）"

private fun MainActivity.cycleButton(prefix: String, choice: CycleChoice): Button {
    val btn = ghostButton("") {}
    btn.text = cycleText(prefix, choice)
    btn.setOnClickListener {
        choice.advance()
        btn.text = cycleText(prefix, choice)
    }
    return btn
}

private fun MainActivity.adminSmallButton(label: String, danger: Boolean = false, onClick: () -> Unit): Button =
    Button(this).apply {
        text = label
        setTextColor(if (danger) p.danger else p.accent)
        background = rounded(p.surfaceMuted, 10, p.border)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setOnClickListener { onClick() }
    }

/** ISO8601 → "2026-12-19 12:34"；解析不了原样返回。 */
private fun fmtAdminTime(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)

private fun collaboratorPermLabel(perm: String): String = when (perm) {
    "admin" -> "admin（管理员，全部权限）"
    "maintain" -> "maintain（维护，读写加部分设置）"
    "push" -> "push（读写）"
    "triage" -> "triage（分诊，只读加管理 Issue/PR）"
    "pull" -> "pull（只读）"
    else -> perm
}

private fun invitationPermLabel(perm: String): String = when (perm) {
    "admin" -> "admin（管理员，全部权限）"
    "maintain" -> "maintain（维护，读写加部分设置）"
    "write" -> "write（读写）"
    "triage" -> "triage（分诊，只读加管理 Issue/PR）"
    "read" -> "read（只读）"
    else -> perm
}

private val COLLAB_PERMS = listOf(
    "pull" to "pull 只读",
    "triage" to "triage 分诊（只读加管理 Issue/PR）",
    "push" to "push 读写",
    "maintain" to "maintain 维护（读写加部分设置）",
    "admin" to "admin 管理员（全部权限，慎给）",
)

private val INVITE_PERMS = listOf(
    "read" to "read 只读",
    "triage" to "triage 分诊（只读加管理 Issue/PR）",
    "write" to "write 读写",
    "maintain" to "maintain 维护（读写加部分设置）",
    "admin" to "admin 管理员（全部权限，慎给）",
)

// ---- 协作者与邀请 ----

private fun MainActivity.collaboratorsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "协作者与邀请", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    val collabHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "协作者", R.drawable.ic_person, listOf(collabHolder)))
    val inviteHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    val usernameInput = input(p, "GitHub 用户名", mono = true)
    val permChoice = CycleChoice(COLLAB_PERMS, "push")
    val permBtn = cycleButton("权限", permChoice)
    val addForm = adminFormRow {
        addView(fieldLabel(p, "用户名"))
        addView(usernameInput)
        addView(fieldLabel(p, "权限（五档，点击按钮轮换）"))
        addView(permBtn)
        addView(textView(
            "pull 只读 · triage 分诊 · push 读写 · maintain 维护 · admin 管理员。" +
                "对方还不是协作者时将收到邀请，接受后才生效；已是协作者则直接改权限。",
            13f, p.textDim,
        ))
        addView(spacer(8))
        addView(primaryButton("添加 / 更新权限") {
            val username = usernameInput.text.toString().trim()
            if (username.isEmpty() || username.any { it.isWhitespace() || it == '/' }) {
                status.text = "请填写有效的 GitHub 用户名（不能含空格或斜杠）"
                return@primaryButton
            }
            val perm = permChoice.value
            fun submit() {
                runBg(status, "正在处理 $username…", work = {
                    api.addCollaborator(repo.owner, repo.name, username, perm)
                    "已提交：$username 权限 ${collaboratorPermLabel(perm)}" +
                        "（新成员需接受邀请后才出现在协作者列表）"
                }) { loadCollaborators(repo, collabHolder, status); loadInvitations(repo, inviteHolder, status) }
            }
            if (perm == "admin") {
                confirm(
                    "给予管理员权限",
                    "admin 可以删除仓库、转移仓库、管理协作者与全部设置。确认把 $username 设为管理员？",
                    confirmLabel = "确认给予",
                ) { submit() }
            } else submit()
        })
    }
    col.addView(groupedSection(p, "添加协作者 / 修改权限", R.drawable.ic_person, listOf(addForm)))
    col.addView(groupedSection(p, "待接受邀请", R.drawable.ic_bell, listOf(inviteHolder)))

    loadCollaborators(repo, collabHolder, status)
    loadInvitations(repo, inviteHolder, status)
    return scroll
}

private fun MainActivity.loadCollaborators(repo: Repo, holder: LinearLayout, status: TextView) {
    holder.removeAllViews()
    async(holder) {
        val items = api.collaborators(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(adminTextRow("暂无协作者", p.textDim))
        items.forEachIndexed { i, item ->
            if (i > 0) inner.addView(adminDivider())
            inner.addView(collaboratorRow(repo, item, status) {
                loadCollaborators(repo, holder, status)
            })
        }
        inner
    }
}

private fun MainActivity.collaboratorRow(
    repo: Repo, item: Collaborator, status: TextView, onChanged: () -> Unit,
): View = adminFormRow {
    val row = LinearLayout(this@collaboratorRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(adminChip(R.drawable.ic_person))
    val texts = LinearLayout(this@collaboratorRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView("@${item.login}", 15f, p.text, bold = true))
        addView(textView(
            collaboratorPermLabel(item.permission), 13f,
            if (item.permission == "admin") p.danger else p.textDim,
        ))
    }
    row.addView(texts)
    row.addView(adminSmallButton("移除", danger = true) {
        confirm(
            "移除协作者",
            "移除 @${item.login} 对 ${repo.fullName} 的访问权限？对方已有的 fork 不受影响，" +
                "之后如需恢复要重新邀请。",
            confirmLabel = "移除",
        ) {
            runBg(status, "正在移除 ${item.login}…", work = {
                api.removeCollaborator(repo.owner, repo.name, item.login)
                "已移除 @${item.login}"
            }) { onChanged() }
        }
    })
    addView(row)
}

private fun MainActivity.loadInvitations(repo: Repo, holder: LinearLayout, status: TextView) {
    holder.removeAllViews()
    async(holder) {
        val items = api.invitations(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(adminTextRow("暂无待接受邀请", p.textDim))
        items.forEachIndexed { i, item ->
            if (i > 0) inner.addView(adminDivider())
            inner.addView(invitationRow(repo, item, status) {
                loadInvitations(repo, holder, status)
            })
        }
        inner
    }
}

private fun MainActivity.invitationRow(
    repo: Repo, item: Invitation, status: TextView, onChanged: () -> Unit,
): View {
    val choice = CycleChoice(INVITE_PERMS, item.permission)
    return adminFormRow {
        addView(LinearLayout(this@invitationRow).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(adminChip(R.drawable.ic_bell))
            addView(LinearLayout(this@invitationRow).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                addView(textView("@${item.invitee}", Palette.T_BODY, p.text, bold = true))
                addView(textView(
                    "邀请权限：${invitationPermLabel(item.permission)} · 尚未接受",
                    Palette.T_CAPTION, p.textFaint,
                ))
            })
        })
        addView(spacer(6))
        addView(cycleButton("改权限为", choice))
        val row = LinearLayout(this@invitationRow).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(adminSmallButton("更新权限") {
            val perm = choice.value
            fun submit() {
                runBg(status, "正在更新邀请权限…", work = {
                    api.updateInvitation(repo.owner, repo.name, item.id, perm)
                    "已把 @${item.invitee} 的邀请权限改为 ${invitationPermLabel(perm)}"
                }) { onChanged() }
            }
            if (perm == "admin") {
                confirm(
                    "给予管理员权限",
                    "对方接受邀请后将成为管理员（可删仓、转移、管理全部设置）。确认？",
                    confirmLabel = "确认给予",
                ) { submit() }
            } else submit()
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        row.addView(spacer(0).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
        row.addView(adminSmallButton("取消邀请", danger = true) {
            confirm(
                "取消邀请",
                "取消对 @${item.invitee} 的邀请？对方将无法通过原邀请加入，之后可重新邀请。",
                confirmLabel = "取消邀请",
            ) {
                runBg(status, "正在取消邀请…", work = {
                    api.deleteInvitation(repo.owner, repo.name, item.id)
                    "已取消对 @${item.invitee} 的邀请"
                }) { onChanged() }
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(row)
    }
}

// ---- 分支保护 ----

private fun MainActivity.branchProtectionView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "分支保护", repo.fullName))
    val status = textView("", 14f, p.textDim)
    val branchInput = input(p, "分支名", repo.defaultBranch, mono = true)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load(branch: String) {
        holder.removeAllViews()
        async(holder) {
            val prot = api.branchProtection(repo.owner, repo.name, branch)
            buildBranchForm(repo, branch, prot, status) { load(branch) }
        }
    }

    val branchForm = adminFormRow {
        addView(fieldLabel(p, "分支名"))
        addView(branchInput)
        addView(spacer(8))
        addView(primaryButton("加载该分支的保护规则") {
            val branch = branchInput.text.toString().trim()
            if (branch.isEmpty() || branch.any { it.isWhitespace() }) {
                status.text = "分支名不能为空且不能含空格"
                return@primaryButton
            }
            status.text = ""
            load(branch)
        })
        addView(textView(
            "保存是整体覆盖该分支的保护规则。未在本屏编辑的推送限制（restrictions）、" +
                "评审豁免名单等会尽量原样保留；关闭某个开关即移除对应规则块。",
            13f, p.textDim,
        ))
    }
    col.addView(groupedSection(p, "选择分支", R.drawable.ic_code, listOf(branchForm)))
    col.addView(status)
    col.addView(holder)
    load(repo.defaultBranch)
    return scroll
}

private fun enabledOf(prot: Json.Obj?, key: String): Boolean =
    prot?.obj(key)?.bool("enabled") ?: false

private fun checkNamesOf(checksObj: Json.Obj?): List<String> {
    if (checksObj == null) return emptyList()
    val fromChecks = checksObj.arr("checks")
        .mapNotNull { (it as? Json.Obj)?.str("context") }
    val fromContexts = checksObj.arr("contexts")
        .mapNotNull { (it as? Json.Str)?.value }
    return (fromChecks + fromContexts).distinct()
}

/** GET 形态 {users:[{login}],teams:[{slug}],apps:[{slug}]} → PUT 形态字符串数组；全空返回 null。 */
private fun peopleListToPut(o: Json.Obj?): Json.Obj? {
    if (o == null) return null
    val users = o.arr("users").mapNotNull { (it as? Json.Obj)?.str("login") }
    val teams = o.arr("teams").mapNotNull { (it as? Json.Obj)?.str("slug") }
    val apps = o.arr("apps").mapNotNull { (it as? Json.Obj)?.str("slug") }
    if (users.isEmpty() && teams.isEmpty() && apps.isEmpty()) return null
    return Json.Obj(linkedMapOf(
        "users" to Json.Arr(users.map { Json.Str(it) }),
        "teams" to Json.Arr(teams.map { Json.Str(it) }),
        "apps" to Json.Arr(apps.map { Json.Str(it) }),
    ))
}

private fun peopleCountText(o: Json.Obj?): String {
    if (o == null) return "无"
    val users = o.arr("users").size
    val teams = o.arr("teams").size
    val apps = o.arr("apps").size
    if (users + teams + apps == 0) return "无"
    return "用户 $users · 团队 $teams · 应用 $apps"
}

private fun buildProtectionPayload(
    prot: Json.Obj?,
    reviewOn: Boolean, reviewCount: Int, dismissStale: Boolean, codeOwner: Boolean,
    checksOn: Boolean, strict: Boolean, checkNames: List<String>,
    enforceAdmins: Boolean, noForcePush: Boolean, noDeletion: Boolean,
): Json.Obj {
    val fields = linkedMapOf<String, Json>()

    if (checksOn) {
        // 保留已有 check 的 app_id（绑定特定 GitHub App 的检查不能丢绑定）。
        val appIds = prot?.obj("required_status_checks")?.arr("checks")
            ?.mapNotNull { c ->
                val o = c as? Json.Obj ?: return@mapNotNull null
                val ctx = o.str("context") ?: return@mapNotNull null
                val appId = o.long("app_id") ?: return@mapNotNull null
                ctx to appId
            }?.toMap() ?: emptyMap()
        fields["required_status_checks"] = Json.Obj(linkedMapOf(
            "strict" to Json.Bool(strict),
            "checks" to Json.Arr(checkNames.map { name ->
                val m = linkedMapOf<String, Json>("context" to Json.Str(name))
                appIds[name]?.let { m["app_id"] = Json.Num(it.toString(), it, it.toDouble()) }
                Json.Obj(m)
            }),
        ))
    } else {
        fields["required_status_checks"] = Json.Null
    }

    if (reviewOn) {
        val reviews = linkedMapOf<String, Json>(
            "dismiss_stale_reviews" to Json.Bool(dismissStale),
            "require_code_owner_reviews" to Json.Bool(codeOwner),
            "required_approving_review_count" to Json.Num(
                reviewCount.toString(), reviewCount.toLong(), reviewCount.toDouble()
            ),
        )
        val oldReviews = prot?.obj("required_pull_request_reviews")
        peopleListToPut(oldReviews?.obj("dismissal_restrictions"))
            ?.let { reviews["dismissal_restrictions"] = it }
        peopleListToPut(oldReviews?.obj("bypass_pull_request_allowances"))
            ?.let { reviews["bypass_pull_request_allowances"] = it }
        oldReviews?.bool("require_last_push_approval")
            ?.let { reviews["require_last_push_approval"] = Json.Bool(it) }
        fields["required_pull_request_reviews"] = Json.Obj(reviews)
    } else {
        fields["required_pull_request_reviews"] = Json.Null
    }

    fields["enforce_admins"] = Json.Bool(enforceAdmins)
    fields["restrictions"] = peopleListToPut(prot?.obj("restrictions")) ?: Json.Null
    fields["allow_force_pushes"] = Json.Bool(!noForcePush)
    fields["allow_deletions"] = Json.Bool(!noDeletion)
    // 本屏不编辑的布尔项：原规则里有就原样带回，避免保存时被重置。
    for (key in listOf(
        "required_linear_history", "block_creations",
        "required_conversation_resolution", "lock_branch", "allow_fork_syncing",
    )) {
        if (prot?.get(key) != null) fields[key] = Json.Bool(enabledOf(prot, key))
    }
    return Json.Obj(fields)
}

private fun MainActivity.buildBranchForm(
    repo: Repo, branch: String, prot: Json.Obj?,
    status: TextView, onReload: () -> Unit,
): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val reviews = prot?.obj("required_pull_request_reviews")
    val checksObj = prot?.obj("required_status_checks")
    val checkNames = checkNamesOf(checksObj)

    col.addView(heroCard(p).apply {
        addView(LinearLayout(this@buildBranchForm).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(adminChip(R.drawable.ic_check))
            addView(LinearLayout(this@buildBranchForm).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                addView(textView(branch, Palette.T_TITLE, p.text, bold = true, mono = true))
                addView(textView(
                    if (prot == null) "尚未启用保护规则" else "保护规则已启用",
                    Palette.T_CAPTION, p.textDim,
                ))
            })
            addView(badge(
                p, if (prot == null) "未保护" else "已保护",
                if (prot == null) p.amberSoft else p.successSoft,
                if (prot == null) p.amber else p.success,
            ))
        })
    })
    if (prot == null) {
        col.addView(banner(p, "该分支尚未启用保护规则。填好下方表单保存即启用。", BannerKind.WARNING))
    } else {
        col.addView(groupedSection(p, "保护现状", R.drawable.ic_check, run {
            val rows = mutableListOf<View>()
            val lines = listOf(
                "PR 评审：" + if (reviews == null) "未要求" else
                    "要求 ${reviews.long("required_approving_review_count") ?: 0} 人批准" +
                        (if (reviews.bool("dismiss_stale_reviews") == true) "，新提交撤销旧评审" else "") +
                        (if (reviews.bool("require_code_owner_reviews") == true) "，需代码所有者评审" else ""),
                "状态检查：" + if (checksObj == null) "未要求" else
                    checkNames.joinToString("、").ifEmpty { "已开启但无检查名" } +
                        (if (checksObj.bool("strict") == true) "（要求分支同步）" else ""),
                "管理员也受限：" + if (enabledOf(prot, "enforce_admins")) "是" else "否",
                "强推：" + if (enabledOf(prot, "allow_force_pushes")) "允许" else "禁止",
                "删除分支：" + if (enabledOf(prot, "allow_deletions")) "允许" else "禁止",
                "推送限制 restrictions：" + peopleCountText(prot.obj("restrictions")),
                "线性历史：" + if (enabledOf(prot, "required_linear_history")) "要求" else "不要求",
                "锁定分支：" + if (enabledOf(prot, "lock_branch")) "已锁定（只读）" else "否",
            )
            for (line in lines) {
                val sep = line.indexOf('：')
                if (sep > 0 && line.length <= 42) {
                    rows.add(keyValueRow(p, line.substring(0, sep), line.substring(sep + 1)))
                } else {
                    rows.add(adminTextRow(line, p.text))
                }
            }
            rows
        }))
    }

    val (reviewRow, reviewSw) = switchRow(
        p, "合并前要求 PR 评审", "关闭即移除评审要求块", reviews != null,
    )
    val countInput = input(
        p, "所需批准人数 0-6",
        (reviews?.long("required_approving_review_count") ?: 1).toString(), mono = true,
    )
    val (dismissRow, dismissSw) = switchRow(
        p, "新提交撤销旧评审", "dismiss_stale_reviews",
        reviews?.bool("dismiss_stale_reviews") ?: false,
    )
    val (codeOwnerRow, codeOwnerSw) = switchRow(
        p, "要求代码所有者评审", "require_code_owner_reviews（CODEOWNERS）",
        reviews?.bool("require_code_owner_reviews") ?: false,
    )
    val (checksRow, checksSw) = switchRow(
        p, "合并前要求状态检查通过", "关闭即移除状态检查块", checksObj != null,
    )
    val checksInput = input(
        p, "检查名，逗号分隔，如 build, test", checkNames.joinToString(", "), mono = true,
    )
    val (strictRow, strictSw) = switchRow(
        p, "要求分支与目标分支同步", "strict：合并前分支须为最新",
        checksObj?.bool("strict") ?: true,
    )
    val (enforceRow, enforceSw) = switchRow(
        p, "管理员也受限", "enforce_admins：管理员同样不能绕过规则",
        enabledOf(prot, "enforce_admins"),
    )
    val (noForceRow, noForceSw) = switchRow(
        p, "禁止强推", "allow_force_pushes 的反面",
        !enabledOf(prot, "allow_force_pushes"),
    )
    val (noDeleteRow, noDeleteSw) = switchRow(
        p, "禁止删除分支", "allow_deletions 的反面",
        !enabledOf(prot, "allow_deletions"),
    )

    col.addView(groupedSection(p, "编辑规则", R.drawable.ic_check, listOf(
        reviewRow,
        adminFormRow {
            addView(fieldLabel(p, "所需批准人数（0-6）"))
            addView(countInput)
        },
        dismissRow,
        codeOwnerRow,
        checksRow,
        adminFormRow {
            addView(fieldLabel(p, "状态检查名（逗号分隔）"))
            addView(checksInput)
        },
        strictRow,
        enforceRow,
        noForceRow,
        noDeleteRow,
    )))

    col.addView(primaryButton("保存保护规则") {
        val reviewCount = countInput.text.toString().trim().toIntOrNull()
        if (reviewSw.isChecked && (reviewCount == null || reviewCount !in 0..6)) {
            status.text = "批准人数须为 0-6 的整数"
            return@primaryButton
        }
        val names = checksInput.text.toString()
            .split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (checksSw.isChecked && names.isEmpty()) {
            status.text = "已开启状态检查但没填检查名；填检查名，或关掉状态检查开关"
            return@primaryButton
        }
        val payload = buildProtectionPayload(
            prot = prot,
            reviewOn = reviewSw.isChecked,
            reviewCount = reviewCount ?: 1,
            dismissStale = dismissSw.isChecked,
            codeOwner = codeOwnerSw.isChecked,
            checksOn = checksSw.isChecked,
            strict = strictSw.isChecked,
            checkNames = names,
            enforceAdmins = enforceSw.isChecked,
            noForcePush = noForceSw.isChecked,
            noDeletion = noDeleteSw.isChecked,
        )
        fun submit() {
            runBg(status, "正在保存分支 $branch 的保护规则…", work = {
                api.updateBranchProtection(repo.owner, repo.name, branch, payload)
                "已保存分支 $branch 的保护规则"
            }) { onReload() }
        }
        // 削弱现有保护时二次确认，并逐条列出削弱项。
        val weakenings = mutableListOf<String>()
        if (reviews != null && !reviewSw.isChecked) weakenings.add("移除 PR 评审要求")
        if (checksObj != null && !checksSw.isChecked) weakenings.add("移除状态检查要求")
        if (enabledOf(prot, "enforce_admins") && !enforceSw.isChecked) {
            weakenings.add("管理员不再受限")
        }
        if (prot != null && !enabledOf(prot, "allow_force_pushes") && !noForceSw.isChecked) {
            weakenings.add("允许强推（可改写历史）")
        }
        if (prot != null && !enabledOf(prot, "allow_deletions") && !noDeleteSw.isChecked) {
            weakenings.add("允许删除该分支")
        }
        if (weakenings.isEmpty()) submit() else confirm(
            "削弱分支保护",
            "本次保存将削弱分支 $branch 的保护：\n" +
                weakenings.joinToString("\n") { "· $it" } +
                "\n确认继续？",
            confirmLabel = "确认保存",
        ) { submit() }
    })

    if (prot != null) {
        col.addView(dangerButton(p, "删除该分支的全部保护") {
            confirm(
                "删除分支保护",
                "删除分支 $branch 的全部保护规则后，任何有写权限的人都能直接推送、" +
                    "强推甚至删除该分支。此操作可重新添加规则，但期间的改动无法自动恢复。确认删除？",
                confirmLabel = "删除保护",
            ) {
                runBg(status, "正在删除保护规则…", work = {
                    api.deleteBranchProtection(repo.owner, repo.name, branch)
                    "已删除分支 $branch 的保护规则"
                }) { onReload() }
            }
        })
    }
    return col
}

// ---- GitHub Pages ----

private fun MainActivity.pagesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "GitHub Pages", repo.fullName))
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val info = api.pagesInfo(repo.owner, repo.name)
            var buildsError: String? = null
            val builds = if (info == null) emptyList() else try {
                api.pagesBuilds(repo.owner, repo.name)
            } catch (e: Exception) {
                buildsError = e.message
                emptyList()
            }
            val latestBuild = if (info == null) null else try {
                api.latestPagesBuild(repo.owner, repo.name)
            } catch (e: Exception) {
                null
            }
            buildPagesForm(repo, info, builds, buildsError, latestBuild, status) { load() }
        }
    }
    load()
    return scroll
}

private fun MainActivity.buildPagesForm(
    repo: Repo, info: Json.Obj?, builds: List<Json.Obj>, buildsError: String?,
    latestBuild: Json.Obj?,
    status: TextView, onReload: () -> Unit,
): View {
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val source = info?.obj("source")

    col.addView(heroCard(p).apply {
        addView(LinearLayout(this@buildPagesForm).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(adminChip(R.drawable.ic_book))
            addView(LinearLayout(this@buildPagesForm).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                addView(textView("GitHub Pages", Palette.T_TITLE, p.text, bold = true))
                addView(textView(
                    if (info == null) "尚未启用，填好下方表单点启用"
                    else "状态：${info.str("status") ?: "未知"}",
                    Palette.T_CAPTION, p.textDim,
                ))
            })
            if (info != null) addView(badge(p, info.str("status") ?: "未知", p.successSoft, p.success))
        })
    })
    if (info != null) {
        val rows = mutableListOf<View>()
        info.str("html_url")?.let { rows.add(keyValueRow(p, "站点", it, valueColor = p.accent, monoValue = true)) }
        rows.add(keyValueRow(
            p, "发布源",
            "分支 ${source?.str("branch") ?: "?"} · 目录 ${source?.str("path") ?: "/"}",
        ))
        rows.add(keyValueRow(p, "自定义域名", info.str("cname") ?: "无"))
        rows.add(keyValueRow(
            p, "强制 HTTPS",
            if (info.bool("https_enforced") == true) "开" else "关",
        ))
        info.str("build_type")?.let { rows.add(keyValueRow(p, "构建类型", it)) }
        col.addView(groupedSection(p, "Pages 现状", R.drawable.ic_book, rows))
    }

    val branchInput = input(
        p, "发布分支", source?.str("branch") ?: repo.defaultBranch, mono = true,
    )
    val pathChoice = CycleChoice(
        listOf("/" to "根目录 /", "/docs" to "docs 目录 /docs"),
        source?.str("path") ?: "/",
    )
    val cnameInput = input(p, "自定义域名（可空，如 example.com）", info?.str("cname") ?: "", mono = true)
    val (httpsRow, httpsSw) = switchRow(
        p, "强制 HTTPS", "证书未就绪时开启可能被服务端拒绝，稍后再试",
        info?.bool("https_enforced") ?: false,
    )

    val pagesSaveBtn = primaryButton(if (info == null) "启用 Pages" else "保存 Pages 设置") {
            val branch = branchInput.text.toString().trim()
            if (branch.isEmpty() || branch.any { it.isWhitespace() }) {
                status.text = "发布分支不能为空且不能含空格"
                return@primaryButton
            }
            val cname = cnameInput.text.toString().trim()
            if (cname.isNotEmpty() &&
                (cname.contains("://") || cname.contains('/') || cname.any { it.isWhitespace() })
            ) {
                status.text = "自定义域名只填域名本身，如 example.com（不要带 https:// 或路径）"
                return@primaryButton
            }
            val path = pathChoice.value
            val https = httpsSw.isChecked
            runBg(status, if (info == null) "正在启用 Pages…" else "正在保存 Pages 设置…", work = {
                if (info == null) {
                    api.createPages(repo.owner, repo.name, branch, path)
                    // 启用时一并填了域名/HTTPS 的，紧接着更新一次落齐。
                    if (cname.isNotEmpty() || https) {
                        api.updatePages(repo.owner, repo.name, branch, path, cname, https)
                    }
                    "已启用 Pages（分支 $branch · 目录 $path），首次构建需要几分钟"
                } else {
                    api.updatePages(repo.owner, repo.name, branch, path, cname, https)
                    "已保存 Pages 设置"
                }
            }) { onReload() }
    }
    col.addView(groupedSection(
        p, if (info == null) "启用 Pages" else "修改 Pages 设置", R.drawable.ic_book,
        listOf(
            adminFormRow {
                addView(fieldLabel(p, "发布分支"))
                addView(branchInput)
                addView(fieldLabel(p, "发布目录（GitHub 只允许 / 或 /docs）"))
                addView(cycleButton("目录", pathChoice))
                addView(fieldLabel(p, "自定义域名（清空即移除；需先在 DNS 处指向 GitHub Pages）"))
                addView(cnameInput)
            },
            httpsRow,
            adminFormRow { addView(pagesSaveBtn) },
        ),
    ))

    if (info != null) {
        col.addView(dangerButton(p, "停用 Pages") {
            confirm(
                "停用 GitHub Pages",
                "停用后站点将下线（自定义域名也随之失效），仓库代码不受影响，之后可重新启用。确认停用？",
                confirmLabel = "停用",
            ) {
                runBg(status, "正在停用 Pages…", work = {
                    api.deletePages(repo.owner, repo.name)
                    "已停用 Pages"
                }) { onReload() }
            }
        })
    }

    if (info != null) {
        val buildForm = adminFormRow {
            addView(textView(
                if (latestBuild == null) "最近构建：无记录"
                else "最近构建：${latestBuild.str("status") ?: "未知"} · " +
                    fmtAdminTime(latestBuild.str("created_at")) +
                    (latestBuild.str("commit")?.let { " · 提交 ${it.take(12)}" } ?: ""),
                14f, p.text,
            ))
            latestBuild?.obj("error")?.str("message")?.takeIf { it.isNotBlank() }?.let {
                addView(textView(it, 13f, p.danger))
            }
            addView(spacer(8))
            addView(primaryButton("请求一次构建") {
                runBg(status, "正在请求 Pages 构建…", work = {
                    val build = api.requestPagesBuild(repo.owner, repo.name)
                    "已请求构建（状态 ${build.str("status") ?: "queued"}），稍后刷新看结果"
                }) { onReload() }
            })
            addView(ghostButton("刷新构建状态") { onReload() })
        }
        col.addView(groupedSection(p, "请求构建", R.drawable.ic_play, listOf(buildForm)))
    }

    col.addView(groupedSection(p, "构建记录", R.drawable.ic_play, when {
        info == null -> listOf(adminTextRow("启用 Pages 后显示构建记录", p.textDim))
        buildsError != null -> listOf(adminTextRow("构建记录读取失败：$buildsError", p.danger))
        builds.isEmpty() -> listOf(adminTextRow("暂无构建记录", p.textDim))
        else -> builds.map { b ->
            val st = b.str("status") ?: "未知"
            val sub = listOfNotNull(
                b.str("commit")?.let { "提交 ${it.take(12)}" },
                b.obj("error")?.str("message")?.takeIf { it.isNotBlank() },
            ).joinToString(" · ").ifEmpty { null }
            adminChipRow(
                R.drawable.ic_play, "$st · ${fmtAdminTime(b.str("created_at"))}", sub,
                titleColor = if (st == "built") p.success
                    else if (st == "errored") p.danger else p.text,
            )
        }
    }))
    return col
}

// ---- Webhook ----

private fun MainActivity.webhooksView(repo: Repo): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Webhook", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(banner(
        p,
        "保密说明：Webhook secret 只在保存时发送一次，服务端不回显，本应用不保存、不回显；" +
            "编辑已有 Webhook 时 secret 框为空，留空表示保持原 secret 不变，填新值即轮换。" +
            "本屏已禁止截屏与录屏。接收端务必用 secret 校验签名（X-Hub-Signature-256）。",
    ))
    col.addView(status)

    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "已有 Webhook", R.drawable.ic_bell, listOf(holder)))

    // 表单状态：editingId 为 null 是新建，否则编辑该 hook。
    var editingId: Long? = null
    val urlInput = input(p, "接收地址，如 https://example.com/hook", mono = true)
    val eventsInput = input(p, "事件，逗号分隔", "push", mono = true)
    val secretInput = input(p, "secret（可空；编辑时留空不修改）", password = true)
    val typeChoice = CycleChoice(
        listOf("json" to "json（推荐）", "form" to "form 表单编码"), "json",
    )
    val typeBtn = cycleButton("内容类型", typeChoice)
    val (activeRow, activeSw) = switchRow(p, "启用", "关闭后不再推送事件", true)
    val saveBtn = primaryButton("新建 Webhook") {}
    val cancelBtn = ghostButton("取消编辑") {}.apply { visibility = View.GONE }

    fun resetForm() {
        editingId = null
        urlInput.setText("")
        eventsInput.setText("push")
        secretInput.setText("")
        typeChoice.select("json")
        typeBtn.text = cycleText("内容类型", typeChoice)
        activeSw.isChecked = true
        saveBtn.text = "新建 Webhook"
        cancelBtn.visibility = View.GONE
    }

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.webhooks(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(adminTextRow("暂无 Webhook", p.textDim))
            items.forEachIndexed { i, item ->
                if (i > 0) inner.addView(adminDivider())
                inner.addView(webhookRow(repo, item, status,
                    onEdit = { hook ->
                        editingId = hook.id
                        urlInput.setText(hook.url)
                        eventsInput.setText(hook.events.joinToString(", "))
                        secretInput.setText("")
                        typeChoice.select(hook.contentType)
                        typeBtn.text = cycleText("内容类型", typeChoice)
                        activeSw.isChecked = hook.active
                        saveBtn.text = "保存修改（#${hook.id}）"
                        cancelBtn.visibility = View.VISIBLE
                        status.text = "正在编辑 #${hook.id}：secret 留空保持不变，填新值则轮换"
                    },
                    onChanged = { changedId ->
                        if (editingId == changedId) resetForm()
                        load()
                    },
                ))
            }
            inner
        }
    }

    cancelBtn.setOnClickListener { resetForm(); status.text = "" }
    saveBtn.setOnClickListener {
        val url = urlInput.text.toString().trim()
        if (!url.startsWith("https://") && !url.startsWith("http://")) {
            status.text = "接收地址须以 https:// 开头（http 仅限无 secret 的测试端点）"
            return@setOnClickListener
        }
        if (url.startsWith("http://") && secretInput.text.isNotEmpty()) {
            status.text = "http 地址会明文传输 secret 签名材料，请改用 https，或清空 secret"
            return@setOnClickListener
        }
        val events = eventsInput.text.toString()
            .split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (events.isEmpty() || events.any { e -> e.any { it.isWhitespace() } }) {
            status.text = "事件不能为空且不能含空格，如 push, pull_request"
            return@setOnClickListener
        }
        // secret 读出后立即清空输入框；String 副本即用即弃，不保存不回显。
        val secret = secretInput.text.toString().takeIf { it.isNotEmpty() }
        secretInput.setText("")
        val id = editingId
        val contentType = typeChoice.value
        val active = activeSw.isChecked
        runBg(status, if (id == null) "正在新建 Webhook…" else "正在保存 Webhook #$id…", work = {
            if (id == null) {
                val created = api.createWebhook(
                    repo.owner, repo.name, url, events, secret, contentType, active,
                )
                "已新建 Webhook #${created.id}（${created.events.joinToString(", ")}）"
            } else {
                api.updateWebhook(repo.owner, repo.name, id, url, events, secret, contentType, active)
                "已保存 Webhook #$id" + if (secret == null) "（secret 未修改）" else "（secret 已轮换）"
            }
        }) {
            resetForm()
            load()
        }
    }

    col.addView(groupedSection(p, "新建 / 编辑 Webhook", R.drawable.ic_bell, listOf(
        adminFormRow {
            addView(fieldLabel(p, "接收地址 Payload URL"))
            addView(urlInput)
            addView(fieldLabel(p, "事件（逗号分隔，常用 push / pull_request / issues / release / workflow_run）"))
            addView(eventsInput)
            addView(fieldLabel(p, "Secret（可空，不回显）"))
            addView(secretInput)
            addView(fieldLabel(p, "内容类型"))
            addView(typeBtn)
        },
        activeRow,
        adminFormRow {
            addView(saveBtn)
            addView(cancelBtn)
        },
    )))

    load()
    return scroll
}

private fun MainActivity.webhookRow(
    repo: Repo, item: Webhook, status: TextView,
    onEdit: (Webhook) -> Unit, onChanged: (Long) -> Unit,
): View = adminFormRow {
    addView(LinearLayout(this@webhookRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(adminChip(R.drawable.ic_bell))
        addView(LinearLayout(this@webhookRow).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(textView(item.url, Palette.T_BODY, p.text, bold = true, mono = true))
            addView(textView(
                "#${item.id} · ${if (item.active) "启用" else "停用"} · ${item.contentType} · " +
                    item.events.joinToString(", "),
                Palette.T_CAPTION, if (item.active) p.textFaint else p.danger,
            ))
        })
    })
    addView(spacer(6))
    val row = LinearLayout(this@webhookRow).apply { orientation = LinearLayout.HORIZONTAL }
    fun cell(btn: Button): Button = btn.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    row.addView(cell(adminSmallButton("编辑") { onEdit(item) }))
    row.addView(spacer(0).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
    row.addView(cell(adminSmallButton("Ping 测试") {
        runBg(status, "正在向 #${item.id} 发送 ping…", work = {
            api.pingWebhook(repo.owner, repo.name, item.id)
            "已发送 ping 到 ${item.url}，请在接收端确认收到（事件 ping）"
        })
    }))
    row.addView(spacer(0).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
    row.addView(cell(adminSmallButton("删除", danger = true) {
        confirm(
            "删除 Webhook",
            "删除指向 ${item.url} 的 Webhook #${item.id}？删除后事件不再推送，" +
                "其 secret 无法找回，重建需重新填写。确认删除？",
            confirmLabel = "删除",
        ) {
            runBg(status, "正在删除 Webhook #${item.id}…", work = {
                api.deleteWebhook(repo.owner, repo.name, item.id)
                "已删除 Webhook #${item.id}"
            }) { onChanged(item.id) }
        }
    }))
    addView(row)
    addView(spacer(8))
    addView(adminSmallButton("投递记录 / 重投") {
        push("投递记录") { webhookDeliveriesView(repo, item) }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    })
}

// ---- Deploy Keys ----

private val DEPLOY_KEY_PREFIXES = listOf(
    "ssh-ed25519", "ssh-rsa",
    "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521",
    "sk-ssh-ed25519@openssh.com", "sk-ecdsa-sha2-nistp256@openssh.com",
)

private fun MainActivity.deployKeysView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Deploy Keys", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "已有 Deploy Keys", R.drawable.ic_key, listOf(holder)))

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.deployKeys(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(adminTextRow("暂无 Deploy Key", p.textDim))
            items.forEachIndexed { i, item ->
                if (i > 0) inner.addView(adminDivider())
                inner.addView(deployKeyRow(repo, item, status) { load() })
            }
            inner
        }
    }

    val titleInput = input(p, "标题，如 生产服务器")
    val keyInput = input(
        p, "公钥（一行，如 ssh-ed25519 AAAA... 注释）", mono = true, minLines = 3,
    )
    val (readOnlyRow, readOnlySw) = switchRow(
        p, "只读", "默认开；关闭则持有私钥的机器可向本仓库推送，慎关", true,
    )

    val addKeyBtn = primaryButton("添加 Deploy Key") {
            val title = titleInput.text.toString().trim()
            val key = keyInput.text.toString().trim()
            if (title.isEmpty()) {
                status.text = "请填写标题（用来区分是哪台机器的钥匙）"
                return@primaryButton
            }
            if (key.contains("PRIVATE KEY", ignoreCase = true)) {
                keyInput.setText("")
                status.text = "检测到私钥内容，已清空输入框。Deploy Key 只填公钥（.pub 文件）"
                return@primaryButton
            }
            if (DEPLOY_KEY_PREFIXES.none { key.startsWith(it) }) {
                status.text = "公钥格式不对：应以 ${DEPLOY_KEY_PREFIXES.joinToString(" / ")} 之一开头"
                return@primaryButton
            }
            val readOnly = readOnlySw.isChecked
            fun submit() {
                runBg(status, "正在添加 Deploy Key…", work = {
                    val created = api.addDeployKey(repo.owner, repo.name, title, key, readOnly)
                    "已添加 Deploy Key「${created.title}」（${if (created.readOnly) "只读" else "可写"}）"
                }) {
                    keyInput.setText("")
                    titleInput.setText("")
                    load()
                }
            }
            if (readOnly) submit() else confirm(
                "添加可写 Deploy Key",
                "可写 Deploy Key 持有者能向 ${repo.fullName} 推送代码（仍受分支保护约束）。" +
                    "确认这台机器确实需要写权限？",
                confirmLabel = "确认添加可写钥匙",
            ) { submit() }
    }
    col.addView(groupedSection(p, "添加 Deploy Key", R.drawable.ic_key, listOf(
        adminFormRow {
            addView(textView(
                "只填公钥（.pub 文件内容）。私钥绝不能上传，本应用会拒绝含 PRIVATE KEY 的内容。",
                13f, p.danger,
            ))
            addView(fieldLabel(p, "标题"))
            addView(titleInput)
            addView(fieldLabel(p, "公钥"))
            addView(keyInput)
        },
        readOnlyRow,
        adminFormRow { addView(addKeyBtn) },
    )))

    load()
    return scroll
}

private fun MainActivity.deployKeyRow(
    repo: Repo, item: DeployKey, status: TextView, onChanged: () -> Unit,
): View = adminFormRow {
    val row = LinearLayout(this@deployKeyRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(adminChip(R.drawable.ic_key))
    val texts = LinearLayout(this@deployKeyRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(item.title, 15f, p.text, bold = true))
        addView(textView(
            "${if (item.readOnly) "只读" else "可写"} · ${if (item.verified) "已验证" else "未验证"}",
            13f, if (item.readOnly) p.textDim else p.danger,
        ))
        val shown = if (item.key.length > 90) {
            item.key.take(60) + "…" + item.key.takeLast(20)
        } else item.key
        addView(textView(shown, 12f, p.textDim, mono = true))
    }
    row.addView(texts)
    row.addView(adminSmallButton("删除", danger = true) {
        confirm(
            "删除 Deploy Key",
            "删除 Deploy Key「${item.title}」？使用这把钥匙的服务器/CI 将立即失去对 " +
                "${repo.fullName} 的访问。确认删除？",
            confirmLabel = "删除",
        ) {
            runBg(status, "正在删除 Deploy Key「${item.title}」…", work = {
                api.deleteDeployKey(repo.owner, repo.name, item.id)
                "已删除 Deploy Key「${item.title}」"
            }) { onChanged() }
        }
    })
    addView(row)
}

// ---- 环境 ----

private fun MainActivity.environmentsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "环境", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "已有环境", R.drawable.ic_folder, listOf(holder)))

    val nameInput = input(p, "环境名，如 production", mono = true)
    val waitInput = input(p, "等待分钟（可空；新建默认 0，更新留空不改）", mono = true)
    val preventChoice = CycleChoice(
        listOf(
            "keep" to "不修改（新建默认关闭）",
            "true" to "开启防自审",
            "false" to "关闭防自审",
        ),
        "keep",
    )
    val preventBtn = cycleButton("防自审 prevent_self_review", preventChoice)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.environments(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(adminTextRow("暂无环境", p.textDim))
            items.forEachIndexed { i, item ->
                if (i > 0) inner.addView(adminDivider())
                inner.addView(environmentRow(repo, item, status,
                    onEdit = { env ->
                        nameInput.setText(env.name)
                        waitInput.setText("")
                        preventChoice.select("keep")
                        preventBtn.text = cycleText("防自审 prevent_self_review", preventChoice)
                        status.text = "正在编辑环境 ${env.name}：等待留空、防自审选不修改即保持原值"
                    },
                    onChanged = { load() },
                ))
            }
            inner
        }
    }

    val envForm = adminFormRow {
        addView(fieldLabel(p, "环境名（同名保存即更新该环境）"))
        addView(nameInput)
        addView(fieldLabel(p, "部署等待时间（分钟，0-43200；工作流命中环境后先等这么久）"))
        addView(waitInput)
        addView(fieldLabel(p, "防自审（触发部署的人不能批准自己的部署）"))
        addView(preventBtn)
        addView(textView(
            "本表单只提交等待时间与防自审两项（留空/不修改即不传该项）；" +
                "评审人名单与部署分支策略在每个环境的「评审人/分支策略」页编辑。",
            13f, p.textDim,
        ))
        addView(spacer(8))
        addView(primaryButton("保存环境") {
            val envName = nameInput.text.toString().trim()
            if (envName.isEmpty() || envName.any { it == '\n' || it == '\r' }) {
                status.text = "环境名不能为空"
                return@primaryButton
            }
            val waitText = waitInput.text.toString().trim()
            val waitTimer = if (waitText.isEmpty()) null else waitText.toIntOrNull()
            if (waitText.isNotEmpty() && (waitTimer == null || waitTimer !in 0..43200)) {
                status.text = "等待分钟须为 0-43200 的整数，或留空不改"
                return@primaryButton
            }
            val prevent = when (preventChoice.value) {
                "true" -> true
                "false" -> false
                else -> null
            }
            runBg(status, "正在保存环境 $envName…", work = {
                api.createOrUpdateEnvironment(repo.owner, repo.name, envName, waitTimer, prevent)
                "已保存环境 $envName"
            }) {
                waitInput.setText("")
                preventChoice.select("keep")
                preventBtn.text = cycleText("防自审 prevent_self_review", preventChoice)
                load()
            }
        })
    }
    col.addView(groupedSection(p, "新建 / 更新环境", R.drawable.ic_folder, listOf(envForm)))

    load()
    return scroll
}

private fun MainActivity.environmentRow(
    repo: Repo, item: Environment, status: TextView,
    onEdit: (Environment) -> Unit, onChanged: () -> Unit,
): View = adminFormRow {
    addView(LinearLayout(this@environmentRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(adminChip(R.drawable.ic_folder))
        addView(LinearLayout(this@environmentRow).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(textView(item.name, Palette.T_BODY, p.text, bold = true))
            addView(textView(
                "点击管理该环境的环境级 Secrets / Variables",
                Palette.T_CAPTION, p.textFaint,
            ))
        })
        addView(textView("›", 20f, p.textFaint))
    })
    addView(spacer(6))
    val row = LinearLayout(this@environmentRow).apply { orientation = LinearLayout.HORIZONTAL }
    row.addView(adminSmallButton("编辑等待/防自审") { onEdit(item) }.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    row.addView(spacer(0).apply { layoutParams = LinearLayout.LayoutParams(dp(8), 1) })
    row.addView(adminSmallButton("删除环境", danger = true) {
        confirm(
            "删除环境",
            "删除环境「${item.name}」将一并删除其环境级 Secrets 与 Variables，" +
                "引用该环境的工作流将无法按原配置部署。此操作不可恢复。确认删除？",
            confirmLabel = "删除环境",
        ) {
            runBg(status, "正在删除环境 ${item.name}…", work = {
                api.deleteEnvironment(repo.owner, repo.name, item.name)
                "已删除环境 ${item.name}"
            }) { onChanged() }
        }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    addView(row)
    addView(spacer(8))
    addView(adminSmallButton("评审人 / 部署分支策略") {
        push("环境保护 ${item.name}") { environmentProtectionView(repo, item.name) }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
    })
    setOnClickListener {
        push("环境 ${item.name}") { envSecretsView(repo, item.name) }
    }
}

// ---- 环境级 Secrets / Variables ----

private fun MainActivity.envSecretsView(repo: Repo, envName: String): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "环境 $envName", "${repo.fullName} · 环境级 Secrets / Variables"))
    col.addView(banner(
        p,
        "保密说明：环境 ${envName} 的 Secrets 经 sealed box 加密上传，GitHub 端不可读回，" +
            "本应用不保存明文、不写日志；保存后只能覆盖或删除。本屏已禁止截屏与录屏。" +
            "Variables 非保密：值明文存储，不要放密钥。",
    ))

    // ---------- 环境级 Secrets ----------
    val secretsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(
        p, "Secrets（环境 $envName）", R.drawable.ic_key, listOf(secretsHolder),
    ))

    val secretNameInput = input(p, "名称，如 API_TOKEN", mono = true)
    val secretValueInput = input(p, "值（加密上传，不可读回）", password = true)
    val secretStatus = textView("", 14f, p.textDim)

    fun loadSecrets() {
        secretsHolder.removeAllViews()
        async(secretsHolder) {
            val items = api.envSecrets(repo.owner, repo.name, envName)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(adminTextRow("该环境暂无 Secret", p.textDim))
            items.forEachIndexed { i, item ->
                if (i > 0) inner.addView(adminDivider())
                inner.addView(envSecretRow(repo, envName, item, secretStatus,
                    onChanged = { loadSecrets() },
                    onPickName = { secretNameInput.setText(it) },
                ))
            }
            inner
        }
    }
    loadSecrets()

    val secretSaveBtn = primaryButton("加密保存 Secret") {}
    secretSaveBtn.setOnClickListener {
        val name = secretNameInput.text.toString().trim()
        SecretNames.validate(name)?.let { secretStatus.text = it; return@setOnClickListener }
        val chars = CharArray(secretValueInput.text.length).also {
            secretValueInput.text.getChars(0, it.size, it, 0)
        }
        if (chars.isEmpty()) {
            secretStatus.text = "值不能为空"
            return@setOnClickListener
        }
        secretValueInput.setText("")
        secretSaveBtn.isEnabled = false
        secretStatus.text = "正在加密并保存…"
        Thread {
            try {
                api.putEnvSecret(repo.owner, repo.name, envName, name, chars)
                runOnUiThread {
                    secretStatus.text = "已保存 $name 到环境 $envName（加密上传，明文未落盘）"
                    loadSecrets()
                }
            } catch (e: Exception) {
                runOnUiThread { secretStatus.text = "失败：${e.message}" }
            } finally {
                chars.fill('\u0000')
                runOnUiThread { secretSaveBtn.isEnabled = true }
            }
        }.start()
    }
    col.addView(groupedSection(p, "新增 / 更新 Secret", R.drawable.ic_key, listOf(
        adminFormRow {
            addView(fieldLabel(p, "名称"))
            addView(secretNameInput)
            addView(fieldLabel(p, "值"))
            addView(secretValueInput)
            addView(spacer(10))
            addView(secretSaveBtn)
            addView(secretStatus)
        },
    )))

    // ---------- 环境级 Variables ----------
    val variablesHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(
        p, "Variables（环境 $envName，非保密）", R.drawable.ic_text, listOf(variablesHolder),
    ))

    val varNameInput = input(p, "名称，如 DEPLOY_ENV", mono = true)
    val varValueInput = input(p, "值（明文可见）")
    val varStatus = textView("", 14f, p.textDim)

    fun loadVariables() {
        variablesHolder.removeAllViews()
        async(variablesHolder) {
            val items = api.envVariables(repo.owner, repo.name, envName)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(adminTextRow("该环境暂无 Variable", p.textDim))
            items.forEachIndexed { i, item ->
                if (i > 0) inner.addView(adminDivider())
                inner.addView(envVariableRow(repo, envName, item, varStatus,
                    onChanged = { loadVariables() },
                    onPick = { n, v -> varNameInput.setText(n); varValueInput.setText(v) },
                ))
            }
            inner
        }
    }
    loadVariables()

    val varSaveBtn = primaryButton("保存 Variable") {}
    varSaveBtn.setOnClickListener {
        val name = varNameInput.text.toString().trim()
        SecretNames.validate(name)?.let { varStatus.text = it; return@setOnClickListener }
        val value = varValueInput.text.toString()
        varSaveBtn.isEnabled = false
        varStatus.text = "正在保存…"
        Thread {
            try {
                val msg = try {
                    api.updateEnvVariable(repo.owner, repo.name, envName, name, value)
                    "已更新 $name"
                } catch (e: ApiException) {
                    if (e.status == 404) {
                        api.createEnvVariable(repo.owner, repo.name, envName, name, value)
                        "已新建 $name"
                    } else throw e
                }
                runOnUiThread {
                    varStatus.text = msg
                    varValueInput.setText("")
                    loadVariables()
                }
            } catch (e: Exception) {
                runOnUiThread { varStatus.text = "失败：${e.message}" }
            } finally {
                runOnUiThread { varSaveBtn.isEnabled = true }
            }
        }.start()
    }
    col.addView(groupedSection(p, "新增 / 更新 Variable", R.drawable.ic_text, listOf(
        adminFormRow {
            addView(fieldLabel(p, "名称"))
            addView(varNameInput)
            addView(fieldLabel(p, "值（非保密，协作者可见）"))
            addView(varValueInput)
            addView(spacer(10))
            addView(varSaveBtn)
            addView(varStatus)
        },
    )))

    return scroll
}

private fun MainActivity.envSecretRow(
    repo: Repo, envName: String, item: SecretInfo, status: TextView,
    onChanged: () -> Unit, onPickName: (String) -> Unit,
): View = adminFormRow {
    val row = LinearLayout(this@envSecretRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(adminChip(R.drawable.ic_key))
    val texts = LinearLayout(this@envSecretRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(item.name, 15f, p.text, bold = true, mono = true))
        addView(textView(
            "更新于 ${fmtAdminTime(item.updatedAt)} · 值不可读回", 13f, p.textDim,
        ))
    }
    row.addView(texts)
    row.addView(adminSmallButton("删除", danger = true) {
        confirm(
            "删除 Secret",
            "删除环境 $envName 的 Secret「${item.name}」？删除后不可恢复，" +
                "引用它的工作流将拿不到值。",
            confirmLabel = "删除",
        ) {
            runBg(status, "正在删除 ${item.name}…", work = {
                api.deleteEnvSecret(repo.owner, repo.name, envName, item.name)
                "已删除 ${item.name}"
            }) { onChanged() }
        }
    })
    addView(row)
    setOnClickListener { onPickName(item.name) }
}

private fun MainActivity.envVariableRow(
    repo: Repo, envName: String, item: VariableInfo, status: TextView,
    onChanged: () -> Unit, onPick: (String, String) -> Unit,
): View = adminFormRow {
    val row = LinearLayout(this@envVariableRow).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    row.addView(adminChip(R.drawable.ic_text))
    val texts = LinearLayout(this@envVariableRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView("${item.name} = ${item.value}", 15f, p.text, mono = true))
        addView(textView(
            "非保密 · 更新于 ${fmtAdminTime(item.updatedAt)}", 13f, p.textDim,
        ))
    }
    row.addView(texts)
    row.addView(adminSmallButton("删除", danger = true) {
        confirm(
            "删除 Variable",
            "删除环境 $envName 的 Variable「${item.name}」？",
            confirmLabel = "删除",
        ) {
            runBg(status, "正在删除 ${item.name}…", work = {
                api.deleteEnvVariable(repo.owner, repo.name, envName, item.name)
                "已删除 ${item.name}"
            }) { onChanged() }
        }
    })
    addView(row)
    setOnClickListener { onPick(item.name, item.value) }
}
