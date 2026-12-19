package com.prism.githubclient.core

/**
 * 组织域纯逻辑（v0.16.0 长尾补齐）：设置差分 payload、名称校验、
 * 可见性/权限/角色标签、可见仓 ID 解析、审计日志摘要。
 * 不碰网络与 Android，单测直接覆盖。
 */
object OrgLogic {

    // ---- 组织设置编辑 ----

    /** 设置表单值；null 表示该项未纳入表单（不发送）。 */
    data class SettingsForm(
        val name: String? = null,
        val description: String? = null,
        val company: String? = null,
        val location: String? = null,
        val email: String? = null,
        val twitterUsername: String? = null,
        val billingEmail: String? = null,
        val hasOrganizationProjects: Boolean? = null,
        val hasRepositoryProjects: Boolean? = null,
        val membersCanCreateRepositories: Boolean? = null,
        val membersCanCreatePublicRepositories: Boolean? = null,
        val membersCanCreatePrivateRepositories: Boolean? = null,
        val membersCanForkPrivateRepositories: Boolean? = null,
        val membersCanCreatePages: Boolean? = null,
        val membersCanCreatePublicPages: Boolean? = null,
        val membersCanCreatePrivatePages: Boolean? = null,
        val webCommitSignoffRequired: Boolean? = null,
        val defaultRepositoryPermission: String? = null,
        val membersAllowedRepositoryCreationType: String? = null,
    )

    val defaultRepoPermissions = listOf("read", "write", "admin", "none")
    val allowedCreationTypes = listOf("all", "private", "none")

    fun defaultRepoPermissionLabel(v: String?): String = when (v) {
        "read" -> "只读 read"
        "write" -> "写入 write"
        "admin" -> "管理员 admin"
        "none" -> "无 none"
        else -> v ?: "未知"
    }

    fun allowedCreationLabel(v: String?): String = when (v) {
        "all" -> "全部类型 all"
        "private" -> "仅私有 private"
        "none" -> "不允许 none"
        else -> v ?: "未知"
    }

    /**
     * 与原始组织对象差分，只发送改动字段（PATCH /orgs/{org}）。
     * 文本字段 trim 后与原值（null 按空串）比较；空串表示清空该字段，照发。
     * 返回空 Obj 表示无改动，调用方应提示而不是发请求。
     */
    fun settingsPatch(original: Json.Obj, form: SettingsForm): Json.Obj {
        val pairs = mutableListOf<Pair<String, Any?>>()
        fun text(key: String, value: String?) {
            if (value == null) return
            val v = value.trim()
            if (v != (original.str(key) ?: "")) pairs += key to v
        }
        fun bool(key: String, value: Boolean?) {
            if (value == null) return
            if (value != original.bool(key)) pairs += key to value
        }
        text("name", form.name)
        text("description", form.description)
        text("company", form.company)
        text("location", form.location)
        text("email", form.email)
        text("twitter_username", form.twitterUsername)
        text("billing_email", form.billingEmail)
        bool("has_organization_projects", form.hasOrganizationProjects)
        bool("has_repository_projects", form.hasRepositoryProjects)
        bool("members_can_create_repositories", form.membersCanCreateRepositories)
        bool("members_can_create_public_repositories", form.membersCanCreatePublicRepositories)
        bool("members_can_create_private_repositories", form.membersCanCreatePrivateRepositories)
        bool("members_can_fork_private_repositories", form.membersCanForkPrivateRepositories)
        bool("members_can_create_pages", form.membersCanCreatePages)
        bool("members_can_create_public_pages", form.membersCanCreatePublicPages)
        bool("members_can_create_private_pages", form.membersCanCreatePrivatePages)
        bool("web_commit_signoff_required", form.webCommitSignoffRequired)
        form.defaultRepositoryPermission?.let {
            require(it in defaultRepoPermissions) { "默认仓库权限取值非法：$it" }
            if (it != original.str("default_repository_permission")) {
                pairs += "default_repository_permission" to it
            }
        }
        form.membersAllowedRepositoryCreationType?.let {
            require(it in allowedCreationTypes) { "成员建仓类型取值非法：$it" }
            if (it != original.str("members_allowed_repository_creation_type")) {
                pairs += "members_allowed_repository_creation_type" to it
            }
        }
        return Json.objOf(*pairs.toTypedArray())
    }

    // ---- 名称校验 ----

    /** 仓库名校验（GitHub 规则子集）。合法返回 null。 */
    fun validateRepoName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "仓库名不能为空"
        if (n.length > 100) return "仓库名不能超过 100 个字符"
        if (n == "." || n == "..") return "仓库名不能是 . 或 .."
        if (n.endsWith(".git", ignoreCase = true)) return "仓库名不能以 .git 结尾"
        val bad = n.firstOrNull {
            !(it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_' || it == '.')
        }
        if (bad != null) return "仓库名只能包含字母、数字、-、_、.（非法字符：$bad）"
        return null
    }

    /** 团队名校验。合法返回 null。 */
    fun validateTeamName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "团队名不能为空"
        if (n.length > 100) return "团队名不能超过 100 个字符"
        return null
    }

    /** 用户名校验（成员/封锁/公开成员操作）。合法返回 null。 */
    fun validateUsername(name: String): String? {
        val n = name.trim().removePrefix("@")
        if (n.isEmpty()) return "用户名不能为空"
        if (n.length > 39) return "用户名不能超过 39 个字符"
        if (n.startsWith("-") || n.endsWith("-") || n.contains("--")) {
            return "用户名不能以连字符开头/结尾或含连续连字符"
        }
        val bad = n.firstOrNull { !(it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-') }
        if (bad != null) return "用户名只能包含字母、数字和连字符（非法字符：$bad）"
        return null
    }

    // ---- 角色 / 权限 / 可见性标签 ----

    fun orgRoleLabel(role: String?): String = when (role) {
        "admin" -> "管理员 admin"
        "member" -> "成员 member"
        "billing_manager" -> "账单管理 billing_manager"
        "direct_member" -> "成员 direct_member"
        else -> role ?: "未知"
    }

    fun teamRoleLabel(role: String?): String = when (role) {
        "member" -> "成员 member"
        "maintainer" -> "维护者 maintainer"
        else -> role ?: "未知"
    }

    val teamRepoPermissions = listOf("pull", "triage", "push", "maintain", "admin")

    fun teamRepoPermissionLabel(v: String?): String = when (v) {
        "pull" -> "只读 pull"
        "triage" -> "分诊 triage"
        "push" -> "写入 push"
        "maintain" -> "维护 maintain"
        "admin" -> "管理员 admin"
        else -> v ?: "未知"
    }

    /** 团队仓库对象 permissions 字段归纳为最高权限档；无权限字段返回 null。 */
    fun highestTeamPermission(perms: Json.Obj?): String? {
        if (perms == null) return null
        return teamRepoPermissions.asReversed().firstOrNull { perms.bool(it) == true }
    }

    val secretVisibilities = listOf("all", "private", "selected")

    fun visibilityLabel(v: String?): String = when (v) {
        "all" -> "全部仓库 all"
        "private" -> "仅私有仓库 private"
        "selected" -> "选定仓库 selected"
        else -> v ?: "未知"
    }

    fun repoVisibilityLabel(v: String?): String = when (v) {
        "public" -> "公开 public"
        "private" -> "私有 private"
        "internal" -> "内部 internal（企业组织）"
        else -> v ?: "未知"
    }

    /**
     * 解析可见仓 ID 输入（逗号/空格/换行分隔）。返回 ID 列表（去重保序）；
     * 含非法 token 时抛 IllegalArgumentException 并指明。
     */
    fun parseRepoIds(text: String): List<Long> {
        val tokens = text.split(',', ' ', '\n', '\t', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Long>()
        for (t in tokens) {
            val id = t.toLongOrNull()?.takeIf { it > 0 }
                ?: throw IllegalArgumentException("仓库 ID 非法：$t（须为正整数）")
            if (id !in out) out += id
        }
        return out
    }

    /** 组织 Secret/Variable 可见性校验。合法返回 null。 */
    fun validateVisibility(visibility: String, selectedIds: List<Long>): String? {
        if (visibility !in secretVisibilities) return "可见性取值非法：$visibility"
        if (visibility == "selected" && selectedIds.isEmpty()) {
            return "可见性为 selected 时至少选一个仓库（填仓库 ID）"
        }
        if (visibility != "selected" && selectedIds.isNotEmpty()) {
            return "可见性不是 selected 时不应填选定仓库 ID"
        }
        return null
    }

    // ---- 互动限制 ----

    val interactionLimits = listOf("existing_users", "contributors_only", "collaborators_only")
    val interactionExpiries = listOf("one_day", "three_days", "one_week", "one_month", "six_months")

    fun interactionLimitLabel(v: String?): String = when (v) {
        "existing_users" -> "仅已有用户（注册满 24 小时）"
        "contributors_only" -> "仅贡献者"
        "collaborators_only" -> "仅协作者"
        else -> v ?: "未知"
    }

    fun interactionExpiryLabel(v: String?): String = when (v) {
        "one_day" -> "1 天"
        "three_days" -> "3 天"
        "one_week" -> "1 周"
        "one_month" -> "1 个月"
        "six_months" -> "6 个月"
        else -> v ?: "未知"
    }

    // ---- 审计日志 ----

    /** 审计条目一行摘要：动作 + 操作者 + 目标（仓库/团队/用户，缺省省略）。 */
    fun auditSummary(entry: Json.Obj): String {
        val action = entry.str("action") ?: "未知动作"
        val actor = entry.str("actor")?.takeIf { it.isNotBlank() }
        val target = listOfNotNull(
            entry.str("repo")?.takeIf { it.isNotBlank() },
            entry.str("team")?.takeIf { it.isNotBlank() }?.let { "团队 $it" },
            entry.str("user")?.takeIf { it.isNotBlank() }?.let { "@$it" },
        ).firstOrNull()
        return listOfNotNull(action, actor?.let { "@$it" }, target).joinToString("  ·  ")
    }

    /** 审计时间戳：优先 @timestamp（毫秒数），其次 created_at。 */
    fun auditTimeMs(entry: Json.Obj): Long? =
        entry.long("@timestamp") ?: entry.str("created_at")?.let { TimeFmt.parseIso(it) }
}
