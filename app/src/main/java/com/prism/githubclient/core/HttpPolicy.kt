package com.prism.githubclient.core

/** 分页 Link 头解析、限流退避、重试判定（纯逻辑，可单测）。 */
object HttpPolicy {

    /** 解析 Link: <url>; rel="next", <url>; rel="last" */
    fun parseLinkHeader(header: String?): Map<String, String> {
        if (header.isNullOrBlank()) return emptyMap()
        val out = mutableMapOf<String, String>()
        for (part in header.split(',')) {
            val m = Regex("""<([^>]+)>\s*;\s*rel="([^"]+)"""").find(part.trim()) ?: continue
            out[m.groupValues[2]] = m.groupValues[1]
        }
        return out
    }

    /** 下一页 URL 必须仍过白名单（服务端返回串先校验）。 */
    fun nextPageUrl(header: String?): String? {
        val next = parseLinkHeader(header)["next"] ?: return null
        return if (Whitelist.check(next).verdict == Whitelist.Verdict.OFFICIAL) next else null
    }

    data class RateInfo(val limit: Int?, val remaining: Int?, val resetEpochSec: Long?, val retryAfterSec: Long?)

    fun rateInfo(headers: Map<String, String>): RateInfo {
        fun h(name: String) = headers.entries.firstOrNull { it.key.equals(name, true) }?.value
        return RateInfo(
            h("x-ratelimit-limit")?.toIntOrNull(),
            h("x-ratelimit-remaining")?.toIntOrNull(),
            h("x-ratelimit-reset")?.toLongOrNull(),
            h("retry-after")?.toLongOrNull(),
        )
    }

    /**
     * 是否可自动重试：非幂等写（POST/PATCH/PUT/DELETE 中除明确幂等者）永不自动重试；
     * GET/HEAD 仅在 429/503 且有 retry-after 或限流重置时退避重试，上限 2 次。
     */
    fun retryDelayMs(method: String, status: Int, headers: Map<String, String>, attempt: Int, nowEpochSec: Long): Long? {
        if (attempt >= 2) return null
        val m = method.uppercase()
        if (m != "GET" && m != "HEAD") return null
        if (status != 429 && status != 503 && status != 403) return null
        val rate = rateInfo(headers)
        rate.retryAfterSec?.let { return (it.coerceIn(1, 120)) * 1000 }
        if (status == 403 && rate.remaining != 0) return null // 普通 403 不重试
        rate.resetEpochSec?.let {
            val wait = it - nowEpochSec
            if (wait in 1..300) return wait * 1000
            return null
        }
        return if (status == 429 || status == 503) (1000L shl attempt) else null
    }

    fun isRateLimited(status: Int, headers: Map<String, String>): Boolean {
        if (status == 429) return true
        if (status == 403 && rateInfo(headers).remaining == 0) return true
        return false
    }
}
