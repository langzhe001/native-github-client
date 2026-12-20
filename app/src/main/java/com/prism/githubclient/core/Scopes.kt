package com.prism.githubclient.core

/**
 * 登录权限（v0.22.0 大王裁决）：第三方客户端权限给够，设备码登录全量申请
 * 功能相关 scope，不再分档削减。登录页明示清单，授权页由大王本人确认。
 */
object Scopes {
    /** 全量 scope：仓库/工作流/删仓/组织/Projects/Gist/通知/用户/Packages/Codespaces/安全/审计/密钥。 */
    val FULL: List<String> = listOf(
        "repo", "workflow", "delete_repo",
        "admin:org", "read:org", "admin:org_hook",
        "project", "gist", "notifications", "user",
        "write:packages", "read:packages", "delete:packages",
        "codespace", "security_events", "read:audit_log",
        "admin:repo_hook", "admin:public_key", "admin:gpg_key", "admin:ssh_signing_key",
    )

    val FULL_STRING: String = FULL.joinToString(" ")

    /** 登录页明示的权限清单（中文说明 + scope 名）。 */
    val LABELS: List<Pair<String, String>> = listOf(
        "repo" to "仓库读写（文件/设置/Secrets/Actions/Releases）",
        "workflow" to "工作流文件增删改",
        "delete_repo" to "删除仓库",
        "admin:org" to "组织管理（成员/团队/设置）",
        "project" to "Projects 看板读写",
        "gist" to "Gist 读写",
        "notifications" to "通知读写",
        "user" to "用户资料/关注/邮箱/密钥",
        "write:packages" to "Packages 发布与删除",
        "codespace" to "Codespaces 管理",
        "security_events" to "安全告警处置",
        "read:audit_log" to "组织审计日志只读",
    )

    /** 是否权限不足类错误（GraphQL scope 报错 / REST 403 权限）。 */
    fun isScopeError(message: String?): Boolean {
        if (message.isNullOrBlank()) return false
        val m = message.lowercase()
        return "required scopes" in m || "insufficient_scopes" in m ||
            "not been granted" in m || "resource not accessible" in m
    }

    /** 从英文报错里提取缺的 scope 名（['read:project'] 形态），提取不到返回空。 */
    fun missingScopes(message: String?): List<String> {
        if (message.isNullOrBlank()) return emptyList()
        val seg = Regex("""following scopes:\s*\[([^\]]*)]""").find(message)?.groupValues?.get(1)
            ?: return emptyList()
        return Regex("""'([^']+)'""").findAll(seg).map { it.groupValues[1] }.toList()
    }

    /** 权限不足中文友好提示，引导重新登录授权，不甩英文原文。 */
    fun friendlyScopeError(message: String?): String {
        val missing = missingScopes(message)
        val what = if (missing.isNotEmpty()) "缺少权限 ${missing.joinToString("、")}。" else ""
        return "当前登录权限不足，${what}请重新登录一次授权全量权限后重试（旧登录不会自动升级权限）。"
    }
}
