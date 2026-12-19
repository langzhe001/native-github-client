package com.prism.githubclient.net

import com.prism.githubclient.core.HttpPolicy
import com.prism.githubclient.core.Redact
import com.prism.githubclient.core.Whitelist
import java.io.IOException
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
) {
    private val gate = Semaphore(4)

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
        gate.acquire()
        try {
            var attempt = 0
            while (true) {
                val resp = executeOnce(method, url, body, contentType, accept, extraHeaders, downloadContext, maxBodyBytes)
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

    private fun executeOnce(
        method: String, startUrl: String, body: ByteArray?, contentType: String?,
        accept: String, extraHeaders: Map<String, String>, downloadContext: Boolean, maxBodyBytes: Int,
    ): HttpResponse {
        var url = startUrl
        var ctx = downloadContext
        var hops = 0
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
                // Token 只附官方 API 域；下载例外与图片域永不带
                if (check.verdict == Whitelist.Verdict.OFFICIAL && Whitelist.mayAttachToken(url)) {
                    tokenProvider()?.let { setRequestProperty("Authorization", "Bearer $it") }
                }
                for ((k, v) in extraHeaders) setRequestProperty(k, v)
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
}
