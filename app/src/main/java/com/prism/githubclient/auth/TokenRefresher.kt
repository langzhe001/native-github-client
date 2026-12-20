package com.prism.githubclient.auth

import android.content.Context
import com.prism.githubclient.BuildConfig
import com.prism.githubclient.core.RefreshGate
import com.prism.githubclient.core.RefreshLogic
import com.prism.githubclient.net.GithubHttp

/**
 * 令牌自动续期（v0.20.1）：OAuth App 开令牌过期时 access token 约 8 小时失效，
 * 临近过期或请求遇 401 时用 refresh_token 换新（可能轮换，一并保存）。
 * 全进程共用一把 RefreshGate：并发请求合并只刷一次，其余等待后复查。
 * PAT 与无刷新令牌的长期令牌不受影响（直接返回 false）。
 */
class TokenRefresher(
    context: Context,
    private val onTokenChanged: (String) -> Unit = {},
) {
    private val appContext = context.applicationContext

    /**
     * 确保当前账号令牌可用。
     * @param force true = 请求已遇 401 强制续期；false = 仅临近过期时主动续。
     * @param usedToken 遇 401 的请求所用令牌；若已被别的线程换新，直接返回 true。
     * @return true = 令牌已换新（或已被换新），原请求可重试；false = 无需/无法续期。
     */
    fun ensureFresh(force: Boolean, usedToken: String? = null): Boolean = gate.exclusive {
        val store = TokenStore(appContext)
        val vault = store.vault()
        val active = vault.active ?: return@exclusive false
        if (active.kind != "device") return@exclusive false // PAT 不受影响
        val grant = vault.grantOf(active.id) ?: return@exclusive false
        // 已被并发线程换新：直接重试，不重复刷
        if (usedToken != null && grant.accessToken != usedToken) return@exclusive true
        val refreshToken = grant.refreshToken ?: return@exclusive false // 长期令牌维持现状
        val now = System.currentTimeMillis()
        if (!force && !RefreshLogic.needsRefresh(grant.accessExpiresAtMs, now)) {
            return@exclusive false
        }
        if (RefreshLogic.refreshExpired(grant.refreshExpiresAtMs, now)) {
            lastFailure = "刷新令牌已过期，请重新登录"
            return@exclusive false
        }
        val clientId = BuildConfig.OAUTH_CLIENT_ID
        if (clientId.isBlank() || clientId.startsWith("REPLACE")) {
            lastFailure = "未配置 OAuth App client_id，无法自动续期，请重新登录"
            return@exclusive false
        }
        // 不带 Authorization 的裸 http：旧令牌不附到 github.com，也不触发 401 续期递归
        when (val r = DeviceFlow.refresh(GithubHttp(tokenProvider = { null }), clientId, refreshToken)) {
            is DeviceFlow.RefreshResult.Success -> {
                // 响应未带新 refresh_token 时保留旧的（updateGrant 已处理）
                store.updateGrant(active.login, r.grant)
                lastFailure = null
                onTokenChanged(r.grant.accessToken)
                true
            }
            is DeviceFlow.RefreshResult.Failed -> {
                lastFailure = r.message
                false
            }
        }
    }

    companion object {
        private val gate = RefreshGate()
        /** 最近一次续期失败原因（供 401 文案说明），成功后清空。 */
        @Volatile var lastFailure: String? = null

        /** 401 最终文案：说清是续期失败还是无刷新令牌可用。 */
        fun failureText(): String = lastFailure?.let { "登录已失效，自动续期失败：$it" }
            ?: "登录已失效，请重新登录（重新登录后将保存刷新令牌自动续期）"
    }
}
