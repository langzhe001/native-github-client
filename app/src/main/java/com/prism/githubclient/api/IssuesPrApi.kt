package com.prism.githubclient.api

import com.prism.githubclient.core.Json

/**
 * Issue/PR 加深（第三批）：Issue 增改/锁定、标签、指派、里程碑、反应、
 * PR 增改/合并/文件/提交/评审/请求评审人/更新分支、Issue 搜索。
 *
 * 安全口径：只拼 api.github.com 官方路径，不跟随服务端返回 URL；不打日志。
 * 注意：convertToDraft / readyForReview 无 REST 端点（只有 GraphQL），本批不实现。
 */

// ---------- 数据模型 ----------

data class Label(val name: String, val color: String, val description: String?)

data class Milestone(
    val number: Long, val title: String, val state: String,
    val description: String?, val dueOn: String?,
    val openIssues: Long, val closedIssues: Long,
)

/** Issue 模型（Models.kt）未含的详情字段：指派人、里程碑、锁定状态。 */
data class IssueMeta(
    val assignees: List<String>,
    val milestoneNumber: Long?,
    val milestoneTitle: String?,
    val locked: Boolean,
)

data class PullRequest(
    val number: Long, val title: String, val state: String, val author: String,
    val body: String?, val headRef: String, val headSha: String, val baseRef: String,
    val merged: Boolean, val mergeable: Boolean?, val draft: Boolean,
    val comments: Long, val commits: Long,
    val additions: Long, val deletions: Long, val changedFiles: Long,
    val createdAt: String? = null,
)

data class PrFile(
    val filename: String, val status: String,
    val additions: Long, val deletions: Long, val patch: String?,
)

data class PrCommit(val sha: String, val message: String, val author: String, val date: String?)

data class Review(val id: Long, val author: String, val state: String, val body: String?)

data class ReviewComment(
    val id: Long, val author: String, val body: String?,
    val path: String?, val line: Long?,
)

// ---------- 解析 ----------

private fun parseLabel(o: Json.Obj) = Label(
    o.str("name") ?: "", o.str("color") ?: "", o.str("description"),
)

private fun parseMilestone(o: Json.Obj) = Milestone(
    number = o.long("number") ?: 0,
    title = o.str("title") ?: "",
    state = o.str("state") ?: "",
    description = o.str("description"),
    dueOn = o.str("due_on"),
    openIssues = o.long("open_issues") ?: 0,
    closedIssues = o.long("closed_issues") ?: 0,
)

private fun parsePull(o: Json.Obj) = PullRequest(
    number = o.long("number") ?: 0,
    title = o.str("title") ?: "",
    state = o.str("state") ?: "",
    author = o.obj("user")?.str("login") ?: "",
    body = o.str("body"),
    headRef = o.obj("head")?.str("ref") ?: "",
    headSha = o.obj("head")?.str("sha") ?: "",
    baseRef = o.obj("base")?.str("ref") ?: "",
    merged = o.bool("merged") ?: (o.str("merged_at") != null),
    mergeable = o.bool("mergeable"),
    draft = o.bool("draft") ?: false,
    comments = o.long("comments") ?: 0,
    commits = o.long("commits") ?: 0,
    additions = o.long("additions") ?: 0,
    deletions = o.long("deletions") ?: 0,
    changedFiles = o.long("changed_files") ?: 0,
    createdAt = o.str("created_at"),
)

private fun GithubApi.repoUrl(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

private fun GithubApi.issueUrl(owner: String, name: String, number: Long): String =
    "${repoUrl(owner, name)}/issues/$number"

private fun GithubApi.pullUrl(owner: String, name: String, number: Long): String =
    "${repoUrl(owner, name)}/pulls/$number"

// ---------- Issue 增改 / 锁定 ----------

/** 新建 Issue（POST issues）。[milestone] 为里程碑编号，null 表示不设。 */
fun GithubApi.createIssue(
    owner: String, name: String, title: String, body: String,
    labels: List<String>, assignees: List<String>, milestone: Long?,
): Issue {
    val payload = Json.objOf(
        "title" to title,
        "body" to body.takeIf { it.isNotBlank() },
        "labels" to labels.takeIf { it.isNotEmpty() },
        "assignees" to assignees.takeIf { it.isNotEmpty() },
        "milestone" to milestone,
    )
    return Parse.issue(postJson("${repoUrl(owner, name)}/issues", payload) as Json.Obj)
}

/**
 * 编辑 Issue（PATCH issues/{n}）。null 字段不传、保持原值；
 * [labels]/[assignees] 传空列表表示清空；[clearMilestone] 为 true 时显式传 null 清除里程碑
 * （优先于 [milestone]），故手动构造 Obj 区分「不传 / 清空」。
 */
fun GithubApi.updateIssue(
    owner: String, name: String, number: Long,
    title: String? = null, body: String? = null, state: String? = null,
    labels: List<String>? = null, assignees: List<String>? = null,
    milestone: Long? = null, clearMilestone: Boolean = false,
): Issue {
    val m = LinkedHashMap<String, Json>()
    if (title != null) m["title"] = Json.Str(title)
    if (body != null) m["body"] = Json.Str(body)
    if (state != null) m["state"] = Json.Str(state)
    if (labels != null) m["labels"] = Json.of(labels)
    if (assignees != null) m["assignees"] = Json.of(assignees)
    if (clearMilestone) m["milestone"] = Json.Null
    else if (milestone != null) m["milestone"] = Json.of(milestone)
    return Parse.issue(patchJson(issueUrl(owner, name, number), Json.Obj(m)) as Json.Obj)
}

/** 锁定 Issue（PUT issues/{n}/lock）。[reason] 取 off-topic/too heated/resolved/spam，可空。 */
fun GithubApi.lockIssue(owner: String, name: String, number: Long, reason: String? = null) {
    putJson(
        "${issueUrl(owner, name, number)}/lock",
        Json.objOf("lock_reason" to reason?.takeIf { it.isNotBlank() }),
    )
}

/** 解锁 Issue（DELETE issues/{n}/lock）。 */
fun GithubApi.unlockIssue(owner: String, name: String, number: Long) {
    deleteJson("${issueUrl(owner, name, number)}/lock")
}

/** Issue 详情补充字段（GET issues/{n}）：指派人 / 里程碑 / 锁定状态。 */
fun GithubApi.issueMeta(owner: String, name: String, number: Long): IssueMeta {
    val (j, _) = getJson(issueUrl(owner, name, number))
    val o = j as Json.Obj
    return IssueMeta(
        assignees = o.arr("assignees").mapNotNull { (it as? Json.Obj)?.str("login") },
        milestoneNumber = o.obj("milestone")?.long("number"),
        milestoneTitle = o.obj("milestone")?.str("title"),
        locked = o.bool("locked") ?: false,
    )
}

// ---------- 标签 ----------

fun GithubApi.labels(owner: String, name: String): List<Label> {
    val (j, _) = getJson("${repoUrl(owner, name)}/labels?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseLabel) } ?: emptyList()
}

/** 新建标签（POST labels）。[color] 为 6 位十六进制（不带 #）。 */
fun GithubApi.createLabel(
    owner: String, name: String, labelName: String, color: String, description: String?,
): Label {
    val payload = Json.objOf(
        "name" to labelName,
        "color" to color.removePrefix("#"),
        "description" to description?.takeIf { it.isNotBlank() },
    )
    return parseLabel(postJson("${repoUrl(owner, name)}/labels", payload) as Json.Obj)
}

/** 编辑/改名标签（PATCH labels/{currentName}）。 */
fun GithubApi.updateLabel(
    owner: String, name: String, currentName: String,
    newName: String, color: String, description: String?,
): Label {
    val m = LinkedHashMap<String, Json>()
    m["new_name"] = Json.Str(newName)
    m["color"] = Json.Str(color.removePrefix("#"))
    // description 传空串表示清空，故不走 objOf 的 null 跳过
    m["description"] = Json.Str(description ?: "")
    val url = "${repoUrl(owner, name)}/labels/${enc(currentName)}"
    return parseLabel(patchJson(url, Json.Obj(m)) as Json.Obj)
}

fun GithubApi.deleteLabel(owner: String, name: String, labelName: String) {
    deleteJson("${repoUrl(owner, name)}/labels/${enc(labelName)}")
}

/** 给 Issue 追加标签（POST issues/{n}/labels），返回 Issue 当前全部标签。 */
fun GithubApi.addLabelsToIssue(
    owner: String, name: String, number: Long, labels: List<String>,
): List<Label> {
    val j = postJson("${issueUrl(owner, name, number)}/labels", Json.objOf("labels" to labels))
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseLabel) } ?: emptyList()
}

/** 移除 Issue 上单个标签（DELETE issues/{n}/labels/{label}），返回剩余标签。 */
fun GithubApi.removeLabelFromIssue(
    owner: String, name: String, number: Long, label: String,
): List<Label> {
    val j = deleteJson("${issueUrl(owner, name, number)}/labels/${enc(label)}")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseLabel) } ?: emptyList()
}

/** 整体替换 Issue 标签（PUT issues/{n}/labels），空列表即清空，返回当前全部标签。 */
fun GithubApi.setIssueLabels(
    owner: String, name: String, number: Long, labels: List<String>,
): List<Label> {
    val j = putJson("${issueUrl(owner, name, number)}/labels", Json.objOf("labels" to labels))
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseLabel) } ?: emptyList()
}

// ---------- 指派 ----------

/** 可指派用户 login 列表（GET assignees）。 */
fun GithubApi.assignees(owner: String, name: String): List<String> {
    val (j, _) = getJson("${repoUrl(owner, name)}/assignees?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.str("login") } ?: emptyList()
}

/** 追加指派人（POST issues/{n}/assignees），返回更新后的 Issue。 */
fun GithubApi.addAssignees(
    owner: String, name: String, number: Long, logins: List<String>,
): Issue {
    val j = postJson("${issueUrl(owner, name, number)}/assignees", Json.objOf("assignees" to logins))
    return Parse.issue(j as Json.Obj)
}

/** 移除指派人（DELETE issues/{n}/assignees，带 body），返回更新后的 Issue。 */
fun GithubApi.removeAssignees(
    owner: String, name: String, number: Long, logins: List<String>,
): Issue {
    val j = deleteJson("${issueUrl(owner, name, number)}/assignees", Json.objOf("assignees" to logins))
    return Parse.issue(j as Json.Obj)
}

// ---------- 里程碑 ----------

/** 里程碑列表（GET milestones）。[state] 取 open/closed/all。 */
fun GithubApi.milestones(owner: String, name: String, state: String = "all"): List<Milestone> {
    val (j, _) = getJson("${repoUrl(owner, name)}/milestones?state=$state&per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseMilestone) } ?: emptyList()
}

/** 新建里程碑（POST milestones）。[dueOn] 为 ISO8601 时间串，可空。 */
fun GithubApi.createMilestone(
    owner: String, name: String, title: String,
    description: String?, dueOn: String?, state: String = "open",
): Milestone {
    val payload = Json.objOf(
        "title" to title,
        "state" to state,
        "description" to description?.takeIf { it.isNotBlank() },
        "due_on" to dueOn?.takeIf { it.isNotBlank() },
    )
    return parseMilestone(postJson("${repoUrl(owner, name)}/milestones", payload) as Json.Obj)
}

/** 编辑里程碑（PATCH milestones/{number}）。null 字段不传、保持原值。 */
fun GithubApi.updateMilestone(
    owner: String, name: String, number: Long,
    title: String? = null, state: String? = null,
    description: String? = null, dueOn: String? = null,
): Milestone {
    val m = LinkedHashMap<String, Json>()
    if (title != null) m["title"] = Json.Str(title)
    if (state != null) m["state"] = Json.Str(state)
    if (description != null) m["description"] = Json.Str(description)
    if (dueOn != null) m["due_on"] = Json.Str(dueOn)
    val url = "${repoUrl(owner, name)}/milestones/$number"
    return parseMilestone(patchJson(url, Json.Obj(m)) as Json.Obj)
}

fun GithubApi.deleteMilestone(owner: String, name: String, number: Long) {
    deleteJson("${repoUrl(owner, name)}/milestones/$number")
}

// ---------- 反应 ----------

/** 给 Issue/PR 加反应（POST issues/{n}/reactions）。[content] 取 +1/-1/laugh/confused/heart/hooray/rocket/eyes。 */
fun GithubApi.addReaction(owner: String, name: String, issueNumber: Long, content: String) {
    postJson("${issueUrl(owner, name, issueNumber)}/reactions", Json.objOf("content" to content))
}

/**
 * Issue/PR 反应计数（GET issues/{n}/reactions，按 content 统计）。
 * 只取前 100 条，超量时计数为下限。
 */
fun GithubApi.issueReactions(owner: String, name: String, number: Long): Map<String, Int> {
    val (j, _) = getJson("${issueUrl(owner, name, number)}/reactions?per_page=100")
    val counts = LinkedHashMap<String, Int>()
    (j as? Json.Arr)?.items?.forEach { item ->
        val c = (item as? Json.Obj)?.str("content") ?: return@forEach
        counts[c] = (counts[c] ?: 0) + 1
    }
    return counts
}

// ---------- PR ----------

/** PR 列表（GET pulls）。列表接口不含合并/增删行等详情字段，详情走 [pull]。 */
fun GithubApi.pulls(owner: String, name: String, state: String = "open", page: Int = 1): List<PullRequest> {
    val (j, _) = getJson("${repoUrl(owner, name)}/pulls?state=$state&per_page=50&page=$page")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parsePull) } ?: emptyList()
}

/** PR 详情（GET pulls/{n}），含 merged/mergeable/增删行/文件数。 */
fun GithubApi.pull(owner: String, name: String, number: Long): PullRequest {
    val (j, _) = getJson(pullUrl(owner, name, number))
    return parsePull(j as Json.Obj)
}

/** 新建 PR（POST pulls）。[head] 可为分支名或 user:branch。 */
fun GithubApi.createPull(
    owner: String, name: String, title: String, body: String,
    head: String, base: String, draft: Boolean,
): PullRequest {
    val payload = Json.objOf(
        "title" to title,
        "body" to body.takeIf { it.isNotBlank() },
        "head" to head,
        "base" to base,
        "draft" to draft,
    )
    return parsePull(postJson("${repoUrl(owner, name)}/pulls", payload) as Json.Obj)
}

/** 编辑 PR（PATCH pulls/{n}）。null 字段不传、保持原值。 */
fun GithubApi.updatePull(
    owner: String, name: String, number: Long,
    title: String? = null, body: String? = null,
    state: String? = null, base: String? = null,
): PullRequest {
    val m = LinkedHashMap<String, Json>()
    if (title != null) m["title"] = Json.Str(title)
    if (body != null) m["body"] = Json.Str(body)
    if (state != null) m["state"] = Json.Str(state)
    if (base != null) m["base"] = Json.Str(base)
    return parsePull(patchJson(pullUrl(owner, name, number), Json.Obj(m)) as Json.Obj)
}

/**
 * 合并 PR（PUT pulls/{n}/merge）。[method] 取 merge/squash/rebase，返回服务端 message。
 * 冲突/不可合并时服务端回 405/409，由 ensureOk 如实抛错，不吞。
 */
fun GithubApi.mergePull(
    owner: String, name: String, number: Long, method: String,
    commitTitle: String? = null, commitMessage: String? = null,
): String {
    val payload = Json.objOf(
        "commit_title" to commitTitle?.takeIf { it.isNotBlank() },
        "commit_message" to commitMessage?.takeIf { it.isNotBlank() },
        "merge_method" to method,
    )
    val j = putJson("${pullUrl(owner, name, number)}/merge", payload)
    return (j as? Json.Obj)?.str("message") ?: "已合并"
}

/** PR 文件变更（GET pulls/{n}/files，只取前 100 个）。 */
fun GithubApi.pullFiles(owner: String, name: String, number: Long): List<PrFile> {
    val (j, _) = getJson("${pullUrl(owner, name, number)}/files?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            PrFile(
                filename = o.str("filename") ?: "",
                status = o.str("status") ?: "",
                additions = o.long("additions") ?: 0,
                deletions = o.long("deletions") ?: 0,
                patch = o.str("patch"),
            )
        }
    } ?: emptyList()
}

/** PR 提交列表（GET pulls/{n}/commits，只取前 100 个）。 */
fun GithubApi.pullCommits(owner: String, name: String, number: Long): List<PrCommit> {
    val (j, _) = getJson("${pullUrl(owner, name, number)}/commits?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            val commit = o.obj("commit")
            PrCommit(
                sha = o.str("sha") ?: "",
                message = commit?.str("message") ?: "",
                author = o.obj("author")?.str("login")
                    ?: commit?.obj("author")?.str("name") ?: "",
                date = commit?.obj("author")?.str("date"),
            )
        }
    } ?: emptyList()
}

/** PR 评审列表（GET pulls/{n}/reviews）。 */
fun GithubApi.pullReviews(owner: String, name: String, number: Long): List<Review> {
    val (j, _) = getJson("${pullUrl(owner, name, number)}/reviews?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            Review(
                id = o.long("id") ?: 0,
                author = o.obj("user")?.str("login") ?: "",
                state = o.str("state") ?: "",
                body = o.str("body"),
            )
        }
    } ?: emptyList()
}

/** 发表评审（POST pulls/{n}/reviews）。[event] 取 APPROVE/REQUEST_CHANGES/COMMENT。 */
fun GithubApi.createReview(
    owner: String, name: String, number: Long, body: String, event: String,
): Review {
    val payload = Json.objOf(
        "body" to body.takeIf { it.isNotBlank() },
        "event" to event,
    )
    val o = postJson("${pullUrl(owner, name, number)}/reviews", payload) as Json.Obj
    return Review(
        id = o.long("id") ?: 0,
        author = o.obj("user")?.str("login") ?: "",
        state = o.str("state") ?: "",
        body = o.str("body"),
    )
}

/** 请求评审人（POST pulls/{n}/requested_reviewers）。 */
fun GithubApi.requestReviewers(
    owner: String, name: String, number: Long, reviewers: List<String>,
) {
    postJson("${pullUrl(owner, name, number)}/requested_reviewers", Json.objOf("reviewers" to reviewers))
}

/** PR 行内评审评论（GET pulls/{n}/comments）。 */
fun GithubApi.pullReviewComments(owner: String, name: String, number: Long): List<ReviewComment> {
    val (j, _) = getJson("${pullUrl(owner, name, number)}/comments?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            ReviewComment(
                id = o.long("id") ?: 0,
                author = o.obj("user")?.str("login") ?: "",
                body = o.str("body"),
                path = o.str("path"),
                line = o.long("line") ?: o.long("original_line"),
            )
        }
    } ?: emptyList()
}

/** 用 base 分支更新 PR 分支（PUT pulls/{n}/update-branch），返回服务端 message。 */
fun GithubApi.updatePullBranch(owner: String, name: String, number: Long): String {
    val j = putJson("${pullUrl(owner, name, number)}/update-branch", Json.objOf())
    return (j as? Json.Obj)?.str("message") ?: "已更新分支"
}

// ---------- 搜索 ----------

/** 搜索 Issue/PR（GET search/issues）。[query] 为 GitHub 搜索语法，如 repo:o/n is:issue label:bug。 */
fun GithubApi.searchIssues(query: String, page: Int = 1): List<Issue> {
    val (j, _) = getJson(
        "https://api.github.com/search/issues?q=${enc(query)}&per_page=50&page=$page"
    )
    return (j as? Json.Obj)?.arr("items")
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::issue) } ?: emptyList()
}
