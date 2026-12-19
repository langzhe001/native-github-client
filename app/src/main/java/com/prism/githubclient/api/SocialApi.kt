package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * 社交域（第三批）：通知 / Star·Fork·关注 / 用户 / 组织 / Gist / 搜索 / 事件。
 * 全部走 GithubApi 的 internal helpers 自拼路径，不跟随服务端返回 URL。
 * star/fork 仓库本体在 RepoSettingsApi（setStarred/isStarred/forkRepo），此处不重复。
 *
 * 权限提示：通知与关注写操作需要 notifications / user:follow 权限，
 * fine-grained PAT 对应 Notifications / Followers 写权限；无权限时服务端回 403/404，
 * 由上层原样报出，不在此吞错。
 */

// ---------------------------------------------------------------- 通知

data class Notification(
    val id: String,
    val reason: String,
    val unread: Boolean,
    val title: String,
    val type: String,
    val repoFullName: String,
    val updatedAt: String?,
)

private fun parseNotification(o: Json.Obj): Notification {
    val subject = o.obj("subject")
    return Notification(
        id = o.str("id") ?: "",
        reason = o.str("reason") ?: "",
        unread = o.bool("unread") ?: false,
        title = subject?.str("title") ?: "",
        type = subject?.str("type") ?: "",
        repoFullName = o.obj("repository")?.str("full_name") ?: "",
        updatedAt = o.str("updated_at"),
    )
}

private fun parseNotifications(j: Json): List<Notification> =
    (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseNotification) }
        ?: emptyList()

/** GET /notifications。all=false 只看未读；participating=true 只看自己参与的。 */
fun GithubApi.notifications(all: Boolean = false, participating: Boolean = false, page: Int = 1): List<Notification> {
    val (j, _) = getJson(
        "https://api.github.com/notifications?all=$all&participating=$participating&per_page=50&page=$page"
    )
    return parseNotifications(j)
}

/** PATCH /notifications/threads/{id}，成功回 205 空 body。 */
fun GithubApi.markNotificationRead(id: String) {
    patchJson("https://api.github.com/notifications/threads/${enc(id)}", Json.objOf())
}

/** PUT /notifications，全部标已读（可带 last_read_at，此处不带即全部）。 */
fun GithubApi.markAllNotificationsRead() {
    putJson("https://api.github.com/notifications", Json.objOf())
}

/** GET /notifications/threads/{id}，原始对象（subject.url 是 API 地址，调用方勿直接跟随）。 */
fun GithubApi.notificationThread(id: String): Json.Obj {
    val (j, _) = getJson("https://api.github.com/notifications/threads/${enc(id)}")
    return j as Json.Obj
}

/** GET /repos/{owner}/{repo}/notifications。 */
fun GithubApi.repoNotifications(owner: String, name: String, all: Boolean = false): List<Notification> {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/notifications?all=$all&per_page=50"
    )
    return parseNotifications(j)
}

/** PUT /repos/{owner}/{repo}/notifications，该仓库通知全部标已读。 */
fun GithubApi.markRepoNotificationsRead(owner: String, name: String) {
    putJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/notifications", Json.objOf())
}

/**
 * GET /repos/{owner}/{repo}/subscription：未订阅回 404，映射为 null；
 * 已订阅回 {subscribed, ignored, reason, created_at} 原始对象。
 */
fun GithubApi.repoSubscription(owner: String, name: String): Json.Obj? {
    return try {
        val (j, _) = getJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/subscription")
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }
}

/** PUT /repos/{owner}/{repo}/subscription。ignored=true 即静音该仓库。 */
fun GithubApi.setRepoSubscription(owner: String, name: String, subscribed: Boolean, ignored: Boolean) {
    putJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/subscription",
        Json.objOf("subscribed" to subscribed, "ignored" to ignored),
    )
}

/** DELETE /repos/{owner}/{repo}/subscription，取消订阅（回 204）。 */
fun GithubApi.deleteRepoSubscription(owner: String, name: String) {
    deleteJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/subscription")
}

// ---------------------------------------------------------------- Star / 关注

/** GET /user/starred（user 为 null）或 /users/{user}/starred。 */
fun GithubApi.starredRepos(user: String?, page: Int = 1): List<Repo> {
    val base = if (user.isNullOrBlank()) "https://api.github.com/user/starred"
    else "https://api.github.com/users/${enc(user)}/starred"
    val (j, _) = getJson("$base?per_page=50&page=$page")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: emptyList()
}

private fun parseUsers(j: Json): List<User> =
    (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) }
        ?: emptyList()

/** GET /users/{user}/followers。 */
fun GithubApi.followers(user: String, page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/users/${enc(user)}/followers?per_page=50&page=$page")
    return parseUsers(j)
}

/** GET /users/{user}/following。 */
fun GithubApi.following(user: String, page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/users/${enc(user)}/following?per_page=50&page=$page")
    return parseUsers(j)
}

/** GET /user/followers（当前登录用户）。 */
fun GithubApi.myFollowers(page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/user/followers?per_page=50&page=$page")
    return parseUsers(j)
}

/** GET /user/following（当前登录用户）。 */
fun GithubApi.myFollowing(page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/user/following?per_page=50&page=$page")
    return parseUsers(j)
}

/**
 * 204/404 型布尔检查（isFollowing / isGistStarred 共用）：
 * 成功回 204 空 body、未命中回 404；不能走 getJson（空 body 解析会抛）。
 */
private fun GithubApi.checkExists(url: String): Boolean {
    return try {
        requestRaw("GET", url)
        true
    } catch (e: ApiException) {
        if (e.status == 404) false else throw e
    }
}

/** GET /user/following/{user}：已关注 204、未关注 404。 */
fun GithubApi.isFollowing(user: String): Boolean =
    checkExists("https://api.github.com/user/following/${enc(user)}")

/** PUT /user/following/{user}，成功回 204。 */
fun GithubApi.followUser(user: String) {
    putJson("https://api.github.com/user/following/${enc(user)}", null)
}

/** DELETE /user/following/{user}，成功回 204。 */
fun GithubApi.unfollowUser(user: String) {
    deleteJson("https://api.github.com/user/following/${enc(user)}")
}

// ---------------------------------------------------------------- 用户

data class UserProfile(
    val login: String,
    val name: String?,
    val bio: String?,
    val company: String?,
    val location: String?,
    val blog: String?,
    val publicRepos: Long,
    val followers: Long,
    val following: Long,
    val createdAt: String?,
    val avatarUrl: String?,
)

private fun parseUserProfile(o: Json.Obj) = UserProfile(
    login = o.str("login") ?: "",
    name = o.str("name"),
    bio = o.str("bio"),
    company = o.str("company"),
    location = o.str("location"),
    blog = o.str("blog")?.takeIf { it.isNotBlank() },
    publicRepos = o.long("public_repos") ?: 0,
    followers = o.long("followers") ?: 0,
    following = o.long("following") ?: 0,
    createdAt = o.str("created_at"),
    avatarUrl = o.str("avatar_url"),
)

/** GET /users/{login}。 */
fun GithubApi.userProfile(login: String): UserProfile {
    val (j, _) = getJson("https://api.github.com/users/${enc(login)}")
    return parseUserProfile(j as Json.Obj)
}

/** GET /users/{login}/repos，按更新时间倒序。 */
fun GithubApi.userRepos(login: String, page: Int = 1): List<Repo> {
    val (j, _) = getJson(
        "https://api.github.com/users/${enc(login)}/repos?per_page=50&page=$page&sort=updated"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: emptyList()
}

/**
 * PATCH /user。null 字段不发送（即不修改），因此本函数不能把字段清空；
 * 要清空须手动构造带 Json.Null 的 Obj 直接 patchJson，此处不提供以免误清。
 */
fun GithubApi.updateProfile(
    name: String?,
    bio: String?,
    company: String?,
    location: String?,
    blog: String?,
): UserProfile {
    val j = patchJson(
        "https://api.github.com/user",
        Json.objOf(
            "name" to name, "bio" to bio, "company" to company,
            "location" to location, "blog" to blog,
        ),
    )
    return parseUserProfile(j as Json.Obj)
}

data class OrgInfo(val login: String, val description: String?, val avatarUrl: String?)

private fun parseOrg(o: Json.Obj) = OrgInfo(
    login = o.str("login") ?: "",
    description = o.str("description"),
    avatarUrl = o.str("avatar_url"),
)

private fun parseOrgs(j: Json): List<OrgInfo> =
    (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseOrg) }
        ?: emptyList()

/** GET /user/orgs（当前登录用户所属组织，含私有成员关系）。 */
fun GithubApi.userOrgs(): List<OrgInfo> {
    val (j, _) = getJson("https://api.github.com/user/orgs?per_page=100")
    return parseOrgs(j)
}

/** GET /users/{login}/orgs（他人公开组织成员关系；规格外补齐，供资料页用）。 */
fun GithubApi.orgsOfUser(login: String): List<OrgInfo> {
    val (j, _) = getJson("https://api.github.com/users/${enc(login)}/orgs?per_page=100")
    return parseOrgs(j)
}

// ---------------------------------------------------------------- 组织

/** GET /orgs/{org}，原始对象（字段多，UI 按需取 name/description/blog 等）。 */
fun GithubApi.orgProfile(org: String): Json.Obj {
    val (j, _) = getJson("https://api.github.com/orgs/${enc(org)}")
    return j as Json.Obj
}

/** GET /orgs/{org}/repos。 */
fun GithubApi.orgRepos(org: String, page: Int = 1): List<Repo> {
    val (j, _) = getJson("https://api.github.com/orgs/${enc(org)}/repos?per_page=50&page=$page&sort=updated")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: emptyList()
}

/** GET /orgs/{org}/members（私有成员需组织成员权限，否则只见公开成员）。 */
fun GithubApi.orgMembers(org: String, page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/orgs/${enc(org)}/members?per_page=50&page=$page")
    return parseUsers(j)
}

data class Team(
    val id: Long,
    val name: String,
    val slug: String,
    val description: String?,
    val privacy: String?,
)

/** GET /orgs/{org}/teams。 */
fun GithubApi.orgTeams(org: String): List<Team> {
    val (j, _) = getJson("https://api.github.com/orgs/${enc(org)}/teams?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            Team(
                id = o.long("id") ?: 0,
                name = o.str("name") ?: "",
                slug = o.str("slug") ?: "",
                description = o.str("description"),
                privacy = o.str("privacy"),
            )
        }
    } ?: emptyList()
}

/** GET /orgs/{org}/teams/{team_slug}/members。 */
fun GithubApi.teamMembers(org: String, teamSlug: String): List<User> {
    val (j, _) = getJson(
        "https://api.github.com/orgs/${enc(org)}/teams/${enc(teamSlug)}/members?per_page=100"
    )
    return parseUsers(j)
}

/** PUT /orgs/{org}/teams/{team_slug}/memberships/{username}（需团队维护者/组织管理员）。 */
fun GithubApi.addTeamMember(org: String, teamSlug: String, username: String) {
    putJson(
        "https://api.github.com/orgs/${enc(org)}/teams/${enc(teamSlug)}/memberships/${enc(username)}",
        Json.objOf(),
    )
}

/** DELETE /orgs/{org}/teams/{team_slug}/memberships/{username}。 */
fun GithubApi.removeTeamMember(org: String, teamSlug: String, username: String) {
    deleteJson(
        "https://api.github.com/orgs/${enc(org)}/teams/${enc(teamSlug)}/memberships/${enc(username)}"
    )
}

/** GET /user/memberships/orgs/{org}：非成员回 404，映射为 null。 */
fun GithubApi.orgMembership(org: String): Json.Obj? {
    return try {
        val (j, _) = getJson("https://api.github.com/user/memberships/orgs/${enc(org)}")
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }
}

/** PATCH /user/memberships/orgs/{org}，state 取 "active"（接受邀请）。 */
fun GithubApi.updateOrgMembership(org: String, state: String = "active") {
    patchJson(
        "https://api.github.com/user/memberships/orgs/${enc(org)}",
        Json.objOf("state" to state),
    )
}

/**
 * POST /orgs/{org}/invitations。email 与 inviteeId 二选一（都给时服务端以 invitee_id 为准）；
 * role 取 admin / direct_member / billing_manager。
 */
fun GithubApi.inviteToOrg(org: String, email: String?, inviteeId: Long?, role: String) {
    postJson(
        "https://api.github.com/orgs/${enc(org)}/invitations",
        Json.objOf(
            "email" to email?.takeIf { it.isNotBlank() },
            "invitee_id" to inviteeId,
            "role" to role,
        ),
    )
}

// ---------------------------------------------------------------- Gist

data class Gist(
    val id: String,
    val description: String?,
    val public: Boolean,
    val files: List<String>,
    val owner: String,
    val updatedAt: String?,
    val comments: Long,
)

private fun parseGist(o: Json.Obj): Gist = Gist(
    id = o.str("id") ?: "",
    description = o.str("description"),
    public = o.bool("public") ?: false,
    files = o.obj("files")?.map?.keys?.toList() ?: emptyList(),
    owner = o.obj("owner")?.str("login") ?: "",
    updatedAt = o.str("updated_at"),
    comments = o.long("comments") ?: 0,
)

private fun parseGists(j: Json): List<Gist> =
    (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseGist) }
        ?: emptyList()

/** GET /gists（当前登录用户的 Gist）。 */
fun GithubApi.myGists(page: Int = 1): List<Gist> {
    val (j, _) = getJson("https://api.github.com/gists?per_page=50&page=$page")
    return parseGists(j)
}

/** GET /gists/starred。 */
fun GithubApi.starredGists(page: Int = 1): List<Gist> {
    val (j, _) = getJson("https://api.github.com/gists/starred?per_page=50&page=$page")
    return parseGists(j)
}

/** GET /gists/public。 */
fun GithubApi.publicGists(page: Int = 1): List<Gist> {
    val (j, _) = getJson("https://api.github.com/gists/public?per_page=50&page=$page")
    return parseGists(j)
}

/**
 * GET /gists/{id}：返回 Gist 元信息 + 文件名到内容的映射。
 * 单文件超过服务端截断阈值时 content 被截断（truncated=true），此处不跟随 raw_url
 * （域名在 gist.githubusercontent.com 白名单内，但截断场景罕见，UI 标注即可）。
 */
fun GithubApi.gist(id: String): Pair<Gist, Map<String, String>> {
    val (j, _) = getJson("https://api.github.com/gists/${enc(id)}")
    val o = j as Json.Obj
    val contents = LinkedHashMap<String, String>()
    o.obj("files")?.map?.forEach { (name, v) ->
        contents[name] = (v as? Json.Obj)?.str("content") ?: ""
    }
    return parseGist(o) to contents
}

/** files 映射转 Gist API 形态：{文件名: {content: ...}}。 */
private fun gistFilesObj(files: Map<String, String>): Json.Obj {
    val m = LinkedHashMap<String, Json>()
    for ((name, content) in files) m[name] = Json.objOf("content" to content)
    return Json.Obj(m)
}

/** POST /gists。files 至少一个文件，内容不能为空串（服务端会拒）。 */
fun GithubApi.createGist(description: String?, public: Boolean, files: Map<String, String>): Gist {
    val j = postJson(
        "https://api.github.com/gists",
        Json.objOf(
            "description" to description?.takeIf { it.isNotBlank() },
            "public" to public,
            "files" to gistFilesObj(files),
        ),
    )
    return parseGist(j as Json.Obj)
}

/**
 * PATCH /gists/{id}。files 中值为 null 表示删除该文件（手动构造 Obj，
 * 因为 Json.objOf 会跳过 null）；description 为 null 表示不修改描述。
 * 改名不支持（需 filename 字段，本批不做）。
 */
fun GithubApi.updateGist(id: String, description: String?, files: Map<String, String?>): Gist {
    val filesMap = LinkedHashMap<String, Json>()
    for ((name, content) in files) {
        filesMap[name] = if (content == null) Json.Null else Json.objOf("content" to content)
    }
    val payload = LinkedHashMap<String, Json>()
    if (description != null) payload["description"] = Json.Str(description)
    payload["files"] = Json.Obj(filesMap)
    val j = patchJson("https://api.github.com/gists/${enc(id)}", Json.Obj(payload))
    return parseGist(j as Json.Obj)
}

/** DELETE /gists/{id}，成功回 204。 */
fun GithubApi.deleteGist(id: String) {
    deleteJson("https://api.github.com/gists/${enc(id)}")
}

/** PUT /gists/{id}/star，成功回 204。 */
fun GithubApi.starGist(id: String) {
    putJson("https://api.github.com/gists/${enc(id)}/star", null)
}

/** DELETE /gists/{id}/star，成功回 204。 */
fun GithubApi.unstarGist(id: String) {
    deleteJson("https://api.github.com/gists/${enc(id)}/star")
}

/** GET /gists/{id}/star：已 star 204、未 star 404。 */
fun GithubApi.isGistStarred(id: String): Boolean =
    checkExists("https://api.github.com/gists/${enc(id)}/star")

/** POST /gists/{id}/forks，返回 fork 出的新 Gist。 */
fun GithubApi.forkGist(id: String): Gist {
    val j = postJson("https://api.github.com/gists/${enc(id)}/forks", Json.objOf())
    return parseGist(j as Json.Obj)
}

/** GET /gists/{id}/comments，复用 Comment 模型。 */
fun GithubApi.gistComments(id: String): List<Comment> {
    val (j, _) = getJson("https://api.github.com/gists/${enc(id)}/comments?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::comment) }
        ?: emptyList()
}

/** POST /gists/{id}/comments。 */
fun GithubApi.addGistComment(id: String, body: String): Comment {
    val j = postJson(
        "https://api.github.com/gists/${enc(id)}/comments",
        Json.objOf("body" to body),
    )
    return Parse.comment(j as Json.Obj)
}

// ---------------------------------------------------------------- 搜索

/** GET /search/users。 */
fun GithubApi.searchUsers(query: String, page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/search/users?q=${enc(query)}&per_page=30&page=$page")
    return (j as? Json.Obj)?.let { parseUsers(Json.Arr(it.arr("items"))) } ?: emptyList()
}

data class CodeHit(val repoFullName: String, val path: String, val name: String)

/** GET /search/code（需登录态；结果不含代码片段，只给仓库/路径/文件名）。 */
fun GithubApi.searchCode(query: String, page: Int = 1): List<CodeHit> {
    val (j, _) = getJson("https://api.github.com/search/code?q=${enc(query)}&per_page=30&page=$page")
    return (j as? Json.Obj)?.arr("items")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            CodeHit(
                repoFullName = o.obj("repository")?.str("full_name") ?: "",
                path = o.str("path") ?: "",
                name = o.str("name") ?: "",
            )
        }
    } ?: emptyList()
}

data class CommitHit(val repoFullName: String, val sha: String, val message: String)

/** GET /search/commits。message 只取首行。 */
fun GithubApi.searchCommits(query: String, page: Int = 1): List<CommitHit> {
    val (j, _) = getJson("https://api.github.com/search/commits?q=${enc(query)}&per_page=30&page=$page")
    return (j as? Json.Obj)?.arr("items")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            CommitHit(
                repoFullName = o.obj("repository")?.str("full_name") ?: "",
                sha = o.str("sha") ?: "",
                message = o.obj("commit")?.str("message")?.lineSequence()?.firstOrNull() ?: "",
            )
        }
    } ?: emptyList()
}

/**
 * GET /search/topics。该接口仍在 preview，须带 mercy-preview Accept 头；
 * requestRaw 支持 accept 参数（已确认透传到 GithubHttp），直接用它，
 * 不需要 extraHeaders。返回 topic 名列表。
 */
fun GithubApi.searchTopics(query: String): List<String> {
    val resp = requestRaw(
        "GET",
        "https://api.github.com/search/topics?q=${enc(query)}&per_page=30",
        accept = "application/vnd.github.mercy-preview+json",
    )
    val j = Json.parse(resp.bodyText()) as? Json.Obj ?: return emptyList()
    return j.arr("items").mapNotNull { (it as? Json.Obj)?.str("name") }
}

// ---------------------------------------------------------------- 事件 / 动态

data class EventItem(
    val type: String,
    val actor: String,
    val repoFullName: String,
    val createdAt: String?,
    val summary: String,
)

/** 按事件类型粗拼一句话摘要；未知类型回退为 type 本身。 */
private fun eventSummary(type: String, payload: Json.Obj?): String {
    if (payload == null) return type
    val action = payload.str("action")
    return when (type) {
        "PushEvent" -> {
            val n = payload.long("size") ?: payload.arr("commits").size.toLong()
            val ref = payload.str("ref")?.removePrefix("refs/heads/")
            "推送了 $n 个提交" + if (!ref.isNullOrBlank()) "到 $ref" else ""
        }
        "IssuesEvent" -> {
            val title = payload.obj("issue")?.str("title") ?: ""
            "${action ?: "更新"}了 Issue：$title"
        }
        "IssueCommentEvent" -> {
            val title = payload.obj("issue")?.str("title") ?: ""
            "评论了：$title"
        }
        "PullRequestEvent" -> {
            val title = payload.obj("pull_request")?.str("title") ?: ""
            "${action ?: "更新"}了 PR：$title"
        }
        "PullRequestReviewEvent" -> {
            val title = payload.obj("pull_request")?.str("title") ?: ""
            "评审了 PR：$title"
        }
        "PullRequestReviewCommentEvent" -> {
            val title = payload.obj("pull_request")?.str("title") ?: ""
            "评论了 PR：$title"
        }
        "WatchEvent" -> "Star 了仓库"
        "ForkEvent" -> {
            val to = payload.obj("forkee")?.str("full_name")
            if (!to.isNullOrBlank()) "Fork 到 $to" else "Fork 了仓库"
        }
        "CreateEvent" -> {
            val refType = payload.str("ref_type") ?: ""
            val ref = payload.str("ref")
            "创建了 $refType" + if (!ref.isNullOrBlank()) " $ref" else ""
        }
        "DeleteEvent" -> {
            val refType = payload.str("ref_type") ?: ""
            val ref = payload.str("ref")
            "删除了 $refType" + if (!ref.isNullOrBlank()) " $ref" else ""
        }
        "ReleaseEvent" -> {
            val rel = payload.obj("release")
            val tag = rel?.str("tag_name") ?: rel?.str("name") ?: ""
            "${action ?: "发布"}了 Release $tag"
        }
        "PublicEvent" -> "把仓库设为公开"
        "MemberEvent" -> {
            val who = payload.obj("member")?.str("login") ?: ""
            "${action ?: "更新"}了成员 @$who"
        }
        "GollumEvent" -> "更新了 Wiki"
        "CommitCommentEvent" -> "评论了提交"
        else -> type
    }
}

internal fun parseEvents(j: Json): List<EventItem> =
    (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            val type = o.str("type") ?: ""
            EventItem(
                type = type,
                actor = o.obj("actor")?.str("login") ?: "",
                repoFullName = o.obj("repo")?.str("name") ?: "",
                createdAt = o.str("created_at"),
                summary = eventSummary(type, o.obj("payload")),
            )
        }
    } ?: emptyList()

/** GET /users/{user}/received_events（关注的人与仓库的动态）。 */
fun GithubApi.receivedEvents(user: String, page: Int = 1): List<EventItem> {
    val (j, _) = getJson("https://api.github.com/users/${enc(user)}/received_events?per_page=50&page=$page")
    return parseEvents(j)
}

/** GET /users/{user}/events（该用户自己的公开动态）。 */
fun GithubApi.userEvents(user: String, page: Int = 1): List<EventItem> {
    val (j, _) = getJson("https://api.github.com/users/${enc(user)}/events?per_page=50&page=$page")
    return parseEvents(j)
}

/** GET /repos/{owner}/{repo}/events。 */
fun GithubApi.repoEvents(owner: String, name: String, page: Int = 1): List<EventItem> {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/events?per_page=50&page=$page"
    )
    return parseEvents(j)
}
