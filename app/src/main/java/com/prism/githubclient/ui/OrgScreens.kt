package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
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
import com.prism.githubclient.api.teamRepoPermission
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

/**
 * 点击循环切换的选项行（DSH 行形态）：彩色图标片 + 标题 + 当前值 + chevron，
 * 点按循环到下一项；长标签走副标题不截断。返回行视图与当前值读取器。
 */
private fun MainActivity.orgCycle(
    prefix: String,
    options: List<Pair<String, String>>,
    initial: String? = null,
): Pair<View, () -> String> {
    var idx = options.indexOfFirst { it.first == initial }.takeIf { it >= 0 } ?: 0
    val valueView = textView("", Palette.T_BODY, p.textFaint, maxLines = 2)
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(10), dp(14), dp(10))
        background = rowPressedBg(p)
        isClickable = true
        isFocusable = true
        tag = Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
        val (chipBg, chipFg) = p.chipColors(R.drawable.ic_tag)
        addView(LinearLayout(this@orgCycle).apply {
            gravity = Gravity.CENTER
            background = rounded(chipBg, Palette.R_CHIP)
            layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
                .apply { rightMargin = dp(Palette.ICON_GAP) }
            addView(android.widget.ImageView(this@orgCycle).apply {
                setImageResource(R.drawable.ic_tag)
                setColorFilter(chipFg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
            })
        })
        addView(LinearLayout(this@orgCycle).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            addView(textView(prefix, Palette.T_BODY, p.text, maxLines = 2))
            addView(valueView)
        })
        addView(textView("›", 20f, p.textFaint).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        })
    }
    fun render() {
        valueView.text = options[idx].second
        row.contentDescription = "$prefix：${options[idx].second}，点按切换"
    }
    render()
    row.setOnClickListener {
        idx = (idx + 1) % options.size
        render()
    }
    return row to { options[idx].first }
}

private fun MainActivity.orgNote(text: String): View = banner(p, text)

/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.orgFieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

private fun MainActivity.orgInfoRow(title: String, subtitle: String? = null): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(10), dp(14), dp(10))
        tag = Palette.PAD_CARD_H
        addView(textView(title, Palette.T_BODY, p.text, maxLines = 2))
        if (!subtitle.isNullOrBlank()) {
            addView(textView(subtitle, Palette.T_CAPTION, p.textFaint))
        }
    }

private fun MainActivity.orgStatusRow(status: android.widget.TextView): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(10))
        addView(status)
    }

// ---------------------------------------------------------------- 组织设置编辑

/** 组织设置：资料字段 + 成员权限开关 + 默认权限，差分保存（只发改动）。需管理员。 */
fun MainActivity.orgSettingsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "组织设置", "@$org"))
    col.addView(orgNote("需要组织管理员权限；无权限保存时服务端会拒绝并原样报错。只发送改动字段。主页 blog 官方 PATCH 不支持修改，仅展示。"))
    col.addView(holder)
    col.addView(orgStatusRow(status))

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val profile = api.orgProfile(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val profileRows = mutableListOf<View>()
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
                profileRows.add(orgFieldRow(label, field))
            }
            profile.str("blog")?.takeIf { it.isNotBlank() }?.let {
                profileRows.add(keyValueRow(p, "主页 blog（只读）", it))
            }
            val twoFa = profile.bool("two_factor_requirement_enabled")
            profileRows.add(keyValueRow(
                p, "双因素认证要求（只读）",
                when (twoFa) {
                    true -> "已要求成员开启 2FA"
                    false -> "未要求"
                    null -> "当前令牌看不到此项（需管理员）"
                },
            ))
            inner.addView(groupedSection(p, "资料", R.drawable.ic_person, profileRows))

            val permRows = mutableListOf<View>()
            val switches = mutableListOf<Pair<String, android.widget.Switch>>()
            fun sw(key: String, label: String, desc: String?) {
                val (row, s) = switchRow(p, label, desc, profile.bool(key) ?: false)
                switches += key to s
                permRows.add(row)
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
            permRows.add(permBtn)
            permRows.add(createBtn)
            inner.addView(groupedSection(p, "成员权限", R.drawable.ic_key, permRows))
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
    col.addView(pageHeader(p, "在组织建仓", "@$org"))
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
    col.addView(groupedSection(p, "仓库", R.drawable.ic_repo, listOf(
        orgFieldRow("仓库名", nameIn),
        orgFieldRow("描述", descIn),
        visBtn,
    )))
    col.addView(groupedSection(p, "功能", R.drawable.ic_check, listOf(
        initRow, issuesRow, projectsRow, wikiRow,
    )))
    col.addView(groupedSection(p, "模板与授权", R.drawable.ic_file, listOf(
        orgFieldRow("gitignore 模板", gitignoreIn),
        orgFieldRow("许可证模板", licenseIn),
        orgFieldRow("授权团队 ID", teamIdIn),
    )))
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
    col.addView(orgStatusRow(status))
    return scroll
}

// ---------------------------------------------------------------- 成员管理

/** 组织成员管理：列表（查资格/改角色/移除）+ 按用户名检查与改角色。改/移除需管理员。 */
fun MainActivity.orgMembersManageView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "成员管理", "@$org"))
    col.addView(orgNote("查资格/改角色/移除需组织管理员权限；无权限时资格查询可能回「查不到」，不代表对方不是成员。"))
    val checkIn = input(p, "GitHub 用户名", mono = true)
    val (roleBtn, roleValue) = orgCycle(
        "设角色为",
        listOf("member", "admin").map { it to OrgLogic.orgRoleLabel(it) },
        "member",
    )
    col.addView(groupedSection(p, "按用户名", R.drawable.ic_person, listOf(
        orgFieldRow("GitHub 用户名", checkIn),
        roleBtn,
    )))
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
    col.addView(outlineButton(p, "按上方用户名设置角色") {
        val user = checkIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@outlineButton }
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
    col.addView(orgStatusRow(status))

    col.addView(groupLabel(p, "成员列表", R.drawable.ic_person))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val members = api.orgMembers(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (members.isEmpty()) inner.addView(emptyState(p, "暂无可见成员"))
            for (member in members) {
                inner.addView(groupedSection(p, "@${member.login}", R.drawable.ic_person, listOf(
                    navRow(
                        p, R.drawable.ic_person, "查看资料",
                        member.name?.takeIf { it.isNotBlank() },
                    ) {
                        push("@${member.login}") { userProfileView(member.login) }
                    },
                    navRow(p, R.drawable.ic_search, "查资格", "@${member.login}") {
                        runBg(status, "查询中…", {
                            val m = api.orgMembershipOf(org, member.login)
                            if (m == null) "@${member.login} 资格查不到（可能无管理员权限）"
                            else "@${member.login} 角色 ${OrgLogic.orgRoleLabel(m.str("role"))}，状态 ${m.str("state") ?: "未知"}"
                        })
                    },
                    navRow(p, R.drawable.ic_key, "设为管理员", "@${member.login}") {
                        confirm("设为管理员", "确定把 @${member.login} 设为 @$org 管理员？", "设置") {
                            runBg(status, "处理中…", {
                                api.setOrgMembership(org, member.login, "admin")
                                "已设 @${member.login} 为管理员"
                            }) { load() }
                        }
                    },
                    navRow(p, R.drawable.ic_person, "设为普通成员", "@${member.login}") {
                        confirm("设为普通成员", "确定把 @${member.login} 在 @$org 的角色降为普通成员？", "设置") {
                            runBg(status, "处理中…", {
                                api.setOrgMembership(org, member.login, "member")
                                "已设 @${member.login} 为普通成员"
                            }) { load() }
                        }
                    },
                    navRow(p, R.drawable.ic_person, "移出组织", "@${member.login}", danger = true) {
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
                    },
                )))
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
    col.addView(pageHeader(p, "封锁名单", "@$org"))
    col.addView(orgNote("封锁后对方不能在组织仓库评论、开 Issue/PR 等互动。需要组织管理员权限。"))
    val userIn = input(p, "GitHub 用户名", mono = true)
    col.addView(groupedSection(p, "按用户名", R.drawable.ic_person, listOf(
        orgFieldRow("用户名", userIn),
    )))
    col.addView(outlineButton(p, "检查是否已封锁") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@outlineButton }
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
    col.addView(orgStatusRow(status))
    col.addView(groupLabel(p, "封锁名单", R.drawable.ic_person))
    col.addView(holder)
    loadBlocks(holder, org, status)
    return scroll
}

private fun MainActivity.loadBlocks(holder: LinearLayout, org: String, status: android.widget.TextView) {
    holder.removeAllViews()
    async(holder) {
        val blocked = api.orgBlocks(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (blocked.isEmpty()) {
            inner.addView(emptyState(p, "封锁名单为空"))
        } else {
            inner.addView(groupedSection(
                p, "已封锁 ${blocked.size}", R.drawable.ic_person,
                blocked.map { user ->
                    navRow(p, R.drawable.ic_person, "@${user.login}", "点按解除封锁") {
                        confirm("解除封锁", "确定解除 @$org 对 @${user.login} 的封锁？", "解封") {
                            runBg(status, "处理中…", {
                                api.unblockOrgUser(org, user.login)
                                "已解封 @${user.login}"
                            }) { loadBlocks(holder, org, status) }
                        }
                    }
                },
            ))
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
    col.addView(pageHeader(p, "公开成员", "@$org"))
    col.addView(orgNote("公开/隐藏成员身份官方限定本人操作，填他人用户名服务端会拒绝。"))
    val userIn = input(p, "GitHub 用户名", currentLogin ?: "", mono = true)
    col.addView(groupedSection(p, "成员身份", R.drawable.ic_person, listOf(
        orgFieldRow("用户名", userIn),
    )))
    col.addView(outlineButton(p, "检查公开状态") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@outlineButton }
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
    col.addView(outlineButton(p, "隐藏成员身份") {
        val user = userIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@outlineButton }
        confirm("隐藏成员身份", "确定隐藏 @$user 在 @$org 的成员身份？", "隐藏") {
            runBg(status, "处理中…", {
                api.concealOrgMembership(org, user)
                "已隐藏 @$user 的成员身份"
            }) { loadPublicMembers(holder, org) }
        }
    })
    col.addView(orgStatusRow(status))
    col.addView(groupLabel(p, "公开成员列表", R.drawable.ic_person))
    col.addView(holder)
    loadPublicMembers(holder, org)
    return scroll
}

private fun MainActivity.loadPublicMembers(holder: LinearLayout, org: String) {
    holder.removeAllViews()
    async(holder) {
        val members = api.orgPublicMembers(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (members.isEmpty()) {
            inner.addView(emptyState(p, "暂无公开成员"))
        } else {
            inner.addView(groupedSection(
                p, "公开成员 ${members.size}", R.drawable.ic_person,
                members.map { member ->
                    navRow(
                        p, R.drawable.ic_person, "@${member.login}",
                        member.name?.takeIf { it.isNotBlank() },
                    ) { push("@${member.login}") { userProfileView(member.login) } }
                },
            ))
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
    col.addView(pageHeader(p, "团队", "@$org"))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val teams = api.orgTeams(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (teams.isEmpty()) {
                inner.addView(groupLabel(p, "团队 0", R.drawable.ic_person))
                inner.addView(emptyState(p, "暂无团队"))
            } else {
                inner.addView(groupedSection(
                    p, "团队 ${teams.size}", R.drawable.ic_person,
                    teams.map { team ->
                        navRow(
                            p, R.drawable.ic_person, team.name,
                            listOfNotNull(
                                team.slug.takeIf { it.isNotBlank() },
                                team.privacy,
                                team.description?.takeIf { it.isNotBlank() },
                            ).joinToString("  ·  ").takeIf { it.isNotBlank() },
                        ) {
                            push(team.name) { orgTeamDetailView(org, team.slug, team.name) }
                        }
                    },
                ))
            }
            inner
        }
    }
    load()

    col.addView(orgNote("新建团队需要组织管理员权限。secret 团队仅成员与管理员可见；closed 团队组织内可见。"))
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
    col.addView(groupedSection(p, "新建团队", R.drawable.ic_person, listOf(
        orgFieldRow("团队名", nameIn),
        orgFieldRow("描述", descIn),
        privacyBtn,
        permBtn,
        orgFieldRow("父团队 ID", parentIn),
        orgFieldRow("初始授权仓库", reposIn),
    )))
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
    col.addView(orgStatusRow(status))
    return scroll
}

/** 团队详情：资料编辑 / 成员（角色） / 仓库权限 / 删除团队。 */
fun MainActivity.orgTeamDetailView(org: String, slug: String, displayName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, displayName, "@$org/$slug"))
    col.addView(holder)
    col.addView(orgStatusRow(status))

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val team = api.teamDetail(org, slug)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(textView(team.name, Palette.T_TITLE, p.text, bold = true))
                team.description?.takeIf { it.isNotBlank() }?.let {
                    addView(textView(it, Palette.T_BODY_SMALL, p.textDim))
                }
            })
            val kvRows = mutableListOf<View>()
            kvRows.add(keyValueRow(p, "团队", "@$org/${team.slug}", monoValue = true))
            team.privacy?.let { kvRows.add(keyValueRow(p, "可见性", it)) }
            team.permission?.let {
                kvRows.add(keyValueRow(p, "默认权限", OrgLogic.teamRepoPermissionLabel(it)))
            }
            team.parentSlug?.let { kvRows.add(keyValueRow(p, "父团队", it)) }
            team.membersCount?.let { kvRows.add(keyValueRow(p, "成员", "$it")) }
            team.reposCount?.let { kvRows.add(keyValueRow(p, "仓库", "$it")) }
            inner.addView(groupedSection(p, "团队信息", R.drawable.ic_person, kvRows))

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
            inner.addView(groupedSection(p, "编辑团队", R.drawable.ic_note, listOf(
                orgFieldRow("团队名", nameIn),
                orgFieldRow("描述", descIn),
                privacyBtn,
                permBtn,
            )))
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
            inner.addView(groupedSection(p, "管理", R.drawable.ic_person, listOf(
                navRow(p, R.drawable.ic_person, "成员与角色", displayName) {
                    push("$displayName 成员") { orgTeamMembersView(org, slug, displayName) }
                },
                navRow(p, R.drawable.ic_repo, "仓库权限", displayName) {
                    push("$displayName 仓库权限") { orgTeamReposView(org, slug, displayName) }
                },
                navRow(p, R.drawable.ic_person, "删除团队", slug, danger = true) {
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
                },
            )))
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
    col.addView(pageHeader(p, "$displayName 成员", "@$org/$slug"))
    col.addView(orgNote("添加/改角色/移出需要团队维护者或组织管理员权限。"))
    val addIn = input(p, "GitHub 用户名", mono = true)
    val (roleBtn, roleValue) = orgCycle(
        "角色",
        listOf("member", "maintainer").map { it to OrgLogic.teamRoleLabel(it) },
        "member",
    )
    col.addView(groupedSection(p, "添加成员", R.drawable.ic_person, listOf(
        orgFieldRow("GitHub 用户名", addIn),
        roleBtn,
    )))
    col.addView(primaryButton("添加 / 设置角色") {
        val user = addIn.text.toString().trim().removePrefix("@")
        OrgLogic.validateUsername(user)?.let { status.text = it; return@primaryButton }
        runBg(status, "处理中…", {
            val m = api.setTeamMembership(org, slug, user, roleValue())
            "已设置 @$user 角色 ${OrgLogic.teamRoleLabel(m.str("role") ?: roleValue())}，状态 ${m.str("state") ?: "未知"}"
        }) { loadTeamMembers(holder, org, slug, status) }
    })
    col.addView(orgStatusRow(status))
    col.addView(groupLabel(p, "$displayName 成员", R.drawable.ic_person))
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
        if (members.isEmpty()) inner.addView(emptyState(p, "暂无成员"))
        for (member in members) {
            inner.addView(groupedSection(p, "@${member.login}", R.drawable.ic_person, listOf(
                orgInfoRow(
                    "@${member.login}",
                    member.name?.takeIf { it.isNotBlank() },
                ),
                navRow(p, R.drawable.ic_search, "查角色", "@${member.login}") {
                    runBg(status, "查询中…", {
                        val m = api.teamMembershipOf(org, slug, member.login)
                        if (m == null) "@${member.login} 资格查不到（可能无权限）"
                        else "@${member.login} 角色 ${OrgLogic.teamRoleLabel(m.str("role"))}，状态 ${m.str("state") ?: "未知"}"
                    })
                },
                navRow(p, R.drawable.ic_key, "设为维护者", "@${member.login}") {
                    confirm("设为维护者", "确定把 @${member.login} 设为团队维护者？", "设置") {
                        runBg(status, "处理中…", {
                            api.setTeamMembership(org, slug, member.login, "maintainer")
                            "已设 @${member.login} 为维护者"
                        })
                    }
                },
                navRow(p, R.drawable.ic_person, "设为普通成员", "@${member.login}") {
                    confirm("设为普通成员", "确定把 @${member.login} 降为团队普通成员？", "设置") {
                        runBg(status, "处理中…", {
                            api.setTeamMembership(org, slug, member.login, "member")
                            "已设 @${member.login} 为普通成员"
                        })
                    }
                },
                navRow(p, R.drawable.ic_person, "移出团队", "@${member.login}", danger = true) {
                    confirm("移出团队", "确定把 @${member.login} 移出该团队？", "移出") {
                        runBg(status, "处理中…", {
                            api.removeTeamMember(org, slug, member.login)
                            "已移出 @${member.login}"
                        }) { loadTeamMembers(holder, org, slug, status) }
                    }
                },
            )))
        }
        inner
    }
}

/** 团队仓库权限：列表（改档/撤销）+ 按 owner/repo 授权与检查。 */
fun MainActivity.orgTeamReposView(org: String, slug: String, displayName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "$displayName 仓库权限", "@$org/$slug"))
    col.addView(orgNote("授权/撤销需要组织管理员或仓库管理员权限。仓库须属于本组织。"))
    val repoIn = input(p, "仓库，如 $org/my-repo", mono = true)
    val (permBtn, permValue) = orgCycle(
        "权限",
        OrgLogic.teamRepoPermissions.map { it to OrgLogic.teamRepoPermissionLabel(it) },
        "push",
    )
    col.addView(groupedSection(p, "授权仓库", R.drawable.ic_repo, listOf(
        orgFieldRow("仓库 owner/repo", repoIn),
        permBtn,
    )))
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
    col.addView(outlineButton(p, "检查该仓权限") {
        val parts = repoIn.text.toString().trim().split('/')
        if (parts.size != 2 || parts.any { it.isBlank() }) {
            status.text = "请填 owner/repo"
            return@outlineButton
        }
        runBg(status, "检查中…", {
            val perm = api.teamRepoPermission(org, slug, parts[0], parts[1])
            if (perm == null) "$displayName 对 ${parts[0]}/${parts[1]} 无权限（或无权查看）"
            else "$displayName 对 ${parts[0]}/${parts[1]} 权限：${OrgLogic.teamRepoPermissionLabel(perm)}"
        })
    })
    col.addView(orgStatusRow(status))
    col.addView(groupLabel(p, "已有权限仓库", R.drawable.ic_repo))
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
        if (repos.isEmpty()) inner.addView(emptyState(p, "暂无授权仓库"))
        for (tr in repos) {
            val (permBtn, permValue) = orgCycle(
                "改权限为",
                OrgLogic.teamRepoPermissions.map { it to OrgLogic.teamRepoPermissionLabel(it) },
                tr.permission ?: "pull",
            )
            inner.addView(groupedSection(p, tr.repo.fullName, R.drawable.ic_repo, listOf(
                orgInfoRow(
                    tr.repo.fullName,
                    "权限：${tr.permission?.let { OrgLogic.teamRepoPermissionLabel(it) } ?: "未知"}",
                ),
                permBtn,
                navRow(p, R.drawable.ic_check, "应用新权限", tr.repo.fullName) {
                    runBg(status, "处理中…", {
                        api.setTeamRepoPermission(org, slug, tr.repo.owner, tr.repo.name, permValue())
                        "已改 ${tr.repo.fullName} 权限为 ${OrgLogic.teamRepoPermissionLabel(permValue())}"
                    }) { loadTeamRepos(holder, org, slug, status) }
                },
                navRow(p, R.drawable.ic_repo, "撤销权限", tr.repo.fullName, danger = true) {
                    confirm("撤销权限", "确定撤销该团队对 ${tr.repo.fullName} 的权限？", "撤销") {
                        runBg(status, "处理中…", {
                            api.removeTeamRepo(org, slug, tr.repo.owner, tr.repo.name)
                            "已撤销 ${tr.repo.fullName} 权限"
                        }) { loadTeamRepos(holder, org, slug, status) }
                    }
                },
            )))
        }
        inner
    }
}

// ---------------------------------------------------------------- 组织级 Secrets / Variables

/**
 * 组织级 Secrets/Variables。明文纪律同仓库级：Secret 值只在密码框与 CharArray 中，
 * 保存即清框、请求结束清零；本屏禁截屏。visibility selected 时填可见仓 ID，
 * 也可进每项的「可见仓」页逐个增删/整表替换。需组织管理员权限。
 */
fun MainActivity.orgSecretsView(org: String): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "组织 Secrets 与 Variables", "@$org"))
    col.addView(banner(
        p,
        "组织级 Secrets 经 sealed box 加密上传、不可读回，本应用不保存明文；Variables 明文可见，不要放密钥。" +
            "visibility：all 全部仓库 / private 仅私有仓 / selected 选定仓库。需要组织管理员权限，本屏已禁止截屏。",
        BannerKind.WARNING,
    ))

    // ---- Secrets ----
    col.addView(groupLabel(p, "组织 Secrets", R.drawable.ic_key))
    val secretsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(secretsHolder)
    val secretStatus = textView("", 14f, p.textDim)
    fun loadSecrets() {
        secretsHolder.removeAllViews()
        async(secretsHolder) {
            val items = api.listOrgSecrets(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(emptyState(p, "暂无组织 Secret（或无管理员权限）"))
            for (item in items) {
                val rows = mutableListOf<View>()
                rows.add(orgInfoRow(
                    item.name,
                    "可见性：${OrgLogic.visibilityLabel(item.visibility)}" +
                        (item.updatedAt?.let { "  ·  更新 ${relativeTime(it)}" } ?: ""),
                ))
                if (item.visibility == "selected") {
                    rows.add(navRow(p, R.drawable.ic_repo, "可见仓管理", item.name) {
                        push("${item.name} 可见仓") {
                            orgSelectedReposView(org, item.name, isSecret = true)
                        }
                    })
                }
                rows.add(navRow(p, R.drawable.ic_key, "删除 Secret", item.name, danger = true) {
                    confirm("删除组织 Secret", "确定删除 ${item.name}？使用它的工作流将拿不到该值。", "删除") {
                        runBg(secretStatus, "删除中…", {
                            api.deleteOrgSecret(org, item.name)
                            "已删除 ${item.name}"
                        }) { loadSecrets() }
                    }
                })
                inner.addView(groupedSection(p, item.name, R.drawable.ic_key, rows))
            }
            inner
        }
    }
    loadSecrets()

    val secretNameIn = input(p, "名称，如 API_TOKEN", mono = true)
    val secretValueIn = input(p, "值（加密上传，不可读回）", password = true)
    val secretIdsIn = input(p, "可见仓 ID（selected 时填，逗号分隔）", mono = true)
    val (secretVisBtn, secretVisValue) = orgCycle(
        "可见性",
        OrgLogic.secretVisibilities.map { it to OrgLogic.visibilityLabel(it) },
        "private",
    )
    val secretSaveBtn = primaryButton("加密保存 Secret") {}
    secretSaveBtn.setOnClickListener {
        val name = secretNameIn.text.toString().trim()
        SecretNames.validate(name)?.let { secretStatus.text = it; return@setOnClickListener }
        val ids = try {
            OrgLogic.parseRepoIds(secretIdsIn.text.toString())
        } catch (e: IllegalArgumentException) {
            secretStatus.text = e.message
            return@setOnClickListener
        }
        OrgLogic.validateVisibility(secretVisValue(), ids)?.let {
            secretStatus.text = it
            return@setOnClickListener
        }
        val chars = CharArray(secretValueIn.text.length).also {
            secretValueIn.text.getChars(0, it.size, it, 0)
        }
        if (chars.isEmpty()) {
            secretStatus.text = "值不能为空"
            return@setOnClickListener
        }
        secretValueIn.setText("")
        secretSaveBtn.isEnabled = false
        secretStatus.text = "正在加密并保存…"
        Thread {
            try {
                api.putOrgSecret(org, name, chars, secretVisValue(), ids)
                runOnUiThread {
                    secretStatus.text = "已保存 $name（加密上传，明文未落盘）"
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
        orgFieldRow("名称", secretNameIn),
        orgFieldRow("值", secretValueIn),
        secretVisBtn,
        orgFieldRow("可见仓 ID", secretIdsIn),
    )))
    col.addView(secretSaveBtn)
    col.addView(orgStatusRow(secretStatus))

    // ---- Variables ----
    col.addView(groupLabel(p, "组织 Variables（非保密）", R.drawable.ic_text))
    val varsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(varsHolder)
    val varStatus = textView("", 14f, p.textDim)
    val varNameIn = input(p, "名称，如 DEPLOY_ENV", mono = true)
    val varValueIn = input(p, "值（明文可见）")
    val varIdsIn = input(p, "可见仓 ID（selected 时填，逗号分隔）", mono = true)
    val (varVisBtn, varVisValue) = orgCycle(
        "可见性",
        OrgLogic.secretVisibilities.map { it to OrgLogic.visibilityLabel(it) },
        "all",
    )
    fun loadVars() {
        varsHolder.removeAllViews()
        async(varsHolder) {
            val items = api.listOrgVariables(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(emptyState(p, "暂无组织 Variable（或无管理员权限）"))
            for (item in items) {
                val rows = mutableListOf<View>()
                rows.add(navRow(
                    p, R.drawable.ic_text, item.name,
                    "${item.value}  ·  ${OrgLogic.visibilityLabel(item.visibility)} · 点按填入下方表单编辑",
                ) {
                    varNameIn.setText(item.name)
                    varValueIn.setText(item.value)
                })
                if (item.visibility == "selected") {
                    rows.add(navRow(p, R.drawable.ic_repo, "可见仓管理", item.name) {
                        push("${item.name} 可见仓") {
                            orgSelectedReposView(org, item.name, isSecret = false)
                        }
                    })
                }
                rows.add(navRow(p, R.drawable.ic_text, "删除 Variable", item.name, danger = true) {
                    confirm("删除组织 Variable", "确定删除 ${item.name}？", "删除") {
                        runBg(varStatus, "删除中…", {
                            api.deleteOrgVariable(org, item.name)
                            "已删除 ${item.name}"
                        }) { loadVars() }
                    }
                })
                inner.addView(groupedSection(p, item.name, R.drawable.ic_text, rows))
            }
            inner
        }
    }
    loadVars()
    col.addView(groupedSection(p, "新增 / 更新 Variable", R.drawable.ic_text, listOf(
        orgFieldRow("名称", varNameIn),
        orgFieldRow("值（非保密）", varValueIn),
        varVisBtn,
        orgFieldRow("可见仓 ID", varIdsIn),
    )))
    col.addView(primaryButton("保存 Variable") {
            val name = varNameIn.text.toString().trim()
            SecretNames.validate(name)?.let { varStatus.text = it; return@primaryButton }
            val ids = try {
                OrgLogic.parseRepoIds(varIdsIn.text.toString())
            } catch (e: IllegalArgumentException) {
                varStatus.text = e.message
                return@primaryButton
            }
            OrgLogic.validateVisibility(varVisValue(), ids)?.let {
                varStatus.text = it
                return@primaryButton
            }
            val value = varValueIn.text.toString()
            runBg(varStatus, "保存中…", {
                try {
                    api.updateOrgVariable(org, name, value, varVisValue(), ids)
                    "已更新 $name"
                } catch (e: ApiException) {
                    if (e.status == 404) {
                        api.createOrgVariable(org, name, value, varVisValue(), ids)
                        "已新建 $name"
                    } else throw e
                }
            }) { loadVars() }
    })
    col.addView(orgStatusRow(varStatus))
    return scroll
}

/** selected 可见仓管理：当前列表逐个移除 + 按 ID 追加 + 整表替换 + 组织仓 ID 参考。 */
fun MainActivity.orgSelectedReposView(org: String, name: String, isSecret: Boolean): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "$name 可见仓", "@$org"))
    col.addView(orgNote(
        (if (isSecret) "Secret " else "Variable ") +
            "$name 的可见仓。追加/移除/整表替换均需组织管理员权限。",
    ))
    val idIn = input(p, "仓库 ID（数字）", mono = true)
    col.addView(groupedSection(p, "追加可见仓", R.drawable.ic_repo, listOf(
        orgFieldRow("追加可见仓 ID", idIn),
    )))
    col.addView(primaryButton("追加") {
        val id = idIn.text.toString().trim().toLongOrNull()
        if (id == null || id <= 0) {
            status.text = "仓库 ID 须为正整数"
            return@primaryButton
        }
        runBg(status, "处理中…", {
            if (isSecret) api.addOrgSecretRepo(org, name, id) else api.addOrgVariableRepo(org, name, id)
            "已追加仓库 $id"
        }) { loadSelectedRepos(holder, org, name, isSecret, status) }
    })
    val idsIn = input(p, "整表 ID 列表（逗号分隔，替换现有）", mono = true, minLines = 2)
    col.addView(groupedSection(p, "整表替换", R.drawable.ic_repo, listOf(
        orgFieldRow("整表 ID 列表", idsIn),
    )))
    col.addView(outlineButton(p, "整表替换可见仓") {
        val ids = try {
            OrgLogic.parseRepoIds(idsIn.text.toString())
        } catch (e: IllegalArgumentException) {
            status.text = e.message
            return@outlineButton
        }
        if (ids.isEmpty()) {
            status.text = "整表不能为空"
            return@outlineButton
        }
        confirm("整表替换", "确定把 $name 的可见仓整表替换为 ${ids.size} 个仓库？", "替换") {
            runBg(status, "处理中…", {
                if (isSecret) api.setOrgSecretRepos(org, name, ids)
                else api.setOrgVariableRepos(org, name, ids)
                "已整表替换为 ${ids.size} 个仓库"
            }) { loadSelectedRepos(holder, org, name, isSecret, status) }
        }
    })
    col.addView(orgStatusRow(status))
    col.addView(groupLabel(p, "当前可见仓", R.drawable.ic_repo))
    col.addView(holder)
    loadSelectedRepos(holder, org, name, isSecret, status)

    col.addView(groupLabel(p, "组织仓库 ID 参考", R.drawable.ic_repo))
    val refHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(refHolder)
    async(refHolder) {
        val repos = api.orgRepos(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) {
            inner.addView(emptyState(p, "暂无组织仓库"))
        } else {
            inner.addView(groupCard(
                p, repos.map { repo ->
                    keyValueRow(p, repo.fullName, "ID ${repo.id}", monoValue = true)
                },
            ))
        }
        inner
    }
    return scroll
}

private fun MainActivity.loadSelectedRepos(
    holder: LinearLayout,
    org: String,
    name: String,
    isSecret: Boolean,
    status: android.widget.TextView,
) {
    holder.removeAllViews()
    async(holder) {
        val repos = if (isSecret) api.orgSecretRepos(org, name) else api.orgVariableRepos(org, name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) {
            inner.addView(emptyState(p, "可见仓为空"))
        } else {
            val rows = mutableListOf<View>()
            for (repo in repos) {
                rows.add(orgInfoRow(repo.fullName, "ID ${repo.id}"))
                rows.add(navRow(
                    p, R.drawable.ic_repo, "移除可见仓", repo.fullName, danger = true,
                ) {
                    confirm("移除可见仓", "确定把 ${repo.fullName} 移出 $name 的可见仓？", "移除") {
                        runBg(status, "处理中…", {
                            if (isSecret) api.removeOrgSecretRepo(org, name, repo.id)
                            else api.removeOrgVariableRepo(org, name, repo.id)
                            "已移除 ${repo.fullName}"
                        }) { loadSelectedRepos(holder, org, name, isSecret, status) }
                    }
                })
            }
            inner.addView(groupCard(p, rows))
        }
        inner
    }
}

// ---------------------------------------------------------------- 审计日志（只读）

/** 组织审计日志只读：有管理员权限才显示条目，无权限/未开启如实标注。 */
fun MainActivity.orgAuditLogView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "组织审计日志", "@$org"))
    col.addView(orgNote("只读。需要组织管理员权限；无权限或组织未开启审计日志时此处如实标注，不显示任何条目。"))
    val phraseIn = input(p, "搜索语法（可空，如 action:repo.create）", mono = true)
    col.addView(groupedSection(p, "过滤", R.drawable.ic_search, listOf(
        orgFieldRow("过滤 phrase", phraseIn),
    )))
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val entries = try {
                api.orgAuditLog(org, phraseIn.text.toString())
            } catch (e: ApiException) {
                if (e.status == 403 || e.status == 404) {
                    return@async banner(
                        p,
                        "无权限查看审计日志，或该组织未开启审计日志（HTTP ${e.status}）。" +
                            "需要组织管理员权限；免费组织审计保留期与可用范围以 GitHub 套餐为准。",
                        BannerKind.WARNING,
                    )
                }
                throw e
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (entries.isEmpty()) {
                inner.addView(emptyState(p, "暂无审计条目"))
            } else {
                inner.addView(groupedSection(
                    p, "审计条目 ${entries.size}", R.drawable.ic_search,
                    entries.map { entry ->
                        orgInfoRow(
                            OrgLogic.auditSummary(entry),
                            OrgLogic.auditTimeMs(entry)?.let { timeMs ->
                                com.prism.githubclient.core.TimeFmt.format(timeMs, withTime = true)
                            },
                        )
                    },
                ))
            }
            inner
        }
    }
    col.addView(primaryButton("查询") { load() })
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 组织互动限制

/** 组织互动限制：当前状态 + 设置/解除。需管理员。 */
fun MainActivity.orgInteractionLimitView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "组织互动限制", "@$org"))
    col.addView(orgNote("限制谁能在组织仓库评论、开 Issue/PR。需要组织管理员权限。"))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val cur = api.orgInteractionLimit(org)
            groupedSection(p, "当前状态", R.drawable.ic_health, listOf(
                orgInfoRow(
                    if (cur == null) "当前无互动限制"
                    else "当前限制：${OrgLogic.interactionLimitLabel(cur.str("limit"))}",
                    if (cur == null) null
                    else "到期 ${relativeTime(cur.str("expires_at"), withTime = true)}",
                ),
            ))
        }
    }
    load()
    val (limitBtn, limitValue) = orgCycle(
        "限制范围",
        OrgLogic.interactionLimits.map { it to OrgLogic.interactionLimitLabel(it) },
        "existing_users",
    )
    val (expiryBtn, expiryValue) = orgCycle(
        "持续时间",
        OrgLogic.interactionExpiries.map { it to OrgLogic.interactionExpiryLabel(it) },
        "one_week",
    )
    col.addView(groupedSection(p, "设置限制", R.drawable.ic_health, listOf(
        limitBtn, expiryBtn,
    )))
    col.addView(primaryButton("设置互动限制") {
        runBg(status, "设置中…", {
            api.setOrgInteractionLimit(org, limitValue(), expiryValue())
            "互动限制已设置"
        }) { load() }
    })
    col.addView(outlineButton(p, "解除互动限制") {
        confirm("解除互动限制", "解除后所有人可在组织仓库正常评论与开 Issue/PR。", "解除") {
            runBg(status, "解除中…", {
                api.removeOrgInteractionLimit(org)
                "互动限制已解除"
            }) { load() }
        }
    })
    col.addView(orgStatusRow(status))
    return scroll
}
