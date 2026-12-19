package com.prism.githubclient.offline

import android.content.Context
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadStatus
import com.prism.githubclient.core.OfflineLogic
import com.prism.githubclient.core.OfflinePack
import com.prism.githubclient.download.DownloadManager
import java.io.File
import java.util.zip.ZipFile

/**
 * 离线包管理（v0.14.0）：包清单持久化 + 复用下载管理下源码归档与 Release 附件。
 * 文件本体在下载目录（应用专属目录，系统沙箱隔离；与下载记录同口径不另加密，
 * 私有仓数据不出应用目录）。删除包连带删成员文件释放空间。
 */
object OfflineManager {
    private val lock = Any()
    @Volatile private var loaded = false
    private var file: File? = null
    private var packs: List<OfflinePack> = emptyList()

    fun init(context: Context) {
        DownloadManager.init(context)
        synchronized(lock) {
            if (loaded) return
            val dir = File(context.filesDir, "offline").apply { mkdirs() }
            file = File(dir, "packs.json")
            packs = runCatching {
                val f = file!!
                if (f.exists()) OfflineLogic.decodePacks(f.readText()) else emptyList()
            }.getOrDefault(emptyList())
            loaded = true
        }
    }

    fun packs(context: Context): List<OfflinePack> {
        init(context)
        return synchronized(lock) { packs.sortedByDescending { it.createdAt } }
    }

    /**
     * 建包：成员草稿逐个进下载中心（已有同来源已完成记录直接复用不重下），
     * 保存包引用。返回包；超上限抛 IllegalStateException。
     */
    fun createPack(
        context: Context, owner: String, repo: String, version: String,
        drafts: List<DownloadRecord>,
    ): OfflinePack {
        init(context)
        synchronized(lock) {
            if (packs.size >= OfflineLogic.MAX_PACKS) {
                throw IllegalStateException("离线包已达上限 ${OfflineLogic.MAX_PACKS} 个，先删旧包")
            }
        }
        val ids = drafts.map { draft ->
            val existing = DownloadManager.records().firstOrNull {
                it.dedupeKey == draft.dedupeKey && it.status == DownloadStatus.DONE &&
                    DownloadManager.fileFor(it).exists()
            }
            existing?.id ?: DownloadManager.enqueue(draft).id
        }
        val now = System.currentTimeMillis()
        val pack = OfflinePack(
            id = OfflineLogic.packId(owner, repo, version, now),
            owner = owner, repo = repo, version = version,
            createdAt = now, downloadIds = ids.distinct(),
        )
        synchronized(lock) {
            packs = listOf(pack) + packs
            persistLocked()
        }
        return pack
    }

    /** 删包并连带删除成员下载文件释放空间（成员被其他包引用时保留）。 */
    fun deletePack(context: Context, packId: String) {
        init(context)
        val target: OfflinePack?
        val stillUsed: Set<String>
        synchronized(lock) {
            target = packs.firstOrNull { it.id == packId }
            packs = packs.filterNot { it.id == packId }
            stillUsed = packs.flatMap { it.downloadIds }.toSet()
            persistLocked()
        }
        target?.downloadIds?.filterNot { it in stillUsed }
            ?.forEach { DownloadManager.delete(it) }
    }

    fun memberRecords(pack: OfflinePack): List<DownloadRecord> {
        val byId = DownloadManager.records().associateBy { it.id }
        return pack.downloadIds.mapNotNull { byId[it] }
    }

    /** 源码归档成员（首个 ARCHIVE 且已完成）的文件，未就绪返回 null。 */
    fun archiveFile(pack: OfflinePack): File? {
        val record = memberRecords(pack).firstOrNull {
            it.kind.name == "ARCHIVE" && it.status == DownloadStatus.DONE
        } ?: return null
        return DownloadManager.fileFor(record).takeIf { it.exists() }
    }

    data class ZipEntryInfo(val entryName: String, val displayPath: String, val size: Long, val isDir: Boolean)

    /** 列 zip 清单（安全过滤 + 剥顶层目录 + 上限截断），阻塞调用须后台线程。 */
    fun listZipEntries(archive: File): List<ZipEntryInfo> {
        val out = mutableListOf<ZipEntryInfo>()
        ZipFile(archive).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements() && out.size < OfflineLogic.MAX_ZIP_ENTRIES) {
                val e = entries.nextElement()
                if (!OfflineLogic.isSafeZipEntry(e.name)) continue
                val display = OfflineLogic.displayPath(e.name)
                if (display.isEmpty()) continue
                out.add(ZipEntryInfo(e.name, display, e.size, e.isDirectory))
            }
        }
        return out.sortedWith(compareBy({ !it.isDir }, { it.displayPath.lowercase() }))
    }

    /** 读 zip 内文本条目（大小上限内），阻塞调用须后台线程。 */
    fun readZipText(archive: File, entryName: String): String {
        if (!OfflineLogic.isSafeZipEntry(entryName)) throw IllegalStateException("条目路径不安全")
        ZipFile(archive).use { zip ->
            val entry = zip.getEntry(entryName) ?: throw IllegalStateException("条目不存在")
            if (entry.size > OfflineLogic.MAX_TEXT_VIEW_BYTES) {
                throw IllegalStateException("文件过大，不在应用内预览")
            }
            val bytes = zip.getInputStream(entry).use { it.readBytes() }
            if (bytes.size > OfflineLogic.MAX_TEXT_VIEW_BYTES) {
                throw IllegalStateException("文件过大，不在应用内预览")
            }
            return String(bytes, Charsets.UTF_8)
        }
    }

    private fun persistLocked() {
        val f = file ?: return
        runCatching {
            val tmp = File(f.parentFile, "packs.json.tmp")
            tmp.writeText(OfflineLogic.encodePacks(packs))
            if (!tmp.renameTo(f)) { f.writeText(OfflineLogic.encodePacks(packs)); tmp.delete() }
        }
    }
}
