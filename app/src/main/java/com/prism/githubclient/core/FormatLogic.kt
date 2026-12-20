package com.prism.githubclient.core

/**
 * 编辑器懂格式（v0.29.0）：本地静态检查、格式化、括号配对。
 * 不下载语言包、不运行代码；编译运行交 GitHub Actions。
 * 纯 Kotlin 零依赖，全部可单测。
 */
object FormatLogic {

    data class Issue(val line: Int, val col: Int, val message: String) {
        fun display(): String = "第 ${line + 1} 行 ${col + 1} 列：$message"
    }

    /** 语言显示名（状态栏/云端运行选型共用）。 */
    fun displayName(language: String): String = when (language) {
        "kotlin" -> "Kotlin"; "java" -> "Java"; "javascript" -> "JavaScript"
        "typescript" -> "TypeScript"; "python" -> "Python"; "go" -> "Go"
        "rust" -> "Rust"; "php" -> "PHP"; "html" -> "HTML"; "xml" -> "XML"
        "css" -> "CSS"; "json" -> "JSON"; "yaml" -> "YAML"
        "markdown" -> "Markdown"; "shell" -> "Shell"; "sql" -> "SQL"
        "ruby" -> "Ruby"; "swift" -> "Swift"; "c" -> "C"; "cpp" -> "C++"
        "toml" -> "TOML"; else -> "纯文本"
    }

    private val hashComment = setOf("python", "shell", "yaml", "toml", "ruby", "php")
    private val noBlock = setOf("python", "shell", "yaml", "toml", "json", "markdown", "ruby")

    /**
     * 静态检查：括号/引号配对（跳过注释与字符串）、JSON 结构、
     * YAML 缩进与键值、HTML/XML 标签配对、行尾空白与制表符混用提示。
     * 返回按位置排序的问题，最多 50 条。
     */
    fun check(text: String, language: String): List<Issue> {
        val issues = mutableListOf<Issue>()
        if (language == "json" && text.isNotBlank()) {
            runCatching { Json.parse(text) }.onFailure {
                issues += Issue(0, 0, "JSON 结构错误：${it.message}")
            }
        }
        if (language == "yaml") checkYaml(text, issues)
        if (language == "html" || language == "xml") checkTags(text, issues)
        checkBrackets(text, language, issues)
        // 制表符与空格缩进混用
        val lines = text.split('\n')
        val hasTab = lines.any { it.startsWith("\t") }
        val hasSpace = lines.any { it.startsWith("  ") }
        if (hasTab && hasSpace) {
            issues += Issue(0, 0, "缩进混用制表符与空格，建议统一")
        }
        return issues.sortedWith(compareBy({ it.line }, { it.col })).take(50)
    }

    private fun lineCol(text: String, offset: Int): Pair<Int, Int> {
        val upTo = text.take(offset.coerceIn(0, text.length))
        val line = upTo.count { it == '\n' }
        val col = offset - (upTo.lastIndexOf('\n') + 1)
        return line to col
    }

    private fun checkBrackets(text: String, language: String, issues: MutableList<Issue>) {
        val pairs = mapOf('(' to ')', '[' to ']', '{' to '}')
        val closers = pairs.entries.associate { it.value to it.key }
        val stack = mutableListOf<Pair<Char, Int>>()
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            // 注释跳过
            if (language !in noBlock && c == '/' && i + 1 < n && text[i + 1] == '*') {
                val end = text.indexOf("*/", i + 2)
                if (end < 0) {
                    val (l, col) = lineCol(text, i)
                    issues += Issue(l, col, "块注释未闭合")
                    return
                }
                i = end + 2; continue
            }
            if (language !in setOf("json", "markdown", "html", "xml", "css") &&
                c == '/' && i + 1 < n && text[i + 1] == '/' && language !in hashComment
            ) {
                i = text.indexOf('\n', i).let { if (it < 0) n else it }; continue
            }
            if (language in hashComment && c == '#' &&
                (i == 0 || text[i - 1] in " \t\n;|&(")
            ) {
                i = text.indexOf('\n', i).let { if (it < 0) n else it }; continue
            }
            // 字符串跳过（未闭合报错）
            if (c == '"' || c == '\'' || c == '`') {
                // python 三引号
                if (language == "python" && text.startsWith("$c$c$c", i)) {
                    val end = text.indexOf("$c$c$c", i + 3)
                    if (end < 0) {
                        val (l, col) = lineCol(text, i)
                        issues += Issue(l, col, "三引号字符串未闭合")
                        return
                    }
                    i = end + 3; continue
                }
                var j = i + 1
                var closed = false
                while (j < n) {
                    val ch = text[j]
                    if (ch == '\\') { j += 2; continue }
                    if (ch == c) { closed = true; j++; break }
                    if (ch == '\n' && c != '`') break
                    j++
                }
                if (!closed && language != "markdown") {
                    val (l, col) = lineCol(text, i)
                    issues += Issue(l, col, "引号 $c 未闭合")
                    i = j; continue
                }
                i = j; continue
            }
            if (c in pairs) stack.add(c to i)
            else if (c in closers) {
                if (stack.isEmpty() || stack.last().first != closers[c]) {
                    val (l, col) = lineCol(text, i)
                    issues += Issue(l, col, "多余的闭合括号 $c")
                } else stack.removeAt(stack.lastIndex)
            }
            i++
        }
        for ((c, pos) in stack.take(10)) {
            val (l, col) = lineCol(text, pos)
            issues += Issue(l, col, "括号 $c 未闭合")
        }
    }

    private fun checkYaml(text: String, issues: MutableList<Issue>) {
        var prevIndent = 0
        var blockIndent = -1
        text.split('\n').forEachIndexed { idx, raw ->
            val rawIndent = raw.takeWhile { it == ' ' }.length
            if (blockIndent >= 0) {
                if (raw.isBlank() || rawIndent > blockIndent) return@forEachIndexed
                blockIndent = -1
            }
            if (raw.trimEnd().endsWith(": |") || raw.trimEnd().endsWith(": >") ||
                raw.trimEnd().endsWith(": |-") || raw.trimEnd().endsWith(": >-")) {
                blockIndent = rawIndent
            }
            if (raw.contains('\t')) {
                issues += Issue(idx, raw.indexOf('\t'), "YAML 不允许制表符缩进")
            }
            val line = raw.trimEnd()
            if (line.isBlank() || line.trimStart().startsWith("#")) return@forEachIndexed
            val indent = line.takeWhile { it == ' ' }.length
            if (indent % 2 != 0) {
                issues += Issue(idx, indent, "YAML 缩进建议为 2 的倍数")
            }
            if (indent > prevIndent + 4 && prevIndent >= 0) {
                issues += Issue(idx, indent, "YAML 缩进跳变过大")
            }
            val body = line.trim()
            if (!body.startsWith("-") && !body.contains(':') &&
                body != "---" && body != "..."
            ) {
                issues += Issue(idx, indent, "YAML 行缺少键值冒号")
            }
            prevIndent = indent
        }
    }

    private val voidTags = setOf(
        "br", "hr", "img", "input", "meta", "link", "area", "base",
        "col", "embed", "source", "track", "wbr",
    )

    private fun checkTags(text: String, issues: MutableList<Issue>) {
        val tagRe = Regex("""<(/?)([A-Za-z][\w-]*)((?:[^>"']|"[^"]*"|'[^']*')*?)(/?)>""")
        val stack = mutableListOf<Pair<String, Int>>()
        for (m in tagRe.findAll(text)) {
            val closing = m.groupValues[1] == "/"
            val name = m.groupValues[2].lowercase()
            val selfClose = m.groupValues[4] == "/" || name in voidTags
            if (selfClose && !closing) continue
            if (!closing) {
                stack.add(name to m.range.first)
            } else if (stack.isNotEmpty() && stack.last().first == name) {
                stack.removeAt(stack.lastIndex)
            } else {
                val (l, col) = lineCol(text, m.range.first)
                issues += Issue(l, col, "标签 </$name> 无配对开标签")
            }
        }
        for ((name, pos) in stack.take(10)) {
            val (l, col) = lineCol(text, pos)
            issues += Issue(l, col, "标签 <$name> 未闭合")
        }
    }

    /** 光标处括号的配对位置；不在括号上返回 null。 */
    fun matchingBracket(text: String, cursor: Int): Int? {
        val pairs = mapOf('(' to ')', '[' to ']', '{' to '}')
        val closers = pairs.entries.associate { it.value to it.key }
        for (pos in listOf(cursor - 1, cursor)) {
            if (pos !in text.indices) continue
            val c = text[pos]
            if (c in pairs) {
                var depth = 0
                for (i in pos until text.length) {
                    if (text[i] == c) depth++
                    else if (text[i] == pairs[c]) { depth--; if (depth == 0) return i }
                }
                return null
            }
            if (c in closers) {
                var depth = 0
                for (i in pos downTo 0) {
                    if (text[i] == c) depth++
                    else if (text[i] == closers[c]) { depth--; if (depth == 0) return i }
                }
                return null
            }
        }
        return null
    }

    /**
     * 格式化：JSON 美化；其余语言做缩进重排（按括号深度，跳过字符串/
     * 注释行原样保留相对缩进）、去行尾空白、文件尾单换行。
     * Python/YAML/Markdown 只去行尾空白（缩进即语义，不动）。
     */
    fun format(text: String, language: String): String {
        if (text.isBlank()) return text
        if (language == "json") {
            return runCatching { prettyJson(Json.parse(text)) + "\n" }
                .getOrElse { tidy(text) }
        }
        if (language in setOf("python", "yaml", "markdown", "toml")) return tidy(text)
        return reindent(text)
    }

    private fun tidy(text: String): String =
        text.split('\n').joinToString("\n") { it.trimEnd() }.trimEnd('\n') + "\n"

    private fun prettyJson(json: Json, indent: Int = 0): String {
        val pad = "  ".repeat(indent)
        val padIn = "  ".repeat(indent + 1)
        return when (json) {
            is Json.Obj -> if (json.map.isEmpty()) "{}" else
                "{\n" + json.map.entries.joinToString(",\n") { (k, v) ->
                    padIn + Json.Str(k).render() + ": " + prettyJson(v, indent + 1)
                } + "\n" + pad + "}"
            is Json.Arr -> if (json.items.isEmpty()) "[]" else
                "[\n" + json.items.joinToString(",\n") {
                    padIn + prettyJson(it, indent + 1)
                } + "\n" + pad + "]"
            else -> json.render()
        }
    }

    private fun reindent(text: String): String {
        val out = mutableListOf<String>()
        var depth = 0
        for (raw in text.split('\n')) {
            val line = raw.trim()
            if (line.isEmpty()) { out.add(""); continue }
            val dedent = if (line.first() in "}])") 1 else 0
            val level = (depth - dedent).coerceAtLeast(0)
            out.add("    ".repeat(level) + line)
            // 深度变化只数字符串/注释外的括号
            depth = (depth + bracketDelta(line)).coerceAtLeast(0)
        }
        return out.joinToString("\n").trimEnd('\n') + "\n"
    }

    private fun bracketDelta(line: String): Int {
        var delta = 0
        var i = 0
        while (i < line.length) {
            val c = line[i]
            if (c == '"' || c == '\'' || c == '`') {
                i++
                while (i < line.length && line[i] != c) {
                    if (line[i] == '\\') i++
                    i++
                }
            } else if (c == '/' && i + 1 < line.length && line[i + 1] == '/') {
                break
            } else if (c in "([{") delta++
            else if (c in ")]}") delta--
            i++
        }
        return delta
    }
}
