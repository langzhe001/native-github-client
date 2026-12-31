package com.prism.githubclient.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.api.downloadSource
import com.prism.githubclient.auth.TokenRefresher
import com.prism.githubclient.auth.TokenStore
import com.prism.githubclient.core.DownloadLogic
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadStatus
import com.prism.githubclient.net.GithubHttp
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.Executors

/**
 * 下载管理器（v0.10.0）：单队列顺序下载、断点续传、记录持久化。
 * 文件落应用专属目录 filesDir/downloads，partial 为 <localName>.part。
 * 记录只存来源标识，签名链接每次下载/续传时重新取，不落盘。
 * 后台运行靠 DownloadService 前台服务保活 + 通知栏进度。
 */
object DownloadManager {

    fun interface Listener { fun onChanged() }

    private val lock = Any()
    private var appContext: Context? = null
    private val records = mutableListOf<DownloadRecord>()
    private val listeners = mutableSetOf<Listener>()
    private val speeds = mutableMapOf<String, Long>()
    private val pauseRequested = mutableSetOf<String>()
    private val cancelRequested = mutableSetOf<String>()
    private val deleteRequested = mutableSetOf<String>()
    @Volatile private var activeId: String? = null
    /** 当前账号 login（v0.15.0）：列表/计数只看本账号，入队自动盖章。 */
    @Volatile var currentAccount: String? = null
    @Volatile private var activeStream: GithubHttp.DownloadStream? = null
    private var lastNotifyAt = 0L
    private var lastPersistAt = 0L

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "download-worker").apply { isDaemon = true }
    }

    fun init(context: Context) {
        synchronized(lock) {
            if (appContext != null) return
            appContext = context.applicationContext
            loadLocked()
            // 进程重启恢复：进行中/排队中的任务转为已暂停，可继续（断点在 .part 里）
            var changed = false
            for (i in records.indices) {
                val r = records[i]
                when {
                    r.isActive -> {
                        records[i] = r.copy(
                            status = DownloadStatus.PAUSED,
                            doneBytes = partFile(r).length(),
                            notice = "应用重启后已中断，可继续下载",
                            updatedAt = System.currentTimeMillis(),
                        )
                        changed = true
                    }
                    r.status == DownloadStatus.DONE && !fileFor(r).exists() -> {
                        records[i] = r.copy(
                            status = DownloadStatus.FAILED, error = "文件已丢失，可重新下载",
                            doneBytes = 0, updatedAt = System.currentTimeMillis(),
                        )
                        changed = true
                    }
                    r.status == DownloadStatus.PAUSED || r.status == DownloadStatus.FAILED -> {
                        val part = partFile(r).length()
                        if (part != r.doneBytes) {
                            records[i] = r.copy(doneBytes = part)
                            changed = true
                        }
                    }
                }
            }
            if (changed) persistLocked()
        }
    }

    // ---- 查询 ----
    fun records(): List<DownloadRecord> = synchronized(lock) {
        records.filter {
            com.prism.githubclient.core.AccountLogic.belongsTo(it.account, currentAccount)
        }.sortedByDescending { it.createdAt }
    }

    fun activeCount(): Int = synchronized(lock) {
        records.count {
            it.isActive &&
                com.prism.githubclient.core.AccountLogic.belongsTo(it.account, currentAccount)
        }
    }

    /** 移除账号：删该账号下载记录与文件（进行中的先标记取消）。 */
    fun clearAccount(login: String) {
        synchronized(lock) {
            val mine = records.filter { it.account.equals(login, ignoreCase = true) }
            mine.forEach {
                cancelRequested.add(it.id)
                runCatching { fileFor(it).delete() }
                runCatching { partFile(it).delete() }
            }
            records.removeAll(mine.toSet())
            persistLocked()
        }
        notifyChanged()
    }

    fun speedOf(id: String): Long = synchronized(lock) { speeds[id] ?: 0 }

    fun dir(): File = File(appContext!!.filesDir, "downloads").apply { mkdirs() }
    fun fileFor(r: DownloadRecord): File = File(dir(), r.localName)
    fun partFile(r: DownloadRecord): File = File(dir(), r.localName + ".part")
    fun uriFor(r: DownloadRecord): Uri =
        Uri.parse("content://${DownloadFileProvider.AUTHORITY}/downloads/${Uri.encode(r.localName)}")

    fun addListener(l: Listener) { synchronized(lock) { listeners.add(l) } }
    fun removeListener(l: Listener) { synchronized(lock) { listeners.remove(l) } }

    // ---- 操作 ----
    /** 加入下载队列；同来源活跃任务去重返回既有记录。 */
    fun enqueue(draft: DownloadRecord): DownloadRecord {
        init(appContext ?: throw IllegalStateException("DownloadManager 未初始化"))
        val record: DownloadRecord
        synchronized(lock) {
            val account = draft.account.ifEmpty { currentAccount ?: "" }
            val existing = records.firstOrNull {
                it.dedupeKey == draft.dedupeKey && it.isActive &&
                    com.prism.githubclient.core.AccountLogic.belongsTo(it.account, account)
            }
            if (existing != null) return existing
            val now = System.currentTimeMillis()
            var newId = UUID.randomUUID().toString().replace("-", "").take(12)
            while (records.any { it.id == newId }) {
                newId = UUID.randomUUID().toString().replace("-", "").take(12)
            }
            record = draft.copy(
                account = account,
                id = newId,
                status = DownloadStatus.QUEUED, doneBytes = 0, error = null, notice = null,
                createdAt = now, updatedAt = now,
            )
            records.add(record)
            persistLocked()
        }
        notifyChanged()
        ensureService()
        executor.execute { runTask(record.id) }
        return record
    }

    fun pause(id: String) {
        synchronized(lock) {
            val r = findLocked(id) ?: return
            if (!DownloadLogic.canPause(r.status)) return
            if (r.status == DownloadStatus.QUEUED) {
                updateLocked(r.copy(status = DownloadStatus.PAUSED, updatedAt = now()))
                persistLocked()
            } else {
                pauseRequested.add(id)
                if (activeId == id) activeStream?.close()
            }
        }
        notifyChanged()
    }

    fun resume(id: String) {
        synchronized(lock) {
            val r = findLocked(id) ?: return
            if (!DownloadLogic.canResume(r.status) && !DownloadLogic.canRetry(r.status)) return
            pauseRequested.remove(id); cancelRequested.remove(id)
            updateLocked(
                r.copy(status = DownloadStatus.QUEUED, error = null, updatedAt = now())
            )
            persistLocked()
        }
        notifyChanged()
        ensureService()
        executor.execute { runTask(id) }
    }

    fun cancel(id: String) {
        synchronized(lock) {
            val r = findLocked(id) ?: return
            if (!DownloadLogic.canCancel(r.status)) return
            if (activeId == id && r.status == DownloadStatus.DOWNLOADING) {
                cancelRequested.add(id)
                activeStream?.close()
            } else {
                partFile(r).delete()
                updateLocked(
                    r.copy(status = DownloadStatus.CANCELED, doneBytes = 0, updatedAt = now())
                )
                persistLocked()
            }
        }
        notifyChanged()
    }

    fun delete(id: String) {
        synchronized(lock) {
            val r = findLocked(id) ?: return
            if (activeId == id && r.status == DownloadStatus.DOWNLOADING) {
                deleteRequested.add(id)
                cancelRequested.add(id)
                activeStream?.close()
                return
            }
            fileFor(r).delete(); partFile(r).delete()
            records.removeAll { it.id == id }
            speeds.remove(id)
            persistLocked()
        }
        notifyChanged()
    }

    fun clearFinished() {
        synchronized(lock) {
            // 只清当前账号的已完成记录，不连带删其他账号文件
            val finished = records.filter {
                it.isFinished &&
                    com.prism.githubclient.core.AccountLogic.belongsTo(it.account, currentAccount)
            }
            finished.forEach { fileFor(it).delete(); partFile(it).delete() }
            records.removeAll(finished.toSet())
            persistLocked()
        }
        notifyChanged()
    }

    // ---- 工作线程 ----
    private fun runTask(id: String) {
        val start: DownloadRecord
        synchronized(lock) {
            val r = findLocked(id) ?: return
            if (r.status != DownloadStatus.QUEUED) return
            start = r.copy(status = DownloadStatus.DOWNLOADING, updatedAt = now())
            updateLocked(start)
            activeId = id
            persistLocked()
        }
        notifyChanged()
        ensureService()
        try {
            // 排队期间切了账号：不用新账号令牌下旧账号任务，暂停待切回继续
            val activeLogin = runCatching {
                TokenStore(appContext!!).vault().active?.login
            }.getOrNull()
            if (start.account.isNotEmpty() &&
                !start.account.equals(activeLogin, ignoreCase = true)
            ) {
                synchronized(lock) {
                    findLocked(id)?.let {
                        updateLocked(it.copy(
                            status = DownloadStatus.PAUSED,
                            notice = "所属账号 @${start.account} 不是当前账号，切回后可继续下载",
                            updatedAt = now(),
                        ))
                        persistLocked()
                    }
                }
                return
            }
            download(start)
        } catch (e: Exception) {
            finishWithError(id, e)
        } finally {
            synchronized(lock) {
                if (activeId == id) activeId = null
                activeStream = null
                speeds.remove(id)
                pauseRequested.remove(id); cancelRequested.remove(id)
                if (deleteRequested.remove(id)) {
                    findLocked(id)?.let { fileFor(it).delete(); partFile(it).delete() }
                    records.removeAll { it.id == id }
                    persistLocked()
                }
            }
            notifyChanged()
            DownloadService.refresh(appContext!!)
        }
    }

    private fun download(record: DownloadRecord) {
        val ctx = appContext!!
        val refresher = TokenRefresher(ctx)
        val api = GithubApi(GithubHttp(
            tokenProvider = { TokenStore(ctx).load()?.second },
            authRefresher = { force, used -> refresher.ensureFresh(force, used) },
        ))
        val source = api.downloadSource(record)
        val part = partFile(record)
        val existing = part.length()
        val stream = api.http.openDownload(source.url, source.accept, existing)
        activeStream = stream
        stream.use { s ->
            val plan = DownloadLogic.planResume(
                existing, s.status, s.header("content-range"),
            )
            when (plan) {
                DownloadLogic.ResumePlan.ALREADY_COMPLETE -> {
                    completeFile(record, existing)
                    return
                }
                DownloadLogic.ResumePlan.FAIL -> {
                    val detail = runCatching {
                        val buf = ByteArray(8192)
                        var total = 0
                        while (total < buf.size) {
                            val n = s.input.read(buf, total, buf.size - total)
                            if (n < 0) break
                            total += n
                        }
                        com.prism.githubclient.core.Redact.text(
                            String(buf, 0, total, Charsets.UTF_8)
                        ).take(200)
                    }.getOrDefault("")
                    throw IllegalStateException(
                        "下载失败 HTTP ${s.status}" +
                            if (detail.isBlank()) "（链接可能已过期或无权限，可重试）" else "：$detail"
                    )
                }
                DownloadLogic.ResumePlan.APPEND, DownloadLogic.ResumePlan.RESTART -> Unit
            }
            val append = plan == DownloadLogic.ResumePlan.APPEND
            var done = if (append) existing else 0L
            val contentLength = s.header("content-length")?.toLongOrNull() ?: -1
            val rangeTotal = DownloadLogic.parseContentRange(s.header("content-range"))?.third ?: -1
            val total = when {
                rangeTotal > 0 -> rangeTotal
                contentLength >= 0 -> done + contentLength
                else -> record.totalBytes
            }
            synchronized(lock) {
                findLocked(record.id)?.let {
                    updateLocked(it.copy(
                        totalBytes = total, doneBytes = done,
                        notice = if (!append && existing > 0)
                            "服务器不支持断点续传，已重新下载" else it.notice,
                        updatedAt = now(),
                    ))
                    persistLocked()
                }
            }
            notifyChanged()
            val out = FileOutputStream(part, append)
            out.use { output ->
                val buf = ByteArray(64 * 1024)
                var lastTickAt = System.currentTimeMillis()
                var lastTickBytes = done
                while (true) {
                    if (isStopRequested(record.id)) throw StopSignal()
                    val n = try {
                        s.input.read(buf)
                    } catch (e: Exception) {
                        if (isStopRequested(record.id)) throw StopSignal()
                        throw e
                    }
                    if (n < 0) break
                    output.write(buf, 0, n)
                    done += n
                    val t = System.currentTimeMillis()
                    if (t - lastTickAt >= 500) {
                        val speed = (done - lastTickBytes) * 1000 / (t - lastTickAt)
                        synchronized(lock) {
                            val prev = speeds[record.id] ?: speed
                            speeds[record.id] = (prev + speed) / 2
                            findLocked(record.id)?.let {
                                updateLocked(it.copy(doneBytes = done, updatedAt = t))
                            }
                            if (t - lastPersistAt >= 2_000) {
                                lastPersistAt = t
                                persistLocked()
                            }
                        }
                        lastTickAt = t
                        lastTickBytes = done
                        notifyThrottled()
                        DownloadService.refresh(ctx)
                    }
                }
                output.flush()
            }
            if (isStopRequested(record.id)) throw StopSignal()
            if (total > 0 && done < total) {
                throw IllegalStateException("连接中断（已下 ${DownloadLogic.fmtBytes(done)} / " +
                    "${DownloadLogic.fmtBytes(total)}），可点重试继续")
            }
            completeFile(record, done, total)
        }
    }

    private class StopSignal : Exception()

    private fun isStopRequested(id: String): Boolean = synchronized(lock) {
        pauseRequested.contains(id) || cancelRequested.contains(id)
    }

    private fun completeFile(record: DownloadRecord, done: Long, total: Long = done) {
        val part = partFile(record)
        val target = fileFor(record)
        if (part.exists()) {
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
        }
        if (!target.exists()) {
            throw IllegalStateException("下载文件丢失，可重新下载")
        }
        val finished: DownloadRecord?
        synchronized(lock) {
            val r = findLocked(record.id)
            finished = r?.copy(
                status = DownloadStatus.DONE, doneBytes = done,
                totalBytes = if (total > 0) total else done,
                error = null, updatedAt = now(),
            )
            if (finished != null) {
                updateLocked(finished)
                persistLocked()
            }
        }
        if (finished != null) notifyCompleted(finished)
    }

    private fun finishWithError(id: String, e: Exception) {
        synchronized(lock) {
            val r = findLocked(id) ?: return
            when {
                cancelRequested.contains(id) -> {
                    partFile(r).delete()
                    updateLocked(r.copy(
                        status = DownloadStatus.CANCELED, doneBytes = 0, updatedAt = now(),
                    ))
                }
                pauseRequested.contains(id) || e is StopSignal -> {
                    updateLocked(r.copy(
                        status = DownloadStatus.PAUSED,
                        doneBytes = partFile(r).length(), updatedAt = now(),
                    ))
                }
                else -> {
                    val safeError = com.prism.githubclient.core.Redact.text(
                        e.message ?: "下载失败"
                    )
                    updateLocked(r.copy(
                        status = DownloadStatus.FAILED,
                        doneBytes = partFile(r).length(),
                        error = safeError, updatedAt = now(),
                    ))
                    notifyFailed(r.copy(error = safeError))
                }
            }
            persistLocked()
        }
    }

    // ---- 持久化 ----
    private fun storeFile(): File = File(dir(), "records.json")

    private fun loadLocked() {
        val f = storeFile()
        if (!f.exists()) return
        val text = runCatching { f.readText() }.getOrDefault("")
        records.clear()
        records.addAll(DownloadLogic.decodeRecords(text))
    }

    private fun persistLocked() {
        val f = storeFile()
        val tmp = File(dir(), "records.json.tmp")
        runCatching {
            tmp.writeText(DownloadLogic.encodeRecords(records))
            if (!tmp.renameTo(f)) {
                f.writeText(DownloadLogic.encodeRecords(records))
                tmp.delete()
            }
        }
    }

    // ---- 通知 ----
    internal fun ensureChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "下载", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    private fun openDownloadsIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            ctx, 7001, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyCompleted(r: DownloadRecord) {
        val ctx = appContext ?: return
        ensureChannel(ctx)
        val builder = android.app.Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("下载完成")
            .setContentText(r.fileName)
            .setContentIntent(openDownloadsIntent(ctx))
            .setVisibility(android.app.Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
        if (r.isApk) {
            val install = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriFor(r), DownloadLogic.mimeOf(r.fileName))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            builder.addAction(
                android.app.Notification.Action.Builder(
                    null, "安装",
                    PendingIntent.getActivity(
                        ctx, 7002 + r.id.hashCode(), install,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    ),
                ).build()
            )
        }
        runCatching {
            ctx.getSystemService(NotificationManager::class.java)
                .notify(7100 + (r.id.hashCode() and 0x3FF), builder.build())
        }
    }

    private fun notifyFailed(r: DownloadRecord) {
        val ctx = appContext ?: return
        ensureChannel(ctx)
        val notif = android.app.Notification.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle("下载失败")
            .setContentText("${r.fileName}：${r.error ?: ""}")
            .setContentIntent(openDownloadsIntent(ctx))
            .setVisibility(android.app.Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        runCatching {
            ctx.getSystemService(NotificationManager::class.java)
                .notify(7100 + (r.id.hashCode() and 0x3FF), notif)
        }
    }

    private fun ensureService() {
        val ctx = appContext ?: return
        runCatching { DownloadService.start(ctx) }
    }

    // ---- 小工具 ----
    private fun now() = System.currentTimeMillis()
    private fun findLocked(id: String): DownloadRecord? = records.firstOrNull { it.id == id }
    private fun updateLocked(r: DownloadRecord) {
        val i = records.indexOfFirst { it.id == r.id }
        if (i >= 0) records[i] = r
    }

    private fun notifyChanged() {
        val snapshot = synchronized(lock) { listeners.toList() }
        snapshot.forEach { runCatching { it.onChanged() } }
    }

    private fun notifyThrottled() {
        val t = System.currentTimeMillis()
        if (t - lastNotifyAt < 400) return
        lastNotifyAt = t
        notifyChanged()
    }

    const val CHANNEL_ID = "downloads"
}
