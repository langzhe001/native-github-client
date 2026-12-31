package com.prism.githubclient.core

import java.net.URI

/**
 * 外连白名单（硬规格，见 goals files/外连域名白名单.md 与 2026-12-18 裁决）。
 * 默认只放行 GitHub 官方精确 host；下载窄例外只在绑定的重定向上下文内放行。
 */
object Whitelist {

    /** 精确 host 白名单，零通配。avatars0-3 为官方同域分片，逐个列明。 */
    val OFFICIAL_HOSTS: Set<String> = setOf(
        "api.github.com",
        "github.com",
        "uploads.github.com",
        "codeload.github.com",
        "gist.github.com",
        "raw.githubusercontent.com",
        "avatars.githubusercontent.com",
        "avatars0.githubusercontent.com",
        "avatars1.githubusercontent.com",
        "avatars2.githubusercontent.com",
        "avatars3.githubusercontent.com",
        "camo.githubusercontent.com",
        "user-images.githubusercontent.com",
        "private-user-images.githubusercontent.com",
        "repository-images.githubusercontent.com",
        "opengraph-images.githubusercontent.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com",
        "gist.githubusercontent.com",
        "media.githubusercontent.com",
    )

    /**
     * 允许附 Authorization 的 host。下载/图片域永不带 Token；
     * github.com 只走登录/网页跳转，永不附 Token（防旧账号令牌
     * 随设备码/刷新请求发到登录端点）。
     */
    val TOKEN_HOSTS: Set<String> = setOf(
        "api.github.com",
        "uploads.github.com",
        "raw.githubusercontent.com",
        "codeload.github.com",
    )

    private val AZURE_BLOB = Regex("""^productionresultssa\d+\.blob\.core\.windows\.net$""")
    private const val LFS_S3_HOST = "github-cloud.s3.amazonaws.com"

    enum class Verdict { OFFICIAL, DOWNLOAD_EXCEPTION, REJECT }

    data class Check(val verdict: Verdict, val reason: String, val host: String?)

    /**
     * 校验一个待请求 URL。
     * @param downloadContext 非空表示本次请求源于 api.github.com 的 302/官方签名 URL，
     *        此时才考虑下载窄例外（Azure Blob / LFS S3），且永不带 Token。
     */
    fun check(url: String, downloadContext: Boolean = false): Check {
        val uri = try {
            URI(url)
        } catch (e: Exception) {
            return Check(Verdict.REJECT, "URL 无法解析", null)
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) {
            return Check(Verdict.REJECT, "只允许 https", uri.host)
        }
        if (uri.userInfo != null) {
            return Check(Verdict.REJECT, "拒绝带 userinfo 的 URL", uri.host)
        }
        if (uri.port != -1 && uri.port != 443) {
            return Check(Verdict.REJECT, "拒绝非默认端口", uri.host)
        }
        val rawHost = uri.host ?: return Check(Verdict.REJECT, "URL 无 host", null)
        // 拒绝尾随点、百分号编码、非 ASCII（IDN 仿冒）等变形
        if (rawHost.endsWith(".") || rawHost.contains('%') || rawHost.any { it.code > 127 }) {
            return Check(Verdict.REJECT, "host 形式不合法", rawHost)
        }
        val host = rawHost.lowercase()
        if (host in OFFICIAL_HOSTS) return Check(Verdict.OFFICIAL, "官方域名", host)
        if (downloadContext) {
            if (AZURE_BLOB.matches(host) && (uri.path ?: "").startsWith("/actions-results/")) {
                return Check(Verdict.DOWNLOAD_EXCEPTION, "Actions 下载窄例外", host)
            }
            if (host == LFS_S3_HOST) {
                return Check(Verdict.DOWNLOAD_EXCEPTION, "LFS 下载窄例外", host)
            }
        }
        return Check(Verdict.REJECT, "不在官方白名单内", host)
    }

    fun mayAttachToken(url: String): Boolean {
        val c = check(url)
        return c.verdict == Verdict.OFFICIAL && c.host in TOKEN_HOSTS
    }

    /** verification_uri 等登录跳转：host 必须精确 github.com。 */
    fun isGithubWeb(url: String): Boolean {
        val c = check(url)
        return c.verdict == Verdict.OFFICIAL && c.host == "github.com"
    }
}
