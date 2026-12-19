package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * 仓库浏览加深域（第三批）：分支、提交、比较、贡献者/社交计数、语言统计、
 * 社区档案/License、源码归档下载、仓内代码搜索、Git 树、模板生成、
 * 依赖/代码扫描/密钥扫描告警、漏洞告警与自动安全修复开关、规则集、
 * 互动限制。全部走 GithubApi 的 internal helpers 自拼路径，
 * 不跟随服务端返回 URL（归档下载的 302 由网络层按白名单逐跳校验）。
 *
 * 已知不做（无 REST 或 JSON 过于复杂，报告注明）：
 * - Blame / 行历史：GitHub REST 无此接口（只有 GraphQL blame），跳过。
 * - stats 参与度等统计接口常回 202 需重试，只做 languages。
 * - 规则集新建/编辑：JSON 结构复杂，只做列表 + 详情 + 删除。
 * - 仓库转移/删除已在 RepoSettingsApi，不重复。
 */

// ---- 分支 ----

data class BranchInfo(val name: String, val sha: String, val protected: Boolean)

private fun GithubApi.browseRepoPath(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

/** GET /repos/{o}/{r}/branches，含 tip sha 与受保护标记。 */
fun GithubApi.branches(owner: String, name: String, page: Int = 1): List<BranchInfo> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/branches?per_page=100&page=$page")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        val o = item as? Json.Obj ?: return@mapNotNull null
        BranchInfo(
            name = o.str("name") ?: "",
            sha = o.obj("commit")?.str("sha") ?: "",
            protected = o.bool("protected") ?: false,
        )
    } ?: emptyList()
}

/** GET /repos/{o}/{r}/branches/{branch}，原始对象（含 protection 详情）。分支名含斜杠逐段编码。 */
fun GithubApi.branch(owner: String, name: String, branch: String): Json.Obj {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/branches/${encPath(branch)}")
    return j as Json.Obj
}

/** POST /repos/{o}/{r}/git/refs，在 fromSha 处新建分支。 */
fun GithubApi.createBranch(owner: String, name: String, newBranch: String, fromSha: String) {
    postJson(
        "${browseRepoPath(owner, name)}/git/refs",
        Json.objOf("ref" to "refs/heads/$newBranch", "sha" to fromSha),
    )
}

/**
 * DELETE /repos/{o}/{r}/git/refs/heads/{branch}，分支名含斜杠逐段编码。
 * 默认分支/受保护分支服务端会拒绝，错误原样抛。
 */
fun GithubApi.deleteBranch(owner: String, name: String, branch: String) {
    deleteJson("${browseRepoPath(owner, name)}/git/refs/heads/${encPath(branch)}")
}

/** POST /repos/{o}/{r}/branches/{branch}/rename。 */
fun GithubApi.renameBranch(owner: String, name: String, branch: String, newName: String) {
    postJson(
        "${browseRepoPath(owner, name)}/branches/${encPath(branch)}/rename",
        Json.objOf("new_name" to newName),
    )
}

// ---- 提交 ----

data class CommitFile(
    val filename: String, val status: String,
    val additions: Long, val deletions: Long, val patch: String?,
)

data class CommitDetail(
    val sha: String, val message: String,
    val authorName: String, val authorDate: String?,
    val additions: Long, val deletions: Long,
    val files: List<CommitFile>,
)

private fun parseCommitFile(o: Json.Obj) = CommitFile(
    filename = o.str("filename") ?: "",
    status = o.str("status") ?: "",
    additions = o.long("additions") ?: 0,
    deletions = o.long("deletions") ?: 0,
    patch = o.str("patch"),
)

private fun parseCommit(o: Json.Obj): CommitDetail {
    val commit = o.obj("commit")
    val author = commit?.obj("author")
    val stats = o.obj("stats")
    return CommitDetail(
        sha = o.str("sha") ?: "",
        message = commit?.str("message") ?: "",
        // 优先 GitHub 账号 login，无账号时退回 git 作者名
        authorName = o.obj("author")?.str("login") ?: author?.str("name") ?: "",
        authorDate = author?.str("date"),
        additions = stats?.long("additions") ?: 0,
        deletions = stats?.long("deletions") ?: 0,
        files = o.arr("files").mapNotNull { (it as? Json.Obj)?.let(::parseCommitFile) },
    )
}

/**
 * GET /repos/{o}/{r}/commits。branch 为 sha/分支名（null 用默认分支），
 * path 非空时只看该路径的历史。列表版无 stats/files，files 为空。
 */
fun GithubApi.commits(
    owner: String, name: String,
    branch: String? = null, path: String? = null, page: Int = 1,
): List<CommitDetail> {
    val sb = StringBuilder("${browseRepoPath(owner, name)}/commits?per_page=50&page=$page")
    if (!branch.isNullOrBlank()) sb.append("&sha=").append(enc(branch))
    if (!path.isNullOrBlank()) sb.append("&path=").append(enc(path))
    val (j, _) = getJson(sb.toString())
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.let(::parseCommit) } ?: emptyList()
}

/** GET /repos/{o}/{r}/commits/{sha}，含 stats 与文件变更（含 patch，可能被服务端截断）。 */
fun GithubApi.commit(owner: String, name: String, sha: String): CommitDetail {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/commits/${enc(sha)}")
    return parseCommit(j as Json.Obj)
}

/** GET /repos/{o}/{r}/commits/{sha}/comments。 */
fun GithubApi.commitComments(owner: String, name: String, sha: String): List<Comment> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/commits/${enc(sha)}/comments?per_page=100")
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::comment) } ?: emptyList()
}

/** POST /repos/{o}/{r}/commits/{sha}/comments，整提交评论（不带 path/position）。 */
fun GithubApi.addCommitComment(owner: String, name: String, sha: String, body: String): Comment {
    val j = postJson(
        "${browseRepoPath(owner, name)}/commits/${enc(sha)}/comments",
        Json.objOf("body" to body),
    )
    return Parse.comment(j as Json.Obj)
}

// ---- 比较 ----

data class CompareResult(
    val status: String, val aheadBy: Long, val behindBy: Long,
    val totalCommits: Long, val files: List<CommitFile>,
    val commits: List<CommitDetail>,
)

/**
 * GET /repos/{o}/{r}/compare/{base}...{head}。
 * base/head 可含斜杠（如 feature/x），逐段编码后以 ... 拼接；
 * 服务端对 compare 的 ref 解析以 ... 为界，编码后的 %2F 不会被当分隔。
 */
fun GithubApi.compare(owner: String, name: String, base: String, head: String): CompareResult {
    val url = "${browseRepoPath(owner, name)}/compare/${encPath(base)}...${encPath(head)}"
    val (j, _) = getJson(url)
    val o = j as Json.Obj
    return CompareResult(
        status = o.str("status") ?: "",
        aheadBy = o.long("ahead_by") ?: 0,
        behindBy = o.long("behind_by") ?: 0,
        totalCommits = o.long("total_commits") ?: 0,
        files = o.arr("files").mapNotNull { (it as? Json.Obj)?.let(::parseCommitFile) },
        commits = o.arr("commits").mapNotNull { (it as? Json.Obj)?.let(::parseCommit) },
    )
}

// ---- 贡献者 / 社交计数 ----

data class Contributor(val login: String, val contributions: Long)

/** GET /repos/{o}/{r}/contributors（含匿名贡献者时 login 可能为空，只保留有 login 的）。 */
fun GithubApi.contributors(owner: String, name: String, page: Int = 1): List<Contributor> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/contributors?per_page=100&page=$page")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        val o = item as? Json.Obj ?: return@mapNotNull null
        val login = o.str("login") ?: return@mapNotNull null
        Contributor(login, o.long("contributions") ?: 0)
    } ?: emptyList()
}

/** GET /repos/{o}/{r}/stargazers。 */
fun GithubApi.stargazers(owner: String, name: String, page: Int = 1): List<User> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/stargazers?per_page=100&page=$page")
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) } ?: emptyList()
}

/** GET /repos/{o}/{r}/subscribers（watch 者）。 */
fun GithubApi.watchers(owner: String, name: String, page: Int = 1): List<User> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/subscribers?per_page=100&page=$page")
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) } ?: emptyList()
}

/** GET /repos/{o}/{r}/forks，按最新更新排序。 */
fun GithubApi.forks(owner: String, name: String, page: Int = 1): List<Repo> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/forks?sort=newest&per_page=50&page=$page")
    return (j as? Json.Arr)?.items
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) } ?: emptyList()
}

// ---- 语言 / 社区 / License ----

/** GET /repos/{o}/{r}/languages，语言 -> 字节数，按字节数降序。 */
fun GithubApi.languages(owner: String, name: String): Map<String, Long> {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/languages")
    val o = j as? Json.Obj ?: return emptyMap()
    val entries = o.map.entries.mapNotNull { (k, v) ->
        (v as? Json.Num)?.longValue?.let { k to it }
    }.sortedByDescending { it.second }
    return LinkedHashMap<String, Long>().apply { entries.forEach { (k, v) -> put(k, v) } }
}

/** GET /repos/{o}/{r}/community/profile，原始对象（health_percentage / files 等）。 */
fun GithubApi.communityProfile(owner: String, name: String): Json.Obj {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/community/profile")
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/license，无 License 文件回 404 -> null。 */
fun GithubApi.licenseInfo(owner: String, name: String): Json.Obj? {
    return try {
        val (j, _) = getJson("${browseRepoPath(owner, name)}/license")
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }
}

// ---- 归档下载 / 代码搜索 / Git 树 ----

/**
 * GET /repos/{o}/{r}/{zip|tar}ball/{ref}。format 只接受 "zip"/"tar"，
 * 服务端 302 跳 codeload.github.com（白名单内），网络层逐跳校验并剥离 Token。
 * 整包进内存，上限 256MB。
 */
fun GithubApi.downloadArchive(owner: String, name: String, format: String, ref: String): ByteArray {
    require(format == "zip" || format == "tar") { "format 只接受 zip/tar" }
    val url = "${browseRepoPath(owner, name)}/${format}ball/${encPath(ref)}"
    val resp = requestRaw(
        "GET", url,
        accept = "application/octet-stream",
        maxBodyBytes = 256 * 1024 * 1024,
    )
    return resp.body
}

/**
 * GET /search/code?q={query}+repo:{o}/{r}，返回命中文件 path 列表（去重保序）。
 * 注意：代码搜索要求登录态且索引有延迟，新仓库可能搜不到。
 */
fun GithubApi.searchCodeInRepo(owner: String, name: String, query: String): List<String> {
    val q = "$query repo:$owner/$name"
    val (j, _) = getJson("https://api.github.com/search/code?q=${enc(q)}&per_page=100")
    val items = (j as? Json.Obj)?.arr("items") ?: emptyList()
    return items.mapNotNull { (it as? Json.Obj)?.str("path") }.distinct()
}

data class TreeEntry(val path: String, val type: String, val sha: String, val size: Long)

data class TreeResult(val entries: List<TreeEntry>, val truncated: Boolean)

/**
 * GET /repos/{o}/{r}/git/trees/{treeSha}。recursive=true 时递归整树；
 * 服务端条目过多会 truncated=true，此时 entries 不完整，调用方须提示用户。
 */
fun GithubApi.gitTree(owner: String, name: String, treeSha: String, recursive: Boolean): TreeResult {
    val q = if (recursive) "?recursive=1" else ""
    val (j, _) = getJson("${browseRepoPath(owner, name)}/git/trees/${enc(treeSha)}$q")
    val o = j as? Json.Obj ?: return TreeResult(emptyList(), false)
    val entries = o.arr("tree").mapNotNull { item ->
        val e = item as? Json.Obj ?: return@mapNotNull null
        TreeEntry(
            path = e.str("path") ?: "",
            type = e.str("type") ?: "",
            sha = e.str("sha") ?: "",
            size = e.long("size") ?: 0,
        )
    }
    return TreeResult(entries, o.bool("truncated") ?: false)
}

// ---- 模板生成 ----

/**
 * POST /repos/{templateOwner}/{templateRepo}/generate，由模板仓库生成新仓库。
 * 新仓库建在当前登录用户下；模板须开启 is_template。
 */
fun GithubApi.createFromTemplate(
    templateOwner: String, templateRepo: String,
    name: String, description: String?, private: Boolean,
): Repo {
    val j = postJson(
        "${browseRepoPath(templateOwner, templateRepo)}/generate",
        Json.objOf(
            "name" to name,
            "description" to description?.takeIf { it.isNotBlank() },
            "private" to private,
        ),
    )
    return Parse.repo(j as Json.Obj)
}

// ---- 安全告警 / 开关 ----

private fun GithubApi.alertList(url: String): List<Json.Obj> {
    val (j, _) = getJson(url)
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

/**
 * GET /repos/{o}/{r}/dependabot/alerts。state: open/fixed/dismissed/auto_dismissed，
 * null 不过滤。需仓库开启 Dependabot alerts 且令牌有相应权限，否则 403/404。
 */
fun GithubApi.dependabotAlerts(owner: String, name: String, state: String? = "open"): List<Json.Obj> {
    val q = if (state.isNullOrBlank()) "" else "&state=${enc(state)}"
    return alertList("${browseRepoPath(owner, name)}/dependabot/alerts?per_page=100$q")
}

/** GET /repos/{o}/{r}/code-scanning/alerts（state 默认 open）。 */
fun GithubApi.codeScanningAlerts(owner: String, name: String, state: String? = "open"): List<Json.Obj> {
    val q = if (state.isNullOrBlank()) "" else "&state=${enc(state)}"
    return alertList("${browseRepoPath(owner, name)}/code-scanning/alerts?per_page=100$q")
}

/** GET /repos/{o}/{r}/secret-scanning/alerts（state 默认 open）。 */
fun GithubApi.secretScanningAlerts(owner: String, name: String, state: String? = "open"): List<Json.Obj> {
    val q = if (state.isNullOrBlank()) "" else "&state=${enc(state)}"
    return alertList("${browseRepoPath(owner, name)}/secret-scanning/alerts?per_page=100$q")
}

/**
 * GET /repos/{o}/{r}/vulnerability-alerts：启用回 204、未启用回 404。
 * 空 body 不能走 getJson，用 requestRaw 只看状态码。
 */
fun GithubApi.vulnerabilityAlertsEnabled(owner: String, name: String): Boolean {
    return try {
        requestRaw("GET", "${browseRepoPath(owner, name)}/vulnerability-alerts")
        true
    } catch (e: ApiException) {
        if (e.status == 404) false else throw e
    }
}

/** PUT/DELETE /repos/{o}/{r}/vulnerability-alerts。 */
fun GithubApi.setVulnerabilityAlerts(owner: String, name: String, enabled: Boolean) {
    val url = "${browseRepoPath(owner, name)}/vulnerability-alerts"
    if (enabled) putJson(url, null) else deleteJson(url)
}

/** GET /repos/{o}/{r}/automated-security-fixes，回 {enabled, paused}；404 -> null。 */
fun GithubApi.automatedSecurityFixes(owner: String, name: String): Json.Obj? {
    return try {
        val (j, _) = getJson("${browseRepoPath(owner, name)}/automated-security-fixes")
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }
}

/** PUT/DELETE /repos/{o}/{r}/automated-security-fixes。 */
fun GithubApi.setAutomatedSecurityFixes(owner: String, name: String, enabled: Boolean) {
    val url = "${browseRepoPath(owner, name)}/automated-security-fixes"
    if (enabled) putJson(url, null) else deleteJson(url)
}

// ---- 规则集（只列表/详情/删除）----

/** GET /repos/{o}/{r}/rulesets。 */
fun GithubApi.rulesets(owner: String, name: String): List<Json.Obj> =
    alertList("${browseRepoPath(owner, name)}/rulesets?per_page=100")

/** GET /repos/{o}/{r}/rulesets/{id}，原始对象供详情查看。 */
fun GithubApi.ruleset(owner: String, name: String, rulesetId: Long): Json.Obj {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/rulesets/$rulesetId")
    return j as Json.Obj
}

/** DELETE /repos/{o}/{r}/rulesets/{id}，不可逆。 */
fun GithubApi.deleteRuleset(owner: String, name: String, rulesetId: Long) {
    deleteJson("${browseRepoPath(owner, name)}/rulesets/$rulesetId")
}

// ---- 互动限制 ----

/**
 * GET /repos/{o}/{r}/interaction-limits。无限制时服务端回空对象 {} -> null；
 * 有限制回 {limit, expires_at}。
 */
fun GithubApi.interactionLimit(owner: String, name: String): Json.Obj? {
    val (j, _) = getJson("${browseRepoPath(owner, name)}/interaction-limits")
    val o = j as? Json.Obj ?: return null
    return if (o.map.isEmpty()) null else o
}

/**
 * PUT /repos/{o}/{r}/interaction-limits。
 * limit: existing_users / contributors_only / collaborators_only；
 * expiry: one_day / three_days / one_week / one_month / six_months。
 */
fun GithubApi.setInteractionLimit(owner: String, name: String, limit: String, expiry: String) {
    putJson(
        "${browseRepoPath(owner, name)}/interaction-limits",
        Json.objOf("limit" to limit, "expiry" to expiry),
    )
}

/** DELETE /repos/{o}/{r}/interaction-limits，解除互动限制。 */
fun GithubApi.removeInteractionLimit(owner: String, name: String) {
    deleteJson("${browseRepoPath(owner, name)}/interaction-limits")
}
