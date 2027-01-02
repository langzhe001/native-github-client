package com.prism.githubclient.core

import java.net.URLEncoder

/**
 * 下载方式（v0.38.0）：外部浏览器（默认）/ 内部下载器。
 * 纯逻辑层：设置解析、分发判定、外部链接组装与校验。
 * 安全口径：外部模式只打开点击时现取的官方签名链接，
 * 链接不落盘、不进记录、不进日志；落点仍过白名单（下载上下文）。
 */
enum class DownloadMethod(val label: String, val subtitle: String) {
    EXTERNAL_BROWSER("外部浏览器", "跳系统浏览器下载（私有仓库需浏览器已登录 GitHub）"),
    INTERNAL("内部下载器", "进下载中心，支持进度 / 暂停 / 断点续传 / 安装"),
}

object DownloadMethodLogic {
    val DEFAULT = DownloadMethod.EXTERNAL_BROWSER

    /** 存储值解析：缺失/损坏/未知一律回默认（外部浏览器），永不外抛。 */
    fun fromStored(raw: String?): DownloadMethod =
        DownloadMethod.entries.firstOrNull { it.name == raw } ?: DEFAULT

    fun toStored(method: DownloadMethod): String = method.name

    /** 下载入口副标题随当前方式走，避免文案与实际行为不符。 */
    fun entrySubtitle(method: DownloadMethod): String = when (method) {
        DownloadMethod.EXTERNAL_BROWSER -> "跳外部浏览器下载"
        DownloadMethod.INTERNAL -> "进下载中心流式下载"
    }

    private fun encSeg(s: String): String =
        URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun encPath(s: String): String =
        s.split('/').joinToString("/") { encSeg(it) }

    /**
     * 仓库文件无签名重定向（contents raw 直接 200），外部模式改用
     * github.com 官方 raw 网页链接：公开仓库直达，私有仓库靠浏览器
     * 登录态换取带令牌的 raw 落点。其余种类返回 null（走签名链接）。
     */
    fun webFallbackUrl(record: DownloadRecord): String? {
        if (record.kind != DownloadKind.REPO_FILE) return null
        if (record.owner.isBlank() || record.repo.isBlank() || record.aux1.isBlank()) return null
        val ref = record.aux2.ifBlank { "HEAD" }
        return "https://github.com/${encSeg(record.owner)}/${encSeg(record.repo)}" +
            "/raw/${encPath(ref)}/${encPath(record.aux1)}"
    }

    /**
     * 外部打开的最终链接：优先现取的签名重定向落点（须 https 且过
     * 白名单下载上下文，防落点被换成任意站点）；无重定向时用网页
     * 回退链接；都没有返回 null，调用方报错并提示可切内部下载器，
     * 绝不把带鉴权头的 api.github.com 地址直接丢给浏览器。
     */
    fun externalUrl(record: DownloadRecord, resolvedLocation: String?): String? {
        val loc = resolvedLocation?.trim().orEmpty()
        if (loc.isNotEmpty()) {
            if (!loc.startsWith("https://")) return null
            if (Whitelist.check(loc, downloadContext = true).verdict == Whitelist.Verdict.REJECT) {
                return null
            }
            return loc
        }
        return webFallbackUrl(record)
    }
}
