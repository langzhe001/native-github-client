package com.prism.githubclient.core

/**
 * Actions 长尾纯逻辑（v0.18.0）：工作流文件路径/YAML 校验、权限细项枚举、
 * 缓存上限、repository_dispatch 校验、ID/模式列表解析、用量与时长摘要。
 * 不碰网络与 Android，单测直接覆盖。
 *
 * 纪律：runner 注册/移除 token 不经此层加工、不落盘；日志内容不进此层。
 */
object ActionsTailLogic {

    // ---- 工作流文件 ----

    private val workflowFileName = Regex("[A-Za-z0-9][A-Za-z0-9._-]*\\.(yml|yaml)")

    /**
     * 规范化工作流文件路径：接受裸文件名或完整 .github/workflows/ 路径，
     * 只允许该目录直下单个 .yml/.yaml 文件（子目录工作流 GitHub 不识别）。
     * 非法返回 null。
     */
    fun normalizeWorkflowPath(raw: String): String? {
        val s = raw.trim().trimStart('/')
        val name = when {
            s.startsWith(".github/workflows/") -> s.removePrefix(".github/workflows/")
            '/' !in s -> s
            else -> return null
        }
        if (name.contains('/') || name.contains('\\')) return null
        if (!workflowFileName.matches(name)) return null
        if (name.contains("..")) return null
        return ".github/workflows/$name"
    }

    fun isWorkflowPath(path: String): Boolean = normalizeWorkflowPath(path) == path.trim()

    /**
     * 工作流 YAML 轻量校验（不做完整 YAML 解析）：非空、无 Tab 缩进、
     * 顶层含 on 触发与 jobs。返回错误说明，null 表示通过。
     * 注意 YAML 1.1 里裸 on 会被部分解析器读成布尔 true，GitHub 两种写法都接受。
     */
    fun validateWorkflowYaml(text: String): String? {
        if (text.isBlank()) return "工作流内容为空"
        if (text.length > 512 * 1024) return "工作流文件过大（超过 512KB）"
        for ((i, line) in text.lines().withIndex()) {
            if (line.startsWith("\t") || line.startsWith(" \t")) {
                return "第 ${i + 1} 行用 Tab 缩进，YAML 必须用空格缩进"
            }
        }
        val topKeys = text.lines()
            .filter { it.isNotEmpty() && !it[0].isWhitespace() && !it.startsWith("#") }
            .map { it.substringBefore(':').trim().trim('"', '\'') }
        if ("jobs" !in topKeys) return "缺少顶层 jobs（没有要运行的 job）"
        if ("on" !in topKeys && "true" !in topKeys) {
            return "缺少顶层 on 触发条件（如 on: push / workflow_dispatch）"
        }
        return null
    }

    fun workflowTemplate(name: String): String {
        val safe = name.trim().ifBlank { "CI" }.replace("\n", " ")
        return """
            name: $safe
            on:
              workflow_dispatch:
            permissions:
              contents: read
            jobs:
              build:
                runs-on: ubuntu-latest
                steps:
                  - uses: actions/checkout@v4
                  - name: Hello
                    run: echo "hello"
        """.trimIndent() + "\n"
    }

    fun workflowStateLabel(state: String): String = when (state) {
        "active" -> "启用中 active"
        "disabled_manually" -> "已手动停用 disabled_manually"
        "disabled_inactivity" -> "因长期无活动停用 disabled_inactivity"
        "disabled_fork" -> "fork 仓库默认停用 disabled_fork"
        else -> state.ifBlank { "未知" }
    }

    // ---- 权限细项枚举（值 to 显示名，与官方 API 一致）----

    val allowedActionsOptions = listOf(
        "all" to "全部允许 all",
        "local_only" to "仅本仓 local_only",
        "selected" to "仅选定 selected（配合下方选定清单）",
    )

    val enabledRepositoriesOptions = listOf(
        "all" to "全部仓库 all",
        "none" to "全部禁用 none",
        "selected" to "仅选定仓库 selected",
    )

    /** 仓库外工作流访问本仓的级别（permissions/access）。 */
    val accessLevelOptions = listOf(
        "none" to "不允许 none",
        "user" to "同一用户 user",
        "organization" to "同一组织 organization",
        "enterprise" to "同一企业 enterprise",
    )

    /** fork PR 贡献者审批策略（公开仓）。 */
    val forkApprovalOptions = listOf(
        "first_time_contributors_new_to_github" to
            "仅 GitHub 新账号首次贡献需审批 first_time_contributors_new_to_github",
        "first_time_contributors" to "首次贡献者需审批 first_time_contributors",
        "all_external_contributors" to "全部外部贡献者需审批 all_external_contributors",
    )

    val runnerGroupVisibilityOptions = listOf(
        "all" to "全部仓库 all",
        "selected" to "仅选定仓库 selected",
    )

    fun labelOf(options: List<Pair<String, String>>, value: String?): String =
        options.firstOrNull { it.first == value }?.second ?: (value ?: "未知")

    // ---- 数值校验 ----

    /** 产物与日志保留天数：官方上限随套餐不同（公开仓最高 90），此处只挡明显非法。 */
    fun validateRetentionDays(days: Long): String? = when {
        days < 1 -> "保留天数至少 1 天"
        days > 400 -> "保留天数不能超过 400 天"
        else -> null
    }

    fun validateCacheSizeGb(gb: Long): String? = when {
        gb < 1 -> "缓存上限至少 1 GB"
        gb > 10_000 -> "缓存上限不能超过 10000 GB"
        else -> null
    }

    fun validateCacheRetentionDays(days: Long): String? = when {
        days < 1 -> "缓存保留至少 1 天"
        days > 365 -> "缓存保留不能超过 365 天"
        else -> null
    }

    // ---- 列表解析 ----

    /** 解析 ID 列表（逗号/空格/换行分隔）。空输入返回空表；含非法项返回 null。 */
    fun parseIdList(text: String): List<Long>? {
        val parts = text.split(',', ' ', '\n', '\t', ';')
            .map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Long>()
        for (part in parts) {
            val v = part.toLongOrNull() ?: return null
            if (v <= 0) return null
            if (v !in out) out.add(v)
        }
        return out
    }

    /**
     * 解析 selected-actions 模式清单（每行一个，如 actions 通配、owner/repo@通配）。
     * 空行跳过、去重；含空白字符的行整批拒绝（返回 null）。
     */
    fun parsePatterns(text: String): List<String>? {
        val out = mutableListOf<String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.any { it.isWhitespace() }) return null
            if (line !in out) out.add(line)
        }
        return out
    }

    fun selectedActionsPayload(
        githubOwnedAllowed: Boolean, verifiedAllowed: Boolean, patterns: List<String>,
    ): Json.Obj = Json.objOf(
        "github_owned_allowed" to githubOwnedAllowed,
        "verified_allowed" to verifiedAllowed,
        "patterns_allowed" to patterns,
    )

    // ---- repository_dispatch ----

    fun validateEventType(eventType: String): String? = when {
        eventType.isBlank() -> "event_type 不能为空"
        eventType.trim().length > 100 -> "event_type 不能超过 100 个字符"
        else -> null
    }

    /**
     * 解析 client_payload：空输入返回 null（不传该字段）；
     * 必须是 JSON 对象且顶层属性不超过 10 个（官方上限）。非法抛 IllegalArgumentException。
     */
    fun parseClientPayload(text: String): Json.Obj? {
        val s = text.trim()
        if (s.isEmpty()) return null
        val parsed = try {
            Json.parse(s)
        } catch (e: Exception) {
            throw IllegalArgumentException("client_payload 不是合法 JSON：${e.message}")
        }
        val obj = parsed as? Json.Obj
            ?: throw IllegalArgumentException("client_payload 必须是 JSON 对象")
        if (obj.map.size > 10) {
            throw IllegalArgumentException("client_payload 顶层属性不能超过 10 个")
        }
        return obj
    }

    // ---- 运行/尝试 ----

    /** 当前尝试号为 current 时可查看的尝试号列表（1..current）。 */
    fun attemptNumbers(current: Long): List<Long> =
        if (current < 1) listOf(1) else (1..current).toList()

    fun isWaitingStatus(status: String, conclusion: String?): Boolean =
        status == "waiting" || conclusion == "action_required"

    // ---- 摘要格式化 ----

    fun fmtBytes(bytes: Long): String = when {
        bytes < 0 -> "未知"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
        else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    }

    fun fmtDurationMs(ms: Long): String = when {
        ms < 0 -> "未知"
        ms < 1000 -> "$ms 毫秒"
        ms < 60_000 -> "%.1f 秒".format(ms / 1000.0)
        ms < 3_600_000 -> "${ms / 60_000} 分 ${(ms % 60_000) / 1000} 秒"
        else -> "${ms / 3_600_000} 小时 ${(ms % 3_600_000) / 60_000} 分"
    }

    /**
     * 运行/工作流 timing 响应摘要：run_duration_ms + 各平台 billable total_ms。
     * 只取数值字段，不回显 job 明细里的其他内容。
     */
    fun timingLines(obj: Json.Obj): List<String> {
        val lines = mutableListOf<String>()
        obj.long("run_duration_ms")?.let { lines.add("运行时长：${fmtDurationMs(it)}") }
        val billable = obj.obj("billable")
        if (billable != null) {
            for ((platform, v) in billable.map) {
                val total = (v as? Json.Obj)?.long("total_ms") ?: continue
                lines.add("计费时长 $platform：${fmtDurationMs(total)}")
            }
        }
        if (lines.isEmpty()) lines.add("暂无用量数据（运行可能尚未完成计费统计）")
        return lines
    }

    /** 组织 Actions 账单用量摘要（settings/billing/actions）。 */
    fun billingActionsLines(obj: Json.Obj): List<String> {
        val lines = mutableListOf<String>()
        obj.long("total_minutes_used")?.let { lines.add("本周期已用分钟：$it") }
        obj.long("included_minutes")?.let { lines.add("套餐包含分钟：$it") }
        obj.long("total_paid_minutes_used")?.let { lines.add("付费分钟：$it") }
        val breakdown = obj.obj("minutes_used_breakdown")
        if (breakdown != null) {
            for ((platform, v) in breakdown.map) {
                val minutes = (v as? Json.Num)?.longValue ?: continue
                if (minutes > 0) lines.add("$platform：$minutes 分钟")
            }
        }
        if (lines.isEmpty()) lines.add("暂无账单用量数据")
        return lines
    }

    /** 共享存储账单摘要（settings/billing/shared-storage）。 */
    fun billingStorageLines(obj: Json.Obj): List<String> {
        val lines = mutableListOf<String>()
        obj.long("days_left_in_billing_cycle")?.let { lines.add("本计费周期剩余天数：$it") }
        (obj["estimated_paid_storage_for_month"] as? Json.Num)?.let {
            lines.add("本月预计付费存储（GB）：${it.raw}")
        }
        (obj["estimated_storage_for_month"] as? Json.Num)?.let {
            lines.add("本月预计存储（GB）：${it.raw}")
        }
        if (lines.isEmpty()) lines.add("暂无共享存储用量数据")
        return lines
    }
}
