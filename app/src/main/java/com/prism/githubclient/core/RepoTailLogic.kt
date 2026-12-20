package com.prism.githubclient.core

import java.util.Base64

/**
 * 仓库长尾纯逻辑（v0.17.0）：安全告警处置、Dependabot 配置校验、
 * 规则集表单组装、流量/统计汇总、Check/注解摘要、Autolink 校验、
 * 环境评审人/分支策略表单、合并校验、Webhook 投递摘要、安全公告摘要、
 * blob 解码、Release 附件改名校验。不碰网络与 Android，单测直接覆盖。
 *
 * 纪律：密钥扫描告警只用类型/状态字段，绝不取 secret 原值；
 * Webhook 投递只用列表摘要字段，不取 payload/headers。
 */
object RepoTailLogic {

    // ---- 安全告警处置 ----

    enum class AlertKind { DEPENDABOT, CODE_SCANNING, SECRET_SCANNING }

    fun alertKindLabel(kind: AlertKind): String = when (kind) {
        AlertKind.DEPENDABOT -> "Dependabot"
        AlertKind.CODE_SCANNING -> "代码扫描"
        AlertKind.SECRET_SCANNING -> "密钥扫描"
    }

    /** 关闭/解决时可选原因（值 to 显示名），与官方 API 枚举一致。 */
    fun dismissReasons(kind: AlertKind): List<Pair<String, String>> = when (kind) {
        AlertKind.DEPENDABOT -> listOf(
            "fix_started" to "已开始修复 fix_started",
            "inaccurate" to "不准确 inaccurate",
            "no_bandwidth" to "暂无人力 no_bandwidth",
            "not_used" to "未使用该依赖 not_used",
            "tolerable_risk" to "可容忍风险 tolerable_risk",
        )
        AlertKind.CODE_SCANNING -> listOf(
            "false positive" to "误报 false positive",
            "won't fix" to "不修复 won't fix",
            "used in tests" to "仅测试使用 used in tests",
        )
        AlertKind.SECRET_SCANNING -> listOf(
            "false_positive" to "误报 false_positive",
            "wont_fix" to "不处理 wont_fix",
            "revoked" to "密钥已吊销 revoked",
            "pattern_edited" to "模式已修改 pattern_edited",
            "pattern_deleted" to "模式已删除 pattern_deleted",
        )
    }

    /**
     * 告警处置 PATCH payload。
     * [dismiss]=true 关闭/解决（必须带合法 reason），false 重开。
     * 三类接口字段名不同：Dependabot 用 dismissed_reason/dismissed_comment；
     * 代码扫描同名但枚举不同；密钥扫描用 resolution/resolution_comment，
     * 状态值是 resolved/open（另两类是 dismissed/open）。
     */
    fun alertPatch(kind: AlertKind, dismiss: Boolean, reason: String?, comment: String?): Json.Obj {
        val note = comment?.trim()?.takeIf { it.isNotEmpty() }
        if (!dismiss) {
            return Json.objOf("state" to "open")
        }
        val r = reason?.trim().orEmpty()
        require(dismissReasons(kind).any { it.first == r }) {
            "关闭${alertKindLabel(kind)}告警必须选择合法原因"
        }
        return when (kind) {
            AlertKind.SECRET_SCANNING -> Json.objOf(
                "state" to "resolved",
                "resolution" to r,
                "resolution_comment" to note,
            )
            else -> Json.objOf(
                "state" to "dismissed",
                "dismissed_reason" to r,
                "dismissed_comment" to note,
            )
        }
    }

    fun alertStateLabel(state: String?): String = when (state) {
        "open" -> "打开 open"
        "dismissed" -> "已关闭 dismissed"
        "fixed" -> "已修复 fixed"
        "auto_dismissed" -> "自动关闭 auto_dismissed"
        "resolved" -> "已解决 resolved"
        else -> state ?: "未知"
    }

    // ---- Dependabot 配置（.github/dependabot.yml）----

    val dependabotEcosystems = listOf(
        "github-actions", "npm", "gradle", "maven", "pip", "cargo", "gomod",
        "docker", "bundler", "composer", "nuget", "pub", "swift", "terraform",
    )
    val dependabotIntervals = listOf("daily", "weekly", "monthly")

    fun dependabotTemplate(ecosystem: String, directory: String, interval: String): String {
        require(ecosystem in dependabotEcosystems) { "不支持的生态：$ecosystem" }
        require(interval in dependabotIntervals) { "更新间隔须为 daily/weekly/monthly" }
        val dir = directory.trim().ifEmpty { "/" }
        require(dir.startsWith("/") && !dir.contains('\n')) { "目录须以 / 开头，如 / 或 /app" }
        return """
            |version: 2
            |updates:
            |  - package-ecosystem: "$ecosystem"
            |    directory: "$dir"
            |    schedule:
            |      interval: "$interval"
            |""".trimMargin()
    }

    /** 轻量结构校验（非完整 YAML 解析）：返回错误说明，null 表示通过。 */
    fun validateDependabotYaml(text: String): String? {
        if (text.isBlank()) return "配置不能为空"
        if (text.contains('\t')) return "YAML 不能用 Tab 缩进，请改为空格"
        if (!Regex("""(?m)^version:\s*2\s*$""").containsMatchIn(text)) {
            return "缺少顶层 version: 2"
        }
        if (!Regex("""(?m)^updates:\s*$""").containsMatchIn(text)) {
            return "缺少顶层 updates: 列表"
        }
        for (key in listOf("package-ecosystem:", "directory:", "schedule:", "interval:")) {
            if (!text.contains(key)) return "每个更新项须包含 $key"
        }
        val eco = Regex("""package-ecosystem:\s*"?([\w-]+)"?""").find(text)?.groupValues?.get(1)
        if (eco != null && eco !in dependabotEcosystems) {
            return "package-ecosystem「$eco」不在常用清单内，请核对官方拼写"
        }
        val interval = Regex("""interval:\s*"?(\w+)"?""").find(text)?.groupValues?.get(1)
        if (interval != null && interval !in dependabotIntervals) {
            return "interval 须为 daily/weekly/monthly"
        }
        return null
    }

    // ---- 规则集 ----

    /** 可勾选的规则类型（branch 目标为主；tag 目标服务端只接受其中一部分）。 */
    val rulesetRuleTypes = listOf(
        "creation" to "禁止新建匹配引用 creation",
        "update" to "禁止更新匹配引用 update",
        "deletion" to "禁止删除 deletion",
        "non_fast_forward" to "禁止强推 non_fast_forward",
        "required_linear_history" to "要求线性历史 required_linear_history",
        "required_signatures" to "要求提交签名 required_signatures",
        "pull_request" to "必须走 PR 评审 pull_request",
        "required_status_checks" to "必须通过状态检查 required_status_checks",
        "branch_name_pattern" to "分支名模式 branch_name_pattern（企业）",
        "tag_name_pattern" to "标签名模式 tag_name_pattern（企业）",
        "commit_message_pattern" to "提交信息模式 commit_message_pattern（企业）",
        "commit_author_email_pattern" to "作者邮箱模式 commit_author_email_pattern（企业）",
        "committer_email_pattern" to "提交者邮箱模式 committer_email_pattern（企业）",
        "file_path_restriction" to "限制文件路径 file_path_restriction（push）",
        "max_file_path_length" to "文件路径最大长度 max_file_path_length（push）",
        "file_extension_restriction" to "限制文件扩展名 file_extension_restriction（push）",
        "max_file_size" to "文件最大体积 max_file_size（push）",
    )

    /** 模式类规则（共用下方 pattern 参数；官方限企业内仓库）。 */
    val patternRuleTypes = setOf(
        "branch_name_pattern", "tag_name_pattern", "commit_message_pattern",
        "commit_author_email_pattern", "committer_email_pattern",
    )

    /** push 目标专用规则。 */
    val pushRuleTypes = setOf(
        "file_path_restriction", "max_file_path_length",
        "file_extension_restriction", "max_file_size",
    )

    data class RulesetForm(
        val name: String = "",
        val target: String = "branch",
        val enforcement: String = "active",
        val includePatterns: List<String> = listOf("~DEFAULT_BRANCH"),
        val excludePatterns: List<String> = emptyList(),
        val rules: Set<String> = setOf("deletion", "non_fast_forward"),
        val requiredApprovals: Int = 1,
        val dismissStaleReviews: Boolean = false,
        val requireCodeOwnerReview: Boolean = false,
        val requireLastPushApproval: Boolean = false,
        val requireThreadResolution: Boolean = false,
        val strictStatusChecks: Boolean = false,
        val statusCheckContexts: List<String> = emptyList(),
        /** 每行 actorId:actorType:bypassMode，如 5:RepositoryRole:always。 */
        val bypassActorsText: String = "",
        /** 模式类规则共用参数（多条模式规则同参，UI 已明示）。 */
        val patternOperator: String = "starts_with",
        val patternText: String = "",
        val patternNegate: Boolean = false,
        val restrictedPathsText: String = "",
        val maxFilePathLength: Int = 255,
        val restrictedExtensionsText: String = "",
        val maxFileSizeMb: Int = 100,
    )

    fun parsePatterns(text: String): List<String> =
        text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    /** 解析 bypass actors 文本行；非法行抛 IllegalArgumentException 并指明行内容。 */
    fun parseBypassActors(text: String): List<Json.Obj> {
        val types = setOf("Integration", "OrganizationAdmin", "RepositoryRole", "Team", "DeployKey")
        val modes = setOf("always", "pull_request")
        return text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val parts = line.split(':').map { it.trim() }
            require(parts.size == 3) { "绕过行格式须为 actorId:actorType:bypassMode：$line" }
            val id = parts[0].toLongOrNull()
            require(id != null && id >= 0) { "actorId 须为非负整数：$line" }
            require(parts[1] in types) {
                "actorType 须为 Integration/OrganizationAdmin/RepositoryRole/Team/DeployKey：$line"
            }
            require(parts[2] in modes) { "bypassMode 须为 always/pull_request：$line" }
            Json.objOf(
                "actor_id" to id,
                "actor_type" to parts[1],
                "bypass_mode" to parts[2],
            )
        }
    }

    /** 组装 POST/PUT rulesets payload；校验失败抛 IllegalArgumentException。 */
    fun rulesetPayload(form: RulesetForm): Json.Obj {
        val name = form.name.trim()
        require(name.isNotEmpty()) { "规则集名称不能为空" }
        require(form.target in setOf("branch", "tag", "push")) {
            "目标须为 branch/tag/push"
        }
        require(form.enforcement in setOf("active", "evaluate", "disabled")) {
            "执行模式须为 active/evaluate/disabled"
        }
        val include = form.includePatterns.map { it.trim() }.filter { it.isNotEmpty() }
        require(form.target == "push" || include.isNotEmpty()) {
            "至少填一个包含模式，如 ~DEFAULT_BRANCH 或 refs/heads/main 或 ~ALL"
        }
        if (form.target == "push") {
            require(form.rules.all { it in pushRuleTypes }) {
                "push 目标只支持文件路径/长度/扩展名/体积四类规则"
            }
        } else {
            require(form.rules.none { it in pushRuleTypes }) {
                "文件类规则只适用于 push 目标，请把目标切到 push"
            }
        }
        require("branch_name_pattern" !in form.rules || form.target == "branch") {
            "branch_name_pattern 只适用于 branch 目标"
        }
        require("tag_name_pattern" !in form.rules || form.target == "tag") {
            "tag_name_pattern 只适用于 tag 目标"
        }
        val known = rulesetRuleTypes.map { it.first }.toSet()
        require(form.rules.all { it in known }) { "含不支持的规则类型" }
        require(form.rules.isNotEmpty()) { "至少勾选一条规则" }
        val rules = mutableListOf<Json>()
        for ((type, _) in rulesetRuleTypes) {
            if (type !in form.rules) continue
            when (type) {
                "pull_request" -> {
                    require(form.requiredApprovals in 0..10) { "所需批准数须在 0..10" }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "required_approving_review_count" to form.requiredApprovals,
                            "dismiss_stale_reviews_on_push" to form.dismissStaleReviews,
                            "require_code_owner_review" to form.requireCodeOwnerReview,
                            "require_last_push_approval" to form.requireLastPushApproval,
                            "required_review_thread_resolution" to form.requireThreadResolution,
                        ),
                    ))
                }
                "required_status_checks" -> {
                    val contexts = form.statusCheckContexts
                        .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    require(contexts.isNotEmpty()) {
                        "勾选状态检查时须填至少一个检查上下文名（与 CI job 名一致）"
                    }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "strict_required_status_checks_policy" to form.strictStatusChecks,
                            "required_status_checks" to contexts.map {
                                Json.objOf("context" to it)
                            },
                        ),
                    ))
                }
                in patternRuleTypes -> {
                    require(form.patternOperator in
                        setOf("starts_with", "ends_with", "contains", "regex")) {
                        "模式运算符须为 starts_with/ends_with/contains/regex"
                    }
                    require(form.patternText.isNotBlank()) {
                        "勾选模式类规则时须填模式文本 pattern"
                    }
                    if (form.patternOperator == "regex") {
                        try {
                            Regex(form.patternText)
                        } catch (_: Exception) {
                            throw IllegalArgumentException("模式正则非法：${form.patternText}")
                        }
                    }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "operator" to form.patternOperator,
                            "pattern" to form.patternText,
                            "negate" to form.patternNegate,
                        ),
                    ))
                }
                "file_path_restriction" -> {
                    val paths = parsePatterns(form.restrictedPathsText)
                    require(paths.isNotEmpty()) { "须填至少一个受限文件路径" }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "restricted_file_paths" to paths,
                        ),
                    ))
                }
                "max_file_path_length" -> {
                    require(form.maxFilePathLength in 1..1000) {
                        "文件路径最大长度须在 1..1000"
                    }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "max_file_path_length" to form.maxFilePathLength,
                        ),
                    ))
                }
                "file_extension_restriction" -> {
                    val exts = parsePatterns(form.restrictedExtensionsText)
                        .map { it.trimStart('.') }.filter { it.isNotEmpty() }
                    require(exts.isNotEmpty()) { "须填至少一个受限扩展名，如 exe, dll" }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "restricted_file_extensions" to exts,
                        ),
                    ))
                }
                "max_file_size" -> {
                    require(form.maxFileSizeMb in 1..100) {
                        "文件最大体积须在 1..100 MB"
                    }
                    rules.add(Json.objOf(
                        "type" to type,
                        "parameters" to Json.objOf(
                            "max_file_size" to form.maxFileSizeMb,
                        ),
                    ))
                }
                else -> rules.add(Json.objOf("type" to type))
            }
        }
        val payload = mutableListOf<Pair<String, Any?>>(
            "name" to name,
            "target" to form.target,
            "enforcement" to form.enforcement,
            "bypass_actors" to parseBypassActors(form.bypassActorsText),
            "rules" to rules,
        )
        if (form.target != "push") {
            payload.add("conditions" to Json.objOf(
                "ref_name" to Json.objOf(
                    "include" to include,
                    "exclude" to form.excludePatterns.map { it.trim() }
                        .filter { it.isNotEmpty() },
                ),
            ))
        }
        return Json.objOf(*payload.toTypedArray())
    }

    /** 从规则集详情对象回填表单（编辑用）；不认识的规则类型忽略并在 UI 提示。 */
    fun rulesetFormFrom(o: Json.Obj): RulesetForm {
        val refName = o.obj("conditions")?.obj("ref_name")
        fun strs(key: String): List<String> =
            refName?.arr(key)?.mapNotNull { (it as? Json.Str)?.value } ?: emptyList()
        val ruleObjs = o.arr("rules").mapNotNull { it as? Json.Obj }
        val types = ruleObjs.mapNotNull { it.str("type") }.toSet()
        val pr = ruleObjs.firstOrNull { it.str("type") == "pull_request" }?.obj("parameters")
        val sc = ruleObjs.firstOrNull { it.str("type") == "required_status_checks" }
            ?.obj("parameters")
        fun ruleParams(type: String): Json.Obj? =
            ruleObjs.firstOrNull { it.str("type") == type }?.obj("parameters")
        val patternParams = ruleObjs
            .firstOrNull { it.str("type") in patternRuleTypes }?.obj("parameters")
        val bypass = o.arr("bypass_actors").mapNotNull { it as? Json.Obj }.joinToString("\n") {
            "${it.long("actor_id") ?: 0}:${it.str("actor_type") ?: ""}:${it.str("bypass_mode") ?: "always"}"
        }
        return RulesetForm(
            name = o.str("name") ?: "",
            target = o.str("target")?.takeIf { it in setOf("branch", "tag", "push") } ?: "branch",
            enforcement = o.str("enforcement") ?: "active",
            includePatterns = strs("include").ifEmpty { listOf("~DEFAULT_BRANCH") },
            excludePatterns = strs("exclude"),
            rules = types.intersect(rulesetRuleTypes.map { it.first }.toSet()),
            requiredApprovals = (pr?.long("required_approving_review_count") ?: 1).toInt(),
            dismissStaleReviews = pr?.bool("dismiss_stale_reviews_on_push") ?: false,
            requireCodeOwnerReview = pr?.bool("require_code_owner_review") ?: false,
            requireLastPushApproval = pr?.bool("require_last_push_approval") ?: false,
            requireThreadResolution = pr?.bool("required_review_thread_resolution") ?: false,
            strictStatusChecks = sc?.bool("strict_required_status_checks_policy") ?: false,
            statusCheckContexts = sc?.arr("required_status_checks")
                ?.mapNotNull { (it as? Json.Obj)?.str("context") } ?: emptyList(),
            bypassActorsText = bypass,
            patternOperator = patternParams?.str("operator") ?: "starts_with",
            patternText = patternParams?.str("pattern") ?: "",
            patternNegate = patternParams?.bool("negate") ?: false,
            restrictedPathsText = ruleParams("file_path_restriction")
                ?.arr("restricted_file_paths")
                ?.mapNotNull { (it as? Json.Str)?.value }
                ?.joinToString(", ") ?: "",
            maxFilePathLength = (ruleParams("max_file_path_length")
                ?.long("max_file_path_length") ?: 255).toInt(),
            restrictedExtensionsText = ruleParams("file_extension_restriction")
                ?.arr("restricted_file_extensions")
                ?.mapNotNull { (it as? Json.Str)?.value }
                ?.joinToString(", ") ?: "",
            maxFileSizeMb = (ruleParams("max_file_size")
                ?.long("max_file_size") ?: 100).toInt(),
        )
    }

    /** 详情里本表单不支持的规则类型（保存会丢弃，UI 必须明示）。 */
    fun unsupportedRuleTypes(o: Json.Obj): List<String> {
        val known = rulesetRuleTypes.map { it.first }.toSet()
        return o.arr("rules").mapNotNull { (it as? Json.Obj)?.str("type") }
            .filter { it !in known }.distinct()
    }

    fun enforcementLabel(v: String?): String = when (v) {
        "active" -> "生效中 active"
        "evaluate" -> "仅评估 evaluate（不拦截）"
        "disabled" -> "已停用 disabled"
        else -> v ?: "未知"
    }

    // ---- 流量 / 统计汇总 ----

    data class TrafficSummary(
        val count: Long,
        val uniques: Long,
        /** 日期 to (次数, 独立访客)，按服务端顺序（近 14 天）。 */
        val days: List<Triple<String, Long, Long>>,
    )

    fun trafficSummary(o: Json.Obj, dayKey: String): TrafficSummary {
        val days = o.arr(dayKey).mapNotNull { it as? Json.Obj }.map {
            Triple(
                (it.str("timestamp") ?: "").take(10),
                it.long("count") ?: 0,
                it.long("uniques") ?: 0,
            )
        }
        return TrafficSummary(o.long("count") ?: 0, o.long("uniques") ?: 0, days)
    }

    /** popular/paths 与 popular/referrers 通用：名称键不同，其余 count/uniques。 */
    fun popularSummary(items: List<Json.Obj>, nameKey: String): List<Triple<String, Long, Long>> =
        items.map {
            Triple(it.str(nameKey) ?: "", it.long("count") ?: 0, it.long("uniques") ?: 0)
        }.sortedByDescending { it.second }

    data class CommitActivitySummary(
        val totalYear: Long,
        val weeks: Int,
        val lastWeekTotal: Long,
        val busiestWeekTotal: Long,
    )

    fun commitActivitySummary(items: List<Json.Obj>): CommitActivitySummary {
        val totals = items.map { it.long("total") ?: 0 }
        return CommitActivitySummary(
            totalYear = totals.sum(),
            weeks = items.size,
            lastWeekTotal = totals.lastOrNull() ?: 0,
            busiestWeekTotal = totals.maxOrNull() ?: 0,
        )
    }

    /** code_frequency 每项 [weekTs, additions, deletions(负数)]。 */
    fun codeFrequencySummary(rows: List<List<Long>>): Triple<Long, Long, Int> {
        var add = 0L
        var del = 0L
        for (r in rows) {
            if (r.size >= 3) {
                add += r[1]
                del += -r[2]
            }
        }
        return Triple(add, del, rows.size)
    }

    fun numericRows(j: Json): List<List<Long>> =
        (j as? Json.Arr)?.items?.mapNotNull { row ->
            (row as? Json.Arr)?.items?.map { (it as? Json.Num)?.longValue ?: 0L }
        } ?: emptyList()

    data class PunchCardSummary(val total: Long, val busiestDay: Int, val busiestHour: Int, val busiestCount: Long)

    /** punch_card 每项 [weekday(0=周日), hour, commits]。 */
    fun punchCardSummary(rows: List<List<Long>>): PunchCardSummary {
        var total = 0L
        var best: List<Long>? = null
        for (r in rows) {
            if (r.size < 3) continue
            total += r[2]
            if (best == null || r[2] > best[2]) best = r
        }
        return PunchCardSummary(
            total = total,
            busiestDay = best?.get(0)?.toInt() ?: -1,
            busiestHour = best?.get(1)?.toInt() ?: -1,
            busiestCount = best?.get(2) ?: 0,
        )
    }

    fun weekdayLabel(day: Int): String =
        listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六").getOrElse(day) { "未知" }

    /** stats/contributors：login to 总提交数，降序；匿名作者标「匿名」。 */
    fun contributorStatsSummary(items: List<Json.Obj>): List<Pair<String, Long>> =
        items.map {
            (it.obj("author")?.str("login") ?: "匿名") to (it.long("total") ?: 0)
        }.sortedByDescending { it.second }

    // ---- Check Runs / 状态 ----

    fun checkStateLabel(status: String?, conclusion: String?): String = when {
        status == "completed" -> when (conclusion) {
            "success" -> "通过 success"
            "failure" -> "失败 failure"
            "neutral" -> "中性 neutral"
            "cancelled" -> "已取消 cancelled"
            "skipped" -> "已跳过 skipped"
            "timed_out" -> "超时 timed_out"
            "action_required" -> "需处理 action_required"
            "stale" -> "已过期 stale"
            else -> conclusion ?: "已完成"
        }
        status == "in_progress" -> "运行中 in_progress"
        status == "queued" -> "排队中 queued"
        status == "waiting" -> "等待中 waiting"
        status == "requested" -> "已请求 requested"
        status == "pending" -> "待定 pending"
        else -> status ?: "未知"
    }

    fun isCheckFailure(status: String?, conclusion: String?): Boolean =
        status == "completed" && conclusion in setOf("failure", "timed_out", "action_required")

    fun annotationSummary(o: Json.Obj): String {
        val path = o.str("path") ?: ""
        val line = o.long("start_line")
        val level = o.str("annotation_level") ?: ""
        val msg = (o.str("message") ?: o.str("title") ?: "").lineSequence().firstOrNull() ?: ""
        val loc = if (line != null) "$path:$line" else path
        return listOf(loc, level, msg).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun combinedStatusLabel(state: String?): String = when (state) {
        "success" -> "全部通过 success"
        "failure" -> "有失败 failure"
        "error" -> "有错误 error"
        "pending" -> "待定 pending"
        else -> state ?: "未知"
    }

    // ---- Autolinks ----

    /** 返回错误说明，null 表示通过。url_template 必须含 <num> 占位。 */
    fun validateAutolink(keyPrefix: String, urlTemplate: String): String? {
        val prefix = keyPrefix.trim()
        if (prefix.isEmpty()) return "键前缀不能为空，如 TICKET-"
        if (prefix.any { it.isWhitespace() }) return "键前缀不能含空格"
        val tpl = urlTemplate.trim()
        if (!tpl.startsWith("https://") && !tpl.startsWith("http://")) {
            return "URL 模板须以 https:// 开头"
        }
        if (!tpl.contains("<num>")) return "URL 模板必须含 <num> 占位，如 https://example.com/t/<num>"
        return null
    }

    // ---- 环境评审人 / 部署分支策略 ----

    /**
     * 解析评审人文本：每行 User:数字ID 或 Team:数字ID，最多 6 个。
     * 返回 (type to id) 列表；空文本返回空列表（表示清空评审人）。
     */
    fun parseReviewers(text: String): List<Pair<String, Long>> {
        val out = text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
            val parts = line.split(':').map { it.trim() }
            require(parts.size == 2) { "评审人行格式须为 User:ID 或 Team:ID：$line" }
            val type = when (parts[0].lowercase()) {
                "user" -> "User"
                "team" -> "Team"
                else -> throw IllegalArgumentException("评审人类型须为 User/Team：$line")
            }
            val id = parts[1].toLongOrNull()
            require(id != null && id > 0) { "评审人 ID 须为正整数：$line" }
            type to id
        }.distinct()
        require(out.size <= 6) { "环境评审人最多 6 个" }
        return out
    }

    /**
     * 组装 PUT environments payload（评审人/分支策略版）。
     * [reviewers] null=不提交该项，空列表=清空；[branchPolicy]
     * null=不提交，"none"=关闭策略（显式 null），"protected"=仅受保护分支，
     * "custom"=自定义分支模式（模式本身需在网页端维护，接口只开关）。
     * [waitTimer]/[preventSelfReview] null=不提交。
     */
    fun environmentPayload(
        waitTimer: Int?,
        preventSelfReview: Boolean?,
        reviewers: List<Pair<String, Long>>?,
        branchPolicy: String?,
    ): Json.Obj {
        if (waitTimer != null) {
            require(waitTimer in 0..43200) { "等待时间须在 0..43200 分钟之间" }
        }
        if (reviewers != null) require(reviewers.size <= 6) { "环境评审人最多 6 个" }
        val fields = LinkedHashMap<String, Json>()
        if (waitTimer != null) fields["wait_timer"] = Json.of(waitTimer)
        if (preventSelfReview != null) fields["prevent_self_review"] = Json.Bool(preventSelfReview)
        if (reviewers != null) {
            fields["reviewers"] = Json.Arr(reviewers.map {
                Json.objOf("type" to it.first, "id" to it.second)
            })
        }
        when (branchPolicy) {
            null -> Unit
            "none" -> fields["deployment_branch_policy"] = Json.Null
            "protected" -> fields["deployment_branch_policy"] = Json.objOf(
                "protected_branches" to true, "custom_branch_policies" to false,
            )
            "custom" -> fields["deployment_branch_policy"] = Json.objOf(
                "protected_branches" to false, "custom_branch_policies" to true,
            )
            else -> throw IllegalArgumentException("部署分支策略须为 none/protected/custom")
        }
        return Json.Obj(fields)
    }

    data class EnvironmentDetailSummary(
        val waitTimer: Long?,
        val preventSelfReview: Boolean?,
        /** 评审人显示行，如 User:123（@login）。 */
        val reviewerLines: List<String>,
        /** 可回填表单的评审人文本（User:ID 每行一个）。 */
        val reviewersText: String,
        /** none/protected/custom/unknown。 */
        val branchPolicy: String,
    )

    fun environmentDetailSummary(o: Json.Obj): EnvironmentDetailSummary {
        var wait: Long? = null
        var prevent: Boolean? = null
        val lines = mutableListOf<String>()
        val textLines = mutableListOf<String>()
        for (rule in o.arr("protection_rules").mapNotNull { it as? Json.Obj }) {
            when (rule.str("type")) {
                "wait_timer" -> wait = rule.long("wait_timer")
                "required_reviewers" -> {
                    prevent = rule.bool("prevent_self_review")
                    for (r in rule.arr("reviewers").mapNotNull { it as? Json.Obj }) {
                        val type = r.str("type") ?: "User"
                        val reviewer = r.obj("reviewer")
                        val id = reviewer?.long("id")
                        val login = reviewer?.str("login") ?: reviewer?.str("slug") ?: ""
                        lines.add("$type:${id ?: "?"}（$login）")
                        if (id != null) textLines.add("$type:$id")
                    }
                }
            }
        }
        val policy = o.obj("deployment_branch_policy")
        val policyKind = when {
            policy == null -> "none"
            policy.bool("protected_branches") == true -> "protected"
            policy.bool("custom_branch_policies") == true -> "custom"
            else -> "unknown"
        }
        return EnvironmentDetailSummary(
            waitTimer = wait,
            preventSelfReview = prevent,
            reviewerLines = lines,
            reviewersText = textLines.joinToString("\n"),
            branchPolicy = policyKind,
        )
    }

    fun branchPolicyLabel(v: String): String = when (v) {
        "none" -> "无限制（所有分支可部署）"
        "protected" -> "仅受保护分支 protected"
        "custom" -> "自定义分支模式 custom"
        else -> "未知（$v）"
    }

    // ---- 合并 / 同步上游 ----

    fun validateRefName(ref: String, label: String): String? {
        val r = ref.trim()
        if (r.isEmpty()) return "$label 不能为空"
        if (r.any { it.isWhitespace() }) return "$label 不能含空格"
        if (r.startsWith("/") || r.endsWith("/") || r.contains("..")) {
            return "$label 格式不对：$r"
        }
        return null
    }

    /** 服务端合并校验：base/head 不同且都合法。返回错误说明或 null。 */
    fun validateMerge(base: String, head: String): String? {
        validateRefName(base, "base（目标分支）")?.let { return it }
        validateRefName(head, "head（来源分支/提交）")?.let { return it }
        if (base.trim() == head.trim()) return "base 与 head 不能相同"
        return null
    }

    // ---- Webhook 投递 / 安全公告摘要 ----

    /** 投递列表摘要：只用状态字段，绝不含 payload/headers。 */
    fun deliverySummary(o: Json.Obj): Pair<String, String> {
        val event = o.str("event") ?: "?"
        val action = o.str("action")?.takeIf { it.isNotBlank() }
        val status = o.str("status") ?: ""
        val code = o.long("status_code")
        val duration = o.long("duration")
        val title = event + (action?.let { ".$it" } ?: "") +
            (if (o.bool("redelivery") == true) "（重投）" else "")
        val sub = listOfNotNull(
            status.takeIf { it.isNotBlank() },
            code?.let { "HTTP $it" },
            duration?.let { "${it}ms" },
            o.str("delivered_at")?.take(19)?.replace('T', ' '),
        ).joinToString(" · ")
        return title to sub
    }

    fun advisorySummary(o: Json.Obj): Pair<String, String> {
        val ghsa = o.str("ghsa_id") ?: ""
        val summary = o.str("summary") ?: "安全公告 $ghsa"
        val sub = listOfNotNull(
            ghsa.takeIf { it.isNotBlank() },
            o.str("state"),
            o.str("severity")?.let { "严重度 $it" },
            o.str("cve_id")?.takeIf { it.isNotBlank() },
        ).joinToString(" · ")
        return summary to sub
    }

    // ---- blob 直读 / 附件改名 / 仓库团队 ----

    data class BlobText(val text: String?, val size: Long, val truncatedNote: String?)

    /** 解码 git blob 对象（base64）；超限或二进制返回 text=null 并给说明。 */
    fun decodeBlob(o: Json.Obj, maxBytes: Int = 512 * 1024): BlobText {
        val size = o.long("size") ?: 0
        val encoding = o.str("encoding") ?: ""
        val content = o.str("content") ?: ""
        if (size > maxBytes) {
            return BlobText(null, size, "文件 ${size / 1024}KB 超过应用内预览上限，请走下载")
        }
        val bytes = when (encoding) {
            "base64" -> try {
                Base64.getMimeDecoder().decode(content.replace("\n", ""))
            } catch (e: IllegalArgumentException) {
                return BlobText(null, size, "base64 解码失败")
            }
            "utf-8", "" -> content.toByteArray(Charsets.UTF_8)
            else -> return BlobText(null, size, "不支持的编码：$encoding")
        }
        if (bytes.any { it == 0.toByte() }) {
            return BlobText(null, size, "二进制内容，不在应用内预览")
        }
        return BlobText(bytes.toString(Charsets.UTF_8), size, null)
    }

    fun validateAssetName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "附件名不能为空"
        if (n.contains('/') || n.contains('\\')) return "附件名不能含路径分隔符"
        if (n.any { it.code < 0x20 }) return "附件名含控制字符"
        if (n.length > 255) return "附件名过长（上限 255 字符）"
        return null
    }

    /** 仓库团队权限：permission 字段为 pull/push/admin 等原值。 */
    fun repoTeamPermissionLabel(o: Json.Obj): String = when (o.str("permission")) {
        "admin" -> "admin（管理员）"
        "maintain" -> "maintain（维护）"
        "push" -> "push（读写）"
        "triage" -> "triage（分诊）"
        "pull" -> "pull（只读）"
        else -> o.str("permission") ?: "未知"
    }
}
