package com.prism.githubclient.core

/**
 * 下载管理纯逻辑层（v0.10.0）：记录模型、状态机、断点续传判定、序列化。
 * 安全口径：记录只存来源标识（kind + owner/repo + 资源 id / 路径），
 * 签名下载链接永不落盘，续传时由 API 层按标识重新取链接。
 */

enum class DownloadKind(val label: String) {
    RELEASE_ASSET("Release 附件"),
    ARTIFACT("Actions 产物"),
    RUN_LOGS("Actions 日志"),
    ARCHIVE("源码归档"),
    REPO_FILE("仓库文件"),
}

enum class DownloadStatus { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED, CANCELED }

data class DownloadRecord(
    val id: String,
    val kind: DownloadKind,
    val owner: String,
    val repo: String,
    /** RELEASE_ASSET=assetId / ARTIFACT=artifactId / RUN_LOGS=runId，其余 0。 */
    val refId: Long = 0,
    /** ARCHIVE: format(zip/tar)；REPO_FILE: 仓库内路径。 */
    val aux1: String = "",
    /** ARCHIVE: ref；REPO_FILE: 分支。 */
    val aux2: String = "",
    val fileName: String,
    /** -1 = 未知（响应头回来后回填）。 */
    val totalBytes: Long = -1,
    val doneBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val error: String? = null,
    /** 非致命提示，如「服务器不支持断点续传，已重新下载」。 */
    val notice: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    /** 所属账号 login（v0.15.0 多账号隔离）；空 = 旧版遗留，对所有账号可见。 */
    val account: String = "",
) {
    /** 本机落盘名：id 前缀防同名覆盖，id 与文件名都净化防穿越（记录文件被篡改也不逃目录）。 */
    val localName: String get() =
        "${id.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.take(32).ifEmpty { "dl" }}-" +
            Paths.safeFileName(fileName)
    val isApk: Boolean get() = fileName.endsWith(".apk", ignoreCase = true)
    val sourceLabel: String get() = "$owner/$repo"
    val isActive: Boolean get() = status == DownloadStatus.QUEUED || status == DownloadStatus.DOWNLOADING
    val isFinished: Boolean
        get() = status == DownloadStatus.DONE || status == DownloadStatus.FAILED ||
            status == DownloadStatus.CANCELED

    /** 同一来源资源的去重键：活跃任务重复加入时返回既有记录。 */
    val dedupeKey: String get() = "${kind.name}|$owner|$repo|$refId|$aux1|$aux2"

    fun toJson(): Json.Obj = Json.objOf(
        "id" to id, "kind" to kind.name, "owner" to owner, "repo" to repo,
        "refId" to refId, "aux1" to aux1, "aux2" to aux2, "fileName" to fileName,
        "totalBytes" to totalBytes, "doneBytes" to doneBytes, "status" to status.name,
        "error" to error, "notice" to notice,
        "createdAt" to createdAt, "updatedAt" to updatedAt, "account" to account,
    )

    companion object {
        fun fromJson(o: Json.Obj): DownloadRecord? {
            val id = o.str("id")?.takeIf {
                it.isNotBlank() && it.length <= 64 &&
                    it.all { c -> c.isLetterOrDigit() || c == '-' || c == '_' }
            } ?: return null
            val kind = runCatching { DownloadKind.valueOf(o.str("kind") ?: "") }.getOrNull()
                ?: return null
            val status = runCatching { DownloadStatus.valueOf(o.str("status") ?: "") }
                .getOrDefault(DownloadStatus.PAUSED)
            return DownloadRecord(
                id = id, kind = kind,
                owner = o.str("owner") ?: "", repo = o.str("repo") ?: "",
                refId = o.long("refId") ?: 0,
                aux1 = o.str("aux1") ?: "", aux2 = o.str("aux2") ?: "",
                fileName = o.str("fileName") ?: "download.bin",
                totalBytes = o.long("totalBytes") ?: -1,
                doneBytes = o.long("doneBytes") ?: 0,
                status = status,
                error = o.str("error"), notice = o.str("notice"),
                createdAt = o.long("createdAt") ?: 0, updatedAt = o.long("updatedAt") ?: 0,
                account = o.str("account") ?: "",
            )
        }
    }
}

object DownloadLogic {

    // ---- 状态机：哪些状态允许哪些操作（UI 与管理器共用同一口径）----
    fun canPause(s: DownloadStatus) = s == DownloadStatus.QUEUED || s == DownloadStatus.DOWNLOADING
    fun canResume(s: DownloadStatus) = s == DownloadStatus.PAUSED
    fun canRetry(s: DownloadStatus) = s == DownloadStatus.FAILED || s == DownloadStatus.CANCELED
    fun canCancel(s: DownloadStatus) =
        s == DownloadStatus.QUEUED || s == DownloadStatus.DOWNLOADING || s == DownloadStatus.PAUSED

    fun statusLabel(s: DownloadStatus): String = when (s) {
        DownloadStatus.QUEUED -> "排队中"
        DownloadStatus.DOWNLOADING -> "下载中"
        DownloadStatus.PAUSED -> "已暂停"
        DownloadStatus.DONE -> "已完成"
        DownloadStatus.FAILED -> "失败"
        DownloadStatus.CANCELED -> "已取消"
    }

    // ---- 断点续传判定 ----
    enum class ResumePlan { APPEND, RESTART, ALREADY_COMPLETE, FAIL }

    /** 解析 Content-Range: bytes start-end/total（total 可为 *）。 */
    fun parseContentRange(header: String?): Triple<Long, Long, Long>? {
        if (header.isNullOrBlank()) return null
        val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header.trim()) ?: return null
        val start = m.groupValues[1].toLongOrNull() ?: return null
        val end = m.groupValues[2].toLongOrNull() ?: return null
        val total = if (m.groupValues[3] == "*") -1 else m.groupValues[3].toLongOrNull() ?: -1
        if (end < start) return null
        return Triple(start, end, total)
    }

    /** 解析 416 的 Content-Range（bytes 星号斜杠 total 形态）。 */
    fun parseUnsatisfiableTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val m = Regex("""bytes\s+\*/(\d+)""").find(header.trim()) ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    /**
     * 已有 partial 字节 existing、带 Range 请求后服务器回 status 时如何处理：
     * 206 且起点对齐 → APPEND；200（服务器忽略 Range）→ RESTART 从头；
     * 416 且已有字节已达总量 → ALREADY_COMPLETE；其余 FAIL。
     */
    fun planResume(existing: Long, status: Int, contentRange: String?): ResumePlan = when {
        status == 206 -> {
            val cr = parseContentRange(contentRange)
            if (cr != null && cr.first == existing) ResumePlan.APPEND else ResumePlan.RESTART
        }
        status == 200 -> ResumePlan.RESTART
        status == 416 -> {
            val total = parseUnsatisfiableTotal(contentRange)
            when {
                existing > 0 && total != null && existing >= total -> ResumePlan.ALREADY_COMPLETE
                existing > 0 && total == null -> ResumePlan.ALREADY_COMPLETE
                else -> ResumePlan.FAIL
            }
        }
        else -> ResumePlan.FAIL
    }

    // ---- 记录列表序列化（落盘；损坏条目跳过不整表丢）----
    fun encodeRecords(records: List<DownloadRecord>): String =
        Json.Arr(records.map { it.toJson() }).render()

    fun decodeRecords(text: String): List<DownloadRecord> {
        if (text.isBlank()) return emptyList()
        val arr = runCatching { Json.parse(text) as? Json.Arr }.getOrNull() ?: return emptyList()
        return arr.items.mapNotNull { (it as? Json.Obj)?.let(DownloadRecord::fromJson) }
    }

    // ---- 显示格式化 ----
    fun percent(done: Long, total: Long): Int? =
        if (total <= 0) null else ((done.coerceIn(0, total) * 100) / total).toInt()

    fun fmtBytes(bytes: Long): String = when {
        bytes < 0 -> "未知大小"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
        else -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    }

    fun fmtSpeed(bytesPerSec: Long): String =
        if (bytesPerSec <= 0) "" else "${fmtBytes(bytesPerSec)}/s"

    fun mimeOf(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "gz", "tgz" -> "application/gzip"
        "tar" -> "application/x-tar"
        "json" -> "application/json"
        "txt", "log", "md" -> "text/plain"
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        else -> "application/octet-stream"
    }
}
