package com.prism.githubclient.core

/** 日志/回执脱敏：Token、签名 URL 查询串、Secrets 值永不进日志。 */
object Redact {
    private val TOKEN_PATTERNS = listOf(
        Regex("""gh[pousr]_[A-Za-z0-9_]{20,}"""),
        Regex("""github_pat_[A-Za-z0-9_]{20,}"""),
        Regex("""(?i)(authorization\s*:\s*(bearer|token)\s+)\S+"""),
        Regex("""(?i)(access_token|refresh_token|client_secret|device_code|encrypted_value|keystore_password|key_password|password|passwd|secret)(["'=:\s]+)[^"'\s,}]+"""),
    )

    fun text(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var out: String = input
        out = TOKEN_PATTERNS[0].replace(out, "***")
        out = TOKEN_PATTERNS[1].replace(out, "***")
        out = TOKEN_PATTERNS[2].replace(out, "$1***")
        out = TOKEN_PATTERNS[3].replace(out, "$1$2***")
        return out
    }

    /** URL 只保留 scheme+host+path 首段，查询串整体丢弃（签名在查询串里）。 */
    fun url(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        val noQuery = input.substringBefore('?').substringBefore('#')
        return text(noQuery)
    }

    /** 掩码展示：只露首尾各 2 字符，短值全掩。 */
    fun mask(value: String?): String {
        if (value.isNullOrEmpty()) return ""
        if (value.length <= 6) return "******"
        return value.take(2) + "****" + value.takeLast(2)
    }
}
