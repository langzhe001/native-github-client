package com.prism.githubclient.api

import com.prism.githubclient.core.FinalTailLogic
import com.prism.githubclient.core.Json

/**
 * 企业只读面（v0.20.0）：Actions 权限、选定组织、Runner/Runner 组、
 * 审计日志、Codespaces 列表。全部只读——企业策略写入不在本批范围
 * （需企业管理员令牌，误改影响面大，跳网页）。
 * 无企业权限时服务端回 403/404，UI 如实标注「无权限或企业不存在」，
 * 不吞错、不缓存审计日志（敏感，走 requestRaw 不进页面缓存）。
 */

private fun GithubApi.enterpriseBase(enterprise: String): String {
    FinalTailLogic.validateEnterpriseSlug(enterprise)
        ?.let { throw IllegalArgumentException(it) }
    return "https://api.github.com/enterprises/${enc(enterprise.trim())}"
}

/** GET /enterprises/{enterprise}/actions/permissions，企业 Actions 总权限。 */
fun GithubApi.enterpriseActionsPermissions(enterprise: String): Json.Obj {
    val (j, _) = getJson("${enterpriseBase(enterprise)}/actions/permissions")
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/selected-actions，允许的 Actions。 */
fun GithubApi.enterpriseSelectedActions(enterprise: String): Json.Obj {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/selected-actions"
    )
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/artifact-and-log-retention，保留期。 */
fun GithubApi.enterpriseArtifactRetention(enterprise: String): Json.Obj {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/artifact-and-log-retention"
    )
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/fork-pr-contributor-approval。 */
fun GithubApi.enterpriseForkApproval(enterprise: String): Json.Obj {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/fork-pr-contributor-approval"
    )
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/self-hosted-runners，自托管 Runner 策略。 */
fun GithubApi.enterpriseSelfHostedRunnersPolicy(enterprise: String): Json.Obj {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/self-hosted-runners"
    )
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/workflow，默认 workflow 权限。 */
fun GithubApi.enterpriseWorkflowPermissions(enterprise: String): Json.Obj {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/workflow"
    )
    return j as Json.Obj
}

/** GET /enterprises/{enterprise}/actions/permissions/organizations，启用 Actions 的组织。 */
fun GithubApi.enterpriseActionsOrganizations(enterprise: String): List<Json.Obj> {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/permissions/organizations?per_page=100"
    )
    return (j as? Json.Obj)?.arr("organizations")
        ?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

/** GET /enterprises/{enterprise}/actions/runners，企业自托管 Runner 列表。 */
fun GithubApi.enterpriseRunners(enterprise: String): List<SelfHostedRunner> {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/runners?per_page=100"
    )
    return (j as? Json.Obj)?.arr("runners")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            SelfHostedRunner(
                id = o.long("id") ?: 0,
                name = o.str("name") ?: "",
                os = o.str("os") ?: "",
                status = o.str("status") ?: "",
                busy = o.bool("busy") ?: false,
                labels = o.arr("labels").mapNotNull { (it as? Json.Obj)?.str("name") },
            )
        }
    } ?: emptyList()
}

/** GET /enterprises/{enterprise}/actions/runner-groups，企业 Runner 组列表。 */
fun GithubApi.enterpriseRunnerGroups(enterprise: String): List<RunnerGroup> {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/actions/runner-groups?per_page=100"
    )
    return (j as? Json.Obj)?.arr("runner_groups")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            RunnerGroup(
                id = o.long("id") ?: 0,
                name = o.str("name") ?: "",
                visibility = o.str("visibility") ?: "",
                isDefault = o.bool("default") ?: false,
                allowsPublicRepositories = o.bool("allows_public_repositories") ?: false,
                selectedRepositoriesUrlPresent = o.str("selected_repositories_url") != null,
            )
        }
    } ?: emptyList()
}

/**
 * GET /enterprises/{enterprise}/audit-log，企业审计日志（只读）。
 * 敏感内容走 requestRaw 不进页面缓存；[phrase] 为官方过滤语法，可空。
 */
fun GithubApi.enterpriseAuditLog(
    enterprise: String, phrase: String? = null,
): List<Json.Obj> {
    val q = StringBuilder("per_page=50")
    if (!phrase.isNullOrBlank()) q.append("&phrase=${enc(phrase.trim())}")
    val resp = requestRaw(
        "GET", "${enterpriseBase(enterprise)}/audit-log?$q",
    )
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

/** GET /enterprises/{enterprise}/codespaces，企业内 Codespaces 列表（只读）。 */
fun GithubApi.enterpriseCodespaces(enterprise: String): List<Codespace> {
    val (j, _) = getJson(
        "${enterpriseBase(enterprise)}/codespaces?per_page=100"
    )
    return (j as? Json.Obj)?.arr("codespaces")
        ?.mapNotNull { (it as? Json.Obj)?.let(::parseCodespace) } ?: emptyList()
}
