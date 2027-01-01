package com.prism.githubclient.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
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
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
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
import kotlin.math.abs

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
    for ((index, block) in doc.blocks.withIndex()) {
        var bottomGap = 6
        when (block) {
            is Markdown.Block.Heading -> {
                orderedNo = 0
                bottomGap = 8
                // 标题层级：字号/颜色/上间距逐级拉开，H5/H6 弱色+字距，
                // 不再 H3 以下同为 15sp 与正文无别（真机反馈层级不清）。
                val size = when (block.level) {
                    1 -> 26f; 2 -> 21f; 3 -> 18f; 4 -> 16f; 5 -> 15f; else -> 13.5f
                }
                val color = when (block.level) {
                    5 -> p.textDim; 6 -> p.textFaint; else -> p.text
                }
                val tv = mdRichText(
                    block.text, ctx, doc.refs, anchors, size, color,
                    boldBase = true, lineSpacing = 1.2f,
                )
                if (block.level >= 5) tv.letterSpacing = 0.03f
                val topGap = if (index == 0) 0 else when (block.level) {
                    1 -> 16; 2 -> 14; 3 -> 12; 4 -> 10; else -> 8
                }
                val baseSlug = MarkdownLinks.slugify(block.text)
                val n = slugCount.getOrDefault(baseSlug, 0)
                slugCount[baseSlug] = n + 1
                val slug = if (n == 0) baseSlug else "$baseSlug-$n"
                anchors[slug] = tv
                tv.tag = slug
                if (block.level <= 2) {
                    val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    wrap.addView(tv)
                    // 分隔线须压过雾蓝底：divider/accentSoft 与底色同族会融掉，
                    // 改令牌派生色（H1 强调色 2dp，H2 弱字色 1dp）。
                    wrap.addView(View(this).apply {
                        background = rounded(
                            com.prism.githubclient.core.ThemeSettingsLogic.withAlpha(
                                if (block.level == 1) p.accent else p.textFaint,
                                if (block.level == 1) 170 else 120,
                            ), 0,
                        )
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            if (block.level == 1) dp(2) else dp(1),
                        ).apply { topMargin = dp(6) }
                    })
                    wrap.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(topGap) }
                    anchors[slug] = wrap
                    col.addView(wrap)
                } else {
                    tv.layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(topGap) }
                    col.addView(tv)
                }
            }
            is Markdown.Block.Para -> {
                orderedNo = 0
                bottomGap = 8
                col.addView(mdRichText(block.text, ctx, doc.refs, anchors, 15f, p.text))
            }
            is Markdown.Block.Code -> {
                orderedNo = 0
                bottomGap = 2 // card 自带 GAP_CARD 下边距
                col.addView(mdCodeView(block))
            }
            is Markdown.Block.Quote -> {
                orderedNo = 0
                bottomGap = 10
                // 实底 muted 面 + 描边 + 4dp 强调竖条：裸竖条贴雾蓝底结构不清。
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = rounded(p.surfaceMuted, Palette.R_ROW, p.border)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    )
                }
                row.addView(View(this).apply {
                    background = rounded(p.accent, 2)
                    layoutParams = LinearLayout.LayoutParams(dp(4), LinearLayout.LayoutParams.MATCH_PARENT)
                        .apply { rightMargin = dp(10) }
                })
                row.addView(mdRichText(
                    block.text, ctx, doc.refs, anchors, 15f, p.textDim,
                    codeBg = p.surface,
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                col.addView(row)
            }
            is Markdown.Block.ListItem -> {
                if (block.ordered) orderedNo++ else orderedNo = 0
                bottomGap = 3
                val marker = when (block.checked) {
                    true -> "☑"; false -> "☐"
                    null -> if (block.ordered) "$orderedNo."
                        else when (block.depth % 3) { 0 -> "•"; 1 -> "◦"; else -> "▪" }
                }
                // 缩进走行 padding、标记定宽右对齐：正文左缘逐项对齐，
                // 嵌套层级靠缩进+标记字形双区分；标记强调色与正文分开。
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(dp(4 + block.depth * 20), dp(2), 0, dp(2))
                }
                row.addView(textView(
                    marker, 15f,
                    when {
                        block.checked == true -> p.success
                        block.checked == false -> p.textDim
                        else -> p.accent
                    },
                    bold = block.ordered && block.checked == null,
                    gravity = Gravity.END,
                ).apply {
                    minimumWidth = dp(30)
                    setPadding(0, 0, dp(8), 0)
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
                bottomGap = 12
                col.addView(mdTableView(block, ctx, doc.refs, anchors))
            }
            is Markdown.Block.Image -> {
                orderedNo = 0
                bottomGap = 8
                col.addView(mdImageView(block, ctx, anchors))
            }
            Markdown.Block.Rule -> {
                orderedNo = 0
                col.addView(View(this).apply {
                    // 同标题线：divider 与雾蓝底同族，改弱字色派生 1dp 实线。
                    background = rounded(
                        com.prism.githubclient.core.ThemeSettingsLogic.withAlpha(p.textFaint, 130), 0,
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1)
                    ).apply { topMargin = dp(10); bottomMargin = dp(10) }
                })
            }
        }
        col.addView(spacer(bottomGap))
    }
    // 跨页锚点：布局完成后滚到目标标题
    val pending = MdNav.pendingAnchor
    if (pending != null && anchors.containsKey(pending)) {
        MdNav.pendingAnchor = null
        col.post { scrollToAnchor(col, anchors.getValue(pending)) }
    }
    return col
}

/** 代码块：实底 muted 圆角面（压过雾蓝底）+ 语言标注 + 复制胶囊 + 横向滚动等宽文本。 */
private fun MainActivity.mdCodeView(block: Markdown.Block.Code): View {
    val box = card(p)
    // card 默认白面与正文无别、代码发灰：改 surfaceMuted 实底 + 描边
    // （浅 #E7EDF7 / 深石板 #313949，皆令牌），圆角收至 R_ROW。
    box.background = rounded(p.surfaceMuted, Palette.R_ROW, p.border)
    box.setPadding(dp(12), dp(10), dp(12), dp(10))
    val head = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    head.addView(textView(block.lang.ifEmpty { "code" }, 12f, p.accent, bold = true, mono = true).apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
    })
    head.addView(textView("复制", 13f, p.accent, bold = true).apply {
        background = rounded(p.surface, Palette.R_PILL, p.border)
        setPadding(dp(12), dp(4), dp(12), dp(4))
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
        // 滚动条+右缘渐隐作可横滚提示，长行不再看似被截断。
        isHorizontalScrollBarEnabled = true
        isScrollbarFadingEnabled = true
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(24))
        background = rounded(p.surfaceMuted, 0) // 渐隐缘取宿主实色，避免透明底出黑边
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(6) }
        addView(textView(block.text, 13f, p.text, mono = true).apply {
            setLineSpacing(0f, 1.45f)
            setPadding(0, dp(2), dp(8), dp(2))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            )
        })
    })
    return box
}

/**
 * 表格（对齐 GitHub）：整表落在实底 surface 圆角卡上与雾蓝底分离，
 * 表头 accentSoft 实底加粗、行 surface/surfaceMuted 斑马、发丝线为
 * grid 底色 divider 透过单元格间隙（单线不重叠）、单元格 12/10dp 内距、
 * 列对齐按分隔行、单元格内链接/图片/代码走富文本。
 * 列宽用 Paint 按真实字号实测（旧 length*8dp 低估中文近半、右列像被截），
 * 下限 104dp、上限 320dp 后格内换行；总宽超屏走横向滚动（滚动条+渐隐缘
 * 提示），不超屏时 post 后按比例摊满可用宽。永不省略/截断单元格文本。
 */
private fun MainActivity.mdTableView(
    table: Markdown.Block.Table, ctx: MarkdownLinks.Ctx?,
    refs: Map<String, String>, anchors: Map<String, View>,
): View {
    val cols = table.headers.size.coerceAtLeast(1)
    val hair = hairlinePx()
    val widths = IntArray(cols) { dp(104) }
    fun paintFor(header: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP, 14f * ThemeRuntime.settings.textScale,
            resources.displayMetrics,
        )
        typeface = themeTypeface(bold = header, mono = false, serif = false)
    }
    val headPaint = paintFor(true)
    val bodyPaint = paintFor(false)
    fun measure(cells: List<String>, header: Boolean) {
        val paint = if (header) headPaint else bodyPaint
        cells.forEachIndexed { idx, cell ->
            if (idx >= cols) return@forEachIndexed
            val plain = MarkdownLinks.spans(cell, ctx, refs).joinToString("") { it.text }
            val w = (paint.measureText(plain).toInt() + dp(28)).coerceIn(dp(104), dp(320))
            if (w > widths[idx]) widths[idx] = w
        }
    }
    measure(table.headers, header = true)
    table.rows.forEach { measure(it, header = false) }

    val columnCells = List(cols) { mutableListOf<View>() }
    val rowViews = mutableListOf<View>()
    fun cellView(cell: String, idx: Int, header: Boolean, zebra: Boolean): View {
        val align = table.aligns.getOrElse(idx) { "left" }
        val tv = mdRichText(
            cell, ctx, refs, anchors, 14f, p.text, boldBase = header,
            lineSpacing = 1.35f,
            // 表头底 accentSoft，行内代码片改 surface 才不融底。
            codeBg = if (header) p.surface else p.accentSoft,
        )
        tv.gravity = Gravity.CENTER_VERTICAL or when (align) {
            "center" -> Gravity.CENTER_HORIZONTAL
            "right" -> Gravity.END
            else -> Gravity.START
        }
        tv.setPadding(dp(12), dp(10), dp(12), dp(10))
        tv.minimumHeight = dp(44)
        tv.maxLines = Int.MAX_VALUE
        tv.ellipsize = null
        tv.setSingleLine(false)
        tv.background = rounded(
            when { header -> p.accentSoft; zebra -> p.surfaceMuted; else -> p.surface }, 0,
        )
        tv.layoutParams = LinearLayout.LayoutParams(widths[idx], LinearLayout.LayoutParams.MATCH_PARENT)
            .apply { if (idx > 0) leftMargin = hair }
        columnCells[idx].add(tv)
        return tv
    }
    fun rowView(cells: List<String>, header: Boolean, zebra: Boolean, rowIndex: Int): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (idx in 0 until cols) row.addView(cellView(cells.getOrElse(idx) { "" }, idx, header, zebra))
        row.minimumWidth = widths.sum() + (cols - 1) * hair
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        ).apply { if (rowIndex > 0) topMargin = hair }
        rowViews.add(row)
        return row
    }
    val grid = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(p.divider, 0)
        minimumWidth = widths.sum() + (cols - 1) * hair
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
    }
    grid.addView(rowView(table.headers, header = true, zebra = false, rowIndex = 0))
    table.rows.forEachIndexed { i, r ->
        grid.addView(rowView(r, header = false, zebra = i % 2 == 1, rowIndex = i + 1))
    }
    val hsv = HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = true
        isScrollbarFadingEnabled = true
        isHorizontalFadingEdgeEnabled = true
        setFadingEdgeLength(dp(28))
        background = rounded(p.surface, 0) // 同上：渐隐缘取宿主实色
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        isFillViewport = false
        contentDescription = "表格，可横向滚动查看全部列"
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        addView(grid)
        // 横向手势主导时不让外层竖滚 ScrollView 抢走（右列「划不动像截断」）。
        var downX = 0f
        var downY = 0f
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y }
                MotionEvent.ACTION_MOVE ->
                    if (abs(e.x - downX) > abs(e.y - downY)) {
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }
    // 窄表摊满可用宽（按列宽比例），宽表保持实测宽横滚；只调整一次。
    hsv.post {
        val avail = hsv.width - hsv.paddingLeft - hsv.paddingRight
        val total = widths.sum() + (cols - 1) * hair
        if (avail > total && total > 0) {
            val extra = avail - total
            val shares = IntArray(cols) { (extra.toLong() * widths[it] / total).toInt() }
            shares[cols - 1] += extra - shares.sum()
            for (i in 0 until cols) {
                val newW = widths[i] + shares[i]
                columnCells[i].forEach { cell ->
                    cell.layoutParams = LinearLayout.LayoutParams(
                        newW, LinearLayout.LayoutParams.MATCH_PARENT,
                    ).apply { if (i > 0) leftMargin = hair }
                }
            }
            grid.minimumWidth = avail
            rowViews.forEach { it.minimumWidth = avail }
            grid.requestLayout()
        }
    }
    // 实底圆角外框：与雾蓝渐变底分离，裁剪表格四角，描边定界。
    return LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(p.surface, Palette.R_ROW, p.border)
        clipToOutline = true
        elevation = 0f // flat: hairline border only
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
        addView(hsv)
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
    lineSpacing: Float = 1.45f, codeBg: Int? = null,
): TextView {
    val tv = textView("", sizeSp, color, bold = boldBase)
    tv.setLineSpacing(0f, lineSpacing)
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
            // 代码片：accentSoft 实底（旧 surfaceMuted 贴雾蓝底发灰融掉）+
            // 正文色前景 + 等宽微缩，宿主底同色时调用方传 codeBg 换面。
            sb.setSpan(TypefaceSpan("monospace"), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(0.94f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(BackgroundColorSpan(codeBg ?: p.accentSoft), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(p.text), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val link = span.link
        if (link != null) {
            // 链接：强调色 + 下划线 + 加粗，三重区分于正文（旧仅色+线偏弱）。
            sb.setSpan(ForegroundColorSpan(p.accent), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (!boldBase) sb.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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
