package com.prism.githubclient.ui

import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.SecretNames
import com.prism.githubclient.api.addOrgSecretRepo
import com.prism.githubclient.api.addOrgVariableRepo
import com.prism.githubclient.api.blockOrgUser
import com.prism.githubclient.api.concealOrgMembership
import com.prism.githubclient.api.createOrgRepo
import com.prism.githubclient.api.createOrgVariable
import com.prism.githubclient.api.createTeam
import com.prism.githubclient.api.deleteOrgSecret
import com.prism.githubclient.api.deleteOrgVariable
import com.prism.githubclient.api.deleteTeam
import com.prism.githubclient.api.isOrgBlocked
import com.prism.githubclient.api.isOrgMember
import com.prism.githubclient.api.isOrgPublicMember
import com.prism.githubclient.api.listOrgSecrets
import com.prism.githubclient.api.listOrgVariables
import com.prism.githubclient.api.orgAuditLog
import com.prism.githubclient.api.orgBlocks
import com.prism.githubclient.api.orgInteractionLimit
import com.prism.githubclient.api.orgMembers
import com.prism.githubclient.api.orgMembershipOf
import com.prism.githubclient.api.orgProfile
import com.prism.githubclient.api.orgPublicMembers
import com.prism.githubclient.api.orgRepos
import com.prism.githubclient.api.orgSecretRepos
import com.prism.githubclient.api.orgTeams
import com.prism.githubclient.api.orgVariableRepos
import com.prism.githubclient.api.publicizeOrgMembership
import com.prism.githubclient.api.putOrgSecret
import com.prism.githubclient.api.removeOrgInteractionLimit
import com.prism.githubclient.api.removeOrgMember
import com.prism.githubclient.api.removeOrgSecretRepo
import com.prism.githubclient.api.removeOrgVariableRepo
import com.prism.githubclient.api.removeTeamMember
import com.prism.githubclient.api.removeTeamRepo
import com.prism.githubclient.api.setOrgInteractionLimit
import com.prism.githubclient.api.setOrgMembership
import com.prism.githubclient.api.setOrgSecretRepos
import com.prism.githubclient.api.setOrgVariableRepos
import com.prism.githubclient.api.setTeamMembership
import com.prism.githubclient.api.setTeamRepoPermission
import com.prism.githubclient.api.teamDetail
import com.prism.githubclient.api.teamMembers
import com.prism.githubclient.api.teamMembershipOf
import com.prism.githubclient.api.teamRepos
import com.prism.githubclient.api.unblockOrgUser
import com.prism.githubclient.api.updateOrg
import com.prism.githubclient.api.updateOrgVariable
import com.prism.githubclient.api.updateTeam
import com.prism.githubclient.core.OrgLogic
import com.prism.githubclient.net.ApiException

/**
 * 组织域长尾 UI（v0.16.0）：设置编辑 / 组织建仓 / 成员管理 / 封锁 / 公开成员 /
 * 团队增删改与仓库权限 / 组织级 Secrets·Variables / 审计日志 / 互动限制。
 * 入口挂在现有组织详情页（SocialScreens.orgDetailView）。
 * 无权限/未开启一律如实标注（服务端错误原样报出），危险操作红色确认。
 */

// ---------------------------------------------------------------- 通用小件

/** 点击循环切换的选项按钮，返回按钮与当前值读取器。 */
private fun MainActivity.orgCycle(
    prefix: String,
    options: List<Pair<String, String>>,
    initial: String? = null,
): Pair<Button, () -> String> {
    var idx = options.indexOfFirst { it.first == initial }.takeIf { it >= 0 } ?: 0
    val btn = ghostButton("") {}
    fun render() { btn.text = "$prefix：${options[idx].second}" }
    render()
    btn.setOnClickListener {
        idx = (idx + 1) % options.size
        render()
    }
    return btn to { options[idx].first }
}

private fun MainActivity.orgNote(text: String): View = card(p).apply {
    addView(textView(text, 13.5f, p.textDim))
}

// ---------------------------------------------------------------- 组织设置编辑

/** 组织设置：资料字段 + 成员权限开关 + 默认权限，差分保存（只发改动）。需管理员。 */
fun MainActivity.orgSettingsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(orgNote("需要组织管理员权限；无权限保存时服务端会拒绝并原样报错。只发送改动字段。主页 blog 官方 PATCH 不支持修改，仅展示。"))
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val profile = api.orgProfile(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(sectionTitle(p, "资料"))
            val nameIn = input(p, "组织名称", profile.str("name") ?: "")
            val descIn = input(p, "描述", profile.str("description") ?: "", minLines = 2)
            val companyIn = input(p, "公司", profile.str("company") ?: "")
            val locationIn = input(p, "所在地", profile.str("location") ?: "")
            val emailIn = input(p, "公开邮箱", profile.str("email") ?: "")
            val twitterIn = input(p, "Twitter 用户名", profile.str("twitter_username") ?: "")
            val billingIn = input(p, "账单邮箱（仅管理员可见）", profile.str("billing_email") ?: "")
            listOf(
                "名称" to nameIn, "描述" to descIn, "公司" to companyIn, "所在地" to locationIn,
                "公开邮箱" to emailIn, "Twitter" to twitterIn, "账单邮箱" to billingIn,
            ).forEach { (label, field) ->
                inner.addView(fieldLabel(p, label))
                inner.addView(field)
            }
            profile.str("blog")?.takeIf { it.isNotBlank() }?.let {
                inner.addView(fieldLabel(p, "主页 blog（只读）"))
                inner.addView(textView(it, 14f, p.textDim))
            }
            val twoFa = profile.bool("two_factor_requirement_enabled")
            inner.addView(fieldLabel(p, "双因素认证要求（只读）"))
            inner.addView(textView(
                when (twoFa) {
                    true -> "已要求成员开启 2FA"
                    false -> "未要求"
                    null -> "当前令牌看不到此项（需管理员）"
                },
                14f, p.textDim,
            ))

            inner.addView(sectionTitle(p, "成员权限"))
            val switches = mutableListOf<Pair<String, android.widget.Switch>>()
            fun sw(key: String, label: String, desc: String?) {
                val (row, s) = switchRow(p, label, desc, profile.bool(key) ?: false)
                switches += key to s
                inner.addView(row)
            }
            sw("has_organization_projects", "组织级 Projects", null)
            sw("has_repository_projects", "仓库级 Projects", null)
            sw("members_can_create_repositories", "成员可建仓", null)
            sw("members_can_create_public_repositories", "成员可建公开仓", null)
            sw("members_can_create_private_repositories", "成员可建私有仓", null)
            sw("members_can_fork_private_repositories", "成员可 Fork 私有仓", null)
            sw("members_can_create_pages", "成员可建 Pages", null)
            sw("members_can_create_public_pages", "成员可建公开 Pages", null)
            sw("members_can_create_private_pages", "成员可建私有 Pages", null)
            sw("web_commit_signoff_required", "网页提交须签核 signoff", null)

            val (permBtn, permValue) = orgCycle(
                "默认仓库权限",
                OrgLogic.defaultRepoPermissions.map { it to OrgLogic.defaultRepoPermissionLabel(it) },
                profile.str("default_repository_permission"),
            )
            val (createBtn, createValue) = orgCycle(
                "成员建仓类型",
                OrgLogic.allowedCreationTypes.map { it to OrgLogic.allowedCreationLabel(it) },
                profile.str("members_allowed_repository_creation_type"),
            )
            inner.addView(spacer(8))
            inner.addView(permBtn)
            inner.addView(createBtn)
            inner.addView(primaryButton("保存设置") {
                val swMap = switches.associate { it.first to it.second.isChecked }
                val form = OrgLogic.SettingsForm(
                    name = nameIn.text.toString(),
                    description = descIn.text.toString(),
                    company = companyIn.text.toString(),
                    location = locationIn.text.toString(),
                    email = emailIn.text.toString(),
                    twitterUsername = twitterIn.text.toString(),
                    billingEmail = billingIn.text.toString(),
                    hasOrganizationProjects = swMap["has_organization_projects"],
                    hasRepositoryProjects = swMap["has_repository_projects"],
                    membersCanCreateRepositories = swMap["members_can_create_repositories"],
                    membersCanCreatePublicRepositories = swMap["members_can_create_public_repositories"],
                    membersCanCreatePrivateRepositories = swMap["members_can_create_private_repositories"],
                    membersCanForkPrivateRepositories = swMap["members_can_fork_private_repositories"],
                    membersCanCreatePages = swMap["members_can_create_pages"],
                    membersCanCreatePublicPages = swMap["members_can_create_public_pages"],
                    membersCanCreatePrivatePages = swMap["members_can_create_private_pages"],
                    webCommitSignoffRequired = swMap["web_commit_signoff_required"],
                    defaultRepositoryPermission = permValue(),
                    membersAllowedRepositoryCreationType = createValue(),
                )
                val patch = OrgLogic.settingsPatch(profile, form)
                if (patch.map.isEmpty()) {
                    status.text = "没有改动，未发送"
                    return@primaryButton
                }
                runBg(status, "保存中…", {
                    api.updateOrg(org, patch)
                    "已保存（${patch.map.size} 项改动）"
                }) { load() }
            })
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 在组织建仓

/** 在组织下新建仓库。需组织成员建仓权限；internal 仅企业组织。 */
fun MainActivity.orgCreateRepoView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(orgNote("在 @$org 下建仓。可见性 internal 仅企业组织可用，普通组织选它服务端会报错。"))
    val nameIn = input(p, "仓库名，如 my-project", mono = true)
    val descIn = input(p, "描述（可空）", minLines = 2)
    val gitignoreIn = input(p, "gitignore 模板名（可空，如 Kotlin）", mono = true)
    val licenseIn = input(p, "许可证模板名（可空，如 mit）", mono = true)
    val teamIdIn = input(p, "授权团队 ID（可空，数字）", mono = true)
    val (visBtn, visValue) = orgCycle(
        "可见性",
        listOf("private", "public", "internal").map { it to OrgLogic.repoVisibilityLabel(it) },
        "private",
    )
    val (initRow, initSw) = switchRow(p, "初始化 README", "模板文件只在初始化时落盘", true)
    val (issuesRow, issuesSw) = switchRow(p, "启用 Issues", null, true)
    val (projectsRow, projectsSw) = switchRow(p, "启用 Projects", null, true)
    val (wikiRow, wikiSw) = switchRow(p, "启用 Wiki", null, true)
    col.addView(fieldLabel(p, "仓库名"))
    col.addView(nameIn)
    col.addView(fieldLabel(p, "描述"))
    col.addView(descIn)
    col.addView(spacer(8))
    col.addView(visBtn)
    col.addView(initRow)
    col.addView(issuesRow)
    col.addView(projectsRow)
    col.addView(wikiRow)
    col.addView(fieldLabel(p, "gitignore 模板"))
    col.addView(gitignoreIn)
    col.addView(fieldLabel(p, "许可证模板"))
    col.addView(licenseIn)
    col.addView(fieldLabel(p, "授权团队 ID"))
    col.addView(teamIdIn)
    col.addView(spacer(10))
    col.addView(primaryButton("创建仓库") {
        val name = nameIn.text.toString().trim()
        OrgLogic.validateRepoName(name)?.let { status.text = it; return@primaryButton }
        val teamIdText = teamIdIn.text.toString().trim()
        val teamId = if (teamIdText.isEmpty()) null else teamIdText.toLongOrNull()
        if (teamIdText.isNotEmpty() && teamId == null) {
            status.text = "团队 ID 须为数字"
            return@primaryButton
        }
        runBg(status, "创建中…", {
            val repo = api.createOrgRepo(
                org, name, descIn.text.toString(), visValue(), initSw.isChecked,
                gitignoreIn.text.toString(), licenseIn.text.toString(),
                issuesSw.isChecked, projectsSw.isChecked, wikiSw.isChecked, teamId,
            )
            "已创建 ${repo.fullName}"
        })
    })
    col.addView(status)
    return scroll
}

// ---------------------------------------------------------------- 成员管理

/** 组织成员管理：列表（查资格/改角色/移除）+ 按用户名检查与改角色。改/移除需管理员。 */
fun MainActivity.orgMembersManageView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(orgNote("查资格/改角色/移除需组织管理员权限；无权限时资格查询可能回「查不到」，不代表对方不是成员。"))
    val checkIn = input(p, "GitHub 用户名", mono = true)
    col.addView(fieldLabel(p, "按用户名检查"))
    col.addView(checkIn)
    col.addView(primaryButton("检查成员与资格") {
        val user = checkIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@primaryButton }
        runBg(status, "检查中…", {
            val member = api.isOrgMember(org, user)
            val membership = api.orgMembershipOf(org, user)
            val role = membership?.str("role")?.let { OrgLogic.orgRoleLabel(it) }
            val state = membership?.str("state")
            buildString {
                append("@$user ")
                append(if (member) "是组织成员" else "不是成员（或私有成员无权查看）")
                if (role != null) append("；角色 $role")
                if (state != null) append("；状态 $state")
                if (membership == null && member) append("；资格详情查不到（可能无管理员权限）")
            }
        })
    })
    val (roleBtn, roleValue) = orgCycle(
        "设角色为",
        listOf("member", "admin").map { it to OrgLogic.orgRoleLabel(it) },
        "member",
    )
    col.addView(roleBtn)
    col.addView(ghostButton("按上方用户名设置角色") {
        val user = checkIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@ghostButton }
        val role = roleValue()
        confirm(
            "设置组织角色",
            "确定把 @$user 在 @$org 的角色设为 ${OrgLogic.orgRoleLabel(role)}？对方若还不是成员，此操作会发出邀请。",
            "设置",
        ) {
            runBg(status, "处理中…", {
                val m = api.setOrgMembership(org, user, role)
                "已设置 @$user 角色 ${OrgLogic.orgRoleLabel(m.str("role") ?: role)}，状态 ${m.str("state") ?: "未知"}"
            })
        }
    })
    col.addView(status)

    col.addView(sectionTitle(p, "成员列表"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val members = api.orgMembers(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (members.isEmpty()) inner.addView(textView("暂无可见成员", 15f, p.textDim))
            for (member in members) {
                inner.addView(card(p).apply {
                    addView(textView("@${member.login}", 16f, p.text, bold = true))
                    if (!member.name.isNullOrBlank()) addView(textView(member.name, 14f, p.textDim))
                    addView(spacer(6))
                    addView(ghostButton("查看资料") {
                        push("@${member.login}") { userProfileView(member.login) }
                    })
                    addView(ghostButton("查资格") {
                        runBg(status, "查询中…", {
                            val m = api.orgMembershipOf(org, member.login)
                            if (m == null) "@${member.login} 资格查不到（可能无管理员权限）"
                            else "@${member.login} 角色 ${OrgLogic.orgRoleLabel(m.str("role"))}，状态 ${m.str("state") ?: "未知"}"
                        })
                    })
                    addView(ghostButton("设为管理员") {
                        confirm("设为管理员", "确定把 @${member.login} 设为 @$org 管理员？", "设置") {
                            runBg(status, "处理中…", {
                                api.setOrgMembership(org, member.login, "admin")
                                "已设 @${member.login} 为管理员"
                            }) { load() }
                        }
                    })
                    addView(ghostButton("设为普通成员") {
                        confirm("设为普通成员", "确定把 @${member.login} 在 @$org 的角色降为普通成员？", "设置") {
                            runBg(status, "处理中…", {
                                api.setOrgMembership(org, member.login, "member")
                                "已设 @${member.login} 为普通成员"
                            }) { load() }
                        }
                    })
                    addView(dangerButton(p, "移出组织") {
                        confirm(
                            "移出组织",
                            "确定把 @${member.login} 移出 @$org？其组织仓库访问将随之撤销。",
                            "移出",
                        ) {
                            runBg(status, "处理中…", {
                                api.removeOrgMember(org, member.login)
                                "已移出 @${member.login}"
                            }) { load() }
                        }
                    })
                })
            }
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 封锁

/** 组织封锁名单：列表/解封 + 按用户名检查与封锁。需管理员。 */
fun MainActivity.orgBlocksView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(orgNote("封锁后对方不能在组织仓库评论、开 Issue/PR 等互动。需要组织管理员权限。"))
    val userIn = input(p, "GitHub 用户名", mono = true)
    col.addView(fieldLabel(p, "用户名"))
    col.addView(userIn)
    col.addView(ghostButton("检查是否已封锁") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@ghostButton }
        runBg(status, "检查中…", {
            if (api.isOrgBlocked(org, user)) "@$user 已被 @$org 封锁" else "@$user 未被封锁"
        })
    })
    col.addView(dangerButton(p, "封锁该用户") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@dangerButton }
        confirm("封锁用户", "确定让 @$org 封锁 @$user？", "封锁") {
            runBg(status, "处理中…", {
                api.blockOrgUser(org, user)
                "已封锁 @$user"
            }) { loadBlocks(holder, org, status) }
        }
    })
    col.addView(status)
    col.addView(sectionTitle(p, "封锁名单"))
    col.addView(holder)
    loadBlocks(holder, org, status)
    return scroll
}

private fun MainActivity.loadBlocks(holder: LinearLayout, org: String, status: android.widget.TextView) {
    holder.removeAllViews()
    async(holder) {
        val blocked = api.orgBlocks(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (blocked.isEmpty()) inner.addView(textView("封锁名单为空", 15f, p.textDim))
        for (user in blocked) {
            inner.addView(card(p).apply {
                addView(textView("@${user.login}", 16f, p.text, bold = true))
                addView(spacer(6))
                addView(ghostButton("解除封锁") {
                    confirm("解除封锁", "确定解除 @$org 对 @${user.login} 的封锁？", "解封") {
                        runBg(status, "处理中…", {
                            api.unblockOrgUser(org, user.login)
                            "已解封 @${user.login}"
                        }) { loadBlocks(holder, org, status) }
                    }
                })
            })
        }
        inner
    }
}

// ---------------------------------------------------------------- 公开成员

/** 公开成员：列表 + 检查 + 公开/隐藏自己的成员身份（官方限定本人）。 */
fun MainActivity.orgPublicMembersView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(orgNote("公开/隐藏成员身份官方限定本人操作，填他人用户名服务端会拒绝。"))
    val userIn = input(p, "GitHub 用户名", currentLogin ?: "", mono = true)
    col.addView(fieldLabel(p, "用户名"))
    col.addView(userIn)
    col.addView(ghostButton("检查公开状态") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@ghostButton }
        runBg(status, "检查中…", {
            if (api.isOrgPublicMember(org, user)) "@$user 是 @$org 的公开成员"
            else "@$user 不是公开成员（或不是成员）"
        })
    })
    col.addView(primaryButton("公开成员身份") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@primaryButton }
        runBg(status, "处理中…", {
            api.publicizeOrgMembership(org, user)
            "已公开 @$user 的成员身份"
        }) { loadPublicMembers(holder, org) }
    })
    col.addView(ghostButton("隐藏成员身份") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@ghostButton }
        confirm("隐藏成员身份", "确定隐藏 @$user 在 @$org 的成员身份？", "隐藏") {
            runBg(status, "处理中…", {
                api.concealOrgMembership(org, user)
                "已隐藏 @$user 的成员身份"
            }) { loadPublicMembers(holder, org) }
        }
    })
    col.addView(status)
    col.addView(sectionTitle(p, "公开成员列表"))
    col.addView(holder)
    loadPublicMembers(holder, org)
    return scroll
}

private fun MainActivity.loadPublicMembers(holder: LinearLayout, org: String) {
    holder.removeAllViews()
    async(holder) {
        val members = api.orgPublicMembers(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (members.isEmpty()) inner.addView(textView("暂无公开成员", 15f, p.textDim))
        for (member in members) {
            inner.addView(card(p).apply {
                addView(textView("@${member.login}", 16f, p.text, bold = true))
                if (!member.name.isNullOrBlank()) addView(textView(member.name, 14f, p.textDim))
                setOnClickListener { push("@${member.login}") { userProfileView(member.login) } }
            })
        }
        inner
    }
}

// ---------------------------------------------------------------- 团队管理

/** 团队列表 + 新建团队。点击团队进详情（编辑/成员/仓库权限/删除）。 */
fun MainActivity.orgTeamsManageView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val teams = api.orgTeams(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(sectionTitle(p, "团队 ${teams.size}"))
            if (teams.isEmpty()) inner.addView(textView("暂无团队", 15f, p.textDim))
            for (team in teams) {
                inner.addView(card(p).apply {
                    addView(textView(team.name, 16f, p.text, bold = true))
                    val meta = listOfNotNull(
                        team.slug.takeIf { it.isNotBlank() },
                        team.privacy,
                        team.description?.takeIf { it.isNotBlank() },
                    ).joinToString("  ·  ")
                    if (meta.isNotBlank()) addView(textView(meta, 13f, p.textDim))
                    setOnClickListener {
                        push(team.name) { orgTeamDetailView(org, team.slug, team.name) }
                    }
                })
            }
            inner
        }
    }
    load()

    col.addView(sectionTitle(p, "新建团队"))
    col.addView(orgNote("需要组织管理员权限。secret 团队仅成员与管理员可见；closed 团队组织内可见。"))
    val nameIn = input(p, "团队名，如 Core Team")
    val descIn = input(p, "描述（可空）", minLines = 2)
    val parentIn = input(p, "父团队 ID（可空，数字）", mono = true)
    val reposIn = input(p, "初始授权仓库（可空，每行 org/repo）", mono = true, minLines = 2)
    val (privacyBtn, privacyValue) = orgCycle(
        "可见性", listOf("closed" to "组织内可见 closed", "secret" to "仅成员可见 secret"), "closed",
    )
    val (permBtn, permValue) = orgCycle(
        "默认仓库权限",
        listOf("pull", "push", "admin").map { it to OrgLogic.teamRepoPermissionLabel(it) },
        "pull",
    )
    col.addView(fieldLabel(p, "团队名"))
    col.addView(nameIn)
    col.addView(fieldLabel(p, "描述"))
    col.addView(descIn)
    col.addView(spacer(8))
    col.addView(privacyBtn)
    col.addView(permBtn)
    col.addView(fieldLabel(p, "父团队 ID"))
    col.addView(parentIn)
    col.addView(fieldLabel(p, "初始授权仓库"))
    col.addView(reposIn)
    col.addView(primaryButton("创建团队") {
        val name = nameIn.text.toString().trim()
        OrgLogic.validateTeamName(name)?.let { status.text = it; return@primaryButton }
        val parentText = parentIn.text.toString().trim()
        val parentId = if (parentText.isEmpty()) null else parentText.toLongOrNull()
        if (parentText.isNotEmpty() && parentId == null) {
            status.text = "父团队 ID 须为数字"
            return@primaryButton
        }
        val repoNames = reposIn.text.toString().lines().map { it.trim() }.filter { it.isNotEmpty() }
        runBg(status, "创建中…", {
            val team = api.createTeam(
                org, name, descIn.text.toString(), privacyValue(), permValue(), parentId, repoNames,
            )
            "已创建团队 ${team.name}（${team.slug}）"
        }) { load() }
    })
    col.addView(status)
    return scroll
}

/** 团队详情：资料编辑 / 成员（角色） / 仓库权限 / 删除团队。 */
fun MainActivity.orgTeamDetailView(org: String, slug: String, displayName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val team = api.teamDetail(org, slug)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView(team.name, 20f, p.text, bold = true))
                val meta = listOfNotNull(
                    "@$org/${team.slug}",
                    team.privacy?.let { "可见性 $it" },
                    team.permission?.let { "默认权限 ${OrgLogic.teamRepoPermissionLabel(it)}" },
                    team.parentSlug?.let { "父团队 $it" },
                    team.membersCount?.let { "成员 $it" },
                    team.reposCount?.let { "仓库 $it" },
                    team.description?.takeIf { it.isNotBlank() },
                )
                meta.forEach { addView(textView(it, 14f, p.textDim)) }
            })

            inner.addView(sectionTitle(p, "编辑团队"))
            val nameIn = input(p, "团队名", team.name)
            val descIn = input(p, "描述", team.description ?: "", minLines = 2)
            val (privacyBtn, privacyValue) = orgCycle(
                "可见性",
                listOf("closed" to "组织内可见 closed", "secret" to "仅成员可见 secret"),
                team.privacy ?: "closed",
            )
            val (permBtn, permValue) = orgCycle(
                "默认仓库权限",
                listOf("pull", "push", "admin").map { it to OrgLogic.teamRepoPermissionLabel(it) },
                team.permission ?: "pull",
            )
            inner.addView(fieldLabel(p, "团队名"))
            inner.addView(nameIn)
            inner.addView(fieldLabel(p, "描述"))
            inner.addView(descIn)
            inner.addView(spacer(8))
            inner.addView(privacyBtn)
            inner.addView(permBtn)
            inner.addView(primaryButton("保存团队设置") {
                val name = nameIn.text.toString().trim()
                OrgLogic.validateTeamName(name)?.let { status.text = it; return@primaryButton }
                runBg(status, "保存中…", {
                    val updated = api.updateTeam(
                        org, slug,
                        name.takeIf { it != team.name },
                        descIn.text.toString().takeIf { it != (team.description ?: "") },
                        privacyValue().takeIf { it != team.privacy },
                        permValue().takeIf { it != team.permission },
                        null,
                    )
                    "已保存团队 ${updated.name}"
                }) { load() }
            })
            inner.addView(ghostButton("成员与角色") {
                push("$displayName 成员") { orgTeamMembersView(org, slug, displayName) }
            })
            inner.addView(ghostButton("仓库权限") {
                push("$displayName 仓库权限") { orgTeamReposView(org, slug, displayName) }
            })
            inner.addView(dangerButton(p, "删除团队") {
                confirmTyped(
                    "删除团队",
                    "删除后成员经此团队获得的仓库访问将撤销，不可恢复。",
                    slug, "删除",
                ) {
                    runBg(status, "删除中…", {
                        api.deleteTeam(org, slug)
                        "已删除团队 $displayName，请返回上一页"
                    })
                }
            })
            inner
        }
    }
    load()
    return scroll
}

/** 团队成员：列表（查角色/改角色/移出）+ 按用户名添加并定角色。 */
fun MainActivity.orgTeamMembersView(org: String, slug: String, displayName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(orgNote("添加/改角色/移出需要团队维护者或组织管理员权限。"))
    val addIn = input(p, "GitHub 用户名", mono = true)
    val (roleBtn, roleValue) = orgCycle(
        "角色",
        listOf("member", "maintainer").map { it to OrgLogic.teamRoleLabel(it) },
        "member",
    )
    col.addView(fieldLabel(p, "添加成员"))
    col.addView(addIn)
    col.addView(spacer(8))
    col.addView(roleBtn)
    col.addView(primaryButton("添加 / 设置角色") {
        val user = addIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@primaryButton }
        runBg(status, "处理中…", {
            val m = api.setTeamMembership(org, slug, user, roleValue())
            "已设置 @$user 角色 ${OrgLogic.teamRoleLabel(m.str("role") ?: roleValue())}，状态 ${m.str("state") ?: "未知"}"
        }) { loadTeamMembers(holder, org, slug, status) }
    })
    col.addView(status)
    col.addView(sectionTitle(p, "$displayName 成员"))
    col.addView(holder)
    loadTeamMembers(holder, org, slug, status)
    return scroll
}

private fun MainActivity.loadTeamMembers(
    holder: LinearLayout, org: String, slug: String, status: android.widget.TextView,
) {
    holder.removeAllViews()
    async(holder) {
        val members = api.teamMembers(org, slug)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (members.isEmpty()) inner.addView(textView("暂无成员", 15f, p.textDim))
        for (member in members) {
            inner.addView(card(p).apply {
                addView(textView("@${member.login}", 16f, p.text, bold = true))
                if (!member.name.isNullOrBlank()) addView(textView(member.name, 14f, p.textDim))
                addView(spacer(6))
                addView(ghostButton("查角色") {
                    runBg(status, "查询中…", {
                        val m = api.teamMembershipOf(org, slug, member.login)
                        if (m == null) "@${member.login} 资格查不到（可能无权限）"
                        else "@${member.login} 角色 ${OrgLogic.teamRoleLabel(m.str("role"))}，状态 ${m.str("state") ?: "未知"}"
                    })
                })
                addView(ghostButton("设为维护者") {
                    confirm("设为维护者", "确定把 @${member.login} 设为团队维护者？", "设置") {
                        runBg(status, "处理中…", {
                            api.setTeamMembership(org, slug, member.login, "maintainer")
                            "已设 @${member.login} 为维护者"
                        })
                    }
                })
                addView(ghostButton("设为普通成员") {
                    confirm("设为普通成员", "确定把 @${member.login} 降为团队普通成员？", "设置") {
                        runBg(status, "处理中…", {
                            api.setTeamMembership(org, slug, member.login, "member")
                            "已设 @${member.login} 为普通成员"
                        })
                    }
                })
                addView(dangerButton(p, "移出团队") {
                    confirm("移出团队", "确定把 @${member.login} 移出该团队？", "移出") {
                        runBg(status, "处理中…", {
                            api.removeTeamMember(org, slug, member.login)
                            "已移出 @${member.login}"
                        }) { loadTeamMembers(holder, org, slug, status) }
                    }
                })
            })
        }
        inner
    }
}

/** 团队仓库权限：列表（改档/撤销）+ 按 owner/repo 授权与检查。 */
fun MainActivity.orgTeamReposView(org: String, slug: String, displayName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(orgNote("授权/撤销需要组织管理员或仓库管理员权限。仓库须属于本组织。"))
    val repoIn = input(p, "仓库，如 $org/my-repo", mono = true)
    val (permBtn, permValue) = orgCycle(
        "权限",
        OrgLogic.teamRepoPermissions.map { it to OrgLogic.teamRepoPermissionLabel(it) },
        "push",
    )
    col.addView(fieldLabel(p, "仓库 owner/repo"))
    col.addView(repoIn)
    col.addView(spacer(8))
    col.addView(permBtn)
    col.addView(primaryButton("授权 / 改权限") {
        val parts = repoIn.text.toString().trim().split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            status.text = "请填 owner/repo"
            return@primaryButton
        }
        runBg(status, "处理中…", {
            api.setTeamRepoPermission(org, slug, parts[0], parts[1], permValue())
            "已授 $displayName 对 ${parts[0]}/${parts[1]} 的 ${OrgLogic.teamRepoPermissionLabel(permValue())} 权限"
        }) { loadTeamRepos(holder, org, slug, status) }
    })
    col.addView(ghostButton("检查该仓权限") {
        val parts = repoIn.text.toString().trim().split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            status.text = "请填 owner/repo"
            return@ghostButton
        }
        runBg(status, "检查中…", {
            val perm = api.teamRepoPermission(org, slug, parts[0], parts[1])
            if (perm == null) "$displayName 对 ${parts[0]}/${parts[1]} 无权限（或无权查看）"
            else "$displayName 对 ${parts[0]}/${parts[1]} 权限：${OrgLogic.teamRepoPermissionLabel(perm)}"
        })
    })
    col.addView(status)
    col.addView(sectionTitle(p, "已有权限仓库"))
    col.addView(holder)
    loadTeamRepos(holder, org, slug, status)
    return scroll
}

private fun MainActivity.loadTeamRepos(
    holder: LinearLayout, org: String, slug: String, status: android.widget.TextView,
) {
    holder.removeAllViews()
    async(holder) {
        val repos = api.teamRepos(org, slug)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) inner.addView(textView("暂无授权仓库", 15f, p.textDim))
        for (tr in repos) {
            inner.addView(card(p).apply {
                addView(textView(tr.repo.fullName, 16f, p.text, bold = true))
                addView(textView(
                    "权限：${tr.permission?.let { OrgLogic.teamRepoPermissionLabel(it) } ?: "未知"}",
                    14f, p.textDim,
                ))
                addView(spacer(6))
                val (permBtn, permValue) = orgCycle(
                    "改权限为",
                    OrgLogic.teamRepoPermissions.map { it to OrgLogic.teamRepoPermissionLabel(it) },
                    tr.permission ?: "pull",
                )
                addView(permBtn)
                addView(ghostButton("应用新权限") {
                    runBg(status, "处理中…", {
                        api.setTeamRepoPermission(org, slug, tr.repo.owner, tr.repo.name, permValue())
                        "已改 ${tr.repo.fullName} 权限为 ${OrgLogic.teamRepoPermissionLabel(permValue())}"
                    }) { loadTeamRepos(holder, org, slug, status) }
                })
                addView(dangerButton(p, "撤销权限") {
                    confirm("撤销权限", "确定撤销该团队对 ${tr.repo.fullName} 的权限？", "撤销") {
                        runBg(status, "处理中…", {
                            api.removeTeamRepo(org, slug, tr.repo.owner, tr.repo.name)
                            "已撤销 ${tr.repo.fullName} 权限"
                        }) { loadTeamRepos(holder, org, slug, status) }
                    }
                })
            })
        }
        inner
    }
}
