package com.prism.githubclient.api

import com.prism.githubclient.core.CacheEntry
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.RepoTailLogic
import com.prism.githubclient.net.ApiException

/**
 * 仓库长尾域（v0.17.0）：Dependabot 配置与告警处置、代码/密钥扫描处置、
 * 安全公告、规则集新建/更新/分支生效规则、流量与仓库统计（202 重试）、
 * Check Runs/注解/提交状态、部署、Fork 同步上游、服务端合并、
 * Pages 请求构建、Webhook 投递/重投、Autolinks、私密漏洞报告开关、
 * 环境详情与评审人/分支策略、提交评论改删、仓库团队、blob/matching-refs、
 * Release 单取/附件改名。
 *
 * 全部走 GithubApi internal helpers 自拼 api.github.com 路径，
 * 不跟随服务端返回 URL。密钥扫描只处置状态、不取 secret 原值；
 * Webhook 投递只取列表摘要、不取单条 payload/headers。
 */

private fun GithubApi.tailRepoPath(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

private fun GithubApi.tailList(url: String): List<Json.Obj> {
    val (j, _) = getJson(url)
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

// ---- Dependabot 配置（.github/dependabot.yml，经 contents 读改）----

data class DependabotConfig(val text: String?, val sha: String?)

/**
 * 读 .github/dependabot.yml（默认分支）。文件不存在返回 text/sha 均为 null；
 * 存在时带 sha 供更新时乐观锁。复用 contents 端点，不新增端点。
 */
fun GithubApi.dependabotConfig(owner: String, name: String): DependabotConfig {
    val sha = fileSha(owner, name, ".github/dependabot.yml", null) ?: return DependabotConfig(null, null)
    val text = fileText(owner, name, ".github/dependabot.yml", null)
    return DependabotConfig(text, sha)
}

/** 写 .github/dependabot.yml（新建或更新，[sha] 为读到的旧 sha，新建传 null）。 */
fun GithubApi.saveDependabotConfig(
    owner: String, name: String, text: String, sha: String?, message: String,
) {
    RepoTailLogic.validateDependabotYaml(text)?.let { throw ApiException(0, it) }
    createOrUpdateFile(
        owner, name, ".github/dependabot.yml",
        text.toByteArray(Charsets.UTF_8), message, null, sha,
    )
}

// ---- 安全告警处置 ----

/** PATCH /repos/{o}/{r}/dependabot/alerts/{n}，关闭须带原因，重开传 dismiss=false。 */
fun GithubApi.updateDependabotAlert(
    owner: String, name: String, alertNumber: Long,
    dismiss: Boolean, reason: String?, comment: String?,
) {
    patchJson(
        "${tailRepoPath(owner, name)}/dependabot/alerts/$alertNumber",
        RepoTailLogic.alertPatch(RepoTailLogic.AlertKind.DEPENDABOT, dismiss, reason, comment),
    )
}

/** PATCH /repos/{o}/{r}/code-scanning/alerts/{n}。 */
fun GithubApi.updateCodeScanningAlert(
    owner: String, name: String, alertNumber: Long,
    dismiss: Boolean, reason: String?, comment: String?,
) {
    patchJson(
        "${tailRepoPath(owner, name)}/code-scanning/alerts/$alertNumber",
        RepoTailLogic.alertPatch(RepoTailLogic.AlertKind.CODE_SCANNING, dismiss, reason, comment),
    )
}

/**
 * PATCH /repos/{o}/{r}/secret-scanning/alerts/{n}。
 * 只改状态/解决原因，不读取、不回显 secret 原值。
 */
fun GithubApi.updateSecretScanningAlert(
    owner: String, name: String, alertNumber: Long,
    dismiss: Boolean, reason: String?, comment: String?,
) {
    patchJson(
        "${tailRepoPath(owner, name)}/secret-scanning/alerts/$alertNumber",
        RepoTailLogic.alertPatch(RepoTailLogic.AlertKind.SECRET_SCANNING, dismiss, reason, comment),
    )
}

// ---- 安全公告 ----

/** GET /repos/{o}/{r}/security-advisories。 */
fun GithubApi.securityAdvisories(owner: String, name: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/security-advisories?per_page=100")

/**
 * PATCH /repos/{o}/{r}/security-advisories/{ghsa_id} 改状态（v0.27.0）：
 * published 发布 / closed 关闭 / draft 转草稿。需仓库管理员或安全经理权限。
 */
fun GithubApi.updateAdvisoryState(
    owner: String, name: String, ghsaId: String, state: String,
): Json.Obj {
    require(state in setOf("published", "closed", "draft")) {
        "公告状态须为 published/closed/draft"
    }
    val j = patchJson(
        "${tailRepoPath(owner, name)}/security-advisories/${enc(ghsaId)}",
        Json.objOf("state" to state),
    )
    return j as Json.Obj
}

/** POST /repos/{o}/{r}/security-advisories/{ghsa_id}/cve 申请 CVE 编号。 */
fun GithubApi.requestAdvisoryCve(owner: String, name: String, ghsaId: String) {
    postJson(
        "${tailRepoPath(owner, name)}/security-advisories/${enc(ghsaId)}/cve",
        Json.objOf(),
    )
}

/** GET /repos/{o}/{r}/security-advisories/{ghsa_id}。 */
fun GithubApi.securityAdvisory(owner: String, name: String, ghsaId: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/security-advisories/${enc(ghsaId)}")
    return j as Json.Obj
}

// ---- 规则集新建/更新/分支生效规则 ----

/** POST /repos/{o}/{r}/rulesets，返回新建规则集原始对象。 */
fun GithubApi.createRuleset(owner: String, name: String, form: RepoTailLogic.RulesetForm): Json.Obj {
    val j = postJson("${tailRepoPath(owner, name)}/rulesets", RepoTailLogic.rulesetPayload(form))
    return j as Json.Obj
}

/** PUT /repos/{o}/{r}/rulesets/{id}，整体覆盖（表单未支持的规则类型会丢失，UI 已明示）。 */
fun GithubApi.updateRuleset(
    owner: String, name: String, rulesetId: Long, form: RepoTailLogic.RulesetForm,
): Json.Obj {
    val j = putJson(
        "${tailRepoPath(owner, name)}/rulesets/$rulesetId",
        RepoTailLogic.rulesetPayload(form),
    )
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/rules/branches/{branch}，该分支实际生效的全部规则。 */
fun GithubApi.branchRules(owner: String, name: String, branch: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/rules/branches/${encPath(branch)}?per_page=100")

// ---- 流量统计（需 push 权限，近 14 天）----

/** GET /repos/{o}/{r}/traffic/views。 */
fun GithubApi.trafficViews(owner: String, name: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/traffic/views")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/traffic/clones。 */
fun GithubApi.trafficClones(owner: String, name: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/traffic/clones")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/traffic/popular/paths。 */
fun GithubApi.trafficPopularPaths(owner: String, name: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/traffic/popular/paths")

/** GET /repos/{o}/{r}/traffic/popular/referrers。 */
fun GithubApi.trafficPopularReferrers(owner: String, name: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/traffic/popular/referrers")

// ---- 仓库统计（202 计算中需重试）----

/**
 * stats 类 GET：服务端计算中回 202 空 body，此时返回 null（调用方重试）；
 * 正常回 200 解析并写入页面缓存，缓存遍只读缓存（SWR 与 getJson 一致）。
 */
private fun GithubApi.getStatsJson(url: String): Json? {
    val c = cache
    if (fetchMode == GithubApi.FetchMode.CACHE_ONLY) {
        val e = c?.get(url) ?: throw CacheMissException(url)
        mergeStamp(e.storedAtMs)
        return Json.parse(e.body)
    }
    val resp = requestRaw("GET", url)
    if (resp.status == 202) return null
    val body = resp.bodyText()
    if (body.isBlank()) return null
    val parsed = Json.parse(body)
    if (c != null) {
        val cached = c.get(url)
        if (cached == null || cached.body != body) markDataChanged()
        c.put(CacheEntry(url, resp.header("etag"), resp.header("link"), body, System.currentTimeMillis()))
    }
    return parsed
}

/**
 * 带重试的 stats 读取：202 时等待后重试（最多 [attempts] 次）。
 * 缓存遍不重试（无缓存直接抛 CacheMiss 由 SWR 兜底）；仍计算中返回 null。
 */
private fun GithubApi.statsWithRetry(url: String, attempts: Int = 3): Json? {
    var result = getStatsJson(url)
    var tried = 1
    while (result == null && tried < attempts && fetchMode != GithubApi.FetchMode.CACHE_ONLY) {
        Thread.sleep(2_000)
        result = getStatsJson(url)
        tried++
    }
    return result
}

/** GET /repos/{o}/{r}/stats/commit_activity，null=计算中（202 重试后仍未就绪）。 */
fun GithubApi.statsCommitActivity(owner: String, name: String): List<Json.Obj>? {
    val j = statsWithRetry("${tailRepoPath(owner, name)}/stats/commit_activity") ?: return null
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

/** GET /repos/{o}/{r}/stats/code_frequency，每项 [week, additions, deletions]。 */
fun GithubApi.statsCodeFrequency(owner: String, name: String): List<List<Long>>? {
    val j = statsWithRetry("${tailRepoPath(owner, name)}/stats/code_frequency") ?: return null
    return RepoTailLogic.numericRows(j)
}

/** GET /repos/{o}/{r}/stats/punch_card，每项 [weekday, hour, commits]。 */
fun GithubApi.statsPunchCard(owner: String, name: String): List<List<Long>>? {
    val j = statsWithRetry("${tailRepoPath(owner, name)}/stats/punch_card") ?: return null
    return RepoTailLogic.numericRows(j)
}

/** GET /repos/{o}/{r}/stats/contributors。 */
fun GithubApi.statsContributors(owner: String, name: String): List<Json.Obj>? {
    val j = statsWithRetry("${tailRepoPath(owner, name)}/stats/contributors") ?: return null
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

// ---- Check Runs / 注解 / 提交状态 ----

/** GET /repos/{o}/{r}/commits/{ref}/check-runs，返回 (总数, 列表)。 */
fun GithubApi.commitCheckRuns(owner: String, name: String, ref: String): Pair<Long, List<Json.Obj>> {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/commits/${enc(ref)}/check-runs?per_page=100")
    val o = j as Json.Obj
    return (o.long("total_count") ?: 0) to
        o.arr("check_runs").mapNotNull { it as? Json.Obj }
}

/** GET /repos/{o}/{r}/check-suites/{id}/check-runs。 */
fun GithubApi.checkSuiteRuns(owner: String, name: String, suiteId: Long): Pair<Long, List<Json.Obj>> {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/check-suites/$suiteId/check-runs?per_page=100")
    val o = j as Json.Obj
    return (o.long("total_count") ?: 0) to
        o.arr("check_runs").mapNotNull { it as? Json.Obj }
}

/** GET /repos/{o}/{r}/check-runs/{id}/annotations。 */
fun GithubApi.checkRunAnnotations(owner: String, name: String, checkRunId: Long): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/check-runs/$checkRunId/annotations?per_page=100")

/** GET /repos/{o}/{r}/commits/{ref}/status，合并状态对象（含 statuses 列表）。 */
fun GithubApi.commitCombinedStatus(owner: String, name: String, ref: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/commits/${enc(ref)}/status")
    return j as Json.Obj
}

// ---- 部署 ----

/** GET /repos/{o}/{r}/deployments，可按环境名过滤。 */
fun GithubApi.deployments(owner: String, name: String, environment: String? = null): List<Json.Obj> {
    val q = if (environment.isNullOrBlank()) "" else "&environment=${enc(environment)}"
    return tailList("${tailRepoPath(owner, name)}/deployments?per_page=50$q")
}

/** GET /repos/{o}/{r}/deployments/{id}/statuses。 */
fun GithubApi.deploymentStatuses(owner: String, name: String, deploymentId: Long): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/deployments/$deploymentId/statuses?per_page=50")

// ---- Fork 同步上游 / 服务端合并 ----

/**
 * POST /repos/{o}/{r}/merge-upstream，把上游分支同步进 Fork 的同名分支。
 * 返回服务端 message；冲突时服务端回 409，错误原样抛（不强推覆盖）。
 */
fun GithubApi.mergeUpstream(owner: String, name: String, branch: String): String {
    RepoTailLogic.validateRefName(branch, "分支")?.let { throw ApiException(0, it) }
    val j = postJson(
        "${tailRepoPath(owner, name)}/merge-upstream",
        Json.objOf("branch" to branch.trim()),
    )
    return (j as? Json.Obj)?.str("message") ?: "已同步上游"
}

/**
 * POST /repos/{o}/{r}/merges，服务端把 head 合并进 base。
 * 已是最新回 204（返回 null）；合并成功返回新提交对象；冲突回 409 原样抛。
 */
fun GithubApi.mergeBranches(
    owner: String, name: String, base: String, head: String, message: String?,
): Json.Obj? {
    RepoTailLogic.validateMerge(base, head)?.let { throw ApiException(0, it) }
    val j = postJson(
        "${tailRepoPath(owner, name)}/merges",
        Json.objOf(
            "base" to base.trim(),
            "head" to head.trim(),
            "commit_message" to message?.trim()?.takeIf { it.isNotEmpty() },
        ),
    )
    return j as? Json.Obj
}

// ---- Pages 请求构建 / 最近构建 ----

/** POST /repos/{o}/{r}/pages/builds，请求一次 Pages 构建。 */
fun GithubApi.requestPagesBuild(owner: String, name: String): Json.Obj {
    val j = postJson("${tailRepoPath(owner, name)}/pages/builds", Json.objOf())
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/pages/builds/latest，无构建记录回 404 -> null。 */
fun GithubApi.latestPagesBuild(owner: String, name: String): Json.Obj? = try {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/pages/builds/latest")
    j as? Json.Obj
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

// ---- Webhook 投递 / 重投 ----

/**
 * GET /repos/{o}/{r}/hooks/{id}/deliveries，投递摘要列表。
 * 只取列表字段（状态/事件/时间），不取单条投递的 payload/headers。
 */
fun GithubApi.webhookDeliveries(owner: String, name: String, hookId: Long): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/hooks/$hookId/deliveries?per_page=50")

/** POST /repos/{o}/{r}/hooks/{id}/deliveries/{delivery_id}/attempts，重投一次。 */
fun GithubApi.redeliverWebhook(owner: String, name: String, hookId: Long, deliveryId: Long) {
    postJson(
        "${tailRepoPath(owner, name)}/hooks/$hookId/deliveries/$deliveryId/attempts",
        Json.objOf(),
    )
}

// ---- Autolinks ----

/** GET /repos/{o}/{r}/autolinks。 */
fun GithubApi.autolinks(owner: String, name: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/autolinks?per_page=100")

/** POST /repos/{o}/{r}/autolinks，url_template 必须含 <num>。 */
fun GithubApi.createAutolink(
    owner: String, name: String, keyPrefix: String, urlTemplate: String, isAlphanumeric: Boolean,
): Json.Obj {
    RepoTailLogic.validateAutolink(keyPrefix, urlTemplate)?.let { throw ApiException(0, it) }
    val j = postJson(
        "${tailRepoPath(owner, name)}/autolinks",
        Json.objOf(
            "key_prefix" to keyPrefix.trim(),
            "url_template" to urlTemplate.trim(),
            "is_alphanumeric" to isAlphanumeric,
        ),
    )
    return j as Json.Obj
}

/** DELETE /repos/{o}/{r}/autolinks/{id}。 */
fun GithubApi.deleteAutolink(owner: String, name: String, autolinkId: Long) {
    deleteJson("${tailRepoPath(owner, name)}/autolinks/$autolinkId")
}

// ---- 私密漏洞报告开关 ----

/** GET /repos/{o}/{r}/private-vulnerability-reporting，回 enabled；404 -> null（未开启/不支持）。 */
fun GithubApi.privateVulnerabilityReporting(owner: String, name: String): Boolean? = try {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/private-vulnerability-reporting")
    (j as? Json.Obj)?.bool("enabled")
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT/DELETE /repos/{o}/{r}/private-vulnerability-reporting。 */
fun GithubApi.setPrivateVulnerabilityReporting(owner: String, name: String, enabled: Boolean) {
    val url = "${tailRepoPath(owner, name)}/private-vulnerability-reporting"
    if (enabled) putJson(url, null) else deleteJson(url)
}

// ---- 环境详情 / 评审人 / 部署分支策略 ----

/** GET /repos/{o}/{r}/environments/{env}，含 protection_rules 与部署分支策略。 */
fun GithubApi.environmentDetail(owner: String, name: String, envName: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/environments/${enc(envName)}")
    return j as Json.Obj
}

/**
 * PUT /repos/{o}/{r}/environments/{env}（评审人/分支策略表单版）。
 * 参数语义见 [RepoTailLogic.environmentPayload]：null 不提交、空评审人清空、
 * branchPolicy="none" 显式关闭策略。
 */
fun GithubApi.updateEnvironmentProtection(
    owner: String, name: String, envName: String,
    waitTimer: Int?,
    preventSelfReview: Boolean?,
    reviewers: List<Pair<String, Long>>?,
    branchPolicy: String?,
) {
    putJson(
        "${tailRepoPath(owner, name)}/environments/${enc(envName)}",
        RepoTailLogic.environmentPayload(waitTimer, preventSelfReview, reviewers, branchPolicy),
    )
}

// ---- 提交评论改删 ----

/** PATCH /repos/{o}/{r}/comments/{id}，编辑提交评论（只能改自己的，服务端校验）。 */
fun GithubApi.updateCommitComment(owner: String, name: String, commentId: Long, body: String): Comment {
    require(body.isNotBlank()) { "评论不能为空" }
    val j = patchJson(
        "${tailRepoPath(owner, name)}/comments/$commentId",
        Json.objOf("body" to body),
    )
    return Parse.comment(j as Json.Obj)
}

/** DELETE /repos/{o}/{r}/comments/{id}，删除提交评论。 */
fun GithubApi.deleteCommitComment(owner: String, name: String, commentId: Long) {
    deleteJson("${tailRepoPath(owner, name)}/comments/$commentId")
}

// ---- 仓库团队 ----

/** GET /repos/{o}/{r}/teams，有权访问本仓库的组织团队及权限。 */
fun GithubApi.repoTeams(owner: String, name: String): List<Json.Obj> =
    tailList("${tailRepoPath(owner, name)}/teams?per_page=100")

// ---- blob 直读 / matching-refs ----

/** GET /repos/{o}/{r}/git/blobs/{sha}，原始对象（content base64 + size）。 */
fun GithubApi.gitBlob(owner: String, name: String, sha: String): Json.Obj {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/git/blobs/${enc(sha)}")
    return j as Json.Obj
}

/**
 * GET /repos/{o}/{r}/git/matching-refs/{ref}，如 heads/feature、tags/v。
 * 返回 (ref 全名, 指向 sha) 列表。
 */
fun GithubApi.matchingRefs(owner: String, name: String, ref: String): List<Pair<String, String>> {
    val clean = ref.trim().trim('/')
    RepoTailLogic.validateRefName(clean, "ref 前缀")?.let { throw ApiException(0, it) }
    return tailList("${tailRepoPath(owner, name)}/git/matching-refs/${encPath(clean)}")
        .mapNotNull { o ->
            val full = o.str("ref") ?: return@mapNotNull null
            full to (o.obj("object")?.str("sha") ?: "")
        }
}

// ---- Release 单取 / 附件改名 ----

/** GET /repos/{o}/{r}/releases/{id}，按 ID 单取最新详情（含附件）。 */
fun GithubApi.releaseById(owner: String, name: String, releaseId: Long): Release {
    val (j, _) = getJson("${tailRepoPath(owner, name)}/releases/$releaseId")
    return Parse.release(j as Json.Obj)
}

/** PATCH /repos/{o}/{r}/releases/assets/{id}，附件改名（可同时改 label，null 不改）。 */
fun GithubApi.renameReleaseAsset(
    owner: String, name: String, assetId: Long, newName: String, label: String? = null,
): ReleaseAsset {
    RepoTailLogic.validateAssetName(newName)?.let { throw ApiException(0, it) }
    val j = patchJson(
        "${tailRepoPath(owner, name)}/releases/assets/$assetId",
        Json.objOf("name" to newName.trim(), "label" to label?.trim()?.takeIf { it.isNotEmpty() }),
    )
    val o = j as Json.Obj
    return ReleaseAsset(
        o.long("id") ?: assetId, o.str("name") ?: newName.trim(),
        o.long("size") ?: 0, o.long("download_count") ?: 0,
    )
}
