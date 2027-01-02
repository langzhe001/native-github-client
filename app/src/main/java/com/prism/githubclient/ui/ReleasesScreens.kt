package com.prism.githubclient.ui

import android.app.Dialog
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Release
import com.prism.githubclient.api.ReleaseAsset
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.createRelease
import com.prism.githubclient.api.deleteRelease
import com.prism.githubclient.api.deleteReleaseAsset
import com.prism.githubclient.api.deleteTag
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.api.generateReleaseNotes
import com.prism.githubclient.api.listTags
import com.prism.githubclient.api.updateRelease
import com.prism.githubclient.api.uploadReleaseAsset
import com.prism.githubclient.api.releaseById
import com.prism.githubclient.api.renameReleaseAsset
import com.prism.githubclient.core.RepoTailLogic

/**
 * Releases 管理 UI（第二批）：列表+标签 / 新建编辑表单 / 详情+附件。
 * 全部为 MainActivity 扩展函数，接入时在调用处 import 本包对应函数即可。
 * 附件字节只在本机内存与 GitHub 官方域名之间流动，不落日志。
 */

private const val MAX_ASSET_BYTES = 256L * 1024 * 1024

private fun fmtAssetSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
}

/** 按扩展名粗判附件 Content-Type；判不准一律 octet-stream。 */
private fun assetContentType(fileName: String): String =
    when (fileName.substringAfterLast('.', "").lowercase()) {
        "apk" -> "application/vnd.android.package-archive"
        "zip" -> "application/zip"
        "gz", "tgz" -> "application/gzip"
        "tar" -> "application/x-tar"
        "txt", "md", "log" -> "text/plain"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        else -> "application/octet-stream"
    }

private fun MainActivity.assetDisplayName(uri: Uri): String? {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return c.getString(idx)
        }
    }
    return null
}

/** 限量读字节：边读边计数，超限立即抛错，不把超大附件整吞进内存。 */
private fun MainActivity.readAssetBytes(uri: Uri, label: String): ByteArray {
    val input = contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("无法打开：$label")
    input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            if (out.size() + n > MAX_ASSET_BYTES) {
                throw IllegalStateException("$label 超过上限 ${fmtAssetSize(MAX_ASSET_BYTES)}，已中止")
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/** Releases 首页：Release 列表 + 新建入口 + 标签列表（可删 tag）。 */
fun MainActivity.releasesHomeView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "Releases", "${repo.fullName} 的发布版本与标签，点版本看附件与发布说明。",
    ))
    col.addView(groupedSection(p, "新建", R.drawable.ic_tag, listOf(
        navRow(p, R.drawable.ic_tag, "新建 Release", "填写标签、名称与发布说明后创建") {
            push("新建 Release") { releaseEditView(repo, null) }
        },
    )))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val releases = api.releases(repo.owner, repo.name)
            val tags = api.listTags(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (releases.isEmpty()) {
                inner.addView(groupedSection(p, "Releases", R.drawable.ic_tag, listOf(
                    navRow(p, R.drawable.ic_tag, "暂无 Release", "点上方新建第一个发布版本") {},
                )))
            } else {
                inner.addView(groupedSection(
                    p, "Releases（${releases.size}）", R.drawable.ic_tag,
                    releases.map { rel ->
                        val marks = listOfNotNull(
                            rel.tag,
                            if (rel.draft) "草稿" else null,
                            if (rel.prerelease) "预发布" else null,
                            "附件 ${rel.assets.size}",
                            relativeTime(rel.publishedAt).takeIf { it.isNotBlank() },
                        ).joinToString("  ·  ")
                        navRow(
                            p, R.drawable.ic_tag,
                            rel.name?.takeIf { it.isNotBlank() } ?: rel.tag,
                            marks,
                            trailing = if (rel.draft) "草稿" else if (rel.prerelease) "预发布" else null,
                        ) {
                            push(rel.name?.takeIf { it.isNotBlank() } ?: rel.tag) {
                                releaseDetailView(repo, rel)
                            }
                        }
                    },
                ))
            }
            if (tags.isEmpty()) {
                inner.addView(groupedSection(p, "标签", R.drawable.ic_tag, listOf(
                    navRow(p, R.drawable.ic_tag, "暂无标签", "创建 Release 时可同时新建标签") {},
                )))
            } else {
                inner.addView(groupedSection(
                    p, "标签（${tags.size}）", R.drawable.ic_tag,
                    tags.map { tag ->
                        navRow(
                            p, R.drawable.ic_tag, tag.name,
                            if (tag.sha.isNotBlank()) tag.sha.take(7) else null,
                            trailing = "删除", danger = true,
                        ) {
                            confirm(
                                "删除标签",
                                "删除 tag「${tag.name}」？对应 Release 不会被删，但其 tag 关联会失效。此操作不可撤销。",
                                "删除",
                            ) {
                                Thread {
                                    try {
                                        api.deleteTag(repo.owner, repo.name, tag.name)
                                        runOnUiThread {
                                            toast("标签 ${tag.name} 已删除")
                                            load()
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread { toast("删除失败：${e.message}") }
                                    }
                                }.start()
                            }
                        }
                    },
                ))
            }
            inner
        }
    }
    load()
    return scroll
}

/** 新建 / 编辑 Release 表单；[existing] 为 null 即新建。保存成功 toast 并回退。 */
fun MainActivity.releaseEditView(repo: Repo, existing: Release?): View {
    val (scroll, col) = scrollColumn(p)
    val isNew = existing == null
    col.addView(pageHeader(
        p, if (isNew) "新建 Release" else "编辑 Release",
        if (isNew) "tag 不存在时将在目标提交上新建；已存在则挂到该 tag。"
        else "改 tag 会把 Release 挂到新 tag 上。",
    ))

    val tagInput = input(p, "如 v1.0.0", existing?.tag ?: "", mono = true)
    val targetInput = input(p, repo.defaultBranch, "", mono = true)
    val nameInput = input(p, "Release 名称", existing?.name ?: "")
    val bodyInput = input(p, "发布说明…", existing?.body ?: "", minLines = 6)
    col.addView(groupLabel(p, "基本信息", R.drawable.ic_tag))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标签（tag）")); addView(tagInput)
        addView(fieldLabel(p, "目标分支 / 提交（留空为默认分支 ${repo.defaultBranch}）"))
        addView(targetInput)
        addView(fieldLabel(p, "名称（留空用 tag 名）")); addView(nameInput)
        addView(fieldLabel(p, "正文（Markdown）")); addView(bodyInput)
    })

    val (draftRow, draftSwitch) = switchRow(
        p, "草稿", "草稿不对公众可见，附件可先上传再发布", existing?.draft ?: false,
    )
    val (preRow, preSwitch) = switchRow(
        p, "预发布", "标记为预发布版，不算最新正式版", existing?.prerelease ?: false,
    )
    val optionRows = mutableListOf<View>(draftRow, preRow)
    var generateSwitch: android.widget.Switch? = null
    if (isNew) {
        val (genRow, genSwitch) = switchRow(
            p, "自动生成发布说明",
            "保存时由 GitHub 按提交/PR 生成；与上方正文同时填写时正文在前、生成内容在后",
            false,
        )
        generateSwitch = genSwitch
        optionRows.add(genRow)
    }
    col.addView(groupedSection(p, "发布选项", R.drawable.ic_check, optionRows))

    val status = textView("", 14f, p.textDim)
    col.addView(groupedSection(p, "发布说明", R.drawable.ic_note, listOf(
        navRow(p, R.drawable.ic_note, "生成说明预览", "按标签与目标生成并填入正文，可再编辑") {
        val tag = tagInput.text.toString().trim()
        if (tag.isEmpty()) {
            status.text = "请先填写标签，再生成说明预览"
            return@navRow
        }
        val target = targetInput.text.toString().trim().takeIf { it.isNotEmpty() }
        var generated = ""
        runBg(status, "正在生成说明…", work = {
            generated = api.generateReleaseNotes(repo.owner, repo.name, tag, target, null)
            "已生成说明预览并填入正文，可再编辑"
        }, after = { bodyInput.setText(generated) })
        },
    )))

    col.addView(primaryButton(if (isNew) "创建 Release" else "保存修改") {
        val tag = tagInput.text.toString().trim()
        if (tag.isEmpty()) {
            status.text = "标签不能为空"
            return@primaryButton
        }
        val target = targetInput.text.toString().trim().takeIf { it.isNotEmpty() }
        val releaseName = nameInput.text.toString().trim().takeIf { it.isNotEmpty() }
        val body = bodyInput.text.toString().takeIf { it.isNotBlank() }
        status.text = if (isNew) "创建中…" else "保存中…"
        Thread {
            try {
                if (isNew) {
                    api.createRelease(
                        repo.owner, repo.name, tag, target, releaseName, body,
                        draftSwitch.isChecked, preSwitch.isChecked,
                        generateSwitch?.isChecked ?: false,
                    )
                } else {
                    api.updateRelease(
                        repo.owner, repo.name, existing.id, tag, target,
                        releaseName ?: "", body ?: "",
                        draftSwitch.isChecked, preSwitch.isChecked,
                    )
                }
                runOnUiThread {
                    toast(if (isNew) "Release $tag 已创建" else "Release $tag 已保存")
                    onBackPressed()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "失败：${e.message}" }
            }
        }.start()
    })
    col.addView(status)

    if (!isNew) {
        col.addView(groupedSection(p, "危险区", R.drawable.ic_note, listOf(
            navRow(
                p, R.drawable.ic_note, "删除此 Release",
                "删除 Release 及其全部附件，tag 本身保留，不可撤销", danger = true,
            ) {
            confirmTyped(
                "删除 Release",
                "删除 Release「${existing.name?.takeIf { it.isNotBlank() } ?: existing.tag}」及其全部附件？tag 本身保留。此操作不可撤销。",
                existing.tag, "删除",
            ) {
                status.text = "删除中…"
                Thread {
                    try {
                        api.deleteRelease(repo.owner, repo.name, existing.id)
                        runOnUiThread {
                            toast("Release ${existing.tag} 已删除")
                            onBackPressed()
                        }
                    } catch (e: Exception) {
                        runOnUiThread { status.text = "删除失败：${e.message}" }
                    }
                }.start()
            }
            },
        )))
    }
    return scroll
}

/** Release 详情：Markdown 正文 + 附件下载/改名/删除/上传 + 编辑入口 + 按 ID 单取刷新。 */
fun MainActivity.releaseDetailView(repo: Repo, release: Release): View {
    val (scroll, col) = scrollColumn(p)
    var current = release
    val headerHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun renderHeader() {
        headerHolder.removeAllViews()
        val marks = listOfNotNull(
            current.tag,
            if (current.draft) "草稿" else null,
            if (current.prerelease) "预发布" else null,
            relativeTime(current.publishedAt, withTime = true).takeIf { it.isNotBlank() },
        ).joinToString("  ·  ")
        headerHolder.addView(pageHeader(
            p, current.name?.takeIf { it.isNotBlank() } ?: current.tag, marks,
        ))
        headerHolder.addView(heroCard(p).apply {
            addView(LinearLayout(this@releaseDetailView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(badge(p, current.tag, p.accentSoft, p.accent).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { rightMargin = dp(6) }
                })
                if (current.draft) {
                    addView(badge(p, "草稿", p.amberSoft, p.amber).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { rightMargin = dp(6) }
                    })
                }
                if (current.prerelease) {
                    addView(badge(p, "预发布", p.surfaceMuted, p.textDim))
                }
            })
            addView(spacer(10))
            if (!current.body.isNullOrBlank()) {
                addView(markdownView(current.body!!, repo.mdCtx()))
            } else {
                addView(textView("（无发布说明）", 14f, p.textDim))
            }
        })
    }
    renderHeader()
    col.addView(headerHolder)
    col.addView(groupedSection(p, "操作", R.drawable.ic_tag, listOf(
        navRow(p, R.drawable.ic_tag, "编辑 Release", "修改标签、名称、正文与发布选项") {
            push("编辑 Release") { releaseEditView(repo, current) }
        },
    )))

    col.addView(groupLabel(p, "附件", R.drawable.ic_download))
    val status = textView("", 14f, p.textDim)
    val assetsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(assetsHolder)
    val assets = release.assets.toMutableList()

    fun renderAssets() {
        assetsHolder.removeAllViews()
        if (assets.isEmpty()) {
            assetsHolder.addView(emptyState(p, "暂无附件"))
            return
        }
        for (asset in assets.toList()) {
            val rows = mutableListOf<View>()
            rows.add(keyValueRow(
                p, "大小 / 下载次数",
                "${fmtAssetSize(asset.size)} · 下载 ${asset.downloadCount}",
            ))
            rows.add(navRow(p, R.drawable.ic_download, "下载", downloadEntrySubtitle()) {
                    enqueueDownload(DownloadRecord(
                        id = "", kind = DownloadKind.RELEASE_ASSET,
                        owner = repo.owner, repo = repo.name, refId = asset.id,
                        fileName = asset.name, totalBytes = asset.size,
                    ))
            })
            rows.add(navRow(p, R.drawable.ic_text, "改名", "下载链接随之变化") {
                    val edit = input(p, "新附件名", asset.name, mono = true)
                    // 底部弹层（与 Widgets.confirm 同骨架：悬浮玻璃面+抓手+按钮栈）
                    lateinit var dialog: Dialog
                    val sheet = LinearLayout(this@releaseDetailView).apply {
                        orientation = LinearLayout.VERTICAL
                        background = floatingGlass(p, 28)
                        elevation = dp(p.barElevationDp).toFloat()
                        clipToOutline = true
                        setPadding(dp(20), dp(10), dp(20), dp(20))
                        addView(View(this@releaseDetailView).apply {
                            background = rounded(p.textFaint, Palette.R_PILL)
                            layoutParams = LinearLayout.LayoutParams(dp(40), dp(4)).apply {
                                gravity = Gravity.CENTER_HORIZONTAL
                                bottomMargin = dp(14)
                            }
                        })
                        addView(textView(
                            "附件改名", Palette.T_HEADLINE, p.text, bold = true,
                        ))
                        addView(spacer(Palette.SPACE_S))
                        addView(textView(
                            "把附件「${asset.name}」改名为（下载链接随之变化）：",
                            Palette.T_BODY_SMALL, p.textDim,
                        ))
                        addView(spacer(Palette.SPACE_M))
                        addView(edit)
                        addView(spacer(Palette.SPACE_L))
                        addView(accentButton(p, "改名") {
                            val newName = edit.text.toString().trim()
                            dialog.dismiss()
                            RepoTailLogic.validateAssetName(newName)?.let {
                                status.text = it
                                return@accentButton
                            }
                            if (newName == asset.name) return@accentButton
                            status.text = "正在改名…"
                            Thread {
                                try {
                                    val renamed = api.renameReleaseAsset(
                                        repo.owner, repo.name, asset.id, newName)
                                    runOnUiThread {
                                        val idx = assets.indexOfFirst { it.id == asset.id }
                                        if (idx >= 0) assets[idx] = renamed
                                        status.text = "已改名为 ${renamed.name}"
                                        renderAssets()
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread { status.text = "改名失败：${e.message}" }
                                }
                            }.start()
                        })
                        addView(outlineButton(p, "取消") { dialog.dismiss() })
                    }
                    dialog = Dialog(this@releaseDetailView)
                    dialog.setContentView(sheet)
                    dialog.window?.apply {
                        setBackgroundDrawable(
                            android.graphics.drawable.ColorDrawable(
                                android.graphics.Color.TRANSPARENT,
                            ),
                        )
                        setLayout(
                            android.view.WindowManager.LayoutParams.MATCH_PARENT,
                            android.view.WindowManager.LayoutParams.WRAP_CONTENT,
                        )
                        setGravity(Gravity.BOTTOM)
                    }
                    (sheet.layoutParams as? android.view.ViewGroup.MarginLayoutParams)
                        ?.apply {
                            leftMargin = dp(12); rightMargin = dp(12)
                            bottomMargin = dp(12)
                        }
                    dialog.show()
            })
            rows.add(navRow(p, R.drawable.ic_note, "删除", "删除此附件，不可撤销", danger = true) {
                    confirm(
                        "删除附件",
                        "删除附件「${asset.name}」？此操作不可撤销。",
                        "删除",
                    ) {
                        status.text = "正在删除 ${asset.name}…"
                        Thread {
                            try {
                                api.deleteReleaseAsset(repo.owner, repo.name, asset.id)
                                runOnUiThread {
                                    assets.removeAll { it.id == asset.id }
                                    status.text = "已删除 ${asset.name}"
                                    renderAssets()
                                }
                            } catch (e: Exception) {
                                runOnUiThread { status.text = "删除失败：${e.message}" }
                            }
                        }.start()
                    }
            })
            assetsHolder.addView(groupedSection(p, asset.name, R.drawable.ic_download, rows))
        }
    }
    renderAssets()

    val uploadStatusCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "附件操作", R.drawable.ic_download, listOf(
        navRow(p, R.drawable.ic_check, "刷新详情（按 ID 单取）", "重新读取 Release 与附件列表") {
        status.text = "正在刷新 Release #${current.id}…"
        Thread {
            try {
                val fresh = api.releaseById(repo.owner, repo.name, current.id)
                runOnUiThread {
                    current = fresh
                    renderHeader()
                    assets.clear()
                    assets.addAll(fresh.assets)
                    renderAssets()
                    status.text = "已刷新到最新详情（附件 ${fresh.assets.size} 个）"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "刷新失败：${e.message}" }
            }
        }.start()
        },
        navRow(p, R.drawable.ic_download, "上传附件", "可多选文件，逐个上传并显示进度") {
        pickFiles(true) { uris ->
            if (uris.isEmpty()) return@pickFiles
            uploadStatusCol.removeAllViews()
            val rows = uris.map { uri ->
                val label = assetDisplayName(uri) ?: uri.lastPathSegment ?: "附件"
                val tv = textView("$label：等待上传…", 14f, p.textDim)
                Triple(uri, label, tv)
            }
            uploadStatusCol.addView(groupedSection(
                p, "上传进度（${rows.size}）", R.drawable.ic_download,
                rows.map { (_, _, tv) ->
                    LinearLayout(this@releaseDetailView).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(16), dp(12), dp(16), dp(12))
                        tag = Palette.PAD_CARD_H
                        addView(tv)
                    }
                },
            ))
            Thread {
                for ((uri, label, tv) in rows) {
                    try {
                        runOnUiThread { tv.text = "$label：读取中…" }
                        val bytes = readAssetBytes(uri, label)
                        runOnUiThread {
                            tv.text = "$label：上传中…（${fmtAssetSize(bytes.size.toLong())}）"
                        }
                        val uploaded: ReleaseAsset = api.uploadReleaseAsset(
                            repo.owner, repo.name, release.id, label, bytes,
                            assetContentType(label),
                        )
                        runOnUiThread {
                            tv.text = "$label：上传成功"
                            assets.removeAll { it.id == uploaded.id }
                            assets.add(uploaded)
                            renderAssets()
                        }
                    } catch (e: Exception) {
                        runOnUiThread { tv.text = "$label：失败：${e.message}" }
                    }
                }
            }.start()
        }
        },
    )))
    col.addView(uploadStatusCol)
    col.addView(status)
    return scroll
}
