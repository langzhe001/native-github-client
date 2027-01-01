package com.prism.githubclient.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.UploadFile
import com.prism.githubclient.api.ZipExtract
import com.prism.githubclient.api.atomicCommit
import com.prism.githubclient.api.createOrUpdateFile
import com.prism.githubclient.api.deleteFile
import com.prism.githubclient.api.fileSha
import com.prism.githubclient.api.renameFile
import com.prism.githubclient.core.Paths
import com.prism.githubclient.net.ApiException

/**
 * 文件写面 UI（1b 第一批）：上传 / 新建 / 编辑 / 文件操作。
 * 全部为 MainActivity 扩展函数，接入时在调用处 import 本包对应函数即可。
 *
 * 口径：单文件上限 25MB、单次总上限 100MB；每条最终路径过
 * [Paths.validateRepoPath]，workflow 路径与敏感文件名红色警告且须确认；
 * 文件字节只在本机内存与 GitHub 官方 API 之间流动，不落日志。
 */

private const val MAX_SINGLE_BYTES = 25L * 1024 * 1024
private const val MAX_TOTAL_BYTES = 100L * 1024 * 1024
private const val MAX_PICK_FILES = 2000
private const val LIST_RENDER_CAP = 200

private fun fmtSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
}

private data class PathCheck(
    val normalized: List<String>,
    val errors: List<String>,
    val warnings: List<String>,
)

private fun checkPaths(paths: List<String>): PathCheck {
    val normalized = mutableListOf<String>()
    val errors = mutableListOf<String>()
    val warnings = mutableListOf<String>()
    for (path in paths) {
        when (val r = Paths.validateRepoPath(path)) {
            is Paths.Result.Bad -> errors.add("$path（${r.reason}）")
            is Paths.Result.Ok -> {
                normalized.add(r.normalized)
                val tags = mutableListOf<String>()
                if (r.isWorkflow) tags.add("workflow 路径，提交后可能触发 Actions")
                if (r.sensitiveName) tags.add("敏感文件名，请确认不是密钥/凭据")
                if (tags.isNotEmpty()) warnings.add("${r.normalized}（${tags.joinToString("；")}）")
            }
        }
    }
    val dup = normalized.groupBy { it }.filterValues { it.size > 1 }.keys
    for (d in dup) errors.add("$d（路径重复）")
    return PathCheck(normalized, errors, warnings)
}

/** 有 workflow/敏感警告时先弹确认框，用户点头才执行 [action]。 */
private fun MainActivity.confirmIfRisky(check: PathCheck, action: () -> Unit) {
    if (check.warnings.isEmpty()) {
        action()
    } else {
        confirm(
            "风险确认",
            "以下路径需特别确认：\n" + check.warnings.joinToString("\n") + "\n\n确定继续？",
            "仍要继续",
        ) { action() }
    }
}

/** 目标目录 + 相对路径拼最终路径；目录为空即根目录。 */
private fun joinDir(dirRaw: String, rel: String): String {
    val dir = dirRaw.trim().trim('/')
    return if (dir.isEmpty()) rel else "$dir/$rel"
}

private fun MainActivity.displayName(uri: Uri): String? {
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) {
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) return c.getString(idx)
        }
    }
    return null
}

/** 限量读字节：边读边计数，超限立即抛错，不把超大文件整吞进内存。 */
private fun MainActivity.readUriLimited(uri: Uri, maxBytes: Long, label: String): ByteArray {
    val input = contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("无法打开：$label")
    input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = stream.read(buf)
            if (n < 0) break
            if (out.size() + n > maxBytes) {
                throw IllegalStateException(
                    "$label 超过上限 ${fmtSize(maxBytes)}，已中止本次选择"
                )
            }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }
}

/**
 * 按相对路径清单批量读字节，逐项校验路径与大小；
 * 任一项出错整批中止并列明全部错误，避免悄悄少传。
 */
private fun MainActivity.readUploads(items: List<Pair<String, Uri>>): List<UploadFile> {
    if (items.isEmpty()) throw IllegalStateException("没有选中任何文件")
    if (items.size > MAX_PICK_FILES) {
        throw IllegalStateException("文件数 ${items.size} 超过上限 $MAX_PICK_FILES")
    }
    val errors = mutableListOf<String>()
    val files = mutableListOf<UploadFile>()
    var total = 0L
    for ((rel, uri) in items) {
        when (val r = Paths.validateRepoPath(rel)) {
            is Paths.Result.Bad -> {
                errors.add("$rel（${r.reason}）")
                continue
            }
            is Paths.Result.Ok -> Unit
        }
        try {
            val bytes = readUriLimited(uri, MAX_SINGLE_BYTES, rel)
            total += bytes.size
            if (total > MAX_TOTAL_BYTES) {
                errors.add("总大小超过上限 ${fmtSize(MAX_TOTAL_BYTES)}（已读 ${fmtSize(total)}）")
                break
            }
            files.add(UploadFile(rel, bytes))
        } catch (e: Exception) {
            errors.add(e.message ?: "读取失败：$rel")
        }
    }
    if (errors.isNotEmpty()) {
        throw IllegalStateException(errors.joinToString("\n"))
    }
    return files
}

/**
 * 递归遍历 SAF 目录树（框架 DocumentsContract，无 androidx 依赖），
 * 返回 相对路径 -> 文档 Uri 清单。深度与文件数均设上限。
 */
private fun MainActivity.collectTree(treeUri: Uri): List<Pair<String, Uri>> {
    val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
    val out = mutableListOf<Pair<String, Uri>>()

    fun walk(parentDocId: String, prefix: String, depth: Int) {
        if (depth > 32) throw IllegalStateException("目录层级过深（超过 32 层）")
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        data class Row(val docId: String, val name: String, val mime: String?)
        val rows = mutableListOf<Row>()
        contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            while (c.moveToNext()) {
                val docId = c.getString(idIdx) ?: continue
                val name = c.getString(nameIdx) ?: continue
                rows.add(Row(docId, name, c.getString(mimeIdx)))
            }
        } ?: throw IllegalStateException("无法读取所选目录")
        for (row in rows) {
            if (row.mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                walk(row.docId, "$prefix${row.name}/", depth + 1)
            } else {
                out.add(
                    "$prefix${row.name}" to
                        DocumentsContract.buildDocumentUriUsingTree(treeUri, row.docId)
                )
                if (out.size > MAX_PICK_FILES) {
                    throw IllegalStateException("目录内文件数超过上限 $MAX_PICK_FILES")
                }
            }
        }
    }

    walk(rootDocId, "", 0)
    return out
}


/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.uploadFieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

/** 状态/说明文案行：与分组卡同缩进。 */
private fun MainActivity.uploadStatusRow(status: TextView): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(10))
        addView(status)
    }

private fun MainActivity.uploadNote(text: String): View =
    textView(text, Palette.T_CAPTION, p.textFaint).apply {
        setPadding(dp(6), dp(2), dp(6), dp(10))
    }

/** 待上传文件行：彩色图标片 + 路径（等宽）+ 大小；风险路径标红。 */
private fun MainActivity.uploadFileRow(path: String, size: String, risky: Boolean): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(10), dp(14), dp(10))
        tag = Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
        val (chipBg, chipFg) = if (risky) p.dangerSoft to p.danger
            else p.chipColors(R.drawable.ic_file)
        addView(LinearLayout(this@uploadFileRow).apply {
            gravity = Gravity.CENTER
            background = rounded(chipBg, Palette.R_CHIP)
            layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
                .apply { rightMargin = dp(Palette.ICON_GAP) }
            addView(android.widget.ImageView(this@uploadFileRow).apply {
                setImageResource(R.drawable.ic_file)
                setColorFilter(chipFg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
            })
        })
        addView(textView(
            path, Palette.T_BODY_SMALL, if (risky) p.danger else p.text, mono = true, maxLines = 2,
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(textView(size, Palette.T_CAPTION, p.textFaint, maxLines = 1).apply {
            setPadding(dp(8), 0, 0, 0)
        })
    }

// ---------- 上传屏 ----------

fun MainActivity.uploadView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    var pending: List<UploadFile> = emptyList()

    val dirInput = input(p, "目标目录，留空为根目录，如 docs/assets")
    val messageInput = input(p, "提交信息", initial = "Upload files")
    val listContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val status = textView("", 14f, p.textDim)

    fun renderPending() {
        listContainer.removeAllViews()
        if (pending.isEmpty()) {
            listContainer.addView(groupLabel(p, "待上传清单", R.drawable.ic_file))
            listContainer.addView(emptyState(p, "尚未选择文件"))
            return
        }
        val finals = pending.map { joinDir(dirInput.text.toString(), it.path) }
        val check = checkPaths(finals)
        val warnPaths = check.warnings.map { it.substringBefore("（") }.toSet()
        val total = pending.sumOf { it.bytes.size.toLong() }
        val rows = mutableListOf<View>()
        rows.add(keyValueRow(
            p, "待上传 ${pending.size} 个文件",
            "${fmtSize(total)} · ${repo.defaultBranch}",
        ))
        pending.take(LIST_RENDER_CAP).forEachIndexed { i, file ->
            val finalPath = finals[i]
            val risky = finalPath in warnPaths ||
                check.errors.any { it.startsWith("$finalPath（") }
            rows.add(uploadFileRow(finalPath, fmtSize(file.bytes.size.toLong()), risky))
        }
        if (pending.size > LIST_RENDER_CAP) {
            rows.add(keyValueRow(p, "…其余 ${pending.size - LIST_RENDER_CAP} 个未逐行显示", ""))
        }
        listContainer.addView(groupedSection(p, "待上传清单", R.drawable.ic_file, rows))
        for (w in check.warnings) {
            listContainer.addView(banner(p, "警告：$w", BannerKind.WARNING))
        }
        for (e in check.errors) {
            listContainer.addView(banner(p, "错误：$e", BannerKind.DANGER))
        }
    }

    fun onPicked(work: () -> List<UploadFile>) {
        status.text = "读取中…"
        Thread {
            try {
                val files = work()
                runOnUiThread {
                    pending = files
                    renderPending()
                    status.text = "已选 ${files.size} 个文件，确认清单后点上传"
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "选择失败：\n${e.message}" }
            }
        }.start()
    }

    fun doUpload() {
        if (pending.isEmpty()) {
            status.text = "请先选择文件"
            return
        }
        val finals = pending.map { joinDir(dirInput.text.toString(), it.path) }
        val check = checkPaths(finals)
        if (check.errors.isNotEmpty()) {
            status.text = "路径有误，已中止：\n" + check.errors.joinToString("\n")
            renderPending()
            return
        }
        val message = messageInput.text.toString().trim().ifEmpty { "Upload files" }
        val files = pending.mapIndexed { i, f -> UploadFile(check.normalized[i], f.bytes) }
        confirmIfRisky(check) {
            runBg(status, "上传中…（${files.size} 个文件，原子提交）", {
                val sha = api.atomicCommit(repo.owner, repo.name, repo.defaultBranch, files, message)
                "上传成功，提交 ${sha.take(7)}（${files.size} 个文件）"
            }) {
                pending = emptyList()
                renderPending()
                toast("上传成功")
            }
        }
    }

    dirInput.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun afterTextChanged(s: Editable?) = renderPending()
    })

    col.addView(pageHeader(p, "上传文件", "${repo.fullName} · 分支 ${repo.defaultBranch}"))
    col.addView(groupedSection(p, "目标", R.drawable.ic_folder, listOf(
        uploadFieldRow("目标目录", dirInput),
        uploadFieldRow("提交信息", messageInput),
    )))
    col.addView(groupLabel(p, "选择来源", R.drawable.ic_download))
    val sourceRows = mutableListOf<View>()
    sourceRows.add(navRow(p, R.drawable.ic_file, "选择多个文件", "可多选，原子提交") {
        pickFiles(true) { uris ->
            if (uris.isEmpty()) return@pickFiles
            onPicked {
                val items = uris.mapIndexed { i, uri ->
                    (displayName(uri) ?: "file-${i + 1}") to uri
                }
                readUploads(items)
            }
        }
    })
    sourceRows.add(navRow(p, R.drawable.ic_folder, "选择整个目录", "保留目录结构") {
        pickTree { uris ->
            val treeUri = uris.firstOrNull() ?: return@pickTree
            onPicked { readUploads(collectTree(treeUri)) }
        }
    })
    sourceRows.add(navRow(p, R.drawable.ic_download, "选择压缩包（zip）", "解压后按路径上传") {
        pickFiles(false) { uris ->
            val uri = uris.firstOrNull() ?: return@pickFiles
            onPicked {
                val zipBytes = readUriLimited(
                    uri, MAX_TOTAL_BYTES, displayName(uri) ?: "压缩包"
                )
                val entries = ZipExtract.extract(zipBytes)
                if (entries.isEmpty()) throw IllegalStateException("压缩包内没有文件")
                val oversize = entries.filter { it.bytes.size > MAX_SINGLE_BYTES }
                if (oversize.isNotEmpty()) {
                    throw IllegalStateException(
                        oversize.joinToString("\n") {
                            "${it.path}（${fmtSize(it.bytes.size.toLong())}）超过单文件上限 ${fmtSize(MAX_SINGLE_BYTES)}"
                        }
                    )
                }
                entries.map { UploadFile(it.path, it.bytes) }
            }
        }
    })
    col.addView(groupCard(p, sourceRows))
    col.addView(listContainer)
    col.addView(primaryButton("上传") { doUpload() })
    col.addView(uploadStatusRow(status))
    col.addView(uploadNote(
        "单文件上限 ${fmtSize(MAX_SINGLE_BYTES)}，单次总上限 ${fmtSize(MAX_TOTAL_BYTES)}；" +
            "多文件以一次原子提交落地，远端已更新时会报错请重试，不会强推覆盖。",
    ))
    renderPending()
    return scroll
}

// ---------- 新建文件 ----------

fun MainActivity.newFileView(repo: Repo, dir: String): View {
    val (scroll, col) = scrollColumn(p)
    val prefix = dir.trim().trim('/').let { if (it.isEmpty()) "" else "$it/" }
    val pathInput = input(p, "文件路径，如 docs/note.md", initial = prefix, mono = true)
    val contentInput = input(p, "文件内容", mono = true, minLines = 12)
    val messageInput = input(p, "提交信息，留空自动生成")
    val status = textView("", 14f, p.textDim)

    col.addView(pageHeader(p, "新建文件", repo.fullName))
    col.addView(groupedSection(p, "文件", R.drawable.ic_file, listOf(
        uploadFieldRow("路径", pathInput),
        uploadFieldRow("内容", contentInput),
        uploadFieldRow("提交信息", messageInput),
    )))
    col.addView(primaryButton("保存") {
        val path = pathInput.text.toString().trim()
        val check = checkPaths(listOf(path))
        if (check.errors.isNotEmpty()) {
            status.text = "路径有误：\n" + check.errors.joinToString("\n")
            return@primaryButton
        }
        val normalized = check.normalized.first()
        val message = messageInput.text.toString().trim().ifEmpty { "Create $normalized" }
        val bytes = contentInput.text.toString().toByteArray(Charsets.UTF_8)
        confirmIfRisky(check) {
            runBg(status, "保存中…", {
                api.createOrUpdateFile(
                    repo.owner, repo.name, normalized, bytes, message,
                    branch = repo.defaultBranch, sha = null,
                )
                "已创建 $normalized"
            }) {
                toast("已创建 $normalized")
                onBackPressed()
            }
        }
    })
    col.addView(uploadStatusRow(status))
    col.addView(uploadNote("若该路径已存在，GitHub 会报错且不会覆盖现有文件。"))
    return scroll
}

// ---------- 编辑文件 ----------

fun MainActivity.editFileView(repo: Repo, path: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "编辑文件", path))
    col.addView(holder)
    async(holder) {
        val text = api.fileText(repo.owner, repo.name, path, repo.defaultBranch)
        val sha = api.fileSha(repo.owner, repo.name, path, repo.defaultBranch)
            ?: throw IllegalStateException("文件不存在或已被删除")
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val contentInput = input(p, "文件内容", initial = text, mono = true, minLines = 14)
        val messageInput = input(p, "提交信息，留空自动生成")
        val status = textView(
            if (text.contains('\uFFFD')) "注意：内容含无法解码字符，可能不是纯文本文件，保存可能损坏原文件" else "",
            14f, p.danger,
        )
        inner.addView(groupedSection(p, "内容", R.drawable.ic_note, listOf(
            uploadFieldRow("内容", contentInput),
            uploadFieldRow("提交信息", messageInput),
        )))
        inner.addView(primaryButton("保存") {
            val message = messageInput.text.toString().trim().ifEmpty { "Update $path" }
            val bytes = contentInput.text.toString().toByteArray(Charsets.UTF_8)
            val check = checkPaths(listOf(path))
            confirmIfRisky(check) {
                status.text = "保存中…"
                Thread {
                    try {
                        api.createOrUpdateFile(
                            repo.owner, repo.name, path, bytes, message,
                            branch = repo.defaultBranch, sha = sha,
                        )
                        runOnUiThread {
                            toast("已保存 $path")
                            onBackPressed()
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            status.text = if (e is ApiException && (e.status == 409 || e.status == 422)) {
                                "远端文件已更新（HTTP ${e.status}），本次未保存。" +
                                    "你的内容仍保留在上方输入框，请复制后重新打开编辑、合并后再保存。\n原始错误：${e.message}"
                            } else {
                                "保存失败：${e.message}"
                            }
                        }
                    }
                }.start()
            }
        })
        inner.addView(uploadStatusRow(status))
        inner
    }
    return scroll
}

// ---------- 文件操作 ----------

fun MainActivity.fileActionsView(repo: Repo, path: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)

    col.addView(pageHeader(p, "文件操作", repo.fullName))
    col.addView(groupedSection(p, "文件", R.drawable.ic_file, listOf(
        keyValueRow(p, "路径", path, monoValue = true),
        keyValueRow(p, "分支", repo.defaultBranch),
    )))
    col.addView(groupLabel(p, "操作", R.drawable.ic_note))
    val actionRows = mutableListOf<View>()
    actionRows.add(navRow(p, R.drawable.ic_note, "编辑", "在应用内编辑并提交") {
        push("编辑") { editFileView(repo, path) }
    })
    actionRows.add(navRow(p, R.drawable.ic_search, "在浏览器打开", "github.com 上查看此文件") {
        val builder = Uri.Builder()
            .scheme("https")
            .authority("github.com")
            .appendPath(repo.owner)
            .appendPath(repo.name)
            .appendPath("blob")
        repo.defaultBranch.split('/').forEach { builder.appendPath(it) }
        path.split('/').forEach { builder.appendPath(it) }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, builder.build()))
        } catch (_: ActivityNotFoundException) {
            toast("没有可用的浏览器")
        }
    })
    col.addView(groupCard(p, actionRows))

    // 重命名
    val renameInput = input(p, "新路径", initial = path, mono = true)
    val renameMessage = input(p, "提交信息，留空自动生成")
    col.addView(groupedSection(p, "重命名 / 移动", R.drawable.ic_file, listOf(
        uploadFieldRow("新路径", renameInput),
        uploadFieldRow("提交信息", renameMessage),
    )))
    col.addView(outlineButton(p, "重命名") {
        val newPath = renameInput.text.toString().trim()
        val check = checkPaths(listOf(newPath))
        if (check.errors.isNotEmpty()) {
            status.text = "新路径有误：\n" + check.errors.joinToString("\n")
            return@outlineButton
        }
        val normalized = check.normalized.first()
        if (normalized == path) {
            status.text = "新旧路径相同，无需重命名"
            return@outlineButton
        }
        val message = renameMessage.text.toString().trim()
            .ifEmpty { "Rename $path to $normalized" }
        confirmIfRisky(check) {
            runBg(status, "重命名中…", {
                val sha = api.renameFile(
                    repo.owner, repo.name, path, normalized, message,
                    branch = repo.defaultBranch,
                )
                "已重命名为 $normalized，提交 ${sha.take(7)}"
            }) {
                toast("已重命名为 $normalized")
                onBackPressed()
            }
        }
    })
    col.addView(uploadNote("重命名以一次原子提交完成；文件超过 1MB 时应用内不支持。"))

    // 删除
    val deleteMessage = input(p, "提交信息，留空自动生成")
    col.addView(groupedSection(p, "删除", R.drawable.ic_file, listOf(
        uploadFieldRow("提交信息", deleteMessage),
    )))
    col.addView(dangerButton(p, "删除文件") {
        val message = deleteMessage.text.toString().trim().ifEmpty { "Delete $path" }
        val check = checkPaths(listOf(path))
        val warn = if (check.warnings.isEmpty()) "" else
            "\n\n警告：" + check.warnings.joinToString("\n")
        confirm(
            "删除文件",
            "确定删除 $path？此操作会产生一次提交，可在 GitHub 历史中找回。$warn",
            "删除",
        ) {
            runBg(status, "删除中…", {
                val sha = api.fileSha(repo.owner, repo.name, path, repo.defaultBranch)
                    ?: throw IllegalStateException("文件不存在或已被删除，请刷新后重试")
                api.deleteFile(
                    repo.owner, repo.name, path, sha, message,
                    branch = repo.defaultBranch,
                )
                "已删除 $path"
            }) {
                toast("已删除 $path")
                onBackPressed()
            }
        }
    })
    col.addView(uploadStatusRow(status))
    return scroll
}
