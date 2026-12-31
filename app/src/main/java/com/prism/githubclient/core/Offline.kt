package com.prism.githubclient.core

/**
 * 离线包纯逻辑层（v0.14.0）：包模型、状态汇总、zip 条目安全与文本判定、序列化。
 * 离线包 = 源码归档 zip + 最新 Release 附件，成员全部复用下载管理记录，
 * 本层只存引用（downloadId），文件本体在下载目录，删除包时连带删成员文件释放空间。
 */

data class OfflinePack(
    val id: String,
    val owner: String,
    val repo: String,
    /** 版本标识：Release tag 或分支名。 */
    val version: String,
    val createdAt: Long,
    /** 成员下载记录 id（首个为源码归档，其余为 Release 附件）。 */
    val downloadIds: List<String> = emptyList(),
    /** 所属账号 login（多账号隔离）；空 = 旧版遗留，对所有账号可见。 */
    val account: String = "",
) {
    val fullName: String get() = "$owner/$repo"
    fun toJson(): Json.Obj = Json.objOf(
        "id" to id, "owner" to owner, "repo" to repo, "version" to version,
        "createdAt" to createdAt, "downloadIds" to downloadIds, "account" to account,
    )
    companion object {
        fun fromJson(o: Json.Obj): OfflinePack? {
            val id = o.str("id")?.takeIf { it.isNotBlank() } ?: return null
            val owner = o.str("owner")?.takeIf { it.isNotBlank() } ?: return null
            val repo = o.str("repo")?.takeIf { it.isNotBlank() } ?: return null
            return OfflinePack(
                id, owner, repo, o.str("version") ?: "",
                o.long("createdAt") ?: 0,
                o.arr("downloadIds").mapNotNull { (it as? Json.Str)?.value },
                o.str("account") ?: "",
            )
        }
    }
}

data class OfflineSummary(
    val totalBytes: Long,
    val memberCount: Int,
    val doneCount: Int,
    val activeCount: Int,
    val failedCount: Int,
    val missingCount: Int,
    val statusLabel: String,
)

object OfflineLogic {
    const val MAX_PACKS = 100
    const val MAX_TEXT_VIEW_BYTES = 512 * 1024
    const val MAX_ZIP_ENTRIES = 5000

    fun packId(owner: String, repo: String, version: String, now: Long): String {
        val base = Paths.safeFileName("$owner-$repo-$version").take(48)
        return "$base-${now.toString(36)}"
    }

    /** 按成员下载记录汇总包状态；记录缺失（被单独删除）如实计 missing。 */
    fun summarize(pack: OfflinePack, records: List<DownloadRecord>): OfflineSummary {
        val byId = records.associateBy { it.id }
        var total = 0L
        var done = 0
        var active = 0
        var failed = 0
        var missing = 0
        for (id in pack.downloadIds) {
            val r = byId[id]
            if (r == null) { missing++; continue }
            total += when {
                r.status == DownloadStatus.DONE ->
                    if (r.totalBytes > 0) r.totalBytes else r.doneBytes
                r.totalBytes > 0 -> r.totalBytes
                else -> r.doneBytes
            }
            when {
                r.status == DownloadStatus.DONE -> done++
                r.isActive -> active++
                r.status == DownloadStatus.FAILED || r.status == DownloadStatus.CANCELED -> failed++
                else -> { /* PAUSED 计入未完成 */ }
            }
        }
        val label = when {
            pack.downloadIds.isEmpty() -> "空包"
            missing == pack.downloadIds.size -> "文件已丢失"
            active > 0 -> "下载中 $done/${pack.downloadIds.size}"
            done == pack.downloadIds.size -> "已完成 · 可离线使用"
            failed > 0 || missing > 0 -> "部分失败 $done/${pack.downloadIds.size}"
            else -> "未完成 $done/${pack.downloadIds.size}"
        }
        return OfflineSummary(
            total, pack.downloadIds.size, done, active, failed, missing, label,
        )
    }

    fun totalBytes(packs: List<OfflinePack>, records: List<DownloadRecord>): Long =
        packs.sumOf { summarize(it, records).totalBytes }

    /**
     * zip 条目安全判定：拒绝对路径、盘符、.. 穿越、空名。
     * 只用于离线浏览列清单/读文本，不解压落盘，仍按穿越口径拦截。
     */
    fun isSafeZipEntry(name: String): Boolean {
        if (name.isBlank()) return false
        val n = name.replace('\\', '/')
        if (n.startsWith("/") || Regex("^[A-Za-z]:").containsMatchIn(n)) return false
        return n.split('/').none { it == ".." }
    }

    /**
     * 展示路径：GitHub zipball 条目带顶层目录（owner-repo-sha/…），剥掉首段。
     * 顶层目录本身返回空串（清单里跳过）。
     */
    fun displayPath(entryName: String): String {
        val n = entryName.replace('\\', '/').trim('/')
        val idx = n.indexOf('/')
        return if (idx < 0) "" else n.substring(idx + 1)
    }

    private val TEXT_EXTS = setOf(
        "txt", "md", "markdown", "kt", "kts", "java", "py", "js", "ts", "tsx", "jsx",
        "json", "xml", "yml", "yaml", "toml", "gradle", "properties", "sh", "bat",
        "c", "h", "cpp", "hpp", "cs", "go", "rs", "rb", "php", "html", "htm", "css",
        "scss", "sql", "ini", "cfg", "conf", "gitignore", "dockerfile", "license",
        "csv", "log", "pro", "cmake", "mk",
    )

    fun isTextFile(name: String, size: Long): Boolean {
        if (size < 0 || size > MAX_TEXT_VIEW_BYTES) return false
        val base = name.substringAfterLast('/').lowercase()
        if (base in setOf("license", "dockerfile", "makefile", "readme", ".gitignore")) return true
        val ext = base.substringAfterLast('.', "")
        return ext in TEXT_EXTS
    }

    fun encodePacks(packs: List<OfflinePack>): String =
        Json.Arr(packs.map { it.toJson() }).render()

    fun decodePacks(text: String): List<OfflinePack> {
        if (text.isBlank()) return emptyList()
        val arr = runCatching { Json.parse(text) as? Json.Arr }.getOrNull() ?: return emptyList()
        return arr.items.mapNotNull { (it as? Json.Obj)?.let(OfflinePack::fromJson) }
            .take(MAX_PACKS)
    }
}
