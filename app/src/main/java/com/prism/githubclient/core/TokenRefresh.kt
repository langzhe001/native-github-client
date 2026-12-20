package com.prism.githubclient.core

/**
 * 刷新令牌纯逻辑（v0.20.1）：OAuth App 勾了 Expire user access tokens 时，
 * access token 约 8 小时过期，响应带 refresh_token（约 6 个月）可续期；
 * 未勾时无 refresh_token、access token 长期有效，维持现状。
 * 本层只做解析/过期判定/并发合并，绝不打印令牌。
 */
data class TokenGrant(
    val accessToken: String,
    val refreshToken: String? = null,
    /** access token 过期时刻（epoch ms）；0 = 未知/长期有效。 */
    val accessExpiresAtMs: Long = 0,
    /** refresh token 过期时刻（epoch ms）；0 = 未知。 */
    val refreshExpiresAtMs: Long = 0,
)

object RefreshLogic {
    /** 临近过期提前量：过期前 5 分钟就续，避免请求中途失效。 */
    const val SKEW_MS: Long = 5 * 60 * 1000

    /** 解析设备码/刷新响应；无 access_token 返回 null。expires_in 单位秒。 */
    fun parseGrant(j: Json.Obj, nowMs: Long): TokenGrant? {
        val access = j.str("access_token")?.takeIf { it.isNotEmpty() } ?: return null
        val expiresIn = j.long("expires_in") ?: 0
        val refreshExpiresIn = j.long("refresh_token_expires_in") ?: 0
        return TokenGrant(
            accessToken = access,
            refreshToken = j.str("refresh_token")?.takeIf { it.isNotEmpty() },
            accessExpiresAtMs = if (expiresIn > 0) nowMs + expiresIn * 1000 else 0,
            refreshExpiresAtMs = if (refreshExpiresIn > 0) nowMs + refreshExpiresIn * 1000 else 0,
        )
    }

    /** 是否需要主动续期：有过期时刻且已进入提前量窗口。长期令牌（0）永不主动续。 */
    fun needsRefresh(accessExpiresAtMs: Long, nowMs: Long, skewMs: Long = SKEW_MS): Boolean =
        accessExpiresAtMs > 0 && nowMs >= accessExpiresAtMs - skewMs

    /** refresh token 是否已过期（已知过期时刻且已过）。 */
    fun refreshExpired(refreshExpiresAtMs: Long, nowMs: Long): Boolean =
        refreshExpiresAtMs > 0 && nowMs >= refreshExpiresAtMs

    /** 刷新失败是否不可恢复（刷新令牌失效/被撤销，只能重新登录）。 */
    fun isPermanentFailure(error: String?): Boolean = error in setOf(
        "bad_refresh_token", "invalid_grant", "unauthorized_client", "invalid_client",
    )
}

/**
 * 并发合并门：同一时刻只允许一个刷新执行，其余调用方排队等待，
 * 醒来后在门内重新检查状态（令牌已被别人换新则直接跳过网络请求）。
 */
class RefreshGate {
    private val lock = Object()
    fun <T> exclusive(block: () -> T): T = synchronized(lock) { block() }
}
