package com.prism.githubclient.api

import com.prism.githubclient.core.ActionsHealth
import com.prism.githubclient.core.AlertHealth
import com.prism.githubclient.core.HealthJudge
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.RepoHealth
import com.prism.githubclient.net.ApiException

/**
 * 健康看板取数：每仓四项（Actions 最近运行 / Dependabot+代码扫描告警 /
 * 最新 Release），全部走 getJson 缓存+ETag 条件请求。
 * 告警接口未开启或无权限回 403/404，如实标 unavailable，不编造数字；
 * 限流异常上抛，由看板停批并保留缓存视图。缓存遍 CacheMiss 上抛，
 * 由看板把该仓标为未加载。
 */

/** 最近一次 Actions 运行（per_page=1）；无记录返回 null。 */
fun GithubApi.latestRun(owner: String, name: String): WorkflowRun? {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/runs?per_page=1"
    )
    return (j as? Json.Obj)?.arr("workflow_runs")
        ?.firstOrNull()?.let { (it as? Json.Obj)?.let(Parse::run) }
}

private fun GithubApi.openAlertCount(
    owner: String, name: String, fetch: GithubApi.(String, String) -> List<Json.Obj>,
): Pair<Int?, Boolean> {
    // 返回 (数量或 null=未开启/无权限, 是否触顶 100)
    return try {
        val list = fetch(owner, name)
        list.size to (list.size >= 100)
    } catch (e: ApiException) {
        if (e.rateLimited) throw e
        if (e.status == 403 || e.status == 404) null to false else throw e
    }
}

/** Dependabot + 代码扫描未处理告警合计；两类都不可读时 unavailable。 */
fun GithubApi.openAlerts(owner: String, name: String): AlertHealth {
    val (dep, depCapped) = openAlertCount(owner, name) { o, n -> dependabotAlerts(o, n, "open") }
    val (code, codeCapped) = openAlertCount(owner, name) { o, n -> codeScanningAlerts(o, n, "open") }
    if (dep == null && code == null) return AlertHealth(count = null, unavailable = true)
    return AlertHealth(
        count = (dep ?: 0) + (code ?: 0),
        capped = depCapped || codeCapped,
        partial = dep == null || code == null,
    )
}

/**
 * 单仓健康聚合。unread 由调用方从通知列表按仓库聚合传入（不逐仓查通知）。
 * 单项失败（非限流）降级为未知并记 error，不拖垮整仓；限流上抛停批。
 */
fun GithubApi.repoHealth(repo: Repo, unread: Int): RepoHealth {
    var error: String? = null
    var actions = ActionsHealth.UNKNOWN
    var actionsName = ""
    var actionsAt: String? = null
    try {
        val run = latestRun(repo.owner, repo.name)
        if (run == null) {
            actions = ActionsHealth.NONE
        } else {
            actions = HealthJudge.actionsState(run.status, run.conclusion)
            actionsName = run.name
            actionsAt = run.createdAt
        }
    } catch (e: ApiException) {
        if (e.rateLimited) throw e
        error = e.message
    }
    var alerts = AlertHealth(null)
    try {
        alerts = openAlerts(repo.owner, repo.name)
    } catch (e: ApiException) {
        if (e.rateLimited) throw e
        if (error == null) error = e.message
    }
    var releaseTag: String? = null
    var releaseAt: String? = null
    var releaseLoaded = false
    try {
        val rel = latestRelease(repo.owner, repo.name)
        releaseLoaded = true
        releaseTag = rel?.tag
        releaseAt = rel?.publishedAt
    } catch (e: ApiException) {
        if (e.rateLimited) throw e
        if (error == null) error = e.message
    }
    return RepoHealth(
        fullName = repo.fullName,
        owner = repo.owner,
        name = repo.name,
        private = repo.private,
        actions = actions,
        actionsName = actionsName,
        actionsAt = actionsAt,
        alerts = alerts,
        releaseTag = releaseTag,
        releaseAt = releaseAt,
        releaseLoaded = releaseLoaded,
        unread = unread,
        pushedAt = repo.pushedAt ?: repo.updatedAt,
        loaded = true,
        error = error,
    )
}
