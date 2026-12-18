package com.prism.githubclient.auth

import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Whitelist
import com.prism.githubclient.net.GithubHttp
import java.net.URLEncoder

/**
 * 设备码登录（L1）：自有 OAuth App client_id（大王亲手建后填入 BuildConfig）。
 * scope 三档：只读 / 标准 repo+workflow / 危险档不申请（delete_repo、admin:org 不进默认）。
 * device_code 只存内存；verification_uri host 精确 github.com 才打开。
 */
object DeviceFlow {
    enum class ScopeTier(val label: String, val scope: String, val desc: String) {
        READONLY("只读档", "read:user public_repo", "只能看公开内容与自己的仓库列表"),
        STANDARD("标准档（推荐）", "repo workflow read:user", "读写仓库、文件、设置、Secrets、Actions；不含删仓与组织管理"),
    }

    data class DeviceCode(
        val deviceCode: String, val userCode: String,
        val verificationUri: String, val expiresInSec: Long, val intervalSec: Long,
    )

    sealed class PollResult {
        data class Success(val token: String) : PollResult()
        object Pending : PollResult()
        data class SlowDown(val intervalSec: Long) : PollResult()
        data class Failed(val message: String) : PollResult()
    }

    private fun form(params: Map<String, String>): ByteArray =
        params.entries.joinToString("&") {
            "${URLEncoder.encode(it.key, "UTF-8")}=${URLEncoder.encode(it.value, "UTF-8")}"
        }.toByteArray(Charsets.UTF_8)

    fun requestCode(http: GithubHttp, clientId: String, tier: ScopeTier): DeviceCode {
        val resp = http.request(
            "POST", "https://github.com/login/device/code",
            body = form(mapOf("client_id" to clientId, "scope" to tier.scope)),
            contentType = "application/x-www-form-urlencoded",
            accept = "application/json",
        )
        val j = Json.parse(resp.bodyText()) as? Json.Obj
            ?: throw IllegalStateException("设备码响应异常 HTTP ${resp.status}")
        val uri = j.str("verification_uri") ?: "https://github.com/login/device"
        require(Whitelist.isGithubWeb(uri)) { "verification_uri 不是官方域名，拒绝打开" }
        return DeviceCode(
            deviceCode = j.str("device_code") ?: throw IllegalStateException("无 device_code"),
            userCode = j.str("user_code") ?: "",
            verificationUri = uri,
            expiresInSec = j.long("expires_in") ?: 900,
            intervalSec = j.long("interval") ?: 5,
        )
    }

    fun poll(http: GithubHttp, clientId: String, deviceCode: String): PollResult {
        val resp = http.request(
            "POST", "https://github.com/login/oauth/access_token",
            body = form(
                mapOf(
                    "client_id" to clientId,
                    "device_code" to deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                )
            ),
            contentType = "application/x-www-form-urlencoded",
            accept = "application/json",
        )
        val j = Json.parse(resp.bodyText()) as? Json.Obj
            ?: return PollResult.Failed("响应异常 HTTP ${resp.status}")
        j.str("access_token")?.let { return PollResult.Success(it) }
        return when (j.str("error")) {
            "authorization_pending" -> PollResult.Pending
            "slow_down" -> PollResult.SlowDown(j.long("interval") ?: 10)
            "expired_token" -> PollResult.Failed("设备码已过期，请重新获取")
            "access_denied" -> PollResult.Failed("已在网页端拒绝授权")
            else -> PollResult.Failed(j.str("error_description") ?: j.str("error") ?: "登录失败")
        }
    }
}
