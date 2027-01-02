package com.prism.githubclient.ui

import android.content.ContentValues
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import android.content.Context
import com.prism.githubclient.core.DownloadLogic
import com.prism.githubclient.core.DownloadMethod
import com.prism.githubclient.core.DownloadMethodLogic
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadStatus
import com.prism.githubclient.download.DownloadManager

/** 下载方式设置持久化（v0.38.0，SharedPreferences，重启保留；读取永不外抛）。 */
object DownloadMethodStore {
    private const val PREFS = "download_settings"
    private const val KEY = "method"

    fun load(ctx: Context): DownloadMethod = runCatching {
        val raw = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)
        DownloadMethodLogic.fromStored(raw)
    }.getOrDefault(DownloadMethodLogic.DEFAULT)

    fun save(ctx: Context, method: DownloadMethod) {
        runCatching {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY, DownloadMethodLogic.toStored(method))
                .apply()
        }
    }
}

/**
 * 下载中心（v0.10.0）：列表实时刷新进度/速度，暂停/继续/取消/删除/重试，
 * APK 完成一键安装，其他文件打开/分享/导出到系统下载文件夹。
 */
fun MainActivity.downloadsView(): View {
    DownloadManager.init(this)
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "下载中心",
        "文件存应用专属目录；暂停后可断点续传，点「导出」复制到系统下载文件夹。",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun render() {
        holder.removeAllViews()
        val records = DownloadManager.records()
        if (records.isEmpty()) {
            holder.addView(emptyState(p, "暂无下载记录\n在 Release 附件、Actions 产物、源码归档或文件页点下载即可"))
            return
        }
        // 概览 hero：进行中 / 已完成计数（每次 render 新建，不复用持久视图）
        val active = records.count { !it.isFinished }
        holder.addView(heroCard(p).apply {
            addView(textView(
                "未结束 $active · 已结束 ${records.size - active} · 共 ${records.size} 条",
                15f, p.text, bold = true,
            ))
            addView(textView("下载记录重启不丢，暂停后可断点续传。", 12.5f, p.textFaint))
        })
        if (records.any { it.isFinished }) {
            holder.addView(groupedSection(p, "整理", R.drawable.ic_download, listOf(
                navRow(p, R.drawable.ic_download, "清除已完成记录", "删除全部已完成/失败/已取消的记录及其文件") {
                    confirm("清除记录", "删除全部已完成/失败/已取消的下载记录及其文件？", "清除") {
                        DownloadManager.clearFinished()
                    }
                },
            )))
        }
        val running = records.filter { !it.isFinished }
        val finished = records.filter { it.isFinished }
        if (running.isNotEmpty()) {
            holder.addView(groupLabel(p, "未结束（${running.size}）", R.drawable.ic_download))
            running.forEach { holder.addView(downloadCard(it)) }
        }
        if (finished.isNotEmpty()) {
            holder.addView(groupLabel(p, "已结束（${finished.size}）", R.drawable.ic_check))
            finished.forEach { holder.addView(downloadCard(it)) }
        }
    }

    val listener = DownloadManager.Listener { runOnUiThread { render() } }
    holder.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = DownloadManager.addListener(listener)
        override fun onViewDetachedFromWindow(v: View) = DownloadManager.removeListener(listener)
    })
    render()
    return scroll
}

private fun MainActivity.downloadCard(r: DownloadRecord): View = card(p).apply {
    addView(textView(r.fileName, 15f, p.text, bold = true))
    addView(textView("${r.sourceLabel} · ${r.kind.label} · " +
        com.prism.githubclient.core.TimeFmt.format(r.createdAt, withTime = true), 12.5f, p.textFaint))
    addView(spacer(8))

    val pct = DownloadLogic.percent(r.doneBytes, r.totalBytes)
    if (r.status != DownloadStatus.DONE) {
        addView(ProgressBar(this@downloadCard, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = pct ?: 0
            isIndeterminate = pct == null && r.status == DownloadStatus.DOWNLOADING
            progressTintList = android.content.res.ColorStateList.valueOf(p.accent)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(p.surfaceMuted)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(6),
            )
        })
        addView(spacer(6))
    }

    val sizeText = when {
        r.status == DownloadStatus.DONE ->
            DownloadLogic.fmtBytes(if (r.totalBytes > 0) r.totalBytes else r.doneBytes)
        r.totalBytes > 0 ->
            "${DownloadLogic.fmtBytes(r.doneBytes)} / ${DownloadLogic.fmtBytes(r.totalBytes)}" +
                (pct?.let { " · $it%" } ?: "")
        r.doneBytes > 0 -> "已下载 ${DownloadLogic.fmtBytes(r.doneBytes)}"
        else -> DownloadLogic.fmtBytes(r.totalBytes)
    }
    val speed = if (r.status == DownloadStatus.DOWNLOADING)
        DownloadLogic.fmtSpeed(DownloadManager.speedOf(r.id)) else ""
    val statusColor = when (r.status) {
        DownloadStatus.DONE -> p.success
        DownloadStatus.FAILED -> p.danger
        else -> p.textDim
    }
    addView(textView(
        listOf(DownloadLogic.statusLabel(r.status), sizeText, speed)
            .filter { it.isNotEmpty() }.joinToString(" · "),
        13f, statusColor,
    ))
    if (!r.notice.isNullOrBlank()) addView(textView(r.notice, 12.5f, p.amber))
    if (r.status == DownloadStatus.FAILED && !r.error.isNullOrBlank()) {
        addView(textView(r.error, 12.5f, p.danger))
    }
    addView(spacer(8))

    // 操作按钮行（按状态机口径显示）
    val buttons = mutableListOf<Button>()
    fun small(label: String, primary: Boolean = false, action: () -> Unit) {
        val btn = if (primary) primaryButton(label, action) else ghostButton(label, action)
        btn.layoutParams = LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
        ).apply { bottomMargin = 0; rightMargin = dp(6) }
        btn.setPadding(dp(6), dp(8), dp(6), dp(8))
        buttons.add(btn)
    }
    when (r.status) {
        DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING -> {
            small("暂停") { DownloadManager.pause(r.id) }
            small("取消") { DownloadManager.cancel(r.id) }
        }
        DownloadStatus.PAUSED -> {
            small("继续", primary = true) { DownloadManager.resume(r.id) }
            small("取消") { DownloadManager.cancel(r.id) }
            small("删除") { confirmDeleteDownload(r) }
        }
        DownloadStatus.FAILED, DownloadStatus.CANCELED -> {
            small("重试", primary = true) { DownloadManager.resume(r.id) }
            small("删除") { confirmDeleteDownload(r) }
        }
        DownloadStatus.DONE -> {
            if (r.isApk) small("安装", primary = true) { installApk(r) }
            else small("打开", primary = true) { openDownload(r) }
            small("分享") { shareDownload(r) }
            small("导出") { exportDownload(r) }
            small("删除") { confirmDeleteDownload(r) }
        }
    }
    if (buttons.isNotEmpty()) {
        (buttons.last().layoutParams as LinearLayout.LayoutParams).rightMargin = 0
        addView(LinearLayout(this@downloadCard).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            buttons.forEach { addView(it) }
        })
    }
}

private fun MainActivity.confirmDeleteDownload(r: DownloadRecord) {
    confirm("删除下载", "删除「${r.fileName}」的记录与文件？", "删除") {
        DownloadManager.delete(r.id)
    }
}

/** APK 安装：未授权「安装未知应用」时引导去系统设置授权。 */
private fun MainActivity.installApk(r: DownloadRecord) {
    if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
        confirm(
            "需要安装授权",
            "首次安装需允许本应用安装未知应用。点「去授权」跳系统设置，开启后返回再点安装。",
            "去授权",
        ) {
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName"),
                    )
                )
            }.onFailure { toast("无法打开系统设置，请手动到设置里授权") }
        }
        return
    }
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(DownloadManager.uriFor(r), DownloadLogic.mimeOf(r.fileName))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { startActivity(intent) }
        .onFailure { toast("无法调起系统安装器：${it.message}") }
}

private fun MainActivity.openDownload(r: DownloadRecord) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(DownloadManager.uriFor(r), DownloadLogic.mimeOf(r.fileName))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { startActivity(Intent.createChooser(intent, "打开 ${r.fileName}")) }
        .onFailure { toast("没有可打开此文件的应用") }
}

private fun MainActivity.shareDownload(r: DownloadRecord) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = DownloadLogic.mimeOf(r.fileName)
        putExtra(Intent.EXTRA_STREAM, DownloadManager.uriFor(r))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { startActivity(Intent.createChooser(intent, "分享 ${r.fileName}")) }
        .onFailure { toast("分享失败：${it.message}") }
}

/** 导出到系统下载文件夹（MediaStore，无需存储权限）。 */
private fun MainActivity.exportDownload(r: DownloadRecord) {
    toast("正在导出 ${r.fileName}…")
    Thread {
        try {
            val source = DownloadManager.fileFor(r)
            if (!source.exists()) throw IllegalStateException("文件不存在")
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, r.fileName)
                put(MediaStore.Downloads.MIME_TYPE, DownloadLogic.mimeOf(r.fileName))
                put(MediaStore.Downloads.RELATIVE_PATH, "Download")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法在系统下载文件夹创建文件")
            contentResolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } ?: throw IllegalStateException("无法写入系统下载文件夹")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            contentResolver.update(uri, values, null, null)
            runOnUiThread { toast("已导出到系统下载文件夹：${r.fileName}") }
        } catch (e: Exception) {
            runOnUiThread { toast("导出失败：${e.message}") }
        }
    }.start()
}
