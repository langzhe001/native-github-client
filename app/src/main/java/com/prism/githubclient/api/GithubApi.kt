package com.prism.githubclient.api

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Redact
import com.prism.githubclient.net.ApiException
import com.prism.githubclient.net.GithubHttp
import java.net.URLEncoder

/**
 * API 层（1a 子集）：按清单分域组织，只实现冻结子集，长尾见 docs/backlog.md。
 * 服务端返回 URL 不直接跟随：能自拼路径一律自拼。
 */
class GithubApi(internal val http: GithubHttp) {

    internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    internal fun encPath(path: String): String = path.split('/').joinToString("/") { enc(it) }

    internal fun getJson(url: String): Pair<Json, Map<String, String>> {
        val resp = http.request("GET", url)
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return Json.parse(resp.bodyText()) to resp.headers
    }

    internal fun ensureOk(status: Int, body: String, headers: Map<String, String>) {
        if (status in 200..299) return
        val msg = runCatching { (Json.parse(body) as? Json.Obj)?.str("message") }.getOrNull()
        throw ApiException(
            status,
            Redact.text(msg ?: "请求失败 HTTP $status"),
            rateLimited = HttpPolicy.isRateLimited(status, headers),
        )
    }

    internal fun postJson(url: String, payload: Json.Obj): Json {
        val resp = http.request(
            "POST", url,
            body = payload.render().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }

    internal fun patchJson(url: String, payload: Json.Obj): Json {
        val resp = http.request(
            "PATCH", url,
            body = payload.render().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }

    // ---- 用户 ----
    fun me(): User {
        val (j, _) = getJson("https://api.github.com/user")
        return Parse.user(j as Json.Obj)
    }

    // ---- 仓库 ----
    data class Page<T>(val items: List<T>, val nextUrl: String?)

    fun myRepos(page: Int = 1): Page<Repo> {
        val (j, headers) = getJson(
            "https://api.github.com/user/repos?per_page=50&page=$page&sort=updated&affiliation=owner,collaborator,organization_member"
        )
        val items = (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) } ?: emptyList()
        return Page(items, HttpPolicy.nextPageUrl(headers.entries.firstOrNull { it.key.equals("link", true) }?.value))
    }

    fun repo(owner: String, name: String): Repo {
        val (j, _) = getJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}")
        return Parse.repo(j as Json.Obj)
    }

    fun searchRepos(query: String, page: Int = 1): Page<Repo> {
        val (j, headers) = getJson(
            "https://api.github.com/search/repositories?q=${enc(query)}&per_page=30&page=$page"
        )
        val items = (j as? Json.Obj)?.arr("items")?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) } ?: emptyList()
        return Page(items, HttpPolicy.nextPageUrl(headers.entries.firstOrNull { it.key.equals("link", true) }?.value))
    }

    // ---- 内容 ----
    fun contents(owner: String, name: String, path: String, ref: String?): List<ContentItem> {
        val refQ = if (ref.isNullOrBlank()) "" else "?ref=${enc(ref)}"
        val url = "https://api.github.com/repos/${enc(owner)}/${enc(name)}/contents/${encPath(path)}$refQ"
        val (j, _) = getJson(url)
        return when (j) {
            is Json.Arr -> j.items.mapNotNull { (it as? Json.Obj)?.let(Parse::content) }
                .sortedWith(compareBy({ it.type != "dir" }, { it.name.lowercase() }))
            is Json.Obj -> listOf(Parse.content(j))
            else -> emptyList()
        }
    }

    /** 文件文本：走 contents API base64（私有仓同样可用），上限 1MB 文本。 */
    fun fileText(owner: String, name: String, path: String, ref: String?): String {
        val refQ = if (ref.isNullOrBlank()) "" else "?ref=${enc(ref)}"
        val url = "https://api.github.com/repos/${enc(owner)}/${enc(name)}/contents/${encPath(path)}$refQ"
        val (j, _) = getJson(url)
        val o = j as? Json.Obj ?: throw ApiException(0, "不是文件")
        val size = o.long("size") ?: 0
        if (size > 1024 * 1024) throw ApiException(0, "文件过大（${size / 1024}KB），应用内不预览")
        val b64 = (o.str("content") ?: "").replace("\n", "")
        val bytes = java.util.Base64.getMimeDecoder().decode(b64)
        return bytes.toString(Charsets.UTF_8)
    }

    fun readme(owner: String, name: String): String? {
        return try {
            val (j, _) = getJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/readme")
            val o = j as? Json.Obj ?: return null
            val b64 = (o.str("content") ?: "").replace("\n", "")
            java.util.Base64.getMimeDecoder().decode(b64).toString(Charsets.UTF_8)
        } catch (e: ApiException) {
            if (e.status == 404) null else throw e
        }
    }

    // ---- Issue / PR（一期：列表/详情/评论/关闭重开）----
    fun issues(owner: String, name: String, state: String = "open", page: Int = 1): List<Issue> {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/issues?state=$state&per_page=50&page=$page"
        )
        return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::issue) } ?: emptyList()
    }

    fun issue(owner: String, name: String, number: Long): Issue {
        val (j, _) = getJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/issues/$number")
        return Parse.issue(j as Json.Obj)
    }

    fun issueComments(owner: String, name: String, number: Long): List<Comment> {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/issues/$number/comments?per_page=100"
        )
        return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::comment) } ?: emptyList()
    }

    fun addComment(owner: String, name: String, number: Long, body: String): Comment {
        val j = postJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/issues/$number/comments",
            Json.objOf("body" to body),
        )
        return Parse.comment(j as Json.Obj)
    }

    fun setIssueState(owner: String, name: String, number: Long, open: Boolean): Issue {
        val j = patchJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/issues/$number",
            Json.objOf("state" to if (open) "open" else "closed"),
        )
        return Parse.issue(j as Json.Obj)
    }

    // ---- Actions / Releases 只读 ----
    fun workflowRuns(owner: String, name: String): List<WorkflowRun> {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/runs?per_page=30"
        )
        return (j as? Json.Obj)?.arr("workflow_runs")
            ?.mapNotNull { (it as? Json.Obj)?.let(Parse::run) } ?: emptyList()
    }

    fun releases(owner: String, name: String): List<Release> {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/releases?per_page=30"
        )
        return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::release) } ?: emptyList()
    }

    internal fun putJson(url: String, payload: Json.Obj?): Json {
        val resp = http.request("PUT", url, body = payload?.render()?.toByteArray(Charsets.UTF_8), contentType = "application/json")
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }
    internal fun deleteJson(url: String, payload: Json.Obj? = null): Json {
        val resp = http.request("DELETE", url, body = payload?.render()?.toByteArray(Charsets.UTF_8), contentType = "application/json")
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }
    internal fun requestRaw(method: String, url: String, body: ByteArray? = null, contentType: String? = null, accept: String = "application/vnd.github+json", maxBodyBytes: Int = 64*1024*1024): com.prism.githubclient.net.HttpResponse {
        val resp = http.request(method, url, body = body, contentType = contentType, accept = accept, maxBodyBytes = maxBodyBytes)
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        return resp
    }
}
