package com.prism.githubclient.ui

import android.app.AlertDialog
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Repo
import com.prism.githubclient.core.CodeSpan
import com.prism.githubclient.core.CodeView
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.SpanType

/**
 * 代码阅读增强（v0.15.0）：语法高亮、行号、横向滚动、查找、大纲跳转、图片预览。
 * 高亮纯 Kotlin 分词（core/CodeView），深浅色两套配色；大文件截断渲染并提示。
 */
private class CodeColors(dark: Boolean) {
    val keyword = if (dark) Color.rgb(255, 123, 114) else Color.rgb(207, 34, 46)
    val string = if (dark) Color.rgb(165, 214, 255) else Color.rgb(10, 48, 105)
    val comment = if (dark) Color.rgb(139, 148, 158) else Color.rgb(110, 119, 129)
    val number = if (dark) Color.rgb(121, 192, 255) else Color.rgb(5, 80, 174)
    val typeColor = if (dark) Color.rgb(255, 166, 87) else Color.rgb(150, 75, 0)
    val function = if (dark) Color.rgb(210, 168, 255) else Color.rgb(130, 80, 223)
    val annotation = if (dark) Color.rgb(126, 231, 135) else Color.rgb(17, 99, 41)
    val property = if (dark) Color.rgb(121, 192, 255) else Color.rgb(5, 80, 174)
    val findBg = if (dark) Color.rgb(120, 96, 20) else Color.rgb(255, 235, 150)

    fun of(type: SpanType): Int = when (type) {
        SpanType.KEYWORD -> keyword
        SpanType.STRING -> string
        SpanType.COMMENT -> comment
        SpanType.NUMBER -> number
        SpanType.TYPE -> typeColor
        SpanType.FUNCTION -> function
        SpanType.ANNOTATION -> annotation
        SpanType.PROPERTY -> property
    }
}

private fun buildHighlighted(
    text: String, spans: List<CodeSpan>, colors: CodeColors,
    findHits: List<Int>, findLen: Int, currentHit: Int,
): SpannableStringBuilder {
    val sb = SpannableStringBuilder(text)
    for (span in spans) {
        if (span.start < span.end && span.end <= text.length) {
            sb.setSpan(
                ForegroundColorSpan(colors.of(span.type)),
                span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }
    findHits.forEachIndexed { idx, pos ->
        val end = minOf(pos + findLen, text.length)
        if (pos < end) {
            sb.setSpan(
                BackgroundColorSpan(
                    if (idx == currentHit) colors.keyword else colors.findBg
                ),
                pos, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
    }
    return sb
}

// ---- DSH 分组骨架小件（本文件私有） ----

/** 分组卡内的表单行：一行装一组字段，内边距对齐 navRow。 */
private fun MainActivity.codeFormRow(build: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        build()
    }

/** 增强文件页：图片预览 / Markdown 渲染 / 代码高亮三路。 */
fun MainActivity.enhancedFileView(repo: Repo, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, path.substringAfterLast('/'), "${repo.fullName} · $path"))
    col.addView(groupedSection(p, "文件操作", R.drawable.ic_code, listOf(
        navRow(p, R.drawable.ic_code, "在编辑器打开", "多标签编辑器中打开此文件") {
            openRepoFileInEditor(repo, path)
        },
        navRow(p, R.drawable.ic_text, "编辑 / 重命名 / 删除", "文件操作") {
            push("文件操作") { fileActionsView(repo, path) }
        },
        navRow(p, R.drawable.ic_person, "Blame 逐行归属", "每行最后修改者与提交") {
            push("Blame") { blameView(repo, path) }
        },
        navRow(p, R.drawable.ic_download, "下载文件", downloadEntrySubtitle()) {
            enqueueDownload(
                DownloadRecord(
                    id = "", kind = DownloadKind.REPO_FILE,
                    owner = repo.owner, repo = repo.name,
                    aux1 = path, aux2 = repo.defaultBranch,
                    fileName = path.substringAfterLast('/'),
                )
            )
        },
    )))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    if (CodeView.isImageFile(path)) {
        async(holder) {
            val bytes = api.fileBytes(repo.owner, repo.name, path, repo.defaultBranch)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (bytes.size > CodeView.IMAGE_MAX_BYTES) {
                inner.addView(emptyState(p, "图片过大（${bytes.size / 1024}KB），请用下载文件查看"))
            } else {
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (bmp == null) {
                    inner.addView(emptyState(p, "图片解码失败，可下载后查看"))
                } else {
                    inner.addView(heroCard(p).apply {
                        addView(ImageView(this@enhancedFileView).apply {
                            setImageBitmap(bmp)
                            adjustViewBounds = true
                            scaleType = ImageView.ScaleType.FIT_CENTER
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            )
                        })
                        addView(spacer(10))
                        addView(textView(
                            "${bmp.width}×${bmp.height} · ${bytes.size / 1024}KB",
                            Palette.T_CAPTION, p.textDim,
                        ))
                    })
                }
            }
            inner
        }
        return scroll
    }
    async(holder) {
        val raw = api.fileText(repo.owner, repo.name, path, repo.defaultBranch)
        if (path.endsWith(".md", true) || path.endsWith(".markdown", true)) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(outlineButton(raw, "markdown", scroll))
            inner.addView(markdownView(raw, repo.mdCtx(baseDir = mdBaseDir(path))))
            inner
        } else {
            codeReaderView(raw, path, scroll)
        }
    }
    return scroll
}

private fun MainActivity.outlineButton(text: String, language: String, scroll: ScrollView): View {
    val items = CodeView.outline(text, language)
    if (items.isEmpty()) return spacer(0)
    return groupedSection(p, "大纲", R.drawable.ic_note, listOf(
        navRow(p, R.drawable.ic_note, "文件大纲", "共 ${items.size} 项，点按跳转") {
        val labels = items.map {
            "${"  ".repeat((it.level - 1).coerceAtLeast(0))}${it.title}  ·  第 ${it.line + 1} 行"
        }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("文件大纲")
            .setItems(labels) { _, which ->
                // 粗略定位：按行比例滚动（渲染高度与行数近似成正比）
                val totalLines = text.count { it == '\n' }.coerceAtLeast(1)
                val child = scroll.getChildAt(0)
                val target = (child.height.toLong() * items[which].line / totalLines).toInt()
                scroll.post { scroll.smoothScrollTo(0, target) }
            }
            .setNegativeButton("关闭", null)
            .show()
        },
    ))
}

/** 代码阅读器：查找栏 + 大纲 + 行号列 + 横向滚动高亮文本。 */
private fun MainActivity.codeReaderView(raw: String, path: String, scroll: ScrollView): View {
    val language = CodeView.languageOf(path)
    val truncated = raw.length > CodeView.HIGHLIGHT_MAX_CHARS
    val text = if (truncated) raw.take(CodeView.HIGHLIGHT_MAX_CHARS) else raw
    val colors = CodeColors(p.dark)
    val spans = CodeView.highlight(text, language)
    val lineCount = text.count { it == '\n' } + 1

    val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (truncated) {
        root.addView(banner(
            p,
            "文件较大，仅预览前 ${CodeView.HIGHLIGHT_MAX_CHARS / 1000}K 字符，完整内容请下载文件。",
            BannerKind.WARNING,
        ))
    }
    // 查找栏
    val findInput = input(p, "在文件中查找").apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    }
    val findInfo = textView("", 13f, p.textDim)
    var hits: List<Int> = emptyList()
    var currentHit = -1

    val codeText = TextView(this).apply {
        typeface = Typeface.MONOSPACE
        textSize = 13f * ThemeRuntime.settings.textScale
        setTextColor(p.text)
        setPadding(dp(10), dp(10), dp(16), dp(10))
        setLineSpacing(0f, 1.25f)
        setHorizontallyScrolling(true)
    }
    fun render() {
        codeText.text = buildHighlighted(
            text, spans, colors, hits,
            findInput.text.toString().length, currentHit,
        )
    }
    fun jumpToHit() {
        if (currentHit !in hits.indices) return
        val line = CodeView.lineOf(text, hits[currentHit])
        val child = scroll.getChildAt(0)
        val target = (child.height.toLong() * line / lineCount.coerceAtLeast(1)).toInt()
        scroll.post { scroll.smoothScrollTo(0, target) }
        findInfo.text = "${currentHit + 1}/${hits.size}"
    }
    val findRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    findRow.addView(findInput)
    findRow.addView(ghostButton("查找") {
        val q = findInput.text.toString()
        hits = CodeView.findAll(text, q)
        currentHit = if (hits.isEmpty()) -1 else 0
        findInfo.text = if (hits.isEmpty()) "无命中" else "1/${hits.size}"
        render()
        jumpToHit()
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(8) }
    })
    findRow.addView(ghostButton("下一个") {
        if (hits.isNotEmpty()) {
            currentHit = (currentHit + 1) % hits.size
            render()
            jumpToHit()
        }
    }.apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { leftMargin = dp(8) }
    })
    root.addView(groupedSection(p, "查找", R.drawable.ic_search, listOf(
        codeFormRow {
            addView(findRow)
            addView(findInfo)
        },
    )))
    root.addView(outlineButton(text, language, scroll))

    // 行号 + 代码横向滚动
    val lineNumbers = TextView(this).apply {
        typeface = Typeface.MONOSPACE
        textSize = 13f * ThemeRuntime.settings.textScale
        setTextColor(p.textFaint)
        gravity = Gravity.END
        setPadding(dp(8), dp(10), dp(8), dp(10))
        setLineSpacing(0f, 1.25f)
        setText((1..lineCount).joinToString("\n"))
    }
    render()
    val codeRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        tag = Palette.PAD_CARD_H
    }
    codeRow.addView(lineNumbers)
    codeRow.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = true
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(codeText)
    })
    root.addView(groupedSection(
        p, "$language · $lineCount 行 · ${text.length} 字符", R.drawable.ic_code,
        listOf(codeRow),
    ))
    return root
}
