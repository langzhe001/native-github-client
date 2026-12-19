package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.core.UserSocialLogic

/**
 * Issue/PR 长尾（v0.19.0）：评论改删（Issue 评论 + PR 行内评论）、
 * 评论反应与撤销、Issue 本体反应撤销、行内评论新建/回复、
 * 撤销评审请求、驳回评审、Issue 时间线/事件、我的 Issue 跨仓列表、
 * 标签搜索。只拼 api.github.com 官方路径，不跟随服务端返回 URL。
 * 改删只能操作自己的评论（仓库管理员可删他人），无权限服务端 403/404 原样报。
 */

private fun GithubApi.tailRepoUrl(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

// ---------------------------------------------------------------- 评论改删

/** PATCH /repos/{o}/{r}/issues/comments/{comment_id}。 */
fun GithubApi.updateIssueComment(
    owner: String, name: String, commentId: Long, body: String,
): Comment {
    val j = patchJson(
        "${tailRepoUrl(owner, name)}/issues/comments/$commentId",
        Json.objOf("body" to body),
    )
    return Parse.comment(j as Json.Obj)
}

/** DELETE /repos/{o}/{r}/issues/comments/{comment_id}。 */
fun GithubApi.deleteIssueComment(owner: String, name: String, commentId: Long) {
    deleteJson("${tailRepoUrl(owner, name)}/issues/comments/$commentId")
}

/** PATCH /repos/{o}/{r}/pulls/comments/{comment_id}（PR 行内评审评论）。 */
fun GithubApi.updatePullComment(
    owner: String, name: String, commentId: Long, body: String,
): ReviewComment {
    val j = patchJson(
        "${tailRepoUrl(owner, name)}/pulls/comments/$commentId",
        Json.objOf("body" to body),
    )
    return parseReviewComment(j as Json.Obj)
}

/** DELETE /repos/{o}/{r}/pulls/comments/{comment_id}。 */
fun GithubApi.deletePullComment(owner: String, name: String, commentId: Long) {
    deleteJson("${tailRepoUrl(owner, name)}/pulls/comments/$commentId")
}

internal fun parseReviewComment(o: Json.Obj) = ReviewComment(
    id = o.long("id") ?: 0,
    author = o.obj("user")?.str("login") ?: "",
    body = o.str("body"),
    path = o.str("path"),
    line = o.long("line") ?: o.long("original_line"),
)

// ---------------------------------------------------------------- 反应（明细/撤销）

data class ReactionInfo(val id: Long, val content: String, val user: String)

private fun parseReactions(j: Json): List<ReactionInfo> =
    (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            ReactionInfo(
                id = o.long("id") ?: 0,
                content = o.str("content") ?: "",
                user = o.obj("user")?.str("login") ?: "",
            )
        }
    } ?: emptyList()

/**
 * GET /repos/{o}/{r}/issues/{n}/reactions 明细版（带 id/用户，供撤销自己的）。
 * 既有 issueReactions 只回计数，此处不改其口径。
 */
fun GithubApi.issueReactionDetails(
    owner: String, name: String, number: Long,
): List<ReactionInfo> {
    val (j, _) = getJson(
        "${tailRepoUrl(owner, name)}/issues/$number/reactions?per_page=100"
    )
    return parseReactions(j)
}

/** DELETE /repos/{o}/{r}/issues/{n}/reactions/{reaction_id}，撤销自己的反应。 */
fun GithubApi.deleteIssueReaction(
    owner: String, name: String, number: Long, reactionId: Long,
) {
    deleteJson("${tailRepoUrl(owner, name)}/issues/$number/reactions/$reactionId")
}

/** GET /repos/{o}/{r}/issues/comments/{comment_id}/reactions。 */
fun GithubApi.issueCommentReactions(
    owner: String, name: String, commentId: Long,
): List<ReactionInfo> {
    val (j, _) = getJson(
        "${tailRepoUrl(owner, name)}/issues/comments/$commentId/reactions?per_page=100"
    )
    return parseReactions(j)
}

/** POST /repos/{o}/{r}/issues/comments/{comment_id}/reactions。 */
fun GithubApi.addIssueCommentReaction(
    owner: String, name: String, commentId: Long, content: String,
) {
    UserSocialLogic.validateReaction(content)?.let { throw IllegalArgumentException(it) }
    postJson(
        "${tailRepoUrl(owner, name)}/issues/comments/$commentId/reactions",
        Json.objOf("content" to content),
    )
}

/** DELETE /repos/{o}/{r}/issues/comments/{comment_id}/reactions/{reaction_id}。 */
fun GithubApi.deleteIssueCommentReaction(
    owner: String, name: String, commentId: Long, reactionId: Long,
) {
    deleteJson(
        "${tailRepoUrl(owner, name)}/issues/comments/$commentId/reactions/$reactionId"
    )
}

/** GET /repos/{o}/{r}/pulls/comments/{comment_id}/reactions。 */
fun GithubApi.pullCommentReactions(
    owner: String, name: String, commentId: Long,
): List<ReactionInfo> {
    val (j, _) = getJson(
        "${tailRepoUrl(owner, name)}/pulls/comments/$commentId/reactions?per_page=100"
    )
    return parseReactions(j)
}

/** POST /repos/{o}/{r}/pulls/comments/{comment_id}/reactions。 */
fun GithubApi.addPullCommentReaction(
    owner: String, name: String, commentId: Long, content: String,
) {
    UserSocialLogic.validateReaction(content)?.let { throw IllegalArgumentException(it) }
    postJson(
        "${tailRepoUrl(owner, name)}/pulls/comments/$commentId/reactions",
        Json.objOf("content" to content),
    )
}

/** DELETE /repos/{o}/{r}/pulls/comments/{comment_id}/reactions/{reaction_id}。 */
fun GithubApi.deletePullCommentReaction(
    owner: String, name: String, commentId: Long, reactionId: Long,
) {
    deleteJson(
        "${tailRepoUrl(owner, name)}/pulls/comments/$commentId/reactions/$reactionId"
    )
}

// ---------------------------------------------------------------- 行内评论新建 / 回复

/**
 * POST /repos/{o}/{r}/pulls/{n}/comments，新建行内评审评论。
 * [commitId] 为 PR head sha，[path] 文件路径，[line] 目标行，
 * [side] LEFT/RIGHT（默认 RIGHT），[startLine] 多行评论起始行（可空）。
 */
fun GithubApi.createPullReviewComment(
    owner: String, name: String, number: Long,
    body: String, commitId: String, path: String, line: Long,
    side: String = "RIGHT", startLine: Long? = null,
): ReviewComment {
    require(side == "LEFT" || side == "RIGHT") { "side 须为 LEFT/RIGHT" }
    require(line > 0) { "行号须为正数" }
    val j = postJson(
        "${tailRepoUrl(owner, name)}/pulls/$number/comments",
        Json.objOf(
            "body" to body,
            "commit_id" to commitId,
            "path" to path,
            "line" to line,
            "side" to side,
            "start_line" to startLine,
            "start_side" to if (startLine != null) side else null,
        ),
    )
    return parseReviewComment(j as Json.Obj)
}

/** POST /repos/{o}/{r}/pulls/{n}/comments/{comment_id}/replies，回复行内评论。 */
fun GithubApi.replyPullReviewComment(
    owner: String, name: String, number: Long, commentId: Long, body: String,
): ReviewComment {
    val j = postJson(
        "${tailRepoUrl(owner, name)}/pulls/$number/comments/$commentId/replies",
        Json.objOf("body" to body),
    )
    return parseReviewComment(j as Json.Obj)
}

// ---------------------------------------------------------------- 撤销评审请求 / 驳回评审

/**
 * DELETE /repos/{o}/{r}/pulls/{n}/requested_reviewers（body 带 reviewers）。
 * [teamReviewers] 为团队 slug 列表，可空。
 */
fun GithubApi.removeRequestedReviewers(
    owner: String, name: String, number: Long,
    reviewers: List<String>, teamReviewers: List<String> = emptyList(),
) {
    deleteJson(
        "${tailRepoUrl(owner, name)}/pulls/$number/requested_reviewers",
        Json.objOf(
            "reviewers" to reviewers,
            "team_reviewers" to teamReviewers.takeIf { it.isNotEmpty() },
        ),
    )
}

/**
 * PUT /repos/{o}/{r}/pulls/{n}/reviews/{review_id}/dismissals，驳回评审。
 * [message] 必填（驳回理由）；只能驳回已提交的评审，需写权限。
 */
fun GithubApi.dismissReview(
    owner: String, name: String, number: Long, reviewId: Long, message: String,
) {
    require(message.isNotBlank()) { "驳回评审须填写理由" }
    putJson(
        "${tailRepoUrl(owner, name)}/pulls/$number/reviews/$reviewId/dismissals",
        Json.objOf("message" to message, "event" to "DISMISS"),
    )
}

// ---------------------------------------------------------------- Issue 时间线 / 事件

data class TimelineItem(
    val event: String,
    val actor: String?,
    val createdAt: String?,
    val body: String?,
    val labelName: String?,
    val commitId: String?,
)

private fun parseTimeline(j: Json): List<TimelineItem> =
    (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            TimelineItem(
                event = o.str("event") ?: return@let null,
                actor = o.obj("actor")?.str("login")
                    ?: o.obj("user")?.str("login"),
                createdAt = o.str("created_at") ?: o.str("submitted_at"),
                body = o.str("body"),
                labelName = o.obj("label")?.str("name"),
                commitId = o.str("commit_id"),
            )
        }
    } ?: emptyList()

/** GET /repos/{o}/{r}/issues/{n}/timeline（含评论与事件混合时间线）。 */
fun GithubApi.issueTimeline(owner: String, name: String, number: Long): List<TimelineItem> {
    val (j, _) = getJson(
        "${tailRepoUrl(owner, name)}/issues/$number/timeline?per_page=100"
    )
    return parseTimeline(j)
}

/** GET /repos/{o}/{r}/issues/{n}/events（只含事件，不含评论正文）。 */
fun GithubApi.issueEvents(owner: String, name: String, number: Long): List<TimelineItem> {
    val (j, _) = getJson(
        "${tailRepoUrl(owner, name)}/issues/$number/events?per_page=100"
    )
    return parseTimeline(j)
}

// ---------------------------------------------------------------- 我的 Issue 跨仓列表

data class MyIssue(
    val issue: Issue,
    val repoFullName: String,
)

/**
 * GET /issues，跨仓列与我相关的 Issue/PR。
 * [filter] assigned/created/mentioned/subscribed/all；
 * [state] open/closed/all。仓库名从 repository_url 路径段解析（不跟随请求）。
 */
fun GithubApi.myIssues(
    filter: String = "assigned", state: String = "open", page: Int = 1,
): List<MyIssue> {
    require(filter in listOf("assigned", "created", "mentioned", "subscribed", "all")) {
        "未知 filter：$filter"
    }
    val (j, _) = getJson(
        "https://api.github.com/issues?filter=$filter&state=$state&per_page=50&page=$page"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            val repoUrl = o.str("repository_url") ?: ""
            val repo = repoUrl.substringAfter("/repos/", "")
            MyIssue(issue = Parse.issue(o), repoFullName = repo)
        }
    } ?: emptyList()
}

// ---------------------------------------------------------------- 标签搜索

/**
 * GET /search/labels?q=...&repository_id=...。官方要求带 repository_id
 * （数字 ID，仓库详情里有），[query] 为标签名关键词。
 */
fun GithubApi.searchLabels(repositoryId: Long, query: String): List<Label> {
    val (j, _) = getJson(
        "https://api.github.com/search/labels?q=${enc(query)}" +
            "&repository_id=$repositoryId&per_page=50"
    )
    return (j as? Json.Obj)?.arr("items")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            Label(
                name = o.str("name") ?: "",
                color = o.str("color") ?: "",
                description = o.str("description"),
            )
        }
    } ?: emptyList()
}
