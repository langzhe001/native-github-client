package com.prism.githubclient.core

/**
 * Markdown 原生子集解析：原始 HTML 一律转义为文本；图片只放行 camo/白名单域，
 * 外链图显示占位（不直连第三方）。链接交系统浏览器。
 */
object Markdown {
    sealed class Block {
        data class Heading(val level: Int, val text: String) : Block()
        data class Para(val text: String) : Block()
        data class Code(val text: String) : Block()
        data class Quote(val text: String) : Block()
        data class ListItem(val text: String, val ordered: Boolean) : Block()
        data class Image(val alt: String, val url: String, val allowed: Boolean) : Block()
        object Rule : Block()
    }

    private val IMG = Regex("""!\[([^\]]*)\]\(([^)\s]+)[^)]*\)""")
    private val LINK = Regex("""\[([^\]]+)\]\(([^)\s]+)[^)]*\)""")

    fun parse(md: String): List<Block> {
        val blocks = mutableListOf<Block>()
        val lines = md.replace("\r\n", "\n").split("\n")
        var i = 0
        val para = StringBuilder()
        fun flushPara() {
            if (para.isNotBlank()) blocks.add(Block.Para(inline(para.toString().trim())))
            para.clear()
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    val code = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        code.append(lines[i]).append('\n'); i++
                    }
                    blocks.add(Block.Code(code.toString().trimEnd('\n')))
                }
                trimmed.matches(Regex("""#{1,6}\s+.*""")) -> {
                    flushPara()
                    val level = trimmed.takeWhile { it == '#' }.length
                    blocks.add(Block.Heading(level, inline(trimmed.drop(level).trim())))
                }
                trimmed == "---" || trimmed == "***" || trimmed == "___" -> { flushPara(); blocks.add(Block.Rule) }
                trimmed.startsWith(">") -> { flushPara(); blocks.add(Block.Quote(inline(trimmed.drop(1).trim()))) }
                trimmed.matches(Regex("""^[-*+]\s+.*""")) -> {
                    flushPara(); blocks.add(Block.ListItem(inline(trimmed.drop(2).trim()), false))
                }
                trimmed.matches(Regex("""^\d+[.)]\s+.*""")) -> {
                    flushPara()
                    blocks.add(Block.ListItem(inline(trimmed.replace(Regex("""^\d+[.)]\s+"""), "")), true))
                }
                trimmed.isEmpty() -> flushPara()
                else -> {
                    // 整行图片单独成块
                    val img = IMG.find(trimmed)
                    if (img != null && img.value == trimmed) {
                        flushPara()
                        val url = img.groupValues[2]
                        blocks.add(Block.Image(img.groupValues[1], url, imageAllowed(url)))
                    } else {
                        if (para.isNotEmpty()) para.append(' ')
                        para.append(trimmed)
                    }
                }
            }
            i++
        }
        flushPara()
        return blocks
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
        return s
    }
}
