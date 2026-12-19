package com.prism.githubclient.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 全站时间显示统一规则（v0.10.0 大王定）：
 * 一天内相对时间（刚刚 / x 分钟前 / x 小时前），
 * 超过一天显示具体日期（yyyy年M月d日，必要时带 HH:mm，本地时区）。
 */
object TimeFmt {

    private const val MIN_MS = 60_000L
    private const val HOUR_MS = 60 * MIN_MS
    private const val DAY_MS = 24 * HOUR_MS

    /** ISO8601 解析：支持 Z / ±hh:mm 偏移 / 小数秒；失败返回 null。 */
    fun parseIso(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        val s = iso.trim()
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd",
        )
        for (pattern in patterns) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    if (pattern.endsWith("'Z'")) timeZone = TimeZone.getTimeZone("UTC")
                }
                return fmt.parse(s)?.time
            } catch (_: Exception) { /* 试下一个 */ }
        }
        return null
    }

    /**
     * 统一格式化。withTime=true 时超一天带时分（详情/元信息行），
     * 列表默认只到日。未来时间（时钟偏差）一天内按「刚刚」。
     */
    fun format(
        epochMs: Long,
        nowMs: Long = System.currentTimeMillis(),
        withTime: Boolean = false,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        val diff = nowMs - epochMs
        return when {
            diff < -MIN_MS -> formatDate(epochMs, withTime, zone) // 未来时间（如截止日）显具体日期
            diff < MIN_MS -> "刚刚"
            diff < HOUR_MS -> "${diff / MIN_MS} 分钟前"
            diff < DAY_MS -> "${diff / HOUR_MS} 小时前"
            else -> formatDate(epochMs, withTime, zone)
        }
    }

    /** 具体日期：yyyy年M月d日（withTime 带 HH:mm），本地时区。 */
    fun formatDate(
        epochMs: Long,
        withTime: Boolean = false,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        val pattern = if (withTime) "yyyy年M月d日 HH:mm" else "yyyy年M月d日"
        return SimpleDateFormat(pattern, Locale.CHINA).apply { timeZone = zone }
            .format(Date(epochMs))
    }

    /** ISO 入口：解析失败回退原样截断日期段，不编造。 */
    fun formatIso(
        iso: String?,
        nowMs: Long = System.currentTimeMillis(),
        withTime: Boolean = false,
        zone: TimeZone = TimeZone.getDefault(),
    ): String {
        if (iso.isNullOrBlank()) return ""
        val epoch = parseIso(iso) ?: return iso.take(10)
        return format(epoch, nowMs, withTime, zone)
    }
}
