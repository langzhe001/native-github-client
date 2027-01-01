package com.prism.githubclient.api

import com.prism.githubclient.core.Json

data class User(val login: String, val avatarUrl: String?, val name: String?, val htmlUrl: String?)

data class Repo(
    val id: Long, val fullName: String, val owner: String, val name: String,
    val description: String?, val private: Boolean, val fork: Boolean,
    val language: String?, val stars: Long, val forks: Long,
    val defaultBranch: String, val updatedAt: String?, val htmlUrl: String?,
    val topics: List<String>, val pushedAt: String? = null,
    val permAdmin: Boolean? = null, val permPush: Boolean? = null,
    /** owner 头像（API owner.avatar_url），仓库列表图标自适应兜底用。 */
    val ownerAvatarUrl: String? = null,
)

data class ContentItem(
    val name: String, val path: String, val type: String, val size: Long,
    val sha: String, val downloadUrl: String?,
)

data class Issue(
    val number: Long, val title: String, val state: String, val author: String,
    val body: String?, val comments: Long, val isPullRequest: Boolean,
    val createdAt: String?, val htmlUrl: String?, val labels: List<String>,
)

data class Comment(val id: Long, val author: String, val body: String?, val createdAt: String?)

data class WorkflowRun(
    val id: Long, val name: String, val status: String, val conclusion: String?,
    val branch: String?, val event: String?, val createdAt: String?, val htmlUrl: String?,
)

data class Release(
    val id: Long, val tag: String, val name: String?, val body: String?,
    val draft: Boolean, val prerelease: Boolean, val publishedAt: String?,
    val assets: List<ReleaseAsset>,
)

data class ReleaseAsset(val id: Long, val name: String, val size: Long, val downloadCount: Long)

object Parse {
    fun user(o: Json.Obj) = User(
        o.str("login") ?: "", o.str("avatar_url"), o.str("name"), o.str("html_url")
    )

    fun repo(o: Json.Obj): Repo {
        val owner = o.obj("owner")?.str("login") ?: (o.str("full_name")?.substringBefore('/') ?: "")
        return Repo(
            id = o.long("id") ?: 0,
            fullName = o.str("full_name") ?: "",
            owner = owner,
            name = o.str("name") ?: "",
            description = o.str("description"),
            private = o.bool("private") ?: false,
            fork = o.bool("fork") ?: false,
            language = o.str("language"),
            stars = o.long("stargazers_count") ?: 0,
            forks = o.long("forks_count") ?: 0,
            defaultBranch = o.str("default_branch") ?: "main",
            updatedAt = o.str("updated_at"),
            htmlUrl = o.str("html_url"),
            topics = o.arr("topics").mapNotNull { (it as? Json.Str)?.value },
            pushedAt = o.str("pushed_at"),
            permAdmin = o.obj("permissions")?.bool("admin"),
            permPush = o.obj("permissions")?.bool("push"),
            ownerAvatarUrl = o.obj("owner")?.str("avatar_url"),
        )
    }

    fun content(o: Json.Obj) = ContentItem(
        o.str("name") ?: "", o.str("path") ?: "", o.str("type") ?: "",
        o.long("size") ?: 0, o.str("sha") ?: "", o.str("download_url"),
    )

    fun issue(o: Json.Obj) = Issue(
        number = o.long("number") ?: 0,
        title = o.str("title") ?: "",
        state = o.str("state") ?: "",
        author = o.obj("user")?.str("login") ?: "",
        body = o.str("body"),
        comments = o.long("comments") ?: 0,
        isPullRequest = o["pull_request"] != null,
        createdAt = o.str("created_at"),
        htmlUrl = o.str("html_url"),
        labels = o.arr("labels").mapNotNull { (it as? Json.Obj)?.str("name") },
    )

    fun comment(o: Json.Obj) = Comment(
        o.long("id") ?: 0, o.obj("user")?.str("login") ?: "",
        o.str("body"), o.str("created_at"),
    )

    fun run(o: Json.Obj) = WorkflowRun(
        o.long("id") ?: 0, o.str("name") ?: o.str("display_title") ?: "",
        o.str("status") ?: "", o.str("conclusion"), o.str("head_branch"),
        o.str("event"), o.str("created_at"), o.str("html_url"),
    )

    fun release(o: Json.Obj) = Release(
        id = o.long("id") ?: 0,
        tag = o.str("tag_name") ?: "",
        name = o.str("name"),
        body = o.str("body"),
        draft = o.bool("draft") ?: false,
        prerelease = o.bool("prerelease") ?: false,
        publishedAt = o.str("published_at"),
        assets = o.arr("assets").mapNotNull { a ->
            (a as? Json.Obj)?.let {
                ReleaseAsset(it.long("id") ?: 0, it.str("name") ?: "", it.long("size") ?: 0, it.long("download_count") ?: 0)
            }
        },
    )
}
