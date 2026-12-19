package com.prism.githubclient.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadLogic
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadStatus
import com.prism.githubclient.core.OfflineLogic
import com.prism.githubclient.core.OfflinePack
import com.prism.githubclient.core.TimeFmt
import com.prism.githubclient.download.DownloadManager
import com.prism.githubclient.offline.OfflineManager

/**
 * 离线包页（v0.14.0）：源码归档 + 最新 Release 附件整包离线保存，
 * 复用下载中心下载/续传；离线查看文件清单与文本、APK 直接安装、删包释放空间。
 */
fun MainActivity.offlineView(): View {
    OfflineManager.init(this)
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun render() {
        holder.removeAllViews()
        val packs = OfflineManager.packs(this)
        val records = DownloadManager.records()
        holder.addView(card(p).apply {
            addView(textView("离线包", 16f, p.text, bold = true))
            addView(textView(
                "把仓库源码归档与最新 Release 附件整包存到本机，断网也能看文件、装 APK。" +
                    "共 ${packs.size} 个包 · 占用 ${DownloadLogic.fmtBytes(OfflineLogic.totalBytes(packs, records))}",
                13.5f, p.textDim,
            ))
        })
        holder.addView(primaryButton("新建离线包") {
            push("新建离线包") { offlineCreateView { render() } }
        })
        if (packs.isEmpty()) {
            holder.addView(emptyState(p, "暂无离线包\n新建一个，把常用仓库源码与安装包存到本机"))
            return
        }
        for (pack in packs) {
            val summary = OfflineLogic.summarize(pack, records)
            holder.addView(card(p).apply {
                addView(textView(pack.fullName, 15.5f, p.text, bold = true))
                addView(textView(
                    "${pack.version} · ${DownloadLogic.fmtBytes(summary.totalBytes)} · " +
                        "${summary.memberCount} 个文件 · ${TimeFmt.format(pack.createdAt, withTime = true)}",
                    12.5f, p.textFaint,
                ))
                addView(spacer(4))
                addView(textView(
                    summary.statusLabel, 13f,
                    when {
                        summary.doneCount == summary.memberCount && summary.memberCount > 0 -> p.success
                        summary.failedCount > 0 || summary.missingCount > 0 -> p.danger
                        else -> p.textDim
                    },
                ))
                setOnClickListener { push(pack.fullName) { offlineDetailView(pack.id) { render() } } }
            })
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

/** 新建离线包：手填 owner/repo 或从我的仓库选；自动取最新 Release 附件。 */
private fun MainActivity.offlineCreateView(after: () -> Unit): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(card(p).apply {
        addView(textView("新建离线包", 16f, p.text, bold = true))
        addView(textView(
            "打包内容：源码归档（最新 Release 标签，无 Release 时用默认分支）+ 最新 Release 全部附件。" +
                "下载走下载中心，支持暂停与断点续传。",
            13.5f, p.textDim,
        ))
    })
    val status = textView("", 13.5f, p.textDim)
    val input = input(p, "owner/repo 或粘贴仓库链接", mono = true)
    col.addView(card(p).apply {
        addView(input)
        addView(spacer(8))
        addView(primaryButton("打包这个仓库") {
            val full = com.prism.githubclient.core.RadarLogic.normalizeRepoInput(input.text.toString())
            if (full == null) {
                toast("格式不对，填 owner/repo")
                return@primaryButton
            }
            createOfflinePack(full.substringBefore('/'), full.substringAfter('/'), status, after)
        })
    })
    col.addView(status)
    col.addView(groupLabel(p, "从我的仓库选"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val page = api.myRepos(1)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (page.items.isEmpty()) inner.addView(emptyState(p, "暂无仓库"))
        inner.addView(groupCard(p, page.items.map { repo ->
            navRow(p, null, repo.fullName, "打包源码 + 最新 Release 附件", trailing = "打包") {
                createOfflinePack(repo.owner, repo.name, status, after)
            }
        }))
        inner
    }
    return scroll
}

private fun MainActivity.createOfflinePack(
    owner: String, name: String,
    status: android.widget.TextView, after: () -> Unit,
) {
    status.text = "正在取 $owner/$name 最新版本信息…"
    Thread {
        try {
            val repo = api.repo(owner, name)
            val latest = runCatching { api.releases(owner, name).firstOrNull { !it.draft } }
                .getOrNull()
            val version = latest?.tag ?: repo.defaultBranch
            val drafts = mutableListOf(
                DownloadRecord(
                    id = "", kind = DownloadKind.ARCHIVE,
                    owner = owner, repo = name, aux1 = "zip", aux2 = version,
                    fileName = "$name-${version.replace('/', '-')}.zip",
                )
            )
            latest?.assets?.forEach { asset ->
                drafts.add(
                    DownloadRecord(
                        id = "", kind = DownloadKind.RELEASE_ASSET,
                        owner = owner, repo = name, refId = asset.id,
                        fileName = asset.name, totalBytes = asset.size,
                    )
                )
            }
            val pack = OfflineManager.createPack(this, owner, name, version, drafts)
            runOnUiThread {
                toast("离线包已创建：${pack.fullName} $version（${drafts.size} 个文件）")
                after()
                push("下载管理") { downloadsView() }
            }
        } catch (e: Exception) {
            runOnUiThread { status.text = "打包失败：${e.message}" }
        }
    }.start()
}

/** 离线包详情：成员状态、文件清单、文本查看、APK 安装、删包。 */
private fun MainActivity.offlineDetailView(packId: String, after: () -> Unit): View {
    OfflineManager.init(this)
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun render() {
        holder.removeAllViews()
        val pack = OfflineManager.packs(this).firstOrNull { it.id == packId }
        if (pack == null) {
            holder.addView(emptyState(p, "离线包不存在或已删除"))
            return
        }
        val records = DownloadManager.records()
        val summary = OfflineLogic.summarize(pack, records)
        holder.addView(card(p).apply {
            addView(textView(pack.fullName, 16f, p.text, bold = true))
            addView(textView(
                "${pack.version} · ${DownloadLogic.fmtBytes(summary.totalBytes)} · " +
                    "${summary.statusLabel} · ${TimeFmt.format(pack.createdAt, withTime = true)}",
                13f, p.textDim,
            ))
        })
        holder.addView(groupLabel(p, "包内文件"))
        val members = OfflineManager.memberRecords(pack)
        if (members.isEmpty()) {
            holder.addView(card(p).apply {
                addView(textView("成员文件已丢失，删包后重新打包。", 14f, p.danger))
            })
        } else {
            holder.addView(groupCard(p, members.map { r ->
                navRow(
                    p, null, r.fileName,
                    "${r.kind.label} · ${DownloadLogic.statusLabel(r.status)} · " +
                        DownloadLogic.fmtBytes(if (r.totalBytes > 0) r.totalBytes else r.doneBytes),
                    trailing = when {
                        r.isApk && r.status == DownloadStatus.DONE -> "安装"
                        r.status == DownloadStatus.DONE -> "已下载"
                        else -> "下载中"
                    },
                ) {
                    when {
                        r.isApk && r.status == DownloadStatus.DONE -> installOfflineApk(r)
                        r.status != DownloadStatus.DONE -> push("下载管理") { downloadsView() }
                        else -> toast("文件已在本机，可在下载管理里打开/导出")
                    }
                }
            }))
        }
        val archive = OfflineManager.archiveFile(pack)
        if (archive != null) {
            holder.addView(primaryButton("离线查看文件清单") {
                push("文件清单") { offlineZipListView(pack, archive) }
            })
        } else {
            holder.addView(card(p).apply {
                addView(textView("源码归档下载完成后，可离线查看文件清单与文本文件。", 13.5f, p.textDim))
            })
        }
        holder.addView(dangerButton(p, "删除离线包并释放空间") {
            confirm(
                "删除离线包",
                "删除 ${pack.fullName} ${pack.version} 及其 ${summary.memberCount} 个文件" +
                    "（${DownloadLogic.fmtBytes(summary.totalBytes)}）？",
                "删除",
            ) {
                OfflineManager.deletePack(this, pack.id)
                toast("已删除，空间已释放")
                after()
                onBackPressed()
            }
        })
    }

    val listener = DownloadManager.Listener { runOnUiThread { render() } }
    holder.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = DownloadManager.addListener(listener)
        override fun onViewDetachedFromWindow(v: View) = DownloadManager.removeListener(listener)
    })
    render()
    return scroll
}

/** zip 文件清单：目录/文件列表，文本文件点开离线读。 */
private fun MainActivity.offlineZipListView(pack: OfflinePack, archive: java.io.File): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    holder.addView(textView("读取清单中…", 14f, p.textDim))
    Thread {
        val result = runCatching { OfflineManager.listZipEntries(archive) }
        runOnUiThread {
            holder.removeAllViews()
            val entries = result.getOrElse {
                holder.addView(card(p).apply {
                    addView(textView("读取失败：${it.message}", 14f, p.danger))
                })
                return@runOnUiThread
            }
            holder.addView(textView(
                "${pack.fullName} ${pack.version} · ${entries.size} 项" +
                    if (entries.size >= OfflineLogic.MAX_ZIP_ENTRIES) "（已截断）" else "",
                13f, p.textFaint,
            ))
            holder.addView(spacer(6))
            holder.addView(groupCard(p, entries.map { e ->
                val text = !e.isDir && OfflineLogic.isTextFile(e.displayPath, e.size)
                navRow(
                    p, null,
                    if (e.isDir) "${e.displayPath}/" else e.displayPath,
                    if (e.isDir) "目录" else DownloadLogic.fmtBytes(e.size) +
                        if (text) " · 点按离线查看" else "",
                    trailing = if (text) "查看" else null,
                ) {
                    if (text) push(e.displayPath.substringAfterLast('/')) {
                        offlineZipTextView(archive, e.entryName, e.displayPath)
                    }
                }
            }))
        }
    }.start()
    return scroll
}

private fun MainActivity.offlineZipTextView(
    archive: java.io.File, entryName: String, displayPath: String,
): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    holder.addView(textView(displayPath, 13f, p.textFaint))
    holder.addView(spacer(6))
    val body = textView("读取中…", 13f, p.text, mono = true)
    holder.addView(card(p).apply { addView(body) })
    Thread {
        val result = runCatching { OfflineManager.readZipText(archive, entryName) }
        runOnUiThread {
            body.text = result.getOrElse { "读取失败：${it.message}" }
        }
    }.start()
    return scroll
}

private fun MainActivity.installOfflineApk(r: DownloadRecord) {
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
