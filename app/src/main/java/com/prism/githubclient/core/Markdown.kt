package com.prism.githubclient.core

/**
 * Markdown 原生子集解析（v0.24.0 对齐 GitHub）：块内保留原始行内文本，
 * 由 MarkdownLinks.spans 解析链接/图片/强调；原始 HTML 不渲染（a/img 提取为链接/图片，
 * 其余标签剥除留内文）；图片只放行官方白名单域，外链图占位不直连。
 */
object Markdown {
    sealed class Block {
        data class Heading(val level: Int, val text: String) : Block()
        data class Para(val text: String) : Block()
        data class Code(val text: String, val lang: String = "") : Block()
        data class Quote(val text: String) : Block()
        data class ListItem(val text: String, val ordered: Boolean, val checked: Boolean? = null, val depth: Int = 0) : Block()
        data class Table(val headers: List<String>, val rows: List<List<String>>, val aligns: List<String>) : Block()
        data class Image(val alt: String, val url: String, val allowed: Boolean, val link: String? = null) : Block()
        object Rule : Block()
    }

    private val IMG = Regex("""!\[([^\]]*)\]\(([^)\s]+)[^)]*\)""")
    private val LINKED_IMG = Regex("""\[!\[([^\]]*)\]\(([^)\s]+)[^)]*\)\]\(([^)\s]+)[^)]*\)""")
    private val HTML_IMG = Regex("""(?is)<img\s+[^>]*>""")
    private val LINK = Regex("""\[([^\]]+)\]\(([^)\s]+)[^)]*\)""")
    private val REF_DEF = Regex("""^\[([^\]]+)\]:\s*<?([^\s>]+)>?(?:\s+["'(].*)?$""")

    /** 解析结果：块 + 引用式链接定义（小写 id -> url）。 */
    data class Doc(val blocks: List<Block>, val refs: Map<String, String>)

    fun parse(md: String): List<Block> = parseDoc(md).blocks

    fun parseDoc(md: String): Doc {
        val refs = mutableMapOf<String, String>()
        for (line in md.replace("\r\n", "\n").split("\n")) {
            val m = REF_DEF.find(line.trim()) ?: continue
            refs[m.groupValues[1].lowercase()] = m.groupValues[2]
        }
        val blocks = mutableListOf<Block>()
        val lines = md.replace("\r\n", "\n").split("\n")
        var i = 0
        val para = StringBuilder()
        fun flushPara() {
            if (para.isNotBlank()) blocks.add(Block.Para(para.toString().trim()))
            para.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") || trimmed.startsWith("~~~") -> {
                    flushPara()
                    val fence = trimmed.take(3)
                    val lang = trimmed.drop(3).trim().substringBefore(' ')
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                        code.append(lines[i]).append('\n'); i++
                    }
                    blocks.add(Block.Code(code.toString().trimEnd('\n'), lang))
                }
                isTableStart(lines, i) -> {
                    flushPara()
                    val headers = splitRow(trimmed)
                    val aligns = splitRow(lines[i + 1].trim()).map {
                        val c = it.trim()
                        when {
                            c.startsWith(":") && c.endsWith(":") -> "center"
                            c.endsWith(":") -> "right"
                            else -> "left"
                        }
                    }
                    i += 2
                    val rows = mutableListOf<List<String>>()
                    while (i < lines.size && lines[i].contains('|') && lines[i].isNotBlank()) {
                        val cells = splitRow(lines[i].trim())
                        rows.add(List(headers.size) { idx -> cells.getOrElse(idx) { "" } })
                        i++
                    }
                    i-- // 外层 i++ 抵消
                    blocks.add(Block.Table(headers, rows, aligns))
                }
                trimmed.matches(Regex("""#{1,6}\s+.*""")) -> {
                    flushPara()
                    val level = trimmed.takeWhile { it == '#' }.length
                    blocks.add(Block.Heading(level, trimmed.drop(level).trim().trimEnd('#').trim()))
                }
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> { flushPara(); blocks.add(Block.Rule) }
                trimmed.startsWith(">") -> { flushPara(); blocks.add(Block.Quote(trimmed.drop(1).trim())) }
                trimmed.matches(Regex("""^[-*+]\s+.*""")) -> {
                    flushPara()
                    val depth = (line.length - line.trimStart().length) / 2
                    var body = trimmed.drop(2).trim()
                    var checked: Boolean? = null
                    val task = Regex("""^\[([ xX])]\s+(.*)""").find(body)
                    if (task != null) {
                        checked = task.groupValues[1].lowercase() == "x"
                        body = task.groupValues[2]
                    }
                    blocks.add(Block.ListItem(body, false, checked, depth))
                }
                trimmed.matches(Regex("""^\d+[.)]\s+.*""")) -> {
                    flushPara()
                    val depth = (line.length - line.trimStart().length) / 2
                    blocks.add(Block.ListItem(trimmed.replace(Regex("""^\d+[.)]\s+"""), ""), true, null, depth))
                }
                trimmed.isEmpty() -> flushPara()
                REF_DEF.matches(trimmed) -> flushPara()
                else -> {
                    // Setext 标题：下一行 === / --- 且当前段落为空
                    val next = lines.getOrNull(i + 1)?.trim()
                    val linked = LINKED_IMG.find(trimmed)
                    val img = IMG.find(trimmed)
                    val htmlImg = HTML_IMG.find(trimmed)
                    when {
                        para.isEmpty() && next != null && next.matches(Regex("""=+|-+""")) -> {
                            blocks.add(Block.Heading(if (next.startsWith("=")) 1 else 2, trimmed))
                            i++
                        }
                        linked != null && linked.value == trimmed -> {
                            flushPara()
                            val url = linked.groupValues[2]
                            blocks.add(Block.Image(linked.groupValues[1], url, imageAllowed(url), linked.groupValues[3]))
                        }
                        img != null && img.value == trimmed -> {
                            flushPara()
                            val url = img.groupValues[2]
                            blocks.add(Block.Image(img.groupValues[1], url, imageAllowed(url)))
                        }
                        htmlImg != null && htmlImg.value == trimmed -> {
                            flushPara()
                            val src = Regex("""(?is)src\s*=\s*["']([^"']+)["']""")
                                .find(trimmed)?.groupValues?.get(1) ?: ""
                            val alt = Regex("""(?is)alt\s*=\s*["']([^"']*)["']""")
                                .find(trimmed)?.groupValues?.get(1) ?: ""
                            blocks.add(Block.Image(alt, src, imageAllowed(src)))
                        }
                        else -> {
                            if (para.isNotEmpty()) para.append(' ')
                            para.append(trimmed)
                        }
                    }
                }
            }
            i++
        }
        flushPara()
        return Doc(blocks, refs)
    }

    /** 表格起始：本行含 | 且下一行是分隔行（--- / :---: 等）。 */
    fun isTableStart(lines: List<String>, i: Int): Boolean {
        if (i + 1 >= lines.size || !lines[i].contains('|')) return false
        val sep = lines[i + 1].trim()
        if (!sep.contains('-')) return false
        val cells = splitRow(sep)
        return cells.isNotEmpty() && cells.all { it.trim().matches(Regex(""":?-{1,}:?""")) }
    }

    /** 切表格行：处理首尾 | 与转义 \|，代码段内的 | 不切。 */
    fun splitRow(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith("|")) r = r.drop(1)
        if (r.endsWith("|") && !r.endsWith("\\|")) r = r.dropLast(1)
        val cells = mutableListOf<String>()
        val cur = StringBuilder()
        var inCode = false
        var j = 0
        while (j < r.length) {
            val c = r[j]
            when {
                c == '\\' && j + 1 < r.length && r[j + 1] == '|' -> { cur.append('|'); j += 2 }
                c == '`' -> { inCode = !inCode; cur.append(c); j++ }
                c == '|' && !inCode -> { cells.add(cur.toString().trim()); cur.clear(); j++ }
                else -> { cur.append(c); j++ }
            }
        }
        cells.add(cur.toString().trim())
        return cells
    }

    /** 图片只放行白名单官方域（camo 代理图、user-images 等）；外链图不直连。 */
    fun imageAllowed(url: String): Boolean =
        Whitelist.check(url).verdict == Whitelist.Verdict.OFFICIAL

    /** 行内标记简化：链接保留文字+URL 标注，图片转占位，强调符号剥除，HTML 转义。 */
    fun inline(text: String): String {
        var s = text
        s = IMG.replace(s) { m ->
            val url = m.groupValues[2]
            if (imageAllowed(url)) "[图片: ${m.groupValues[1].ifEmpty { "图" }}]"
            else "[外链图片已拦截: ${m.groupValues[1].ifEmpty { url }}]"
        }
        s = LINK.replace(s) { m -> "${m.groupValues[1]} (${m.groupValues[2]})" }
        s = s.replace(Regex("""\*\*([^*]+)\*\*"""), "$1")
            .replace(Regex("""__([^_]+)__"""), "$1")
            .replace(Regex("""`([^`]+)`"""), "$1")
            .replace(Regex("""~~([^~]+)~~"""), "$1")
            .replace(Regex("""\*([^*]+)\*"""), "$1")
        return s
    }
}
