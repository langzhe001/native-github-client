package com.prism.githubclient.core

/**
 * 批量运维台 / 模板中心（纯逻辑，可单测）。
 *
 * 模板 = 一组可复用运维配置：签名档案引用 + 工作流表单参数 +
 * 仓库设置项（仅非危险项）+ Secrets/Variables 清单。
 *
 * 安全口径：
 * - 模板只存引用与非敏感配置。Secrets 只存名字与值来源，
 *   值在下发时现填、经 sealed box 加密直达仓库，绝不进模板明文；
 *   Variables 非保密，值可随模板保存。
 * - 危险项（可见性 private/visibility、归档 archived、转移、删除、
 *   改名、改默认分支）不在模板模型里出现，下发构造不出这些字段。
 */

enum class SecretValueSource { PROMPT }

data class TemplateSecret(
    val name: String,
    val source: SecretValueSource = SecretValueSource.PROMPT,
)

data class TemplateVariable(val name: String, val value: String)

/**
 * 仓库设置模板项：null = 下发时不改该项。
 * description/homepage/topics 为 null 不改；空字符串/空列表表示明确清空。
 */
data class RepoSettingsTemplate(
    val description: String? = null,
    val homepage: String? = null,
    val topics: List<String>? = null,
    val hasIssues: Boolean? = null,
    val hasProjects: Boolean? = null,
    val hasWiki: Boolean? = null,
    val hasDiscussions: Boolean? = null,
    val isTemplate: Boolean? = null,
    val webCommitSignoffRequired: Boolean? = null,
    val allowSquashMerge: Boolean? = null,
    val allowMergeCommit: Boolean? = null,
    val allowRebaseMerge: Boolean? = null,
    val allowAutoMerge: Boolean? = null,
    val deleteBranchOnMerge: Boolean? = null,
) {
    fun isEmpty(): Boolean =
        description == null && homepage == null && topics == null &&
            hasIssues == null && hasProjects == null && hasWiki == null &&
            hasDiscussions == null && isTemplate == null &&
            webCommitSignoffRequired == null && allowSquashMerge == null &&
            allowMergeCommit == null && allowRebaseMerge == null &&
            allowAutoMerge == null && deleteBranchOnMerge == null

    /**
     * PATCH /repos/{owner}/{repo} 字段体（topics 走单独接口，不在此）。
     * 只含非 null 的普通字段；显式空字符串保留（清空描述/主页）。
     * 危险字段按构造不存在。
     */
    fun patchFields(): Json.Obj {
        val m = LinkedHashMap<String, Json>()
        description?.let { m["description"] = Json.Str(it) }
        homepage?.let { m["homepage"] = Json.Str(it) }
        hasIssues?.let { m["has_issues"] = Json.Bool(it) }
        hasProjects?.let { m["has_projects"] = Json.Bool(it) }
        hasWiki?.let { m["has_wiki"] = Json.Bool(it) }
        hasDiscussions?.let { m["has_discussions"] = Json.Bool(it) }
        isTemplate?.let { m["is_template"] = Json.Bool(it) }
        webCommitSignoffRequired?.let { m["web_commit_signoff_required"] = Json.Bool(it) }
        allowSquashMerge?.let { m["allow_squash_merge"] = Json.Bool(it) }
        allowMergeCommit?.let { m["allow_merge_commit"] = Json.Bool(it) }
        allowRebaseMerge?.let { m["allow_rebase_merge"] = Json.Bool(it) }
        allowAutoMerge?.let { m["allow_auto_merge"] = Json.Bool(it) }
        deleteBranchOnMerge?.let { m["delete_branch_on_merge"] = Json.Bool(it) }
        return Json.Obj(m)
    }
}

data class OpsTemplate(
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    /** 签名档案引用（SigningProfile.id）；null = 不下发签名。只存引用不存钥匙。 */
    val signingProfileId: String? = null,
    /** 档案显示名快照，仅供列表展示，档案改名/删除后以实际档案为准。 */
    val signingLabel: String? = null,
    /** 工作流表单参数（targetRepo 下发时逐仓注入，模板内忽略）；null = 不下发工作流。 */
    val workflow: WorkflowForm? = null,
    val settings: RepoSettingsTemplate = RepoSettingsTemplate(),
    val secrets: List<TemplateSecret> = emptyList(),
    val variables: List<TemplateVariable> = emptyList(),
) {
    /** 模板内容摘要（列表展示）。 */
    fun summary(): String {
        val parts = mutableListOf<String>()
        if (signingProfileId != null) parts += "签名「${signingLabel ?: "档案"}」"
        if (workflow != null) parts += "工作流"
        if (!settings.isEmpty()) parts += "仓库设置"
        if (secrets.isNotEmpty()) parts += "Secrets ${secrets.size} 项"
        if (variables.isNotEmpty()) parts += "Variables ${variables.size} 项"
        return if (parts.isEmpty()) "空模板（未含任何下发项）" else parts.joinToString(" · ")
    }

    fun isEmpty(): Boolean =
        signingProfileId == null && workflow == null && settings.isEmpty() &&
            secrets.isEmpty() && variables.isEmpty()
}

object OpsTemplates {

    /** Secret/Variable 名称校验（与 SecretsApi.SecretNames 同规则，core 内自持一份防反向依赖）。 */
    fun validateEntryName(name: String): String? {
        if (name.isEmpty()) return "名称不能为空"
        if (name.length > 100) return "名称不能超过 100 个字符"
        if (name.first() in '0'..'9') return "名称不能以数字开头"
        if (name.startsWith("GITHUB_", ignoreCase = true)) {
            return "名称不能以 GITHUB_ 开头（GitHub 保留前缀）"
        }
        val bad = name.firstOrNull {
            !(it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_')
        }
        if (bad != null) return "名称只能包含字母、数字和下划线（非法字符：$bad）"
        return null
    }

    /** 模板校验，返回错误列表（空 = 通过）。 */
    fun validate(t: OpsTemplate): List<String> {
        val errors = mutableListOf<String>()
        if (t.name.isBlank()) errors += "模板名称不能为空"
        if (t.name.any { it == '\n' || it == '\r' }) errors += "模板名称不能含换行"
        if (t.isEmpty()) errors += "模板至少包含一项下发内容（签名/工作流/设置/Secrets/Variables）"
        t.workflow?.let { wf ->
            // targetRepo 下发时逐仓注入，用占位仓名校验其余字段
            errors += WorkflowGen.validateForm(wf.copy(targetRepo = "owner/repo"))
                .map { "工作流：$it" }
        }
        val secretNames = t.secrets.map { it.name.trim() }
        for (n in secretNames) validateEntryName(n)?.let { errors += "Secret $n：$it" }
        if (secretNames.size != secretNames.toSet().size) errors += "Secrets 清单有重名"
        if (t.signingProfileId != null) {
            val clash = secretNames.intersect(SigningSecrets.NAMES.toSet())
            if (clash.isNotEmpty()) {
                errors += "Secrets 清单与签名五项重名（${clash.joinToString("、")}），签名项已由档案下发"
            }
        }
        val varNames = t.variables.map { it.name.trim() }
        for (n in varNames) validateEntryName(n)?.let { errors += "Variable $n：$it" }
        if (varNames.size != varNames.toSet().size) errors += "Variables 清单有重名"
        t.settings.topics?.forEach { topic ->
            if (!Regex("[a-z0-9][a-z0-9-]{0,49}").matches(topic)) {
                errors += "Topic 格式不对：$topic（小写字母/数字/连字符，≤50 字符）"
            }
        }
        t.settings.homepage?.let { hp ->
            if (hp.isNotEmpty() && !hp.startsWith("https://") && !hp.startsWith("http://")) {
                errors += "主页须为 http(s) URL 或留空不改"
            }
        }
        return errors
    }

    // ---- 序列化（模板明文只含引用与非敏感配置；落盘前由 Store 加密）----

    fun encode(t: OpsTemplate): String {
        val wf = t.workflow
        val s = t.settings
        return Json.objOf(
            "id" to t.id,
            "name" to t.name,
            "createdAt" to t.createdAtMs,
            "updatedAt" to t.updatedAtMs,
            "signingProfileId" to t.signingProfileId,
            "signingLabel" to t.signingLabel,
            "workflow" to wf?.let {
                Json.objOf(
                    "branch" to it.branch,
                    "jdkVersion" to it.jdkVersion,
                    "gradleVersion" to it.gradleVersion,
                    "buildCommand" to it.buildCommand,
                    "moduleDir" to it.moduleDir,
                    "apkDir" to it.apkDir,
                    "publishRelease" to it.publishRelease,
                    "releaseName" to it.releaseName,
                    "workflowName" to it.workflowName,
                )
            },
            "settings" to Json.objOf(
                "description" to s.description,
                "homepage" to s.homepage,
                "topics" to s.topics,
                "hasIssues" to s.hasIssues,
                "hasProjects" to s.hasProjects,
                "hasWiki" to s.hasWiki,
                "hasDiscussions" to s.hasDiscussions,
                "isTemplate" to s.isTemplate,
                "webCommitSignoffRequired" to s.webCommitSignoffRequired,
                "allowSquashMerge" to s.allowSquashMerge,
                "allowMergeCommit" to s.allowMergeCommit,
                "allowRebaseMerge" to s.allowRebaseMerge,
                "allowAutoMerge" to s.allowAutoMerge,
                "deleteBranchOnMerge" to s.deleteBranchOnMerge,
            ),
            // Secrets 只存名字与来源，绝不存值
            "secrets" to t.secrets.map {
                Json.objOf("name" to it.name, "source" to it.source.name)
            },
            "variables" to t.variables.map {
                Json.objOf("name" to it.name, "value" to it.value)
            },
        ).render()
    }

    /** 解码单个模板；损坏/缺关键字段返回 null（调用方跳过，不崩）。 */
    fun decode(text: String): OpsTemplate? {
        val o = try {
            Json.parse(text) as? Json.Obj ?: return null
        } catch (_: Exception) {
            return null
        }
        val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
        val name = o.str("name") ?: return null
        val wfObj = o.obj("workflow")
        val workflow = wfObj?.let {
            val d = WorkflowForm()
            WorkflowForm(
                targetRepo = "",
                branch = it.str("branch") ?: d.branch,
                jdkVersion = it.str("jdkVersion") ?: d.jdkVersion,
                gradleVersion = it.str("gradleVersion") ?: d.gradleVersion,
                buildCommand = it.str("buildCommand") ?: d.buildCommand,
                moduleDir = it.str("moduleDir") ?: d.moduleDir,
                apkDir = it.str("apkDir") ?: d.apkDir,
                publishRelease = it.bool("publishRelease") ?: d.publishRelease,
                releaseName = it.str("releaseName") ?: d.releaseName,
                workflowName = it.str("workflowName") ?: d.workflowName,
            )
        }
        val so = o.obj("settings")
        val settings = RepoSettingsTemplate(
            description = so?.str("description"),
            homepage = so?.str("homepage"),
            topics = so?.get("topics")?.let { t ->
                (t as? Json.Arr)?.items?.mapNotNull { (it as? Json.Str)?.value }
            },
            hasIssues = so?.bool("hasIssues"),
            hasProjects = so?.bool("hasProjects"),
            hasWiki = so?.bool("hasWiki"),
            hasDiscussions = so?.bool("hasDiscussions"),
            isTemplate = so?.bool("isTemplate"),
            webCommitSignoffRequired = so?.bool("webCommitSignoffRequired"),
            allowSquashMerge = so?.bool("allowSquashMerge"),
            allowMergeCommit = so?.bool("allowMergeCommit"),
            allowRebaseMerge = so?.bool("allowRebaseMerge"),
            allowAutoMerge = so?.bool("allowAutoMerge"),
            deleteBranchOnMerge = so?.bool("deleteBranchOnMerge"),
        )
        val secrets = o.arr("secrets").mapNotNull { item ->
            val io = item as? Json.Obj ?: return@mapNotNull null
            val n = io.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            TemplateSecret(n, SecretValueSource.PROMPT)
        }
        val variables = o.arr("variables").mapNotNull { item ->
            val io = item as? Json.Obj ?: return@mapNotNull null
            val n = io.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            TemplateVariable(n, io.str("value") ?: "")
        }
        return OpsTemplate(
            id = id,
            name = name,
            createdAtMs = o.long("createdAt") ?: 0L,
            updatedAtMs = o.long("updatedAt") ?: 0L,
            signingProfileId = o.str("signingProfileId"),
            signingLabel = o.str("signingLabel"),
            workflow = workflow,
            settings = settings,
            secrets = secrets,
            variables = variables,
        )
    }
}

// ---- 下发编排 ----

enum class DeployKind { SIGNING, WORKFLOW, SETTINGS, SECRET, VARIABLE }

/** 一个下发单元：某仓库的某一项。key 唯一标识，供回执与失败重试对位。 */
data class DeployItem(
    val repo: String, // owner/repo
    val kind: DeployKind,
    /** SECRET/VARIABLE 时为条目名，其余为空。 */
    val entryName: String = "",
) {
    val key: String get() = "$repo|${kind.name}|$entryName"
    val label: String
        get() = when (kind) {
            DeployKind.SIGNING -> "签名五项 Secrets"
            DeployKind.WORKFLOW -> "工作流 build.yml"
            DeployKind.SETTINGS -> "仓库设置"
            DeployKind.SECRET -> "Secret $entryName"
            DeployKind.VARIABLE -> "Variable $entryName"
        }
}

data class DeployReceipt(val item: DeployItem, val ok: Boolean, val error: String?)

object DeployPlanner {

    /**
     * 生成下发计划：逐仓依次 签名 → 工作流 → 设置 → Secrets → Variables。
     * 签名先行保证工作流保存触发构建时 Secrets 已就绪。
     */
    fun plan(template: OpsTemplate, repos: List<String>): List<DeployItem> {
        val items = mutableListOf<DeployItem>()
        for (repo in repos.distinct()) {
            if (template.signingProfileId != null) {
                items += DeployItem(repo, DeployKind.SIGNING)
            }
            if (template.workflow != null) {
                items += DeployItem(repo, DeployKind.WORKFLOW)
            }
            if (!template.settings.isEmpty()) {
                items += DeployItem(repo, DeployKind.SETTINGS)
            }
            for (s in template.secrets) {
                items += DeployItem(repo, DeployKind.SECRET, s.name)
            }
            for (v in template.variables) {
                items += DeployItem(repo, DeployKind.VARIABLE, v.name)
            }
        }
        return items
    }

    /**
     * 执行计划：逐项 try/catch、逐项回调回执、单项失败不中断后续。
     * [executor] 在调用线程（应为后台线程）同步执行，抛异常即该项失败。
     */
    fun run(
        items: List<DeployItem>,
        executor: (DeployItem) -> Unit,
        onReceipt: (DeployReceipt) -> Unit,
    ): List<DeployReceipt> {
        val receipts = mutableListOf<DeployReceipt>()
        for (item in items) {
            val r = try {
                executor(item)
                DeployReceipt(item, true, null)
            } catch (e: Exception) {
                DeployReceipt(item, false, e.message ?: e.javaClass.simpleName)
            }
            receipts.add(r)
            onReceipt(r)
        }
        return receipts
    }

    /** 失败重试只重跑失败项（保持原顺序）。 */
    fun failedItems(receipts: List<DeployReceipt>): List<DeployItem> =
        receipts.filter { !it.ok }.map { it.item }
}
