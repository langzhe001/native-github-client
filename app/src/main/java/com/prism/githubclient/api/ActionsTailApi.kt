package com.prism.githubclient.api

import com.prism.githubclient.core.ActionsTailLogic
import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * Actions 长尾（v0.18.0）：工作流启停/按工作流运行、单 Job 详情/重跑、
 * 运行详情/尝试、批准等待/强制取消/删日志、待审部署、权限细项
 * （access/selected-actions/保留期/fork 审批）、缓存用量/列表/删除/上限、
 * 自托管 Runner 与 Runner 组、repository_dispatch、组织级 Actions
 * 权限/Runner/缓存/账单用量、运行与工作流 timing 用量。
 * 已有面（工作流列表/触发、运行取消/重跑/删除、jobs、日志/产物下载、
 * 仓库 Actions 总开关/workflow 权限、部署记录）在 ActionsApi/RepoTailApi，
 * 此处不重复。全部自拼 api.github.com 路径，不跟随服务端返回 URL。
 *
 * 纪律：runner 注册/移除 token 只以返回值交 UI 一次性展示，本层不落盘、
 * 不记日志；Runner 下载包只回信息字段，不下载、不跟随 download_url；
 * 尝试日志 zip 经下载中心（DownloadsApi 的 RUN_LOGS + aux1=尝试号），
 * 302 落点由网络层下载窄例外处理。无权限时服务端 403/404 原样抛。
 */

data class RunDetail(
    val run: WorkflowRun,
    val runNumber: Long, val runAttempt: Long, val workflowId: Long,
    val headSha: String?, val actor: String?, val triggeringActor: String?,
    val updatedAt: String?, val runStartedAt: String?,
)

data class PendingDeployment(
    val environmentId: Long, val environmentName: String,
    val waitTimerMinutes: Long, val canApprove: Boolean,
    val reviewers: List<String>,
)

data class ActionsCacheEntry(
    val id: Long, val key: String, val ref: String?, val sizeBytes: Long,
    val createdAt: String?, val lastAccessedAt: String?,
)

data class SelfHostedRunner(
    val id: Long, val name: String, val os: String, val status: String,
    val busy: Boolean, val labels: List<String>,
)

data class RunnerDownload(
    val os: String, val architecture: String, val filename: String,
    val sha256: String?,
)

data class RunnerGroup(
    val id: Long, val name: String, val visibility: String,
    val isDefault: Boolean, val allowsPublicRepositories: Boolean,
    val selectedRepositoriesUrlPresent: Boolean,
)

private fun parseRunDetail(o: Json.Obj): RunDetail = RunDetail(
    run = Parse.run(o),
    runNumber = o.long("run_number") ?: 0,
    runAttempt = o.long("run_attempt") ?: 1,
    workflowId = o.long("workflow_id") ?: 0,
    headSha = o.str("head_sha"),
    actor = o.obj("actor")?.str("login"),
    triggeringActor = o.obj("triggering_actor")?.str("login"),
    updatedAt = o.str("updated_at"),
    runStartedAt = o.str("run_started_at"),
)

private fun parseRunner(o: Json.Obj): SelfHostedRunner = SelfHostedRunner(
    id = o.long("id") ?: 0,
    name = o.str("name") ?: "",
    os = o.str("os") ?: "",
    status = o.str("status") ?: "",
    busy = o.bool("busy") ?: false,
    labels = o.arr("labels").mapNotNull { (it as? Json.Obj)?.str("name") },
)

private fun GithubApi.getObj(url: String, what: String): Json.Obj {
    val (j, _) = getJson(url)
    return j as? Json.Obj ?: throw ApiException(0, "$what 响应异常")
}

/** total_count 形态列表分页拉全（组织面通用，上限 20 页）。 */
private fun GithubApi.pagedKey(baseUrl: String, key: String): List<Json.Obj> {
    val out = mutableListOf<Json.Obj>()
    var page = 1
    while (page <= 20) {
        val sep = if ('?' in baseUrl) '&' else '?'
        val (j, _) = getJson("$baseUrl${sep}per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr(key).mapNotNull { it as? Json.Obj }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

// ---------------------------------------------------------------- 工作流

/** GET /repos/{owner}/{repo}/actions/workflows/{workflow_id}。 */
fun GithubApi.workflowById(owner: String, name: String, workflowId: Long): Workflow {
    val o = getObj(
        "${actionsRepoPath(owner, name)}/actions/workflows/$workflowId", "工作流",
    )
    return Workflow(
        id = o.long("id") ?: workflowId,
        name = o.str("name") ?: "",
        path = o.str("path") ?: "",
        state = o.str("state") ?: "",
    )
}

/** PUT .../actions/workflows/{workflow_id}/enable|disable，成功 204。 */
fun GithubApi.setWorkflowEnabled(
    owner: String, name: String, workflowId: Long, enabled: Boolean,
) {
    val action = if (enabled) "enable" else "disable"
    putJson(
        "${actionsRepoPath(owner, name)}/actions/workflows/$workflowId/$action",
        Json.objOf(),
    )
}

/** GET .../actions/workflows/{workflow_id}/runs 分页版（每页 30）。 */
fun GithubApi.workflowRunsOf(
    owner: String, name: String, workflowId: Long, page: Int,
): List<WorkflowRun> {
    val (j, _) = getJson(
        "${actionsRepoPath(owner, name)}/actions/workflows/$workflowId/runs" +
            "?per_page=30&page=${page.coerceAtLeast(1)}"
    )
    return (j as? Json.Obj)?.arr("workflow_runs")
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::run) } ?: emptyList()
}

/** GET .../actions/workflows/{workflow_id}/timing（工作流计费时长）。 */
fun GithubApi.workflowTiming(owner: String, name: String, workflowId: Long): Json.Obj =
    getObj(
        "${actionsRepoPath(owner, name)}/actions/workflows/$workflowId/timing",
        "工作流用量",
    )

// ---------------------------------------------------------------- 运行/尝试/Job

/** GET .../actions/runs/{run_id} 运行详情（含 run_attempt）。 */
fun GithubApi.runDetail(owner: String, name: String, runId: Long): RunDetail =
    parseRunDetail(getObj("${actionsRepoPath(owner, name)}/actions/runs/$runId", "运行详情"))

/** GET .../actions/runs/{run_id}/attempts/{attempt_number} 尝试详情。 */
fun GithubApi.runAttemptDetail(
    owner: String, name: String, runId: Long, attempt: Long,
): RunDetail {
    require(attempt >= 1) { "尝试号至少为 1" }
    return parseRunDetail(
        getObj(
            "${actionsRepoPath(owner, name)}/actions/runs/$runId/attempts/$attempt",
            "尝试详情",
        )
    )
}

/** GET .../actions/runs/{run_id}/attempts/{attempt_number}/jobs，分页拉全。 */
fun GithubApi.runAttemptJobs(
    owner: String, name: String, runId: Long, attempt: Long,
): List<Job> {
    require(attempt >= 1) { "尝试号至少为 1" }
    return actionsPaged(
        owner, name, "actions/runs/$runId/attempts/$attempt/jobs", "jobs",
    ).map(::parseJob)
}

/** GET .../actions/runs/{run_id}/timing（运行时长与计费时长）。 */
fun GithubApi.runTiming(owner: String, name: String, runId: Long): Json.Obj =
    getObj("${actionsRepoPath(owner, name)}/actions/runs/$runId/timing", "运行用量")

/** GET .../actions/jobs/{job_id} 单 Job 详情（含步骤/runner/标签）。 */
fun GithubApi.jobDetail(owner: String, name: String, jobId: Long): Job =
    parseJob(getObj("${actionsRepoPath(owner, name)}/actions/jobs/$jobId", "Job 详情"))

/** POST .../actions/jobs/{job_id}/rerun 单 Job 重跑，成功 201/204。 */
fun GithubApi.rerunJob(
    owner: String, name: String, jobId: Long, enableDebugLogging: Boolean = false,
) {
    postJson(
        "${actionsRepoPath(owner, name)}/actions/jobs/$jobId/rerun",
        Json.objOf("enable_debug_logging" to enableDebugLogging.takeIf { it }),
    )
}

/** POST .../actions/runs/{run_id}/approve 批准等待中的 fork PR 运行。 */
fun GithubApi.approveRun(owner: String, name: String, runId: Long) {
    postJson("${actionsRepoPath(owner, name)}/actions/runs/$runId/approve", Json.objOf())
}

/** POST .../actions/runs/{run_id}/force-cancel 强制取消（普通取消无效时）。 */
fun GithubApi.forceCancelRun(owner: String, name: String, runId: Long) {
    postJson(
        "${actionsRepoPath(owner, name)}/actions/runs/$runId/force-cancel", Json.objOf(),
    )
}

/** DELETE .../actions/runs/{run_id}/logs 删除运行日志（运行记录保留），不可逆。 */
fun GithubApi.deleteRunLogs(owner: String, name: String, runId: Long) {
    deleteJson("${actionsRepoPath(owner, name)}/actions/runs/$runId/logs")
}

// ---------------------------------------------------------------- 待审部署

/** GET .../actions/runs/{run_id}/pending_deployments。 */
fun GithubApi.pendingDeployments(
    owner: String, name: String, runId: Long,
): List<PendingDeployment> {
    val (j, _) = getJson(
        "${actionsRepoPath(owner, name)}/actions/runs/$runId/pending_deployments"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        val o = item as? Json.Obj ?: return@mapNotNull null
        val env = o.obj("environment")
        PendingDeployment(
            environmentId = env?.long("id") ?: 0,
            environmentName = env?.str("name") ?: "",
            waitTimerMinutes = o.long("wait_timer") ?: 0,
            canApprove = o.bool("current_user_can_approve") ?: false,
            reviewers = o.arr("reviewers").mapNotNull { r ->
                val ro = r as? Json.Obj ?: return@mapNotNull null
                val reviewer = ro.obj("reviewer")
                reviewer?.str("login") ?: reviewer?.str("slug") ?: reviewer?.str("name")
            },
        )
    } ?: emptyList()
}

/**
 * POST .../actions/runs/{run_id}/pending_deployments 批准/拒绝待审部署。
 * [state] 只接受 approved / rejected；comment 可空。
 */
fun GithubApi.reviewPendingDeployments(
    owner: String, name: String, runId: Long,
    environmentIds: List<Long>, state: String, comment: String?,
) {
    require(environmentIds.isNotEmpty()) { "至少选择一个环境" }
    require(state == "approved" || state == "rejected") { "state 只能是 approved 或 rejected" }
    postJson(
        "${actionsRepoPath(owner, name)}/actions/runs/$runId/pending_deployments",
        Json.objOf(
            "environment_ids" to environmentIds,
            "state" to state,
            "comment" to comment?.trim()?.takeIf { it.isNotEmpty() },
        ),
    )
}

// ---------------------------------------------------------------- repository_dispatch

/**
 * POST /repos/{owner}/{repo}/dispatches，成功 204。
 * 触发声明了 repository_dispatch 的工作流；client_payload 顶层至多 10 属性。
 */
fun GithubApi.repositoryDispatch(
    owner: String, name: String, eventType: String, clientPayload: Json.Obj?,
) {
    ActionsTailLogic.validateEventType(eventType)?.let {
        throw IllegalArgumentException(it)
    }
    if (clientPayload != null && clientPayload.map.size > 10) {
        throw IllegalArgumentException("client_payload 顶层属性不能超过 10 个")
    }
    postJson(
        "${actionsRepoPath(owner, name)}/dispatches",
        Json.objOf(
            "event_type" to eventType.trim(),
            "client_payload" to clientPayload,
        ),
    )
}

// ---------------------------------------------------------------- 权限细项（仓库/组织共用形态）

/**
 * 权限细项的基路径：仓库为 /repos/{owner}/{repo}/actions，
 * 组织为 /orgs/{org}/actions。access 只有仓库面；其余细项两面同形。
 */
private fun GithubApi.repoActionsBase(owner: String, name: String): String =
    "${actionsRepoPath(owner, name)}/actions"

private fun GithubApi.orgActionsBase(org: String): String = "${orgBase(org)}/actions"

private fun GithubApi.permGet(base: String, sub: String, what: String): Json.Obj =
    getObj("$base/permissions/$sub", what)

private fun GithubApi.permPut(base: String, sub: String, payload: Json.Obj) {
    putJson("$base/permissions/$sub", payload)
}

private fun GithubApi.selectedActionsOf(base: String): Json.Obj =
    permGet(base, "selected-actions", "选定 Actions")

private fun GithubApi.setSelectedActionsOf(
    base: String, githubOwned: Boolean, verified: Boolean, patterns: List<String>,
) = permPut(
    base, "selected-actions",
    ActionsTailLogic.selectedActionsPayload(githubOwned, verified, patterns),
)

private fun GithubApi.retentionOf(base: String): Json.Obj =
    permGet(base, "artifact-and-log-retention", "保留期")

private fun GithubApi.setRetentionOf(base: String, days: Long) {
    ActionsTailLogic.validateRetentionDays(days)?.let {
        throw IllegalArgumentException(it)
    }
    permPut(base, "artifact-and-log-retention", Json.objOf("days" to days))
}

private fun GithubApi.forkApprovalOf(base: String): Json.Obj =
    permGet(base, "fork-pr-contributor-approval", "fork 审批策略")

private fun GithubApi.setForkApprovalOf(base: String, policy: String) {
    require(policy in ActionsTailLogic.forkApprovalOptions.map { it.first }) {
        "审批策略取值非法：$policy"
    }
    permPut(
        base, "fork-pr-contributor-approval",
        Json.objOf("approval_policy" to policy),
    )
}

private fun GithubApi.forkPrivateOf(base: String): Json.Obj =
    permGet(base, "fork-pr-workflows-private-repos", "私有仓 fork 工作流设置")

private fun GithubApi.setForkPrivateOf(
    base: String, runWorkflows: Boolean, sendWriteTokens: Boolean,
    sendSecrets: Boolean, requireApproval: Boolean?,
) = permPut(
    base, "fork-pr-workflows-private-repos",
    Json.objOf(
        "run_workflows_from_fork_pull_requests" to runWorkflows,
        "send_write_tokens_to_workflows" to sendWriteTokens,
        "send_secrets_and_variables" to sendSecrets,
        "require_approval_for_fork_pr_workflows" to requireApproval,
    ),
)

// ---- 仓库面 ----

/**
 * PUT .../actions/permissions {enabled, allowed_actions, sha_pinning_required}。
 * 与已有 setActionsEnabled 同端点，此处补 allowed_actions / SHA 钉版细项；
 * allowedActions 为空时不传该字段（保持服务端现状）。
 */
fun GithubApi.setRepoActionsPermissions(
    owner: String, name: String, enabled: Boolean,
    allowedActions: String?, shaPinningRequired: Boolean?,
) {
    if (allowedActions != null) {
        require(allowedActions in ActionsTailLogic.allowedActionsOptions.map { it.first }) {
            "allowed_actions 取值非法：$allowedActions"
        }
    }
    putJson(
        "${repoActionsBase(owner, name)}/permissions",
        Json.objOf(
            "enabled" to enabled,
            "allowed_actions" to allowedActions,
            "sha_pinning_required" to shaPinningRequired,
        ),
    )
}

/** GET .../actions/permissions/access（仓库外工作流访问级别，仅仓库面）。 */
fun GithubApi.repoActionsAccess(owner: String, name: String): Json.Obj =
    permGet(repoActionsBase(owner, name), "access", "访问级别")

/** PUT .../actions/permissions/access {access_level}。 */
fun GithubApi.setRepoActionsAccess(owner: String, name: String, accessLevel: String) {
    require(accessLevel in ActionsTailLogic.accessLevelOptions.map { it.first }) {
        "access_level 取值非法：$accessLevel"
    }
    permPut(
        repoActionsBase(owner, name), "access",
        Json.objOf("access_level" to accessLevel),
    )
}

fun GithubApi.repoSelectedActions(owner: String, name: String): Json.Obj =
    selectedActionsOf(repoActionsBase(owner, name))

fun GithubApi.setRepoSelectedActions(
    owner: String, name: String,
    githubOwned: Boolean, verified: Boolean, patterns: List<String>,
) = setSelectedActionsOf(repoActionsBase(owner, name), githubOwned, verified, patterns)

fun GithubApi.repoArtifactRetention(owner: String, name: String): Json.Obj =
    retentionOf(repoActionsBase(owner, name))

fun GithubApi.setRepoArtifactRetention(owner: String, name: String, days: Long) =
    setRetentionOf(repoActionsBase(owner, name), days)

fun GithubApi.repoForkApproval(owner: String, name: String): Json.Obj =
    forkApprovalOf(repoActionsBase(owner, name))

fun GithubApi.setRepoForkApproval(owner: String, name: String, policy: String) =
    setForkApprovalOf(repoActionsBase(owner, name), policy)

fun GithubApi.repoForkPrivate(owner: String, name: String): Json.Obj =
    forkPrivateOf(repoActionsBase(owner, name))

fun GithubApi.setRepoForkPrivate(
    owner: String, name: String, runWorkflows: Boolean, sendWriteTokens: Boolean,
    sendSecrets: Boolean, requireApproval: Boolean?,
) = setForkPrivateOf(
    repoActionsBase(owner, name), runWorkflows, sendWriteTokens, sendSecrets,
    requireApproval,
)

// ---- 组织面 ----

/** GET /orgs/{org}/actions/permissions。 */
fun GithubApi.orgActionsPermissions(org: String): Json.Obj =
    getObj("${orgActionsBase(org)}/permissions", "组织 Actions 权限")

/** PUT /orgs/{org}/actions/permissions {enabled_repositories, allowed_actions, ...}。 */
fun GithubApi.setOrgActionsPermissions(
    org: String, enabledRepositories: String, allowedActions: String?,
    shaPinningRequired: Boolean?,
) {
    require(
        enabledRepositories in ActionsTailLogic.enabledRepositoriesOptions.map { it.first }
    ) { "enabled_repositories 取值非法：$enabledRepositories" }
    if (allowedActions != null) {
        require(allowedActions in ActionsTailLogic.allowedActionsOptions.map { it.first }) {
            "allowed_actions 取值非法：$allowedActions"
        }
    }
    putJson(
        "${orgActionsBase(org)}/permissions",
        Json.objOf(
            "enabled_repositories" to enabledRepositories,
            "allowed_actions" to allowedActions,
            "sha_pinning_required" to shaPinningRequired,
        ),
    )
}

/** GET /orgs/{org}/actions/permissions/repositories（选定启用仓库列表）。 */
fun GithubApi.orgActionsSelectedRepos(org: String): List<Repo> =
    pagedKey("${orgActionsBase(org)}/permissions/repositories", "repositories")
        .map(Parse::repo)

/** PUT /orgs/{org}/actions/permissions/repositories 整表设置选定仓库。 */
fun GithubApi.setOrgActionsSelectedRepos(org: String, repoIds: List<Long>) {
    putJson(
        "${orgActionsBase(org)}/permissions/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT /orgs/{org}/actions/permissions/repositories/{repository_id} 加入选定。 */
fun GithubApi.addOrgActionsSelectedRepo(org: String, repoId: Long) {
    putJson("${orgActionsBase(org)}/permissions/repositories/$repoId", Json.objOf())
}

/** DELETE /orgs/{org}/actions/permissions/repositories/{repository_id} 移出选定。 */
fun GithubApi.removeOrgActionsSelectedRepo(org: String, repoId: Long) {
    deleteJson("${orgActionsBase(org)}/permissions/repositories/$repoId")
}

fun GithubApi.orgSelectedActions(org: String): Json.Obj =
    selectedActionsOf(orgActionsBase(org))

fun GithubApi.setOrgSelectedActions(
    org: String, githubOwned: Boolean, verified: Boolean, patterns: List<String>,
) = setSelectedActionsOf(orgActionsBase(org), githubOwned, verified, patterns)

/** GET /orgs/{org}/actions/permissions/workflow（组织默认 workflow 权限）。 */
fun GithubApi.orgWorkflowPermissions(org: String): Json.Obj =
    permGet(orgActionsBase(org), "workflow", "组织 workflow 权限")

/** PUT /orgs/{org}/actions/permissions/workflow。 */
fun GithubApi.setOrgWorkflowPermissions(
    org: String, defaultWorkflowPermissions: String,
    canApprovePullRequestReviews: Boolean,
) {
    require(defaultWorkflowPermissions == "read" || defaultWorkflowPermissions == "write") {
        "default_workflow_permissions 只能是 read 或 write"
    }
    permPut(
        orgActionsBase(org), "workflow",
        Json.objOf(
            "default_workflow_permissions" to defaultWorkflowPermissions,
            "can_approve_pull_request_reviews" to canApprovePullRequestReviews,
        ),
    )
}

fun GithubApi.orgArtifactRetention(org: String): Json.Obj =
    retentionOf(orgActionsBase(org))

fun GithubApi.setOrgArtifactRetention(org: String, days: Long) =
    setRetentionOf(orgActionsBase(org), days)

fun GithubApi.orgForkApproval(org: String): Json.Obj = forkApprovalOf(orgActionsBase(org))

fun GithubApi.setOrgForkApproval(org: String, policy: String) =
    setForkApprovalOf(orgActionsBase(org), policy)

fun GithubApi.orgForkPrivate(org: String): Json.Obj = forkPrivateOf(orgActionsBase(org))

fun GithubApi.setOrgForkPrivate(
    org: String, runWorkflows: Boolean, sendWriteTokens: Boolean,
    sendSecrets: Boolean, requireApproval: Boolean?,
) = setForkPrivateOf(
    orgActionsBase(org), runWorkflows, sendWriteTokens, sendSecrets, requireApproval,
)

// ---------------------------------------------------------------- 缓存

/** GET .../actions/cache/usage（仓库缓存用量，约 5 分钟刷新）。 */
fun GithubApi.repoCacheUsage(owner: String, name: String): Json.Obj =
    getObj("${repoActionsBase(owner, name)}/cache/usage", "缓存用量")

/** GET /orgs/{org}/actions/cache/usage（组织缓存总用量）。 */
fun GithubApi.orgCacheUsage(org: String): Json.Obj =
    getObj("${orgActionsBase(org)}/cache/usage", "组织缓存用量")

/** GET /orgs/{org}/actions/cache/usage-by-repository（按仓库拆分）。 */
fun GithubApi.orgCacheUsageByRepo(org: String): List<Json.Obj> =
    pagedKey("${orgActionsBase(org)}/cache/usage-by-repository", "repository_cache_usages")

/**
 * GET .../actions/caches 缓存列表（可按 key/ref 过滤，分页拉全）。
 * sort: created_at / last_accessed_at / size_in_bytes。
 */
fun GithubApi.repoCaches(
    owner: String, name: String, key: String?, ref: String?,
): List<ActionsCacheEntry> {
    val params = mutableListOf<String>()
    if (!key.isNullOrBlank()) params.add("key=${enc(key.trim())}")
    if (!ref.isNullOrBlank()) params.add("ref=${enc(ref.trim())}")
    params.add("sort=last_accessed_at")
    params.add("direction=desc")
    val url = "${repoActionsBase(owner, name)}/caches?" + params.joinToString("&")
    return pagedKey(url, "actions_caches").map { o ->
        ActionsCacheEntry(
            id = o.long("id") ?: 0,
            key = o.str("key") ?: "",
            ref = o.str("ref"),
            sizeBytes = o.long("size_in_bytes") ?: 0,
            createdAt = o.str("created_at"),
            lastAccessedAt = o.str("last_accessed_at"),
        )
    }
}

/** DELETE .../actions/caches/{cache_id} 删除单个缓存，不可逆。 */
fun GithubApi.deleteRepoCache(owner: String, name: String, cacheId: Long) {
    deleteJson("${repoActionsBase(owner, name)}/caches/$cacheId")
}

/**
 * DELETE .../actions/caches?key=...[&ref=...] 按 key 删除缓存，
 * 返回服务端报告的删除条数（total_count），无此字段回 -1。
 */
fun GithubApi.deleteRepoCachesByKey(
    owner: String, name: String, key: String, ref: String?,
): Long {
    require(key.isNotBlank()) { "缓存 key 不能为空" }
    var url = "${repoActionsBase(owner, name)}/caches?key=${enc(key.trim())}"
    if (!ref.isNullOrBlank()) url += "&ref=${enc(ref.trim())}"
    val j = deleteJson(url)
    return (j as? Json.Obj)?.long("total_count") ?: -1
}

// 缓存上限：仓库面在 /repos/.../actions/cache/*；组织面官方路径为
// /organizations/{org}/actions/cache/*（与 usage 的 /orgs/ 前缀不同，照官方）。

fun GithubApi.repoCacheStorageLimit(owner: String, name: String): Json.Obj =
    getObj("${repoActionsBase(owner, name)}/cache/storage-limit", "缓存存储上限")

fun GithubApi.setRepoCacheStorageLimit(owner: String, name: String, gb: Long) {
    ActionsTailLogic.validateCacheSizeGb(gb)?.let { throw IllegalArgumentException(it) }
    putJson(
        "${repoActionsBase(owner, name)}/cache/storage-limit",
        Json.objOf("max_cache_size_gb" to gb),
    )
}

fun GithubApi.repoCacheRetentionLimit(owner: String, name: String): Json.Obj =
    getObj("${repoActionsBase(owner, name)}/cache/retention-limit", "缓存保留上限")

fun GithubApi.setRepoCacheRetentionLimit(owner: String, name: String, days: Long) {
    ActionsTailLogic.validateCacheRetentionDays(days)?.let {
        throw IllegalArgumentException(it)
    }
    putJson(
        "${repoActionsBase(owner, name)}/cache/retention-limit",
        Json.objOf("max_cache_retention_days" to days),
    )
}

private fun GithubApi.orgCacheLimitBase(org: String): String =
    "https://api.github.com/organizations/${enc(org)}/actions/cache"

fun GithubApi.orgCacheStorageLimit(org: String): Json.Obj =
    getObj("${orgCacheLimitBase(org)}/storage-limit", "组织缓存存储上限")

fun GithubApi.setOrgCacheStorageLimit(org: String, gb: Long) {
    ActionsTailLogic.validateCacheSizeGb(gb)?.let { throw IllegalArgumentException(it) }
    putJson(
        "${orgCacheLimitBase(org)}/storage-limit",
        Json.objOf("max_cache_size_gb" to gb),
    )
}

fun GithubApi.orgCacheRetentionLimit(org: String): Json.Obj =
    getObj("${orgCacheLimitBase(org)}/retention-limit", "组织缓存保留上限")

fun GithubApi.setOrgCacheRetentionLimit(org: String, days: Long) {
    ActionsTailLogic.validateCacheRetentionDays(days)?.let {
        throw IllegalArgumentException(it)
    }
    putJson(
        "${orgCacheLimitBase(org)}/retention-limit",
        Json.objOf("max_cache_retention_days" to days),
    )
}

// ---------------------------------------------------------------- Runner（仓库/组织同形）

private fun GithubApi.runnersOf(base: String): List<SelfHostedRunner> =
    pagedKey("$base/runners", "runners").map(::parseRunner)

private fun GithubApi.runnerOf(base: String, runnerId: Long): SelfHostedRunner =
    parseRunner(getObj("$base/runners/$runnerId", "Runner 详情"))

private fun GithubApi.deleteRunnerOf(base: String, runnerId: Long) {
    deleteJson("$base/runners/$runnerId")
}

/**
 * POST {base}/runners/registration-token|remove-token。
 * 返回 token 与过期时间；token 只交 UI 一次性展示，不落盘不记日志。
 */
private fun GithubApi.runnerTokenOf(base: String, kind: String): Pair<String, String?> {
    val j = postJson("$base/runners/$kind-token", Json.objOf())
    val o = j as? Json.Obj ?: throw ApiException(0, "Runner token 响应异常")
    val token = o.str("token")?.takeIf { it.isNotBlank() }
        ?: throw ApiException(0, "Runner token 响应缺少 token")
    return token to o.str("expires_at")
}

/** GET {base}/runners/downloads 只取信息字段，不跟随 download_url。 */
private fun GithubApi.runnerDownloadsOf(base: String): List<RunnerDownload> {
    val (j, _) = getJson("$base/runners/downloads")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        val o = item as? Json.Obj ?: return@mapNotNull null
        RunnerDownload(
            os = o.str("os") ?: "",
            architecture = o.str("architecture") ?: "",
            filename = o.str("filename") ?: "",
            sha256 = o.str("sha256_checksum"),
        )
    } ?: emptyList()
}

fun GithubApi.repoRunners(owner: String, name: String): List<SelfHostedRunner> =
    runnersOf(repoActionsBase(owner, name))

fun GithubApi.repoRunner(owner: String, name: String, runnerId: Long): SelfHostedRunner =
    runnerOf(repoActionsBase(owner, name), runnerId)

fun GithubApi.deleteRepoRunner(owner: String, name: String, runnerId: Long) =
    deleteRunnerOf(repoActionsBase(owner, name), runnerId)

fun GithubApi.repoRunnerRegistrationToken(
    owner: String, name: String,
): Pair<String, String?> = runnerTokenOf(repoActionsBase(owner, name), "registration")

fun GithubApi.repoRunnerRemoveToken(
    owner: String, name: String,
): Pair<String, String?> = runnerTokenOf(repoActionsBase(owner, name), "remove")

fun GithubApi.repoRunnerDownloads(owner: String, name: String): List<RunnerDownload> =
    runnerDownloadsOf(repoActionsBase(owner, name))

fun GithubApi.orgRunners(org: String): List<SelfHostedRunner> =
    runnersOf(orgActionsBase(org))

fun GithubApi.orgRunner(org: String, runnerId: Long): SelfHostedRunner =
    runnerOf(orgActionsBase(org), runnerId)

fun GithubApi.deleteOrgRunner(org: String, runnerId: Long) =
    deleteRunnerOf(orgActionsBase(org), runnerId)

fun GithubApi.orgRunnerRegistrationToken(org: String): Pair<String, String?> =
    runnerTokenOf(orgActionsBase(org), "registration")

fun GithubApi.orgRunnerRemoveToken(org: String): Pair<String, String?> =
    runnerTokenOf(orgActionsBase(org), "remove")

fun GithubApi.orgRunnerDownloads(org: String): List<RunnerDownload> =
    runnerDownloadsOf(orgActionsBase(org))

// ---------------------------------------------------------------- Runner 组（组织面）

private fun parseRunnerGroup(o: Json.Obj): RunnerGroup = RunnerGroup(
    id = o.long("id") ?: 0,
    name = o.str("name") ?: "",
    visibility = o.str("visibility") ?: "",
    isDefault = o.bool("default") ?: false,
    allowsPublicRepositories = o.bool("allows_public_repositories") ?: false,
    selectedRepositoriesUrlPresent = o.str("selected_repositories_url") != null,
)

/** GET /orgs/{org}/actions/runner-groups，分页拉全。 */
fun GithubApi.orgRunnerGroups(org: String): List<RunnerGroup> =
    pagedKey("${orgActionsBase(org)}/runner-groups", "runner_groups")
        .map(::parseRunnerGroup)

/** GET /orgs/{org}/actions/runner-groups/{group_id}。 */
fun GithubApi.orgRunnerGroup(org: String, groupId: Long): RunnerGroup =
    parseRunnerGroup(
        getObj("${orgActionsBase(org)}/runner-groups/$groupId", "Runner 组详情")
    )

/**
 * POST /orgs/{org}/actions/runner-groups 新建组。
 * visibility: all / selected；selected 时可带 selected_repository_ids。
 */
fun GithubApi.createOrgRunnerGroup(
    org: String, name: String, visibility: String,
    allowsPublicRepositories: Boolean, selectedRepoIds: List<Long>,
): RunnerGroup {
    require(name.isNotBlank()) { "Runner 组名不能为空" }
    require(visibility in ActionsTailLogic.runnerGroupVisibilityOptions.map { it.first }) {
        "visibility 取值非法：$visibility"
    }
    val j = postJson(
        "${orgActionsBase(org)}/runner-groups",
        Json.objOf(
            "name" to name.trim(),
            "visibility" to visibility,
            "allows_public_repositories" to allowsPublicRepositories,
            "selected_repository_ids" to
                selectedRepoIds.takeIf { visibility == "selected" && it.isNotEmpty() },
        ),
    )
    return parseRunnerGroup(j as? Json.Obj ?: throw ApiException(0, "新建 Runner 组响应异常"))
}

/** PATCH /orgs/{org}/actions/runner-groups/{group_id} 改组设置。 */
fun GithubApi.updateOrgRunnerGroup(
    org: String, groupId: Long, name: String, visibility: String,
    allowsPublicRepositories: Boolean,
): RunnerGroup {
    require(name.isNotBlank()) { "Runner 组名不能为空" }
    require(visibility in ActionsTailLogic.runnerGroupVisibilityOptions.map { it.first }) {
        "visibility 取值非法：$visibility"
    }
    val j = patchJson(
        "${orgActionsBase(org)}/runner-groups/$groupId",
        Json.objOf(
            "name" to name.trim(),
            "visibility" to visibility,
            "allows_public_repositories" to allowsPublicRepositories,
        ),
    )
    return parseRunnerGroup(j as? Json.Obj ?: throw ApiException(0, "更新 Runner 组响应异常"))
}

/** DELETE /orgs/{org}/actions/runner-groups/{group_id}，不可逆。 */
fun GithubApi.deleteOrgRunnerGroup(org: String, groupId: Long) {
    deleteJson("${orgActionsBase(org)}/runner-groups/$groupId")
}

/** GET .../runner-groups/{group_id}/runners 组内 Runner 列表。 */
fun GithubApi.orgRunnerGroupRunners(org: String, groupId: Long): List<SelfHostedRunner> =
    pagedKey("${orgActionsBase(org)}/runner-groups/$groupId/runners", "runners")
        .map(::parseRunner)

/** PUT .../runner-groups/{group_id}/runners 整表设置组内 Runner。 */
fun GithubApi.setOrgRunnerGroupRunners(org: String, groupId: Long, runnerIds: List<Long>) {
    putJson(
        "${orgActionsBase(org)}/runner-groups/$groupId/runners",
        Json.objOf("runner_ids" to runnerIds),
    )
}

/** PUT .../runner-groups/{group_id}/runners/{runner_id} 把 Runner 加入组。 */
fun GithubApi.addRunnerToGroup(org: String, groupId: Long, runnerId: Long) {
    putJson("${orgActionsBase(org)}/runner-groups/$groupId/runners/$runnerId", Json.objOf())
}

/** DELETE .../runner-groups/{group_id}/runners/{runner_id} 把 Runner 移出组。 */
fun GithubApi.removeRunnerFromGroup(org: String, groupId: Long, runnerId: Long) {
    deleteJson("${orgActionsBase(org)}/runner-groups/$groupId/runners/$runnerId")
}

/** GET .../runner-groups/{group_id}/repositories 组可访问仓库列表。 */
fun GithubApi.orgRunnerGroupRepos(org: String, groupId: Long): List<Repo> =
    pagedKey("${orgActionsBase(org)}/runner-groups/$groupId/repositories", "repositories")
        .map(Parse::repo)

/** PUT .../runner-groups/{group_id}/repositories 整表设置组可访问仓库。 */
fun GithubApi.setOrgRunnerGroupRepos(org: String, groupId: Long, repoIds: List<Long>) {
    putJson(
        "${orgActionsBase(org)}/runner-groups/$groupId/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT .../runner-groups/{group_id}/repositories/{repository_id} 加入可访问。 */
fun GithubApi.addRepoToRunnerGroup(org: String, groupId: Long, repoId: Long) {
    putJson(
        "${orgActionsBase(org)}/runner-groups/$groupId/repositories/$repoId", Json.objOf(),
    )
}

/** DELETE .../runner-groups/{group_id}/repositories/{repository_id} 移出可访问。 */
fun GithubApi.removeRepoFromRunnerGroup(org: String, groupId: Long, repoId: Long) {
    deleteJson("${orgActionsBase(org)}/runner-groups/$groupId/repositories/$repoId")
}

// ---------------------------------------------------------------- 组织账单用量

/** GET /orgs/{org}/settings/billing/actions（组织 Actions 分钟用量，只读）。 */
fun GithubApi.orgBillingActions(org: String): Json.Obj =
    getObj("${orgBase(org)}/settings/billing/actions", "组织 Actions 用量")

/** GET /orgs/{org}/settings/billing/shared-storage（共享存储用量，只读）。 */
fun GithubApi.orgBillingSharedStorage(org: String): Json.Obj =
    getObj("${orgBase(org)}/settings/billing/shared-storage", "共享存储用量")
