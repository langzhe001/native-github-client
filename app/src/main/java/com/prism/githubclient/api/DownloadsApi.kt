package com.prism.githubclient.api

import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord

/**
 * 下载来源重建（v0.10.0）：下载记录只存来源标识，
 * 每次下载/续传时在此按标识自拼官方 API 地址重新取链接，
 * 签名落点 URL 不落盘、不进记录。302 落点由网络层白名单逐跳校验。
 */
data class DownloadSource(val url: String, val accept: String)

fun GithubApi.downloadSource(record: DownloadRecord): DownloadSource {
    val base = "https://api.github.com/repos/${enc(record.owner)}/${enc(record.repo)}"
    return when (record.kind) {
        DownloadKind.RELEASE_ASSET -> DownloadSource(
            "$base/releases/assets/${record.refId}", "application/octet-stream",
        )
        DownloadKind.ARTIFACT -> DownloadSource(
            "$base/actions/artifacts/${record.refId}/zip", "application/vnd.github+json",
        )
        DownloadKind.RUN_LOGS -> {
            // aux1 为尝试号时下载该尝试日志（attempts/{n}/logs），空 = 整个运行日志
            val attempt = record.aux1.toLongOrNull()
            if (attempt != null && attempt >= 1) {
                DownloadSource(
                    "$base/actions/runs/${record.refId}/attempts/$attempt/logs",
                    "application/vnd.github+json",
                )
            } else {
                DownloadSource(
                    "$base/actions/runs/${record.refId}/logs",
                    "application/vnd.github+json",
                )
            }
        }
        DownloadKind.ARCHIVE -> {
            val format = if (record.aux1 == "tar") "tar" else "zip"
            DownloadSource("$base/${format}ball/${encPath(record.aux2)}", "application/octet-stream")
        }
        DownloadKind.REPO_FILE -> {
            val refQ = if (record.aux2.isBlank()) "" else "?ref=${enc(record.aux2)}"
            DownloadSource(
                "$base/contents/${encPath(record.aux1)}$refQ",
                "application/vnd.github.raw",
            )
        }
    }
}
