package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * 仓库设置域（1b 第一批）：设置读写、topics、分支列表、转移/删除、
 * 新建/fork、star。全部走 GithubApi 的 internal helpers 自拼路径，
 * 不跟随服务端返回 URL。
 *
 * 危险字段（private / archived / visibility）不在普通保存里出现：
 * updateRepoSettings 只透传调用方给的 fields，UI 层普通保存不带它们，
 * 危险操作单独构造只含该字段的 PATCH。
 */
data class RepoSettings(
    val name: String,
    val description: String?,
    val homepage: String?,
    val private: Boolean,
    val defaultBranch: String,
    val hasIssues: Boolean,
    val hasProjects: Boolean,
    val hasWiki: Boolean,
    val hasDiscussions: Boolean,
    val allowSquashMerge: Boolean,
    val allowMergeCommit: Boolean,
    val allowRebaseMerge: Boolean,
    val allowAutoMerge: Boolean,
    val deleteBranchOnMerge: Boolean,
    val squashMergeCommitTitle: String?,
    val squashMergeCommitMessage: String?,
    val mergeCommitTitle: String?,
    val mergeCommitMessage: String?,
    val archived: Boolean,
    val isTemplate: Boolean,
    val webCommitSignoffRequired: Boolean,
    val topics: List<String>,
    val visibility: String?,
    val allowForking: Boolean?,
)

private fun parseRepoSettings(o: Json.Obj): RepoSettings = RepoSettings(
    name = o.str("name") ?: "",
    description = o.str("description"),
    homepage = o.str("homepage"),
    private = o.bool("private") ?: false,
    defaultBranch = o.str("default_branch") ?: "main",
    hasIssues = o.bool("has_issues") ?: false,
    hasProjects = o.bool("has_projects") ?: false,
    hasWiki = o.bool("has_wiki") ?: false,
    hasDiscussions = o.bool("has_discussions") ?: false,
    allowSquashMerge = o.bool("allow_squash_merge") ?: false,
    allowMergeCommit = o.bool("allow_merge_commit") ?: false,
    allowRebaseMerge = o.bool("allow_rebase_merge") ?: false,
    allowAutoMerge = o.bool("allow_auto_merge") ?: false,
    deleteBranchOnMerge = o.bool("delete_branch_on_merge") ?: false,
    squashMergeCommitTitle = o.str("squash_merge_commit_title"),
    squashMergeCommitMessage = o.str("squash_merge_commit_message"),
    mergeCommitTitle = o.str("merge_commit_title"),
    mergeCommitMessage = o.str("merge_commit_message"),
    archived = o.bool("archived") ?: false,
    isTemplate = o.bool("is_template") ?: false,
    webCommitSignoffRequired = o.bool("web_commit_signoff_required") ?: false,
    topics = o.arr("topics").mapNotNull { (it as? Json.Str)?.value },
    visibility = o.str("visibility"),
    allowForking = o.bool("allow_forking"),
)

private fun GithubApi.repoPath(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

/** GET /repos/{owner}/{repo} 全字段设置视图。 */
fun GithubApi.repoSettings(owner: String, name: String): RepoSettings {
    val (j, _) = getJson(repoPath(owner, name))
    return parseRepoSettings(j as Json.Obj)
}

/**
 * PATCH /repos/{owner}/{repo}。fields 由调用方构造：
 * Json.objOf 会跳过 null 值，要显式传 null 清空字段须手动构造
 * Json.Obj(linkedMapOf("description" to Json.Null))。
 */
fun GithubApi.updateRepoSettings(owner: String, name: String, fields: Json.Obj): RepoSettings {
    val j = patchJson(repoPath(owner, name), fields)
    return parseRepoSettings(j as Json.Obj)
}

/** PUT /repos/{owner}/{repo}/topics，整表替换（空列表即清空）。 */
fun GithubApi.replaceTopics(owner: String, name: String, topics: List<String>) {
    putJson("${repoPath(owner, name)}/topics", Json.objOf("names" to topics))
}

/** GET /repos/{owner}/{repo}/branches?per_page=100，只取分支名。 */
fun GithubApi.listBranches(owner: String, name: String): List<String> {
    val (j, _) = getJson("${repoPath(owner, name)}/branches?per_page=100")
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.str("name") }
        ?: emptyList()
}

/**
 * POST /repos/{owner}/{repo}/transfer。转移到组织/他人后原 owner 失去控制权；
 * newName 为 null 时保持原名。响应体不解析（202/200 形态不一）。
 */
fun GithubApi.transferRepo(owner: String, name: String, newOwner: String, newName: String?) {
    postJson(
        "${repoPath(owner, name)}/transfer",
        Json.objOf("new_owner" to newOwner, "new_name" to newName?.takeIf { it.isNotBlank() }),
    )
}

/** DELETE /repos/{owner}/{repo}，不可逆。成功回 204 空 body，deleteJson 已处理。 */
fun GithubApi.deleteRepo(owner: String, name: String) {
    deleteJson(repoPath(owner, name))
}

/**
 * POST /user/repos。description / 模板名为空时不传该字段；
 * gitignoreTemplate / licenseTemplate 用官方模板名（如 "Kotlin"、"mit"），
 * 模板只在 autoInit 为 true 时真正落文件，调用方需自行保证。
 */
fun GithubApi.createRepo(
    name: String,
    description: String?,
    private: Boolean,
    autoInit: Boolean,
    gitignoreTemplate: String?,
    licenseTemplate: String?,
): Repo {
    val j = postJson(
        "https://api.github.com/user/repos",
        Json.objOf(
            "name" to name,
            "description" to description?.takeIf { it.isNotBlank() },
            "private" to private,
            "auto_init" to autoInit,
            "gitignore_template" to gitignoreTemplate?.takeIf { it.isNotBlank() },
            "license_template" to licenseTemplate?.takeIf { it.isNotBlank() },
        ),
    )
    return Parse.repo(j as Json.Obj)
}

/** POST /repos/{owner}/{repo}/forks，返回 fork 出的新仓库（异步就绪，字段可能不全）。 */
fun GithubApi.forkRepo(owner: String, name: String): Repo {
    val j = postJson("${repoPath(owner, name)}/forks", Json.objOf())
    return Parse.repo(j as Json.Obj)
}

/** PUT/DELETE /user/starred/{owner}/{repo}，成功回 204 空 body。 */
fun GithubApi.setStarred(owner: String, name: String, star: Boolean) {
    val url = "https://api.github.com/user/starred/${enc(owner)}/${enc(name)}"
    if (star) putJson(url, null) else deleteJson(url)
}

/**
 * GET /user/starred/{owner}/{repo}：已 star 回 204 空 body、未 star 回 404。
 * 不能走 getJson（空 body 解析会抛），用 requestRaw 只看状态码；
 * 404 以外错误照常抛 ApiException。
 */
fun GithubApi.isStarred(owner: String, name: String): Boolean {
    val url = "https://api.github.com/user/starred/${enc(owner)}/${enc(name)}"
    return try {
        requestRaw("GET", url)
        true
    } catch (e: ApiException) {
        if (e.status == 404) false else throw e
    }
}
