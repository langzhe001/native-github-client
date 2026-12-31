package com.prism.githubclient.api

import com.prism.githubclient.core.CacheEntry
import com.prism.githubclient.core.GqlRateLimit
import com.prism.githubclient.core.GraphQL
import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.PageCache
import com.prism.githubclient.core.Redact
import com.prism.githubclient.net.ApiException
import com.prism.githubclient.net.GithubHttp
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

/** 缓存遍无数据时抛出，UI 层据此跳过缓存渲染直接走网络遍。 */
class CacheMissException(val url: String) : Exception("cache miss")

/**
 * API 层（1a 子集）：按清单分域组织，只实现冻结子集，长尾见 docs/backlog.md。
 * 服务端返回 URL 不直接跟随：能自拼路径一律自拼。
 */
class GithubApi(internal val http: GithubHttp) {

    /** 页面缓存（登录后由 MainActivity 按账号注入；null 时行为与旧版一致）。 */
    @Volatile var cache: PageCache? = null

    enum class FetchMode { NORMAL, CACHE_ONLY, NETWORK }

    // SWR 双遍渲染的模式开关（按线程隔离，async 两遍在同一线程顺序执行）
    private val modeLocal = ThreadLocal.withInitial { FetchMode.NORMAL }
    var fetchMode: FetchMode
        get() = modeLocal.get()
        set(v) = modeLocal.set(v)

    // 本遍命中的最旧缓存时间戳（UI 显示「缓存·x分钟前」）；Long.MAX_VALUE=未命中
    private val oldestStampLocal = ThreadLocal.withInitial { Long.MAX_VALUE }
    fun resetCacheStamp() = oldestStampLocal.set(Long.MAX_VALUE)
    fun oldestCacheStamp(): Long? = oldestStampLocal.get().takeIf { it != Long.MAX_VALUE }

    // 网络遍数据是否与缓存不同（无变化则 UI 跳过重绘，防表单重置/闪烁）
    private val changedLocal = ThreadLocal.withInitial { false }
    fun resetChanged() = changedLocal.set(false)
    fun dataChanged(): Boolean = changedLocal.get()

    /** 并行子线程结果合并回父线程（时间戳取最旧、变化标记取或）。 */
    fun mergeStamp(ts: Long?) { if (ts != null) noteStamp(ts) }
    fun markDataChanged() = changedLocal.set(true)

    // 同 URL 并发请求合并（预取与页面撞车时只发一次）
    private val inFlight = ConcurrentHashMap<String, Any>()

    internal fun enc(s: String): String {
        // "." / ".." 段必须编码点号，否则拼进路径会被客户端/服务端规范化
        // 成路径穿越，跳到别的 API 端点（owner/repo 来自链接或输入时可达）。
        if (s == "." || s == "..") return s.replace(".", "%2E")
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }

    internal fun encPath(path: String): String = path.split('/').joinToString("/") { enc(it) }

    private fun noteStamp(ts: Long) {
        if (ts < oldestStampLocal.get()) oldestStampLocal.set(ts)
    }

    internal fun getJson(url: String): Pair<Json, Map<String, String>> {
        val c = cache
        if (c == null) {
            val resp = http.request("GET", url)
            ensureOk(resp.status, resp.bodyText(), resp.headers)
            return Json.parse(resp.bodyText()) to resp.headers
        }
        if (fetchMode == FetchMode.CACHE_ONLY) {
            val e = c.get(url) ?: throw CacheMissException(url)
            noteStamp(e.storedAtMs)
            return Json.parse(e.body) to headersOf(e)
        }
        // NETWORK / NORMAL：带 ETag 条件请求，304 沿用缓存（不占限额）
        val lock = inFlight.computeIfAbsent(url) { Any() }
        synchronized(lock) {
            val cached = c.get(url)
            // 刚被并发请求刷新过（2 秒内）直接用缓存，避免重复请求
            if (cached != null && System.currentTimeMillis() - cached.storedAtMs < 2_000 &&
                fetchMode == FetchMode.NORMAL
            ) {
                noteStamp(cached.storedAtMs)
                return Json.parse(cached.body) to headersOf(cached)
            }
            val extra = cached?.etag?.let { mapOf("If-None-Match" to it) } ?: emptyMap()
            val resp = http.request("GET", url, extraHeaders = extra)
            if (resp.status == 304 && cached != null) {
                c.touch(url)
                noteStamp(cached.storedAtMs)
                return Json.parse(cached.body) to headersOf(cached)
            }
            ensureOk(resp.status, resp.bodyText(), resp.headers)
            val body = resp.bodyText()
            if (cached == null || cached.body != body) changedLocal.set(true)
            c.put(
                CacheEntry(
                    url = url,
                    etag = resp.header("etag"),
                    link = resp.header("link"),
                    body = body,
                    storedAtMs = System.currentTimeMillis(),
                )
            )
            return Json.parse(body) to resp.headers
        }
    }

    private fun headersOf(e: CacheEntry): Map<String, String> =
        e.link?.let { mapOf("link" to it) } ?: emptyMap()

    /**
     * 写操作代次（v0.25.0）：每次写成功 +1。导航层据此判定保留页是否
     * 已过期——期间写过就重建页面看新数据，没写过原样复用不闪烁。
     */
    @Volatile var writeGeneration: Long = 0L
        private set

    /** 写操作成功后失效相关页面缓存。 */
    internal fun invalidateAfterWrite(url: String) {
        writeGeneration++
        cache?.invalidatePrefixes(PageCache.invalidatePrefixesFor(url))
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

    /** 缓存遍禁止写：抛 CacheMiss 让 UI 跳过缓存渲染，写只在网络遍执行一次。 */
    private fun guardWrite(url: String) {
        if (fetchMode == FetchMode.CACHE_ONLY) throw CacheMissException(url)
    }

    internal fun postJson(url: String, payload: Json.Obj): Json {
        guardWrite(url)
        val resp = http.request(
            "POST", url,
            body = payload.render().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        invalidateAfterWrite(url)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }

    internal fun patchJson(url: String, payload: Json.Obj): Json {
        guardWrite(url)
        val resp = http.request(
            "PATCH", url,
            body = payload.render().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        invalidateAfterWrite(url)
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

    /** 文件原始字节（图片预览）：contents raw 形态，上限 8MB，超限抛错走下载管理。 */
    fun fileBytes(owner: String, name: String, path: String, ref: String?): ByteArray {
        val refQ = if (ref.isNullOrBlank()) "" else "?ref=${enc(ref)}"
        val url = "https://api.github.com/repos/${enc(owner)}/${enc(name)}/contents/${encPath(path)}$refQ"
        val resp = http.request(
            "GET", url,
            accept = "application/vnd.github.raw+json",
            maxBodyBytes = 8 * 1024 * 1024,
        )
        if (resp.status !in 200..299) {
            throw com.prism.githubclient.net.ApiException(resp.status, "读取文件失败（${resp.status}）")
        }
        return resp.body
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
        guardWrite(url)
        val resp = http.request("PUT", url, body = payload?.render()?.toByteArray(Charsets.UTF_8), contentType = "application/json")
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        invalidateAfterWrite(url)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }
    internal fun deleteJson(url: String, payload: Json.Obj? = null): Json {
        guardWrite(url)
        val resp = http.request("DELETE", url, body = payload?.render()?.toByteArray(Charsets.UTF_8), contentType = "application/json")
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        invalidateAfterWrite(url)
        return if (resp.body.isEmpty()) Json.Null else Json.parse(resp.bodyText())
    }
    internal fun requestRaw(method: String, url: String, body: ByteArray? = null, contentType: String? = null, accept: String = "application/vnd.github+json", maxBodyBytes: Int = 64*1024*1024): com.prism.githubclient.net.HttpResponse {
        if (method.uppercase() != "GET" && method.uppercase() != "HEAD") guardWrite(url)
        // 缓存遍/主线程回放不发原始请求（未缓存），抛 CacheMiss 由 UI 兜底
        if (fetchMode == FetchMode.CACHE_ONLY) throw CacheMissException(url)
        val resp = http.request(method, url, body = body, contentType = contentType, accept = accept, maxBodyBytes = maxBodyBytes)
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        if (method.uppercase() != "GET" && method.uppercase() != "HEAD") invalidateAfterWrite(url)
        return resp
    }

    // ---- GraphQL（公开 schema，POST /graphql）----
    /** 最近一次 GraphQL 点数信息（查询带 rateLimit 时更新）。 */
    @Volatile var lastGqlRateLimit: GqlRateLimit? = null
        private set

    /**
     * GraphQL 查询/mutation 统一入口，返回 data 对象。
     * 查询走页面缓存（键为查询+变量哈希，SWR 双遍与 REST 一致）；
     * mutation 缓存遍禁止执行，成功后失效全部 GraphQL 查询缓存。
     * 外连只 api.github.com，Token 附着与白名单由 GithubHttp 执行。
     */
    internal fun graphql(query: String, variables: Json.Obj? = null): Json.Obj {
        if (GraphQL.isMutation(query)) {
            guardWrite(GraphQL.ENDPOINT)
            val resp = http.request(
                "POST", GraphQL.ENDPOINT,
                body = GraphQL.payload(query, variables).render().toByteArray(Charsets.UTF_8),
                contentType = "application/json",
            )
            ensureOk(resp.status, resp.bodyText(), resp.headers)
            val data = GraphQL.parseData(resp.bodyText())
            GraphQL.rateLimitOf(data)?.let { lastGqlRateLimit = it }
            cache?.invalidatePrefixes(listOf("gql://"))
            return data
        }
        val key = GraphQL.cacheKey(query, variables)
        val c = cache
        if (c != null && fetchMode == FetchMode.CACHE_ONLY) {
            val e = c.get(key) ?: throw CacheMissException(key)
            noteStamp(e.storedAtMs)
            return GraphQL.parseData(e.body)
        }
        if (c != null && fetchMode == FetchMode.NORMAL) {
            // 刚被并发/预取刷新过（2 秒内）直接用缓存，避免重复扣点数
            c.get(key)?.takeIf { System.currentTimeMillis() - it.storedAtMs < 2_000 }?.let {
                noteStamp(it.storedAtMs)
                return GraphQL.parseData(it.body)
            }
        }
        val resp = http.request(
            "POST", GraphQL.ENDPOINT,
            body = GraphQL.payload(query, variables).render().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        ensureOk(resp.status, resp.bodyText(), resp.headers)
        val body = resp.bodyText()
        val data = GraphQL.parseData(body)
        GraphQL.rateLimitOf(data)?.let { lastGqlRateLimit = it }
        if (c != null) {
            val cached = c.get(key)
            if (cached == null || cached.body != body) changedLocal.set(true)
            c.put(CacheEntry(key, null, null, body, System.currentTimeMillis()))
        }
        return data
    }
}
