package com.prism.githubclient.core

import java.security.MessageDigest

/** GraphQL 错误（errors 数组首项信息 + type，如 RATE_LIMITED / NOT_FOUND）。 */
class GraphQLException(message: String, val type: String? = null) : Exception(message)

/** GraphQL 点数限流信息（响应 data.rateLimit，查询里带上才有）。 */
data class GqlRateLimit(val cost: Long, val remaining: Long, val resetAt: String?)

/**
 * GraphQL 纯逻辑层（可单测）：请求构造、缓存键、响应解析、点数意识。
 * 只走官方公开 schema 的 POST https://api.github.com/graphql，
 * 网络与白名单纪律由 GithubHttp 统一执行，本类不发请求。
 */
object GraphQL {
    const val ENDPOINT = "https://api.github.com/graphql"

    /** 查询尾部带上即可拿到点数消耗；剩余点数低于阈值时 UI 应提示。 */
    const val RATE_LIMIT_FRAGMENT = "rateLimit { cost remaining resetAt }"
    const val LOW_POINTS_THRESHOLD = 200L

    /** 构造请求体：query + variables（变量一律走 variables，不拼字符串防注入）。 */
    fun payload(query: String, variables: Json.Obj? = null): Json.Obj {
        val m = LinkedHashMap<String, Json>()
        m["query"] = Json.Str(query)
        if (variables != null && variables.map.isNotEmpty()) m["variables"] = variables
        return Json.Obj(m)
    }

    /** 查询缓存键：gql:// + 查询与变量的 SHA-256（变量顺序由构造方固定）。 */
    fun cacheKey(query: String, variables: Json.Obj? = null): String {
        val material = query + "\n" + (variables?.render() ?: "")
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(material.toByteArray(Charsets.UTF_8))
        return "gql://" + digest.joinToString("") { "%02x".format(it) }
    }

    /** 是否 mutation（写操作）：跳过注释/空白后以 mutation 开头。 */
    fun isMutation(query: String): Boolean {
        var s = query.trimStart()
        while (s.startsWith("#")) {
            val nl = s.indexOf('\n')
            if (nl < 0) return false
            s = s.substring(nl + 1).trimStart()
        }
        return s.startsWith("mutation") &&
            (s.length == 8 || s[8] in " \t\n\r({")
    }

    /**
     * 解析响应：返回 data 对象。
     * - errors 非空且无 data：抛 GraphQLException（首项 message/type）
     * - data 与 errors 并存（部分成功）：返回 data，不丢可用部分
     * - 两者皆无：抛异常
     */
    fun parseData(body: String): Json.Obj {
        val root = Json.parse(body) as? Json.Obj
            ?: throw GraphQLException("GraphQL 响应不是对象")
        val data = root.obj("data")
        val errors = root.arr("errors").mapNotNull { it as? Json.Obj }
        if (data == null) {
            val first = errors.firstOrNull()
            throw GraphQLException(
                Redact.text(first?.str("message") ?: "GraphQL 请求失败"),
                first?.str("type"),
            )
        }
        return data
    }

    /** 从 data 里取点数信息（查询带了 rateLimit 才有）。 */
    fun rateLimitOf(data: Json.Obj): GqlRateLimit? {
        val rl = data.obj("rateLimit") ?: return null
        return GqlRateLimit(
            cost = rl.long("cost") ?: 0,
            remaining = rl.long("remaining") ?: 0,
            resetAt = rl.str("resetAt"),
        )
    }

    fun isLowPoints(rl: GqlRateLimit?): Boolean =
        rl != null && rl.remaining < LOW_POINTS_THRESHOLD
}
