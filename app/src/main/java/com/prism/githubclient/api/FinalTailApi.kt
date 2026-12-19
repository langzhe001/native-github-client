package com.prism.githubclient.api

import com.prism.githubclient.core.FinalTailLogic
import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * 长尾第 5 批杂项 REST（v0.20.0）：本仓可用组织 Secrets/Variables 只读、
 * 环境 Variable 详情、Markdown 服务端渲染、模板浏览、Emoji 表、限流/Meta、
 * 仓库活动/CODEOWNERS 错误、单项详情补齐（协作者权限/Webhook/Deploy Key/
 * Check Run/评论/评审等）、用户互动限制、generate-notes GET、通用 ref 更新删除、
 * 安全公告新建/更新、子 Issue 依赖与关联（REST）、组织邀请/成员移除/删组织、
 * 经典 Projects 列表只读、单步日志、账单用量汇总。
 * 只拼 api.github.com 官方路径；无权限服务端 403/404 原样上抛。
 */

private fun GithubApi.finalRepoUrl(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

private fun GithubApi.finalList(url: String): List<Json.Obj> {
    val (j, _) = getJson(url)
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

// ---------------------------------------------------------------- 本仓可用组织 Secrets/Variables 只读

/** GET /repos/{o}/{r}/actions/organization-secrets，本仓可用的组织 Secrets（只读名称）。 */
fun GithubApi.repoOrganizationSecrets(owner: String, name: String): List<SecretInfo> =
    listScopedSecrets("${finalRepoUrl(owner, name)}/actions/organization-secrets")

/** GET /repos/{o}/{r}/actions/organization-variables，本仓可用的组织 Variables（明文可读）。 */
fun GithubApi.repoOrganizationVariables(owner: String, name: String): List<VariableInfo> {
    val out = mutableListOf<VariableInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson(
            "${finalRepoUrl(owner, name)}/actions/organization-variables?per_page=100&page=$page"
        )
        val o = j as? Json.Obj ?: break
        val items = o.arr("variables").mapNotNull { v ->
            (v as? Json.Obj)?.let {
                val n = it.str("name") ?: return@let null
                VariableInfo(n, it.str("value") ?: "", it.str("created_at"), it.str("updated_at"))
            }
        }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

/** GET /repos/{o}/{r}/environments/{env}/variables/{name}，单个环境 Variable 详情。 */
fun GithubApi.envVariableDetail(
    owner: String, name: String, env: String, varName: String,
): VariableInfo? = try {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/environments/${enc(env)}/variables/${enc(varName)}"
    )
    (j as? Json.Obj)?.let {
        VariableInfo(
            it.str("name") ?: varName, it.str("value") ?: "",
            it.str("created_at"), it.str("updated_at"),
        )
    }
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

// ---------------------------------------------------------------- Markdown 服务端渲染 / 模板 / Emoji / 限流 / Meta

/**
 * POST /markdown，服务端渲染 Markdown 为 HTML。
 * [mode] gfm（带 @提及/#引用解析，需 [context] owner/repo）或 raw。
 * 返回 HTML 文本；应用内只做源码展示与校验，不渲染 HTML（无 WebView 纪律）。
 */
fun GithubApi.renderMarkdown(text: String, mode: String = "gfm", context: String? = null): String {
    FinalTailLogic.validateMarkdownMode(mode)?.let { throw IllegalArgumentException(it) }
    val resp = requestRaw(
        "POST", "https://api.github.com/markdown",
        body = Json.objOf(
            "text" to text,
            "mode" to mode,
            "context" to context?.takeIf { it.isNotBlank() },
        ).render().toByteArray(Charsets.UTF_8),
        contentType = "application/json",
        accept = "text/html",
    )
    return resp.bodyText()
}

/** POST /markdown/raw，以 text/plain 原样提交 Markdown 渲染。 */
fun GithubApi.renderMarkdownRaw(text: String): String {
    val resp = requestRaw(
        "POST", "https://api.github.com/markdown/raw",
        body = text.toByteArray(Charsets.UTF_8),
        contentType = "text/plain",
        accept = "text/html",
    )
    return resp.bodyText()
}

/** GET /gitignore/templates，gitignore 模板名列表。 */
fun GithubApi.gitignoreTemplates(): List<String> {
    val (j, _) = getJson("https://api.github.com/gitignore/templates")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Str)?.value } ?: emptyList()
}

/** GET /gitignore/templates/{name}，单个模板内容。 */
fun GithubApi.gitignoreTemplate(name: String): String {
    FinalTailLogic.validateTemplateName(name)?.let { throw IllegalArgumentException(it) }
    val (j, _) = getJson("https://api.github.com/gitignore/templates/${enc(name)}")
    return (j as? Json.Obj)?.str("source") ?: ""
}

data class LicenseTemplate(
    val key: String,
    val name: String,
    val spdxId: String?,
    val body: String?,
    val description: String?,
)

/** GET /licenses，许可证模板列表。 */
fun GithubApi.licenseTemplates(): List<LicenseTemplate> =
    finalList("https://api.github.com/licenses").map {
        LicenseTemplate(
            key = it.str("key") ?: "",
            name = it.str("name") ?: "",
            spdxId = it.str("spdx_id"),
            body = null,
            description = null,
        )
    }

/** GET /licenses/{license}，单个许可证全文。 */
fun GithubApi.licenseTemplate(key: String): LicenseTemplate {
    FinalTailLogic.validateTemplateName(key)?.let { throw IllegalArgumentException(it) }
    val (j, _) = getJson("https://api.github.com/licenses/${enc(key)}")
    val o = j as Json.Obj
    return LicenseTemplate(
        key = o.str("key") ?: key,
        name = o.str("name") ?: key,
        spdxId = o.str("spdx_id"),
        body = o.str("body"),
        description = o.str("description"),
    )
}

/** GET /emojis，emoji 名到图片 URL 映射（URL 只展示不请求，图片域在白名单内）。 */
fun GithubApi.emojis(): Map<String, String> {
    val (j, _) = getJson("https://api.github.com/emojis")
    val o = j as? Json.Obj ?: return emptyMap()
    return o.map.entries.mapNotNull { (k, v) ->
        (v as? Json.Str)?.value?.let { k to it }
    }.toMap()
}

/** GET /rate_limit，各资源桶限流额度（不计额度）。 */
fun GithubApi.rateLimit(): List<FinalTailLogic.RateBucket> {
    val resp = requestRaw("GET", "https://api.github.com/rate_limit")
    return FinalTailLogic.parseRateLimit(Json.parse(resp.bodyText()) as Json.Obj)
}

/** GET /meta，GitHub 官方域名/IP 段与服务状态只读。 */
fun GithubApi.meta(): Json.Obj {
    val (j, _) = getJson("https://api.github.com/meta")
    return j as Json.Obj
}

/** GET /octocat，彩蛋文本。 */
fun GithubApi.octocat(): String =
    requestRaw("GET", "https://api.github.com/octocat", accept = "text/plain").bodyText()

/** GET /zen，彩蛋文本。 */
fun GithubApi.zen(): String =
    requestRaw("GET", "https://api.github.com/zen", accept = "text/plain").bodyText()

// ---------------------------------------------------------------- 仓库活动 / CODEOWNERS / 单项详情

/** GET /repos/{o}/{r}/activity，仓库活动（推送/合并/分支增删等）。 */
fun GithubApi.repoActivity(owner: String, name: String): List<Json.Obj> =
    finalList("${finalRepoUrl(owner, name)}/activity?per_page=50")

/** GET /repos/{o}/{r}/codeowners/errors，CODEOWNERS 文件错误列表。 */
fun GithubApi.codeownersErrors(owner: String, name: String): List<Json.Obj> {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/codeowners/errors")
    return (j as? Json.Obj)?.arr("errors")?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

/** GET /repos/{o}/{r}/collaborators/{username}/permission，协作者权限级别。 */
fun GithubApi.collaboratorPermission(owner: String, name: String, username: String): String {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/collaborators/${enc(username)}/permission"
    )
    return (j as? Json.Obj)?.str("permission") ?: "none"
}

/** GET /repos/{o}/{r}/collaborators/{username}，是否协作者（204/404）。 */
fun GithubApi.isCollaborator(owner: String, name: String, username: String): Boolean = try {
    requestRaw("GET", "${finalRepoUrl(owner, name)}/collaborators/${enc(username)}")
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

/** GET /repos/{o}/{r}/hooks/{hook_id}，单个 Webhook 详情（不回显 secret）。 */
fun GithubApi.repoHook(owner: String, name: String, hookId: Long): Json.Obj {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/hooks/$hookId")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/keys/{key_id}，单个 Deploy Key 详情（只显标题/只读/时间）。 */
fun GithubApi.repoDeployKey(owner: String, name: String, keyId: Long): Json.Obj {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/keys/$keyId")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/check-runs/{check_run_id}，单个 Check Run 详情。 */
fun GithubApi.checkRun(owner: String, name: String, checkRunId: Long): Json.Obj {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/check-runs/$checkRunId")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/assignees/{assignee}，该用户是否可被指派（204/404）。 */
fun GithubApi.canBeAssigned(owner: String, name: String, username: String): Boolean = try {
    requestRaw("GET", "${finalRepoUrl(owner, name)}/assignees/${enc(username)}")
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

/** GET /repos/{o}/{r}/issues/comments/{comment_id}，单条 Issue 评论。 */
fun GithubApi.issueComment(owner: String, name: String, commentId: Long): Comment {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/issues/comments/$commentId")
    return Parse.comment(j as Json.Obj)
}

/** GET /repos/{o}/{r}/issues/{n}/labels，Issue 当前标签。 */
fun GithubApi.issueLabels(owner: String, name: String, number: Long): List<Label> =
    finalList("${finalRepoUrl(owner, name)}/issues/$number/labels?per_page=100").map {
        Label(it.str("name") ?: "", it.str("color") ?: "", it.str("description"))
    }

/** GET /repos/{o}/{r}/comments/{comment_id}/reactions，提交评论反应。 */
fun GithubApi.commitCommentReactions(
    owner: String, name: String, commentId: Long,
): List<ReactionInfo> {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/comments/$commentId/reactions?per_page=100"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            ReactionInfo(
                o.long("id") ?: 0, o.str("content") ?: "",
                o.obj("user")?.str("login") ?: "",
            )
        }
    } ?: emptyList()
}

/** POST /repos/{o}/{r}/comments/{comment_id}/reactions，给提交评论加反应。 */
fun GithubApi.addCommitCommentReaction(
    owner: String, name: String, commentId: Long, content: String,
) {
    com.prism.githubclient.core.UserSocialLogic.validateReaction(content)
        ?.let { throw IllegalArgumentException(it) }
    postJson(
        "${finalRepoUrl(owner, name)}/comments/$commentId/reactions",
        Json.objOf("content" to content),
    )
}

/** DELETE /reactions/{reaction_id}，按反应 id 撤销（清单记法；无权限服务端拒绝）。 */
fun GithubApi.deleteReactionById(reactionId: Long) {
    deleteJson("https://api.github.com/reactions/$reactionId")
}

// ---------------------------------------------------------------- PR 单项补齐

/** GET /repos/{o}/{r}/pulls/{n}/merge，PR 是否已合并（204 已合并/404 未合并）。 */
fun GithubApi.isPullMerged(owner: String, name: String, number: Long): Boolean = try {
    requestRaw("GET", "${finalRepoUrl(owner, name)}/pulls/$number/merge")
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

/** GET /repos/{o}/{r}/pulls/{n}/requested_reviewers，当前待评审人/团队。 */
fun GithubApi.requestedReviewers(
    owner: String, name: String, number: Long,
): Pair<List<String>, List<String>> {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/pulls/$number/requested_reviewers"
    )
    val o = j as? Json.Obj ?: return emptyList<String>() to emptyList()
    val users = o.arr("users").mapNotNull { (it as? Json.Obj)?.str("login") }
    val teams = o.arr("teams").mapNotNull { (it as? Json.Obj)?.str("slug") }
    return users to teams
}

/** GET /repos/{o}/{r}/pulls/{n}/reviews/{review_id}，单条评审。 */
fun GithubApi.pullReview(owner: String, name: String, number: Long, reviewId: Long): Review {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId"
    )
    val o = j as Json.Obj
    return Review(
        id = o.long("id") ?: reviewId,
        author = o.obj("user")?.str("login") ?: "",
        state = o.str("state") ?: "",
        body = o.str("body"),
    )
}

/** GET /repos/{o}/{r}/pulls/{n}/reviews/{review_id}/comments，该评审的行内评论。 */
fun GithubApi.pullReviewCommentsOf(
    owner: String, name: String, number: Long, reviewId: Long,
): List<ReviewComment> =
    finalList(
        "${finalRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId/comments?per_page=100"
    ).map { parseReviewComment(it) }

/**
 * POST /repos/{o}/{r}/pulls/{n}/reviews/{review_id}/comments，
 * 向待提交评审添加行内评论（评审须为 PENDING 且为本人创建）。
 */
fun GithubApi.addPendingReviewComment(
    owner: String, name: String, number: Long, reviewId: Long,
    body: String, path: String, line: Long, side: String = "RIGHT",
): ReviewComment {
    require(side == "LEFT" || side == "RIGHT") { "side 须为 LEFT/RIGHT" }
    require(line > 0) { "行号须为正数" }
    val j = postJson(
        "${finalRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId/comments",
        Json.objOf("body" to body, "path" to path, "line" to line, "side" to side),
    )
    return parseReviewComment(j as Json.Obj)
}

/**
 * POST /repos/{o}/{r}/pulls/{n}/reviews/{review_id}/events，提交待提交评审。
 * [event] APPROVE/REQUEST_CHANGES/COMMENT。
 */
fun GithubApi.submitPendingReview(
    owner: String, name: String, number: Long, reviewId: Long,
    event: String, body: String? = null,
) {
    require(event in listOf("APPROVE", "REQUEST_CHANGES", "COMMENT")) {
        "event 须为 APPROVE/REQUEST_CHANGES/COMMENT"
    }
    postJson(
        "${finalRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId/events",
        Json.objOf("event" to event, "body" to body?.takeIf { it.isNotBlank() }),
    )
}

/** DELETE /repos/{o}/{r}/pulls/{n}/reviews/{review_id}，删除待提交评审。 */
fun GithubApi.deletePendingReview(owner: String, name: String, number: Long, reviewId: Long) {
    deleteJson("${finalRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId")
}

/** GET /repos/{o}/{r}/pulls/{n}/events，PR 事件（与 Issue events 同源）。 */
fun GithubApi.pullEvents(owner: String, name: String, number: Long): List<TimelineItem> {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/pulls/$number/events?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            TimelineItem(
                event = o.str("event") ?: return@let null,
                actor = o.obj("actor")?.str("login") ?: o.obj("user")?.str("login"),
                createdAt = o.str("created_at"),
                body = o.str("body"),
                labelName = o.obj("label")?.str("name"),
                commitId = o.str("commit_id"),
            )
        }
    } ?: emptyList()
}

// ---------------------------------------------------------------- 子 Issue 依赖与关联（REST）

/** GET /repos/{o}/{r}/issues/{n}/sub_issues，子 Issue 列表（REST 版）。 */
fun GithubApi.subIssuesRest(owner: String, name: String, number: Long): List<Issue> =
    finalList("${finalRepoUrl(owner, name)}/issues/$number/sub_issues?per_page=100")
        .map { Parse.issue(it) }

/** GET /repos/{o}/{r}/issues/{n}/parent，父 Issue；无父级 404 -> null。 */
fun GithubApi.parentIssueRest(owner: String, name: String, number: Long): Issue? = try {
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/issues/$number/parent")
    Parse.issue(j as Json.Obj)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** GET /repos/{o}/{r}/issues/{n}/dependencies/blocked_by，阻塞本 Issue 的 Issue。 */
fun GithubApi.issueBlockedBy(owner: String, name: String, number: Long): List<Issue> =
    finalList(
        "${finalRepoUrl(owner, name)}/issues/$number/dependencies/blocked_by?per_page=100"
    ).map { Parse.issue(it) }

/** GET /repos/{o}/{r}/issues/{n}/dependencies/blocking，被本 Issue 阻塞的 Issue。 */
fun GithubApi.issueBlocking(owner: String, name: String, number: Long): List<Issue> =
    finalList(
        "${finalRepoUrl(owner, name)}/issues/$number/dependencies/blocking?per_page=100"
    ).map { Parse.issue(it) }

/**
 * POST /repos/{o}/{r}/issues/{n}/dependencies/blocked_by，添加阻塞关系。
 * [blockingIssueId] 为阻塞方 Issue 的数字 id（非编号）。
 */
fun GithubApi.addIssueBlockedBy(
    owner: String, name: String, number: Long, blockingIssueId: Long,
) {
    require(blockingIssueId > 0) { "Issue id 须为正数" }
    postJson(
        "${finalRepoUrl(owner, name)}/issues/$number/dependencies/blocked_by",
        Json.objOf("issue_id" to blockingIssueId),
    )
}

/** DELETE /repos/{o}/{r}/issues/{n}/dependencies/blocked_by/{issue_id}，移除阻塞关系。 */
fun GithubApi.removeIssueBlockedBy(
    owner: String, name: String, number: Long, blockingIssueId: Long,
) {
    deleteJson(
        "${finalRepoUrl(owner, name)}/issues/$number/dependencies/blocked_by/$blockingIssueId"
    )
}

/** GET /repos/{o}/{r}/issues/{n}/relates_to，关联 Issue 列表。 */
fun GithubApi.issueRelatesTo(owner: String, name: String, number: Long): List<Issue> =
    finalList("${finalRepoUrl(owner, name)}/issues/$number/relates_to?per_page=100")
        .map { Parse.issue(it) }

/** POST /repos/{o}/{r}/issues/{n}/relates_to，添加关联（[relatedIssueId] 为数字 id）。 */
fun GithubApi.addIssueRelatesTo(
    owner: String, name: String, number: Long, relatedIssueId: Long,
) {
    require(relatedIssueId > 0) { "Issue id 须为正数" }
    postJson(
        "${finalRepoUrl(owner, name)}/issues/$number/relates_to",
        Json.objOf("issue_id" to relatedIssueId),
    )
}

/** DELETE /repos/{o}/{r}/issues/{n}/relates_to/{issue_id}，移除关联。 */
fun GithubApi.removeIssueRelatesTo(
    owner: String, name: String, number: Long, relatedIssueId: Long,
) {
    deleteJson(
        "${finalRepoUrl(owner, name)}/issues/$number/relates_to/$relatedIssueId"
    )
}

// ---------------------------------------------------------------- 通用 ref / generate-notes GET / 安全公告写

/** GET /repos/{o}/{r}/git/ref/heads/{branch}，分支 ref 详情（sha）。 */
fun GithubApi.branchRef(owner: String, name: String, branch: String): String {
    val (j, _) = getJson(
        "${finalRepoUrl(owner, name)}/git/ref/heads/${encPath(branch)}"
    )
    return (j as? Json.Obj)?.obj("object")?.str("sha") ?: ""
}

/**
 * PATCH /repos/{o}/{r}/git/refs/{ref}，通用 ref 更新（强推需 [force]=true）。
 * [ref] 形如 heads/feature-x、tags/v1.0。
 */
fun GithubApi.updateGitRef(
    owner: String, name: String, ref: String, sha: String, force: Boolean = false,
) {
    FinalTailLogic.validateRefName(ref)?.let { throw IllegalArgumentException(it) }
    FinalTailLogic.validateSha(sha)?.let { throw IllegalArgumentException(it) }
    patchJson(
        "${finalRepoUrl(owner, name)}/git/refs/${encPath(ref.trim())}",
        Json.objOf("sha" to sha.trim(), "force" to force),
    )
}

/** DELETE /repos/{o}/{r}/git/refs/{ref}，通用 ref 删除（删分支/标签等）。 */
fun GithubApi.deleteGitRef(owner: String, name: String, ref: String) {
    FinalTailLogic.validateRefName(ref)?.let { throw IllegalArgumentException(it) }
    deleteJson("${finalRepoUrl(owner, name)}/git/refs/${encPath(ref.trim())}")
}

/**
 * GET /repos/{o}/{r}/releases/generate-notes?tag_name=...，
 * 自动生成发行说明预览（GET 形式，与既有 POST 版等价）。
 */
fun GithubApi.generateReleaseNotesGet(
    owner: String, name: String, tag: String,
    targetCommitish: String? = null, previousTag: String? = null,
): String {
    val q = StringBuilder("tag_name=${enc(tag)}")
    if (!targetCommitish.isNullOrBlank()) q.append("&target_commitish=${enc(targetCommitish)}")
    if (!previousTag.isNullOrBlank()) q.append("&previous_tag_name=${enc(previousTag)}")
    val (j, _) = getJson("${finalRepoUrl(owner, name)}/releases/generate-notes?$q")
    return (j as? Json.Obj)?.str("body") ?: ""
}

/**
 * POST /repos/{o}/{r}/security-advisories，新建仓库安全公告（草稿）。
 * 需仓库管理员且已开启私密漏洞报告；发布/关闭仍走网页或 PATCH 状态。
 */
fun GithubApi.createSecurityAdvisory(
    owner: String, name: String, form: FinalTailLogic.AdvisoryForm,
): Json.Obj {
    FinalTailLogic.validateAdvisory(form)?.let { throw IllegalArgumentException(it) }
    val j = postJson(
        "${finalRepoUrl(owner, name)}/security-advisories",
        FinalTailLogic.advisoryPayload(form),
    )
    return j as Json.Obj
}

/** PATCH /repos/{o}/{r}/security-advisories/{ghsa_id}，更新安全公告字段。 */
fun GithubApi.updateSecurityAdvisory(
    owner: String, name: String, ghsaId: String, form: FinalTailLogic.AdvisoryForm,
): Json.Obj {
    FinalTailLogic.validateAdvisory(form)?.let { throw IllegalArgumentException(it) }
    val j = patchJson(
        "${finalRepoUrl(owner, name)}/security-advisories/${enc(ghsaId)}",
        FinalTailLogic.advisoryPayload(form),
    )
    return j as Json.Obj
}

// ---------------------------------------------------------------- 用户互动限制 / 用户与组织补齐

/** GET /user/interaction-limits，我的互动限制；无限制回空对象 -> null。 */
fun GithubApi.myInteractionLimit(): Json.Obj? {
    val (j, _) = getJson("https://api.github.com/user/interaction-limits")
    val o = j as? Json.Obj ?: return null
    return if (o.str("limit") == null) null else o
}

/** PUT /user/interaction-limits，设置我的互动限制。 */
fun GithubApi.setMyInteractionLimit(limit: String, expiry: String?) {
    putJson(
        "https://api.github.com/user/interaction-limits",
        Json.objOf("limit" to limit, "expiry" to expiry),
    )
}

/** DELETE /user/interaction-limits，解除我的互动限制。 */
fun GithubApi.clearMyInteractionLimit() {
    deleteJson("https://api.github.com/user/interaction-limits")
}

/** GET /user/issues，与我相关的 Issue（/issues 的用户版入口）。 */
fun GithubApi.userIssuesAlias(filter: String = "assigned", state: String = "open"): List<MyIssue> {
    require(filter in listOf("assigned", "created", "mentioned", "subscribed", "all")) {
        "未知 filter：$filter"
    }
    val (j, _) = getJson(
        "https://api.github.com/user/issues?filter=$filter&state=$state&per_page=50"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            MyIssue(
                issue = Parse.issue(o),
                repoFullName = (o.str("repository_url") ?: "").substringAfter("/repos/", ""),
            )
        }
    } ?: emptyList()
}

/** GET /user/memberships/orgs，我的组织成员身份列表。 */
fun GithubApi.myOrgMemberships(): List<Json.Obj> =
    finalList("https://api.github.com/user/memberships/orgs?per_page=100")

/** GET /user/projects，经典 Projects 列表（官方已下线，多为空）。 */
fun GithubApi.myClassicProjects(): List<Json.Obj> =
    finalList("https://api.github.com/user/projects?per_page=100")

/** GET /users/{username}/gists，他人公开 Gist。 */
fun GithubApi.userGists(username: String): List<Json.Obj> =
    finalList("https://api.github.com/users/${enc(username)}/gists?per_page=50")

/** GET /users/{username}/starred，他人 Star 的仓库。 */
fun GithubApi.userStarred(username: String): List<Repo> =
    finalList("https://api.github.com/users/${enc(username)}/starred?per_page=50")
        .map { Parse.repo(it) }

/** GET /users/{username}/events/public，他人公开事件。 */
fun GithubApi.userPublicEvents(username: String): List<Json.Obj> =
    finalList("https://api.github.com/users/${enc(username)}/events/public?per_page=50")

/** GET /users/{username}/events/orgs/{org}，用户在组织内的事件。 */
fun GithubApi.userOrgEvents(username: String, org: String): List<Json.Obj> =
    finalList(
        "https://api.github.com/users/${enc(username)}/events/orgs/${enc(org)}?per_page=50"
    )

/** GET /users/{username}/following/{target}，是否关注（204/404）。 */
fun GithubApi.isFollowing(username: String, target: String): Boolean = try {
    requestRaw(
        "GET",
        "https://api.github.com/users/${enc(username)}/following/${enc(target)}",
    )
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

/** GET /gists/{gist_id}/forks，Gist 的 Fork 列表。 */
fun GithubApi.gistForks(gistId: String): List<Json.Obj> =
    finalList("https://api.github.com/gists/${enc(gistId)}/forks?per_page=50")

/** GET /orgs/{org}/invitations，组织待接受邀请列表（需管理员）。 */
fun GithubApi.orgInvitations(org: String): List<Json.Obj> =
    finalList("https://api.github.com/orgs/${enc(org)}/invitations?per_page=100")

/** DELETE /orgs/{org}/invitations/{invitation_id}，撤销组织邀请。 */
fun GithubApi.cancelOrgInvitation(org: String, invitationId: Long) {
    deleteJson("https://api.github.com/orgs/${enc(org)}/invitations/$invitationId")
}

/** DELETE /orgs/{org}/memberships/{username}，移除组织成员资格（需管理员）。 */
fun GithubApi.removeOrgMembership(org: String, username: String) {
    deleteJson(
        "https://api.github.com/orgs/${enc(org)}/memberships/${enc(username)}"
    )
}

/** DELETE /orgs/{org}，删除组织（极危险，UI 须输入组织名确认）。 */
fun GithubApi.deleteOrganization(org: String) {
    deleteJson("https://api.github.com/orgs/${enc(org)}")
}

/** GET /orgs/{org}/projects，组织经典 Projects 列表（已下线，多为空）。 */
fun GithubApi.orgClassicProjects(org: String): List<Json.Obj> =
    finalList("https://api.github.com/orgs/${enc(org)}/projects?per_page=100")

/** GET /repos/{o}/{r}/projects，仓库经典 Projects 列表（已下线，多为空）。 */
fun GithubApi.repoClassicProjects(owner: String, name: String): List<Json.Obj> =
    finalList("${finalRepoUrl(owner, name)}/projects?per_page=100")

/** GET /teams/{team_id}/members，按团队数字 id 列成员（旧式路径）。 */
fun GithubApi.teamMembersById(teamId: Long): List<User> =
    finalList("https://api.github.com/teams/$teamId/members?per_page=100")
        .map { Parse.user(it) }

/** GET /teams/{team_id}/repos，按团队数字 id 列仓库（旧式路径）。 */
fun GithubApi.teamReposById(teamId: Long): List<Repo> =
    finalList("https://api.github.com/teams/$teamId/repos?per_page=100")
        .map { Parse.repo(it) }

// ---------------------------------------------------------------- Actions 单步日志 / 账单汇总

/** GET /repos/{o}/{r}/actions/jobs/{job_id}/steps/{step_number}/logs，单步日志文本。 */
fun GithubApi.jobStepLogs(
    owner: String, name: String, jobId: Long, stepNumber: Long,
): String {
    require(stepNumber > 0) { "步骤号须为正数" }
    return requestRaw(
        "GET",
        "${finalRepoUrl(owner, name)}/actions/jobs/$jobId/steps/$stepNumber/logs",
        accept = "text/plain",
        maxBodyBytes = 16 * 1024 * 1024,
    ).bodyText()
}

/**
 * GET /users/{username}/settings/billing/usage/summary，账单用量汇总（只读，
 * 敏感：不进页面缓存）。增强账单平台账号才有数据，无权限/未开通如实报错。
 */
fun GithubApi.userBillingUsageSummary(username: String): Json.Obj {
    val resp = requestRaw(
        "GET",
        "https://api.github.com/users/${enc(username)}/settings/billing/usage/summary",
    )
    return Json.parse(resp.bodyText()) as Json.Obj
}
