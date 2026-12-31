package com.prism.githubclient.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.ImageSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.core.Markdown
import com.prism.githubclient.core.MarkdownLinks

/**
 * Markdown 渲染（v0.24.0 对齐 GitHub）：富文本行内 spans（链接可点、徽章/行内图真显示）、
 * 项目内链接应用内打开（相对文件/目录、Issue·PR 编号、锚点滚动）、
 * 外部链接弹确认显示域名后交系统浏览器、表格边框/底纹/对齐/横向滚动、
 * 代码块复制、引用左边框、任务列表、标题锚点。
 * 图片只直连官方白名单域（MarkdownLinks.resolveImage），外链图占位不直连。
 */

/** 仓库 -> Markdown 上下文（文件页传所在目录，Issue/README 用根目录）。 */
fun com.prism.githubclient.api.Repo.mdCtx(
    ref: String = defaultBranch, baseDir: String = "",
): MarkdownLinks.Ctx = MarkdownLinks.Ctx(owner, name, ref, baseDir)

/** 文件路径所在目录（根文件为 ""）。 */
fun mdBaseDir(path: String): String = path.substringBeforeLast('/', "")

/** 跨页锚点：打开文件页后自动滚到目标标题。 */
object MdNav {
    var pendingAnchor: String? = null
}

private object MdImageCache {
    private val map = LinkedHashMap<String, Bitmap>()
    @Synchronized fun get(url: String): Bitmap? = map[url]
    @Synchronized fun put(url: String, bmp: Bitmap) {
        map[url] = bmp
        while (map.size > 24) map.remove(map.keys.first())
    }
}

fun MainActivity.markdownView(md: String, ctx: MarkdownLinks.Ctx? = null): View {
    val doc = Markdown.parseDoc(md)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val anchors = mutableMapOf<String, View>()
    val slugCount = mutableMapOf<String, Int>()
    var orderedNo = 0
    for (block in doc.blocks) {
        when (block) {
            is Markdown.Block.Heading -> {
                orderedNo = 0
                val size = when (block.level) { 1 -> 24f; 2 -> 20f; 3 -> 17f; else -> 15f }
                val tv = mdRichText(block.text, ctx, doc.refs, anchors, size, p.text, boldBase = true)
                val baseSlug = MarkdownLinks.slugify(block.text)
                val n = slugCount.getOrDefault(baseSlug, 0)
                slugCount[baseSlug] = n + 1
                val slug = if (n == 0) baseSlug else "$baseSlug-$n"
                anchors[slug] = tv
                tv.tag = slug
                if (block.level <= 2) {
                    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    wrap.addView(tv)
                    wrap.addView(View(this).apply {
                        background = rounded(p.divider, 0)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx()
                        ).apply { topMargin = dp(4) }
                    })
                    anchors[slug] = wrap
                    col.addView(wrap)
                } else col.addView(tv)
            }
            is Markdown.Block.Para -> {
                orderedNo = 0
                col.addView(mdRichText(block.text, ctx, doc.refs, anchors, 15f, p.text))
            }
            is Markdown.Block.Code -> {
                orderedNo = 0
                col.addView(mdCodeView(block))
            }
            is Markdown.Block.Quote -> {
                orderedNo = 0
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(View(this).apply {
                    background = rounded(p.accent, 2)
                    layoutParams = LinearLayout.LayoutParams(dp(3), LinearLayout.LayoutParams.MATCH_PARENT)
                        .apply { rightMargin = dp(10) }
                })
                row.addView(mdRichText(block.text, ctx, doc.refs, anchors, 15f, p.textDim).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                col.addView(row)
            }
            is Markdown.Block.ListItem -> {
                if (block.ordered) orderedNo++ else orderedNo = 0
                val marker = when (block.checked) {
                    true -> "☑"; false -> "☐"
                    null -> if (block.ordered) "$orderedNo." else "•"
                }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(textView(marker, 15f,
                    if (block.checked == true) p.success else p.textDim).apply {
                    setPadding(dp(6 + block.depth * 18), 0, dp(8), 0)
                })
                row.addView(mdRichText(block.text, ctx, doc.refs, anchors, 15f,
                    if (block.checked == true) p.textDim else p.text).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    if (block.checked == true) {
                        paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                    }
                })
                col.addView(row)
            }
            is Markdown.Block.Table -> {
                orderedNo = 0
                col.addView(mdTableView(block, ctx, doc.refs, anchors))
            }
            is Markdown.Block.Image -> {
                orderedNo = 0
                col.addView(mdImageView(block, ctx, anchors))
            }
            Markdown.Block.Rule -> {
                orderedNo = 0
                col.addView(View(this).apply {
                    background = rounded(p.divider, 0)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx()
                    ).apply { topMargin = dp(6); bottomMargin = dp(6) }
                })
            }
        }
        col.addView(spacer(6))
    }
    // 跨页锚点：布局完成后滚到目标标题
    val pending = MdNav.pendingAnchor
    if (pending != null && anchors.containsKey(pending)) {
        MdNav.pendingAnchor = null
        col.post { scrollToAnchor(col, anchors.getValue(pending)) }
    }
    return col
}

/** 代码块：语言标注 + 复制按钮 + 横向滚动等宽文本。 */
private fun MainActivity.mdCodeView(block: Markdown.Block.Code): View {
    val box = card(p)
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    head.addView(textView(block.lang.ifEmpty { "code" }, 12f, p.textFaint, mono = true).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    head.addView(textView("复制", 13f, p.accent).apply {
        setPadding(dp(10), dp(4), dp(4), dp(4))
        isClickable = true
        setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("code", block.text).apply {
                description.extras = android.os.PersistableBundle().apply {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            })
            toast("代码已复制")
        }
    })
    box.addView(head)
    box.addView(HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(textView(block.text, 13f, p.text, mono = true).apply {
            setLineSpacing(0f, 1.25f)
        })
    })
    return box
}

/**
 * 表格（对齐 GitHub）：表头底纹加粗、行间斑马底纹、单元格边框、
 * 列对齐按分隔行、单元格内链接/图片/代码走富文本、宽表横向滚动。
 * 列宽按内容估算（最长行），上限封顶后单元格内换行。
 */
private fun MainActivity.mdTableView(
    table: Markdown.Block.Table, ctx: MarkdownLinks.Ctx?,
    refs: Map<String, String>, anchors: Map<String, View>,
): View {
    val cols = table.headers.size.coerceAtLeast(1)
    val widths = IntArray(cols) { dp(90) }
    fun measure(cells: List<String>) {
        cells.forEachIndexed { idx, cell ->
            if (idx >= cols) return@forEachIndexed
            val plain = MarkdownLinks.spans(cell, ctx, refs).joinToString("") { it.text }
            val w = (plain.length * dp(8) + dp(24)).coerceIn(dp(90), dp(280))
            if (w > widths[idx]) widths[idx] = w
        }
    }
    measure(table.headers)
    table.rows.forEach { measure(it) }

    fun cellView(cell: String, idx: Int, header: Boolean, zebra: Boolean): View {
        val align = table.aligns.getOrElse(idx) { "left" }
        val tv = mdRichText(cell, ctx, refs, anchors, 14f, p.text, boldBase = header)
        tv.gravity = when (align) {
            "center" -> Gravity.CENTER
            "right" -> Gravity.END
            else -> Gravity.START
        }
        tv.setPadding(dp(10), dp(7), dp(10), dp(7))
        tv.background = rounded(
            when { header -> p.surfaceMuted; zebra -> p.surface; else -> 0x00000000 },
            0, p.divider,
        )
        tv.layoutParams = LinearLayout.LayoutParams(widths[idx], LinearLayout.LayoutParams.MATCH_PARENT)
        return tv
    }
    fun rowView(cells: List<String>, header: Boolean, zebra: Boolean): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (idx in 0 until cols) row.addView(cellView(cells.getOrElse(idx) { "" }, idx, header, zebra))
        return row
    }
    val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    grid.addView(rowView(table.headers, header = true, zebra = false))
    table.rows.forEachIndexed { i, r -> grid.addView(rowView(r, header = false, zebra = i % 2 == 1)) }
    return HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(grid)
    }
}

/** 整行图片：白名单域真显示，点击看大图；带链接时大图页给链接入口；外链图占位。 */
private fun MainActivity.mdImageView(
    block: Markdown.Block.Image, ctx: MarkdownLinks.Ctx?, anchors: Map<String, View>,
): View {
    val resolved = MarkdownLinks.resolveImage(block.url, ctx)
    if (resolved == null) {
        val tv = textView("[外链图片已拦截: ${block.alt.ifEmpty { block.url }}]", 13f, p.textDim)
        if (block.link != null) {
            tv.setTextColor(p.accent)
            tv.isClickable = true
            tv.setOnClickListener { mdHandleLink(block.link, ctx, anchors, tv) }
        }
        return tv
    }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    // 高度预留（v0.25.0）：占位先撑固定高 + alt 说明行预留，
    // 真图换入时页面不上下跳动
    holder.addView(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = rounded(p.surfaceMuted, Palette.R_CARD)
        minimumHeight = dp(com.prism.githubclient.core.NavState.IMAGE_PLACEHOLDER_DP)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        addView(textView(
            "[图片加载中: ${block.alt.ifEmpty { "图" }}]", 13f, p.textDim,
            gravity = Gravity.CENTER,
        ))
    })
    if (block.alt.isNotBlank()) {
        holder.addView(textView("", 12f, p.textFaint).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(18),
            )
        })
    }
    loadMdBitmap(resolved) { bmp ->
        if (bmp == null) {
            holder.removeAllViews()
            holder.addView(textView("[图片加载失败: ${block.alt.ifEmpty { resolved }}]", 13f, p.textDim))
            return@loadMdBitmap
        }
        holder.removeAllViews()
        holder.addView(ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            maxHeight = dp(420)
            contentDescription = block.alt
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
            isClickable = true
            setOnClickListener { mdBigImageView(block, resolved, bmp, ctx, anchors) }
        })
        if (block.alt.isNotBlank()) {
            holder.addView(textView(block.alt, 12f, p.textFaint, gravity = Gravity.CENTER))
        }
    }
    return holder
}

/** 大图页：整宽显示 + 尺寸/alt + 原链接入口（如有）。 */
private fun MainActivity.mdBigImageView(
    block: Markdown.Block.Image, resolved: String, bmp: Bitmap,
    ctx: MarkdownLinks.Ctx?, anchors: Map<String, View>,
) {
    push(block.alt.ifEmpty { "图片" }) {
        val (scroll, col) = scrollColumn(p)
        col.addView(ImageView(this).apply {
            setImageBitmap(bmp)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            )
        })
        col.addView(spacer(8))
        col.addView(textView("${bmp.width}×${bmp.height}", 13f, p.textDim))
        if (block.alt.isNotBlank()) col.addView(textView(block.alt, 14f, p.text))
        if (block.link != null) {
            col.addView(ghostButton("打开图片链接") { mdHandleLink(block.link, ctx, anchors, col) })
        }
        scroll
    }
}

private fun MainActivity.loadMdBitmap(url: String, done: (Bitmap?) -> Unit) {
    MdImageCache.get(url)?.let { done(it); return }
    Thread {
        val bmp = try {
            val resp = http.request("GET", url, accept = "image/*")
            if (resp.status in 200..299) BitmapFactory.decodeByteArray(resp.body, 0, resp.body.size)
            else null
        } catch (_: Exception) { null }
        if (bmp != null) MdImageCache.put(url, bmp)
        runOnUiThread { done(bmp) }
    }.start()
}

/** 富文本：spans -> SpannableString，链接可点、行内图异步替换为 ImageSpan（徽章按行高）。 */
private fun MainActivity.mdRichText(
    text: String, ctx: MarkdownLinks.Ctx?, refs: Map<String, String>,
    anchors: Map<String, View>, sizeSp: Float, color: Int, boldBase: Boolean = false,
): TextView {
    val tv = textView("", sizeSp, color, bold = boldBase)
    val sb = SpannableStringBuilder()
    val pendingImages = mutableListOf<Triple<Int, Int, String>>()
    for (span in MarkdownLinks.spans(text, ctx, refs)) {
        val start = sb.length
        if (span.imageUrl != null) {
            val resolved = MarkdownLinks.resolveImage(span.imageUrl, ctx)
            if (resolved == null) {
                sb.append("[外链图片: ${span.imageAlt?.ifEmpty { "图" } ?: "图"}]")
                sb.setSpan(ForegroundColorSpan(p.textFaint), start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            } else {
                sb.append(span.imageAlt?.ifEmpty { "图" } ?: "图")
                pendingImages.add(Triple(start, sb.length, resolved))
            }
        } else {
            sb.append(span.text)
        }
        val end = sb.length
        if (end <= start) continue
        if (span.bold && !boldBase) sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (span.italic) sb.setSpan(StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (span.strike) sb.setSpan(StrikethroughSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (span.code) {
            sb.setSpan(TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(BackgroundColorSpan(p.surfaceMuted), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val link = span.link
        if (link != null) {
            sb.setSpan(ForegroundColorSpan(p.accent), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(UnderlineSpan(), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) = mdHandleLink(link, ctx, anchors, widget)
                override fun updateDrawState(ds: android.text.TextPaint) {
                    ds.color = p.accent; ds.isUnderlineText = true
                }
            }, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
    tv.text = sb
    tv.movementMethod = LinkMovementMethod.getInstance()
    tv.highlightColor = p.accentSoft
    for ((start, end, url) in pendingImages) {
        loadMdBitmap(url) { bmp ->
            if (bmp == null || tv.text !is Spanned) return@loadMdBitmap
            val lineH = (tv.textSize * 1.5f).toInt().coerceAtLeast(dp(18))
            val isBadge = bmp.height <= 64 && bmp.width <= 512
            val h = if (isBadge) lineH else minOf(dp(200), bmp.height)
            val w = (bmp.width.toFloat() * h / bmp.height.coerceAtLeast(1)).toInt()
                .coerceIn(dp(16), dp(320))
            val drawable = BitmapDrawable(resources, bmp).apply { setBounds(0, 0, w, h) }
            val current = SpannableStringBuilder(tv.text as Spanned)
            if (end <= current.length) {
                current.setSpan(ImageSpan(drawable, ImageSpan.ALIGN_CENTER), start, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                tv.text = current
            }
        }
    }
    return tv
}

/** 链接分发：项目内应用内打开；外部弹确认显示域名，同意后系统浏览器。 */
private fun MainActivity.mdHandleLink(
    url: String, ctx: MarkdownLinks.Ctx?, anchors: Map<String, View>, from: View,
) {
    when (val t = MarkdownLinks.classify(url, ctx)) {
        is MarkdownLinks.Target.Anchor -> {
            val target = anchors[t.slug]
            if (target != null) scrollToAnchor(from, target)
            else toast("未找到锚点 #${t.slug}")
        }
        is MarkdownLinks.Target.RepoHome -> push("${t.owner}/${t.repo}") {
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            async(holder) { repoDetailView(api.repo(t.owner, t.repo)) }
            holder
        }
        is MarkdownLinks.Target.RepoFile -> {
            MdNav.pendingAnchor = t.anchor
            push(t.path.substringAfterLast('/')) {
                val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                async(holder) {
                    val repo = api.repo(t.owner, t.repo)
                        .let { if (t.ref != null) it.copy(defaultBranch = t.ref) else it }
                    fileView(repo, t.path)
                }
                holder
            }
        }
        is MarkdownLinks.Target.RepoDir -> push(t.path.ifEmpty { "${t.owner}/${t.repo}" }) {
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            async(holder) {
                val repo = api.repo(t.owner, t.repo)
                    .let { if (t.ref != null) it.copy(defaultBranch = t.ref) else it }
                fileTreeView(repo, t.path)
            }
            holder
        }
        is MarkdownLinks.Target.Issue -> push("#${t.number}") {
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            async(holder) {
                val repo = api.repo(t.owner, t.repo)
                issueDetailView(repo, api.issue(t.owner, t.repo, t.number))
            }
            holder
        }
        is MarkdownLinks.Target.External -> confirm(
            "打开外部链接",
            "域名：${t.host}\n\n${t.url}\n\n将在系统浏览器打开。",
            "打开",
        ) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(t.url))) }
                .onFailure { toast("无法打开链接") }
        }
        is MarkdownLinks.Target.Blocked -> toast(t.reason)
    }
}

/** 在最近的 ScrollView 祖先内滚到锚点标题。 */
private fun scrollToAnchor(from: View, target: View) {
    var scroll: ScrollView? = null
    var v: View? = from
    while (v != null) {
        if (v is ScrollView) { scroll = v; break }
        v = v.parent as? View
    }
    val sv = scroll ?: return
    val targetLoc = IntArray(2); target.getLocationOnScreen(targetLoc)
    val scrollLoc = IntArray(2); sv.getLocationOnScreen(scrollLoc)
    val y = (sv.scrollY + targetLoc[1] - scrollLoc[1]).coerceAtLeast(0)
    sv.post { sv.smoothScrollTo(0, y) }
}
