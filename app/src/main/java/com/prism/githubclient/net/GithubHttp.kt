package com.prism.githubclient.net

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Redact
import com.prism.githubclient.core.Whitelist
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Semaphore

data class HttpResponse(
    val status: Int,
    val headers: Map<String, String>,
    val body: ByteArray,
    val finalUrl: String,
) {
    fun bodyText(): String = body.toString(Charsets.UTF_8)
    fun header(name: String): String? =
        headers.entries.firstOrNull { it.key.equals(name, true) }?.value
}

class BlockedHostException(val host: String?, reason: String) :
    IOException("外连被白名单拒绝: ${host ?: "?"}（$reason）")

class ApiException(val status: Int, message: String, val rateLimited: Boolean = false) :
    IOException(message)

/**
 * 统一网络层单入口：白名单校验、Token 只附官方 API 域、手动逐跳重定向
 * （只 GET/HEAD、跨 host 剥离 Authorization、降级拒、跳数≤5）、
 * 全局并发上限、GET 限流退避、非幂等不自动重试、日志脱敏。
 */
open class GithubHttp(
    private val tokenProvider: () -> String?,
    private val log: (String) -> Unit = {},
    /**
     * 令牌续期钩子（v0.20.1）：(force, usedToken) -> 是否已换新。
     * 请求前 force=false 主动续（临近过期），遇 401 force=true 强制续后重试一次。
     * 只对 api.github.com 触发；刷新请求本身不走带钩子的实例，防递归。
     */
    private val authRefresher: ((Boolean, String?) -> Boolean)? = null,
) {
    @Volatile private var lastUsedToken: String? = null

    private fun provideToken(): String? {
        val t = tokenProvider()
        lastUsedToken = t
        return t
    }

    private fun isApiHost(url: String): Boolean =
        Whitelist.check(url).host == "api.github.com"

    /**
     * 令牌只附首跳 host：重定向跨 host（api -> codeload/raw/下载域等）
     * 一律剥离，落点靠签名 URL 本身授权，不把 Token 带到第二跳。
     */
    private fun mayAttachTokenHere(url: String, startHost: String?): Boolean =
        Whitelist.mayAttachToken(url) && Whitelist.check(url).host == startHost

    /** extraHeaders 里的敏感头只许首跳同 host 发送，重定向后剥离防泄漏。 */
    private fun isSensitiveHeader(name: String): Boolean =
        name.equals("Authorization", true) || name.equals("Cookie", true) ||
            name.equals("Proxy-Authorization", true)
    private val gate = Semaphore(4)
    // 下载单独限流：长下载不占 API 并发额度
    private val downloadGate = Semaphore(2)

    open fun request(
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String? = null,
        accept: String = "application/vnd.github+json",
        extraHeaders: Map<String, String> = emptyMap(),
        downloadContext: Boolean = false,
        maxBodyBytes: Int = 8 * 1024 * 1024,
    ): HttpResponse {
        // 临近过期主动续期（失败不拦请求，401 时还会强制续一次）
        if (authRefresher != null && isApiHost(url)) {
            runCatching { authRefresher?.invoke(false, null) }
        }
        gate.acquire()
        try {
            var attempt = 0
            var authRetried = false
            while (true) {
                val resp = executeOnce(method, url, body, contentType, accept, extraHeaders, downloadContext, maxBodyBytes)
                if (resp.status == 401 && !authRetried && authRefresher != null && isApiHost(url)) {
                    authRetried = true
                    val refreshed = runCatching {
                        authRefresher?.invoke(true, lastUsedToken)
                    }.getOrDefault(false) ?: false
                    if (refreshed) {
                        log("401 已自动续期，重试一次 ${Redact.url(url)}")
                        continue
                    }
                }
                val delay = HttpPolicy.retryDelayMs(
                    method, resp.status, resp.headers, attempt, System.currentTimeMillis() / 1000
                )
                if (delay == null) return resp
                attempt++
                log("限流退避 ${delay}ms ${Redact.url(url)}")
                Thread.sleep(delay)
            }
        } finally {
            gate.release()
        }
    }

    internal open fun executeOnce(
        method: String, startUrl: String, body: ByteArray?, contentType: String?,
        accept: String, extraHeaders: Map<String, String>, downloadContext: Boolean, maxBodyBytes: Int,
    ): HttpResponse {
        var url = startUrl
        var ctx = downloadContext
        var hops = 0
        val startHost = Whitelist.check(startUrl, downloadContext).host
        while (true) {
            val check = Whitelist.check(url, ctx)
            if (check.verdict == Whitelist.Verdict.REJECT) {
                throw BlockedHostException(check.host, check.reason)
            }
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("Accept", accept)
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "PrismGitHubClient/0.1.0")
                // Token 只附首跳官方 API 域；下载例外、图片域、跨 host 重定向永不带
                if (check.verdict == Whitelist.Verdict.OFFICIAL &&
                    mayAttachTokenHere(url, startHost)
                ) {
                    provideToken()?.let { setRequestProperty("Authorization", "Bearer $it") }
                }
                for ((k, v) in extraHeaders) {
                    if (isSensitiveHeader(k) &&
                        !(hops == 0 && check.host == startHost &&
                            check.verdict == Whitelist.Verdict.OFFICIAL)
                    ) continue
                    setRequestProperty(k, v)
                }
                if (body != null) {
                    doOutput = true
                    if (contentType != null) setRequestProperty("Content-Type", contentType)
                    setRequestProperty("Content-Length", body.size.toString())
                }
            }
            try {
                if (body != null) conn.outputStream.use { it.write(body) }
                val status = conn.responseCode
                val headers = mutableMapOf<String, String>()
                for ((k, v) in conn.headerFields) {
                    if (k != null && v.isNotEmpty()) headers[k] = v.joinToString(", ")
                }
                if (status in 301..308 && status != 304) {
                    val location = headers.entries.firstOrNull { it.key.equals("location", true) }?.value
                    if (location != null) {
                        if (method != "GET" && method != "HEAD") {
                            throw IOException("非 GET/HEAD 请求不跟随重定向 ($status)")
                        }
                        if (++hops > 5) throw IOException("重定向跳数超限")
                        val next = URL(URL(url), location).toString()
                        if (!next.startsWith("https://")) throw IOException("重定向降级拒绝")
                        // 只有从 api.github.com 跳出才开启下载窄例外上下文
                        ctx = ctx || Whitelist.check(url).host == "api.github.com"
                        val nextCheck = Whitelist.check(next, ctx)
                        if (nextCheck.verdict == Whitelist.Verdict.REJECT) {
                            throw BlockedHostException(nextCheck.host, "重定向落点不在白名单")
                        }
                        log("重定向 $status -> ${Redact.url(next)}")
                        url = next
                        continue
                    }
                }
                val stream = if (status >= 400) conn.errorStream else conn.inputStream
                val bytes = stream?.use { input ->
                    val buf = ByteArray(8192)
                    val out = java.io.ByteArrayOutputStream()
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        if (out.size() > maxBodyBytes) throw IOException("响应过大，拒绝")
                    }
                    out.toByteArray()
                } ?: ByteArray(0)
                log("$method ${Redact.url(url)} -> $status")
                return HttpResponse(status, headers, bytes, url)
            } finally {
                conn.disconnect()
            }
        }
    }

    /** 流式下载句柄：调用方必须 close（释放连接与下载并发额度）。 */
    class DownloadStream(
        val status: Int,
        val headers: Map<String, String>,
        val input: InputStream,
        private val conn: HttpURLConnection,
        private val onClose: () -> Unit,
    ) : Closeable {
        @Volatile private var closed = false
        fun header(name: String): String? =
            headers.entries.firstOrNull { it.key.equals(name, true) }?.value

        override fun close() {
            if (closed) return
            closed = true
            runCatching { input.close() }
            conn.disconnect()
            onClose()
        }
    }

    /**
     * 流式下载（下载中心专用）：逐跳重定向与白名单纪律同 request，
     * Token 只附官方 API 域，跨 host 自动剥离；rangeStart>0 时带 Range 头
     * （每跳重发，落点服务器决定 206/200/416，判定在 DownloadLogic）。
     * 不做限流退避重试：失败由下载管理器标记，用户重试/续传。
     */
    /**
     * 外部浏览器下载专用（v0.38.0）：带鉴权请求官方 API 下载地址，
     * 只取首跳重定向落点（签名链接）就断开，不下载正文。
     * 返回落点 URL；无重定向（200 直出，如仓库文件 raw）返回 null；
     * 落点降级/不在白名单抛错。签名链接不落日志（Redact）。
     */
    fun resolveDownloadRedirect(url: String, accept: String): String? {
        if (authRefresher != null && isApiHost(url)) {
            runCatching { authRefresher?.invoke(false, null) }
        }
        return resolveDownloadRedirectOnce(url, accept, authRetried = false)
    }

    private fun resolveDownloadRedirectOnce(
        url: String, accept: String, authRetried: Boolean,
    ): String? {
        val check = Whitelist.check(url)
        if (check.verdict == Whitelist.Verdict.REJECT) {
            throw BlockedHostException(check.host, check.reason)
        }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("Accept", accept)
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "PrismGitHubClient/0.10.0")
            if (check.verdict == Whitelist.Verdict.OFFICIAL &&
                mayAttachTokenHere(url, check.host)
            ) {
                provideToken()?.let { setRequestProperty("Authorization", "Bearer $it") }
            }
        }
        try {
            val status = conn.responseCode
            if (status in 301..308 && status != 304) {
                val location = conn.getHeaderField("Location")
                    ?: throw IOException("下载重定向缺少落点")
                val next = URL(URL(url), location).toString()
                if (!next.startsWith("https://")) throw IOException("重定向降级拒绝")
                val ctx = Whitelist.check(url).host == "api.github.com"
                val nextCheck = Whitelist.check(next, ctx)
                if (nextCheck.verdict == Whitelist.Verdict.REJECT) {
                    throw BlockedHostException(nextCheck.host, "重定向落点不在白名单")
                }
                log("下载外跳 $status -> ${Redact.url(next)}")
                return next
            }
            if (status == 401 && !authRetried && authRefresher != null && isApiHost(url)) {
                val refreshed = runCatching {
                    authRefresher?.invoke(true, lastUsedToken)
                }.getOrDefault(false) ?: false
                if (refreshed) {
                    conn.disconnect()
                    return resolveDownloadRedirectOnce(url, accept, authRetried = true)
                }
            }
            if (status >= 400) throw ApiException(status, "获取下载链接失败（HTTP $status）")
            log("下载外跳无重定向 $status ${Redact.url(url)}")
            return null
        } finally {
            conn.disconnect()
        }
    }

    fun openDownload(url: String, accept: String, rangeStart: Long = 0): DownloadStream {
        if (authRefresher != null && isApiHost(url)) {
            runCatching { authRefresher?.invoke(false, null) }
        }
        return openDownloadOnce(url, accept, rangeStart, authRetried = false)
    }

    private fun openDownloadOnce(
        url: String, accept: String, rangeStart: Long, authRetried: Boolean,
    ): DownloadStream {
        downloadGate.acquire()
        var handedOff = false // 401 续期重试已交接额度，外层 catch 不再重复释放
        try {
            var current = url
            var ctx = false
            var hops = 0
            val startHost = Whitelist.check(url).host
            while (true) {
                val check = Whitelist.check(current, ctx)
                if (check.verdict == Whitelist.Verdict.REJECT) {
                    throw BlockedHostException(check.host, check.reason)
                }
                val conn = (URL(current).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    setRequestProperty("Accept", accept)
                    setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                    setRequestProperty("User-Agent", "PrismGitHubClient/0.10.0")
                    if (rangeStart > 0) setRequestProperty("Range", "bytes=$rangeStart-")
                    if (check.verdict == Whitelist.Verdict.OFFICIAL &&
                        mayAttachTokenHere(current, startHost)
                    ) {
                        provideToken()?.let { setRequestProperty("Authorization", "Bearer $it") }
                    }
                }
                val status = conn.responseCode
                val headers = mutableMapOf<String, String>()
                for ((k, v) in conn.headerFields) {
                    if (k != null && v.isNotEmpty()) headers[k] = v.joinToString(", ")
                }
                if (status in 301..308 && status != 304) {
                    val location = headers.entries
                        .firstOrNull { it.key.equals("location", true) }?.value
                    if (location != null) {
                        if (++hops > 5) { conn.disconnect(); throw IOException("重定向跳数超限") }
                        val next = URL(URL(current), location).toString()
                        if (!next.startsWith("https://")) {
                            conn.disconnect(); throw IOException("重定向降级拒绝")
                        }
                        ctx = ctx || Whitelist.check(current).host == "api.github.com"
                        val nextCheck = Whitelist.check(next, ctx)
                        if (nextCheck.verdict == Whitelist.Verdict.REJECT) {
                            conn.disconnect()
                            throw BlockedHostException(nextCheck.host, "重定向落点不在白名单")
                        }
                        log("下载重定向 $status -> ${Redact.url(next)}")
                        conn.disconnect()
                        current = next
                        continue
                    }
                }
                if (status == 401 && !authRetried && authRefresher != null && isApiHost(url)) {
                    val refreshed = runCatching {
                        authRefresher?.invoke(true, lastUsedToken)
                    }.getOrDefault(false) ?: false
                    if (refreshed) {
                        conn.disconnect()
                        handedOff = true
                        downloadGate.release()
                        log("下载 401 已自动续期，重试一次 ${Redact.url(url)}")
                        return openDownloadOnce(url, accept, rangeStart, authRetried = true)
                    }
                }
                val stream = (if (status >= 400) conn.errorStream else conn.inputStream)
                    ?: java.io.ByteArrayInputStream(ByteArray(0))
                log("下载 GET ${Redact.url(current)} -> $status")
                return DownloadStream(status, headers, stream, conn) { downloadGate.release() }
            }
        } catch (e: Exception) {
            if (!handedOff) downloadGate.release()
            throw e
        }
    }
}
