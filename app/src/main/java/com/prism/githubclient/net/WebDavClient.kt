package com.prism.githubclient.net

import com.prism.githubclient.vault.VaultLogic
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * WebDAV 客户端（零依赖，HttpURLConnection）：只连用户填写的
 * https WebDAV 主机（地址校验见 VaultLogic.validateWebDavUrl，
 * http 一律拒绝），凭据 Basic 认证只发往该主机。
 * - 不跟随重定向：3xx 直接报错，防凭据被带往其他主机；
 * - 不记录任何日志，异常信息只含方法/状态码，不含凭据与响应体；
 * - 响应体有大小上限，防恶意/异常服务端撑爆内存。
 * 所有方法阻塞调用，调用方须在后台线程执行。
 */
class WebDavClient(
    baseUrl: String,
    username: String,
    password: String,
) {
    private val endpoint = VaultLogic.validateWebDavUrl(baseUrl)
    private val authHeader = VaultLogic.basicAuthHeader(username, password)

    class WebDavException(val status: Int, message: String) : IOException(message)

    data class Response(val status: Int, val body: ByteArray)

    private fun request(
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        maxBodyBytes: Int = MAX_BODY_BYTES,
    ): Response {
        // 出站只许用户 WebDAV 主机：URL 必须以规范化集合地址为前缀
        require(url.startsWith(endpoint.baseUrl)) { "WebDAV URL 越界" }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            setRequestProperty("Authorization", authHeader)
            setRequestProperty("User-Agent", "prism-github-client")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
            for ((k, v) in extraHeaders) setRequestProperty(k, v)
            if (body != null) {
                doOutput = true
                setFixedLengthStreamingMode(body.size)
            }
        }
        try {
            if (body != null) {
                conn.outputStream.use { it.write(body) }
            }
            val status = conn.responseCode
            if (status in 300..399) {
                throw WebDavException(
                    status,
                    "WebDAV 服务端返回重定向（HTTP $status），已拒绝跟随" +
                        "（防凭据外带）；请填写最终 https 地址",
                )
            }
            val stream: InputStream? = if (status in 200..299) {
                conn.inputStream
            } else {
                conn.errorStream
            }
            val bytes = stream?.use { readCapped(it, maxBodyBytes) }
                ?: ByteArray(0)
            return Response(status, bytes)
        } finally {
            conn.disconnect()
        }
    }

    private fun readCapped(input: InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            require(out.size() + n <= maxBytes) { "WebDAV 响应过大" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun expectOk(resp: Response, method: String, vararg ok: Int) {
        if (resp.status !in ok) {
            throw WebDavException(
                resp.status,
                "WebDAV $method 失败（HTTP ${resp.status}）" +
                    when (resp.status) {
                        401, 403 -> "：账号或密码不正确，或无权限"
                        404 -> "：路径不存在，请确认地址"
                        507 -> "：服务端存储空间不足"
                        else -> ""
                    },
            )
        }
    }

    /** 上传文件（PUT，覆盖同名）。 */
    fun put(fileName: String, bytes: ByteArray, contentType: String = "application/octet-stream") {
        val resp = request(
            "PUT", VaultLogic.fileUrl(endpoint, fileName),
            body = bytes, contentType = contentType,
        )
        expectOk(resp, "PUT", 200, 201, 204)
    }

    /** 下载文件（GET）；不存在返回 null。 */
    fun get(fileName: String, maxBodyBytes: Int = MAX_BODY_BYTES): ByteArray? {
        val resp = request(
            "GET", VaultLogic.fileUrl(endpoint, fileName),
            maxBodyBytes = maxBodyBytes,
        )
        if (resp.status == 404) return null
        expectOk(resp, "GET", 200)
        return resp.body
    }

    /** 列集合内文件名（PROPFIND Depth:1）。 */
    fun listNames(): List<String> {
        val body = """<?xml version="1.0" encoding="utf-8"?>""" +
            """<propfind xmlns="DAV:"><prop><displayname/></prop></propfind>"""
        val resp = request(
            "PROPFIND", endpoint.baseUrl,
            body = body.toByteArray(Charsets.UTF_8),
            contentType = "application/xml; charset=utf-8",
            extraHeaders = mapOf("Depth" to "1"),
        )
        expectOk(resp, "PROPFIND", 200, 207)
        return VaultLogic.parsePropfindNames(resp.body.toString(Charsets.UTF_8))
    }

    /** 删除文件（DELETE）；已不存在视为成功（幂等清理）。 */
    fun delete(fileName: String) {
        val resp = request("DELETE", VaultLogic.fileUrl(endpoint, fileName))
        expectOk(resp, "DELETE", 200, 202, 204, 404)
    }

    /** 探活：PROPFIND 集合本身，凭据/地址错误在此暴露。 */
    fun testConnection() {
        listNames()
    }

    companion object {
        const val MAX_BODY_BYTES = 24 * 1024 * 1024
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 60_000
    }
}
