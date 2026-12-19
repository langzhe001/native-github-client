package com.prism.githubclient.core

/**
 * 长尾第 5 批（v0.20.0）纯逻辑：Codespaces 状态文案、Secrets 可见性校验、
 * ref 名校验、安全公告表单、自动合并方式、限流摘要、模板名校验。
 * 全部无 Android 依赖，可 JVM 单测。
 */
object FinalTailLogic {

    // ---- Codespaces ----

    /** Codespace 状态文案；未知状态原样回显，不猜。 */
    fun codespaceStateLabel(state: String?): String = when (state) {
        "Available" -> "可用（运行中）"
        "Shutdown" -> "已停止"
        "Provisioning" -> "创建中"
        "Queued" -> "排队中"
        "Starting" -> "启动中"
        "ShuttingDown" -> "停止中"
        "Deleting" -> "删除中"
        "Deleted" -> "已删除"
        "Failed" -> "失败"
        "Moved" -> "已迁移"
        "Unknown" -> "未知"
        "Awaiting" -> "等待中"
        "Updating" -> "更新中"
        "Rebuilding" -> "重建中"
        "Exporting" -> "导出中"
        null, "" -> "未知"
        else -> state
    }

    fun codespaceCanStart(state: String?): Boolean = state == "Shutdown"
    fun codespaceCanStop(state: String?): Boolean = state == "Available"

    /** 创建 Codespace 表单校验；合法返回 null。 */
    fun validateCodespaceCreate(
        ref: String?, idleTimeoutMinutes: Int?, retentionPeriodMinutes: Int?,
    ): String? {
        if (idleTimeoutMinutes != null && idleTimeoutMinutes !in 5..240) {
            return "空闲超时须在 5..240 分钟之间"
        }
        if (retentionPeriodMinutes != null && retentionPeriodMinutes !in 0..43200) {
            return "保留期须在 0..43200 分钟之间"
        }
        if (ref != null && ref.isNotBlank() && ref.any { it.isWhitespace() }) {
            return "分支/ref 不能含空白"
        }
        return null
    }

    // ---- Secrets 可见性（组织级 Codespaces/Dependabot Secrets）----

    /**
     * 组织级 Secret 可见性校验：all/private/selected；
     * selected 时必须给可见仓 ID 列表。合法返回 null。
     */
    fun validateSecretVisibility(visibility: String, selectedRepoIds: List<Long>): String? {
        if (visibility !in listOf("all", "private", "selected")) {
            return "visibility 须为 all/private/selected"
        }
        if (visibility == "selected" && selectedRepoIds.isEmpty()) {
            return "visibility=selected 时必须填写可见仓库 ID"
        }
        if (selectedRepoIds.any { it <= 0 }) return "仓库 ID 须为正数"
        return null
    }

    /** 逗号/空白分隔的仓库 ID 列表解析；非法项返回 null。 */
    fun parseRepoIds(text: String): List<Long>? {
        val parts = text.split(',', ' ', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Long>()
        for (p in parts) {
            val v = p.toLongOrNull() ?: return null
            if (v <= 0) return null
            out.add(v)
        }
        return out
    }

    // ---- Git ref ----

    /**
     * 通用 ref 名校验（PATCH/DELETE /git/refs/{ref} 的 ref 段，
     * 如 heads/feature-x、tags/v1.0）。拒绝空、空白、..、开头/结尾斜杠。
     */
    fun validateRefName(ref: String): String? {
        val r = ref.trim()
        if (r.isEmpty()) return "ref 不能为空"
        if (r.startsWith("/") || r.endsWith("/")) return "ref 不能以 / 开头或结尾"
        if (r.contains("..")) return "ref 不能含 .."
        if (r.any { it.isWhitespace() || it in "~^:?*[\\" }) return "ref 含非法字符"
        if (r.endsWith(".lock")) return "ref 不能以 .lock 结尾"
        return null
    }

    /** sha 形态校验（40 位十六进制，或短 sha 至少 7 位）。 */
    fun validateSha(sha: String): String? {
        val s = sha.trim()
        if (s.length !in 7..64) return "sha 长度须在 7..64 之间"
        if (!s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            return "sha 只能含十六进制字符"
        }
        return null
    }

    // ---- 安全公告新建/更新 ----

    data class AdvisoryForm(
        val summary: String,
        val description: String,
        val severity: String, // low/medium/high/critical
        val cveId: String? = null,
        val ghsaId: String? = null,
        val packageEcosystem: String? = null,
        val packageName: String? = null,
        val vulnerableVersionRange: String? = null,
        val patchedVersions: String? = null,
        val cwes: List<String> = emptyList(),
        val credits: List<String> = emptyList(),
    )

    fun validateAdvisory(form: AdvisoryForm): String? {
        if (form.summary.isBlank()) return "公告标题（summary）不能为空"
        if (form.description.isBlank()) return "公告描述（description）不能为空"
        if (form.severity !in listOf("low", "medium", "high", "critical")) {
            return "severity 须为 low/medium/high/critical"
        }
        val eco = form.packageEcosystem?.takeIf { it.isNotBlank() }
        val pkg = form.packageName?.takeIf { it.isNotBlank() }
        if ((eco == null) != (pkg == null)) {
            return "受影响包生态与包名须同时填写或同时留空"
        }
        if (eco != null && eco !in ADVISORY_ECOSYSTEMS) {
            return "未知生态：$eco（可选 ${ADVISORY_ECOSYSTEMS.joinToString("/")}）"
        }
        for (cwe in form.cwes) {
            if (!Regex("""(?i)CWE-\d+""").matches(cwe.trim())) {
                return "CWE 格式应为 CWE-数字：$cwe"
            }
        }
        return null
    }

    val ADVISORY_ECOSYSTEMS = listOf(
        "composer", "erlang", "go", "maven", "npm", "nuget", "pip", "pub",
        "rubygems", "rust", "other",
    )

    /** 安全公告请求体（新建 POST 与更新 PATCH 共用字段集）。 */
    fun advisoryPayload(form: AdvisoryForm): Json.Obj {
        val vuln = if (!form.packageEcosystem.isNullOrBlank() &&
            !form.packageName.isNullOrBlank()
        ) {
            listOf(
                Json.objOf(
                    "package" to Json.objOf(
                        "ecosystem" to form.packageEcosystem.trim(),
                        "name" to form.packageName.trim(),
                    ),
                    "vulnerable_version_range" to
                        form.vulnerableVersionRange?.takeIf { it.isNotBlank() },
                    "patched_versions" to form.patchedVersions?.takeIf { it.isNotBlank() },
                )
            )
        } else {
            null
        }
        return Json.objOf(
            "summary" to form.summary.trim(),
            "description" to form.description.trim(),
            "severity" to form.severity,
            "cve_id" to form.cveId?.takeIf { it.isNotBlank() },
            "ghsa_id" to form.ghsaId?.takeIf { it.isNotBlank() },
            "vulnerabilities" to vuln,
            "cwe_ids" to form.cwes.map { it.trim().uppercase() }.takeIf { it.isNotEmpty() },
            "credits" to form.credits.filter { it.isNotBlank() }
                .map { Json.objOf("login" to it.trim(), "type" to "reporter") }
                .takeIf { it.isNotEmpty() },
        )
    }

    // ---- PR 自动合并 ----

    /** GraphQL MergePullRequestMethod 枚举校验。 */
    fun validateAutoMergeMethod(method: String): String? =
        if (method in listOf("MERGE", "SQUASH", "REBASE")) null
        else "合并方式须为 MERGE/SQUASH/REBASE"

    // ---- 限流 ----

    data class RateBucket(
        val name: String,
        val limit: Long,
        val remaining: Long,
        val used: Long,
        val resetEpochSec: Long,
    )

    /** /rate_limit 响应解析为各桶列表（core/search/graphql 等）。 */
    fun parseRateLimit(root: Json.Obj): List<RateBucket> {
        val resources = root.obj("resources") ?: return emptyList()
        return resources.map.entries.mapNotNull { (name, v) ->
            val o = v as? Json.Obj ?: return@mapNotNull null
            RateBucket(
                name = name,
                limit = o.long("limit") ?: 0,
                remaining = o.long("remaining") ?: 0,
                used = o.long("used") ?: 0,
                resetEpochSec = o.long("reset") ?: 0,
            )
        }.sortedBy { it.name }
    }

    /** 剩余额度百分比文案；limit=0 时不算百分比。 */
    fun ratePercentLabel(bucket: RateBucket): String =
        if (bucket.limit <= 0) "上限未知"
        else "剩余 ${bucket.remaining}/${bucket.limit}（${bucket.remaining * 100 / bucket.limit}%）"

    // ---- 模板 / 企业 ----

    /** gitignore/license 模板名校验：只许字母数字与 . _ - +。 */
    fun validateTemplateName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "模板名不能为空"
        if (n.length > 100) return "模板名过长"
        if (!n.all { it.isLetterOrDigit() || it in "._-+" }) {
            return "模板名只能含字母、数字与 . _ - +"
        }
        return null
    }

    /** 企业 slug 校验：小写字母数字与连字符。 */
    fun validateEnterpriseSlug(slug: String): String? {
        val s = slug.trim()
        if (s.isEmpty()) return "企业 slug 不能为空"
        if (!Regex("""[a-z0-9](?:[a-z0-9-]*[a-z0-9])?""").matches(s)) {
            return "企业 slug 只能含小写字母、数字与连字符，且不以连字符开头/结尾"
        }
        return null
    }

    /** Markdown 渲染模式：gfm（带仓库上下文）/ raw（纯文本）。 */
    fun validateMarkdownMode(mode: String): String? =
        if (mode in listOf("gfm", "raw")) null else "mode 须为 gfm/raw"

    /** Issue 关系目标编号解析：逗号分隔正整数；非法返回 null。 */
    fun parseIssueNumbers(text: String): List<Long>? {
        val parts = text.split(',', ' ', '\n', ';', '#')
            .map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Long>()
        for (p in parts) {
            val v = p.toLongOrNull() ?: return null
            if (v <= 0) return null
            out.add(v)
        }
        return out
    }
}
