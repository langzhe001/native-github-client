package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * Actions 运维域（第二批）：工作流列表/手动触发、运行取消/重跑/删除、
 * jobs 与步骤、日志与产物下载、仓库级 Actions 设置。
 * 全部走 GithubApi 的 internal helpers 自拼路径，不跟随服务端返回 URL。
 *
 * 下载纪律：日志 zip / 产物 zip / 单 job 日志的 302 落点（Azure Blob 等）
 * 由网络层下载窄例外处理，跨 host 剥离 Authorization，本层不接触落点 URL。
 * 日志内容按敏感数据对待：只以返回值交 UI 内存显示，本层不落盘、不记日志。
 * 仓库级 Actions Secrets/Variables 见 SecretsApi.kt，此处不重复。
 */

data class Workflow(val id: Long, val name: String, val path: String, val state: String)

data class JobStep(
    val name: String, val status: String, val conclusion: String?, val number: Long,
)

data class Job(
    val id: Long, val name: String, val status: String, val conclusion: String?,
    val steps: List<JobStep>,
)

data class Artifact(
    val id: Long, val name: String, val sizeBytes: Long, val expired: Boolean,
    val createdAt: String?,
)

private fun GithubApi.actionsRepoPath(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

/** total_count 形态的列表接口分页拉全（上限 20 页 × 100，防异常响应无限翻页）。 */
private fun GithubApi.actionsPaged(
    owner: String, name: String, subPath: String, key: String,
): List<Json.Obj> {
    val out = mutableListOf<Json.Obj>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson(
            "${actionsRepoPath(owner, name)}/$subPath?per_page=100&page=$page"
        )
        val o = j as? Json.Obj ?: break
        val items = o.arr(key).mapNotNull { it as? Json.Obj }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

// ---- 工作流 ----

/** GET /repos/{owner}/{repo}/actions/workflows，分页拉全。 */
fun GithubApi.workflows(owner: String, name: String): List<Workflow> =
    actionsPaged(owner, name, "actions/workflows", "workflows").map { o ->
        Workflow(
            id = o.long("id") ?: 0,
            name = o.str("name") ?: "",
            path = o.str("path") ?: "",
            state = o.str("state") ?: "",
        )
    }

/**
 * POST /repos/{owner}/{repo}/actions/workflows/{workflow_id}/dispatches，成功 204。
 * 仅声明了 workflow_dispatch 的工作流可触发，否则服务端报错原样抛。
 * inputs 为空时不传该字段；值一律按字符串传（布尔/数字输入写 "true"/"3" 形态）。
 */
fun GithubApi.dispatchWorkflow(
    owner: String, name: String, workflowId: Long, ref: String,
    inputs: Map<String, String>,
) {
    require(ref.isNotBlank()) { "ref 不能为空" }
    postJson(
        "${actionsRepoPath(owner, name)}/actions/workflows/$workflowId/dispatches",
        Json.objOf(
            "ref" to ref,
            "inputs" to inputs.takeIf { it.isNotEmpty() },
        ),
    )
}

// ---- 运行 ----

/** GET /repos/{owner}/{repo}/actions/runs 分页版（每页 30），解析复用 Parse.run。 */
fun GithubApi.workflowRunsPaged(owner: String, name: String, page: Int): List<WorkflowRun> {
    val (j, _) = getJson(
        "${actionsRepoPath(owner, name)}/actions/runs?per_page=30&page=${page.coerceAtLeast(1)}"
    )
    return (j as? Json.Obj)?.arr("workflow_runs")
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::run) } ?: emptyList()
}

/** POST /repos/{owner}/{repo}/actions/runs/{run_id}/cancel，成功 202（异步取消）。 */
fun GithubApi.cancelRun(owner: String, name: String, runId: Long) {
    postJson("${actionsRepoPath(owner, name)}/actions/runs/$runId/cancel", Json.objOf())
}

/**
 * POST .../actions/runs/{run_id}/rerun（全部）或 /rerun-failed-jobs（仅失败 job）。
 * 仅已完成（completed）的运行可重跑，否则服务端报错原样抛。
 */
fun GithubApi.rerunRun(owner: String, name: String, runId: Long, failedOnly: Boolean) {
    val action = if (failedOnly) "rerun-failed-jobs" else "rerun"
    postJson("${actionsRepoPath(owner, name)}/actions/runs/$runId/$action", Json.objOf())
}

/** DELETE /repos/{owner}/{repo}/actions/runs/{run_id}，不可逆，成功 204。 */
fun GithubApi.deleteRun(owner: String, name: String, runId: Long) {
    deleteJson("${actionsRepoPath(owner, name)}/actions/runs/$runId")
}

/** GET /repos/{owner}/{repo}/actions/runs/{run_id}/jobs（含每 job 步骤清单），分页拉全。 */
fun GithubApi.runJobs(owner: String, name: String, runId: Long): List<Job> =
    actionsPaged(owner, name, "actions/runs/$runId/jobs", "jobs").map { o ->
        Job(
            id = o.long("id") ?: 0,
            name = o.str("name") ?: "",
            status = o.str("status") ?: "",
            conclusion = o.str("conclusion"),
            steps = o.arr("steps").mapNotNull { s ->
                (s as? Json.Obj)?.let {
                    JobStep(
                        name = it.str("name") ?: "",
                        status = it.str("status") ?: "",
                        conclusion = it.str("conclusion"),
                        number = it.long("number") ?: 0,
                    )
                }
            },
        )
    }

// ---- 日志（敏感：只回内存，不落盘）----

/**
 * GET /repos/{owner}/{repo}/actions/runs/{run_id}/logs，302 跳 Azure Blob
 * 由网络层下载窄例外处理，返回全部日志 zip 字节，上限 64MB。
 */
fun GithubApi.runLogs(owner: String, name: String, runId: Long): ByteArray =
    requestRaw(
        "GET",
        "${actionsRepoPath(owner, name)}/actions/runs/$runId/logs",
        maxBodyBytes = 64 * 1024 * 1024,
    ).body

/**
 * GET /repos/{owner}/{repo}/actions/jobs/{job_id}/logs，返回纯文本日志。
 * 上限 16MB（超限网络层拒绝）；UI 侧再做显示截断。
 * job 未完成时服务端可能回 404，原样抛 ApiException。
 */
fun GithubApi.jobLogs(owner: String, name: String, jobId: Long): String =
    requestRaw(
        "GET",
        "${actionsRepoPath(owner, name)}/actions/jobs/$jobId/logs",
        maxBodyBytes = 16 * 1024 * 1024,
    ).bodyText()

// ---- 产物 ----

/** GET /repos/{owner}/{repo}/actions/runs/{run_id}/artifacts，分页拉全。 */
fun GithubApi.runArtifacts(owner: String, name: String, runId: Long): List<Artifact> =
    actionsPaged(owner, name, "actions/runs/$runId/artifacts", "artifacts").map { o ->
        Artifact(
            id = o.long("id") ?: 0,
            name = o.str("name") ?: "",
            sizeBytes = o.long("size_in_bytes") ?: 0,
            expired = o.bool("expired") ?: false,
            createdAt = o.str("created_at"),
        )
    }

/**
 * GET /repos/{owner}/{repo}/actions/artifacts/{artifact_id}/zip，302 落点
 * 由网络层下载窄例外处理，返回 zip 字节，上限 64MB。
 */
fun GithubApi.downloadArtifact(owner: String, name: String, artifactId: Long): ByteArray =
    requestRaw(
        "GET",
        "${actionsRepoPath(owner, name)}/actions/artifacts/$artifactId/zip",
        maxBodyBytes = 64 * 1024 * 1024,
    ).body

/** DELETE /repos/{owner}/{repo}/actions/artifacts/{artifact_id}，不可逆，成功 204。 */
fun GithubApi.deleteArtifact(owner: String, name: String, artifactId: Long) {
    deleteJson("${actionsRepoPath(owner, name)}/actions/artifacts/$artifactId")
}

// ---- 仓库级 Actions 设置 ----

/** GET /repos/{owner}/{repo}/actions/permissions，原样回对象（enabled / allowed_actions 等）。 */
fun GithubApi.actionsPermissions(owner: String, name: String): Json.Obj {
    val (j, _) = getJson("${actionsRepoPath(owner, name)}/actions/permissions")
    return j as? Json.Obj ?: throw ApiException(0, "Actions 权限响应异常")
}

/** PUT /repos/{owner}/{repo}/actions/permissions {enabled}，成功 204。 */
fun GithubApi.setActionsEnabled(owner: String, name: String, enabled: Boolean) {
    putJson(
        "${actionsRepoPath(owner, name)}/actions/permissions",
        Json.objOf("enabled" to enabled),
    )
}

/** GET /repos/{owner}/{repo}/actions/permissions/workflow，原样回对象。 */
fun GithubApi.workflowPermissions(owner: String, name: String): Json.Obj {
    val (j, _) = getJson("${actionsRepoPath(owner, name)}/actions/permissions/workflow")
    return j as? Json.Obj ?: throw ApiException(0, "workflow 权限响应异常")
}

/**
 * PUT /repos/{owner}/{repo}/actions/permissions/workflow，成功 204。
 * [defaultWorkflowPermissions] 只接受 "read" / "write"。
 */
fun GithubApi.setWorkflowPermissions(
    owner: String, name: String,
    defaultWorkflowPermissions: String,
    canApprovePullRequestReviews: Boolean,
) {
    require(defaultWorkflowPermissions == "read" || defaultWorkflowPermissions == "write") {
        "default_workflow_permissions 只能是 read 或 write"
    }
    putJson(
        "${actionsRepoPath(owner, name)}/actions/permissions/workflow",
        Json.objOf(
            "default_workflow_permissions" to defaultWorkflowPermissions,
            "can_approve_pull_request_reviews" to canApprovePullRequestReviews,
        ),
    )
}
