package com.prism.githubclient.core

/**
 * 代码阅读增强纯逻辑（v0.15.0）：轻量语法高亮分词、文件大纲、文本查找。
 * 纯 Kotlin 零依赖，不引入高亮库/二进制；大文件由 UI 层截断渲染。
 */
enum class SpanType { KEYWORD, STRING, COMMENT, NUMBER, TYPE, FUNCTION, ANNOTATION, PROPERTY }

data class CodeSpan(val start: Int, val end: Int, val type: SpanType)

data class OutlineItem(val line: Int, val level: Int, val title: String)

object CodeView {
    /** 图片预览上限：超过走下载管理，不在应用内解码。 */
    const val IMAGE_MAX_BYTES = 8L * 1024 * 1024
    /** 高亮渲染上限字符数，超过只渲染前段并提示。 */
    const val HIGHLIGHT_MAX_CHARS = 200_000

    private val imageExts = setOf("png", "jpg", "jpeg", "gif", "webp", "bmp")
    fun isImageFile(path: String): Boolean =
        path.substringAfterLast('.', "").lowercase() in imageExts

    fun languageOf(path: String): String = when (path.substringAfterLast('.', "").lowercase()) {
        "kt", "kts" -> "kotlin"
        "java" -> "java"
        "js", "mjs", "cjs" -> "javascript"
        "ts", "tsx", "jsx" -> "typescript"
        "py" -> "python"
        "go" -> "go"
        "rs" -> "rust"
        "c", "h" -> "c"
        "cpp", "cc", "cxx", "hpp" -> "cpp"
        "sh", "bash", "zsh" -> "shell"
        "json" -> "json"
        "yml", "yaml" -> "yaml"
        "md", "markdown" -> "markdown"
        "xml" -> "xml"
        "html", "htm" -> "html"
        "css" -> "css"
        "sql" -> "sql"
        "rb" -> "ruby"
        "php" -> "php"
        "swift" -> "swift"
        "toml", "ini", "properties", "gradle" -> "toml"
        else -> "text"
    }

    private val keywords: Map<String, Set<String>> = mapOf(
        "kotlin" to setOf(
            "fun", "val", "var", "class", "object", "interface", "if", "else", "when", "for",
            "while", "return", "import", "package", "private", "public", "internal", "protected",
            "override", "suspend", "data", "sealed", "companion", "init", "try", "catch",
            "finally", "throw", "throws", "null", "true", "false", "this", "super", "is", "in",
            "as", "by", "lazy", "lateinit", "const", "enum", "abstract", "open", "final",
            "inline", "reified", "out", "it", "do", "break", "continue", "typealias", "where",
        ),
        "java" to setOf(
            "class", "interface", "enum", "public", "private", "protected", "static", "final",
            "void", "int", "long", "boolean", "new", "return", "if", "else", "for", "while",
            "try", "catch", "finally", "throw", "throws", "import", "package", "extends",
            "implements", "this", "super", "null", "true", "false", "abstract", "synchronized",
            "volatile", "instanceof", "switch", "case", "default", "break", "continue", "var",
        ),
        "javascript" to setOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while", "class",
            "extends", "new", "import", "export", "from", "default", "async", "await", "try",
            "catch", "finally", "throw", "typeof", "instanceof", "in", "of", "this", "null",
            "undefined", "true", "false", "switch", "case", "break", "continue", "delete",
        ),
        "python" to setOf(
            "def", "class", "return", "if", "elif", "else", "for", "while", "import", "from",
            "as", "with", "try", "except", "finally", "raise", "pass", "break", "continue",
            "lambda", "yield", "global", "nonlocal", "assert", "del", "in", "is", "not", "and",
            "or", "None", "True", "False", "async", "await",
        ),
        "go" to setOf(
            "func", "var", "const", "type", "struct", "interface", "map", "chan", "go", "defer",
            "return", "if", "else", "for", "range", "switch", "case", "default", "break",
            "continue", "package", "import", "select", "fallthrough", "nil", "true", "false",
        ),
        "rust" to setOf(
            "fn", "let", "mut", "const", "static", "struct", "enum", "impl", "trait", "pub",
            "use", "mod", "match", "if", "else", "for", "while", "loop", "return", "break",
            "continue", "in", "ref", "move", "where", "async", "await", "unsafe", "dyn", "self",
            "Self", "true", "false", "crate", "super",
        ),
        "shell" to setOf(
            "if", "then", "else", "elif", "fi", "for", "while", "do", "done", "case", "esac",
            "function", "return", "exit", "export", "local", "readonly", "set", "source",
            "echo", "in",
        ),
        "sql" to setOf(
            "select", "from", "where", "insert", "into", "values", "update", "delete", "create",
            "table", "index", "join", "left", "right", "inner", "outer", "on", "group", "by",
            "order", "limit", "offset", "and", "or", "not", "null", "primary", "key", "drop",
            "alter", "add", "as", "distinct", "count",
        ),
    )
    private val cFamily = setOf(
        "int", "void", "char", "float", "double", "long", "short", "unsigned", "signed",
        "struct", "union", "enum", "typedef", "static", "const", "volatile", "extern",
        "return", "if", "else", "for", "while", "do", "switch", "case", "default", "break",
        "continue", "sizeof", "class", "public", "private", "protected", "virtual",
        "template", "typename", "namespace", "using", "new", "delete", "this", "nullptr",
        "true", "false", "auto", "inline", "friend", "operator", "try", "catch", "throw",
    )

    private fun keywordsFor(lang: String): Set<String> = when (lang) {
        "typescript" -> keywords.getValue("javascript") + setOf(
            "interface", "type", "enum", "implements", "readonly", "private", "public",
            "protected", "abstract", "declare", "namespace", "keyof", "infer",
        )
        "c", "cpp" -> cFamily
        "ruby" -> setOf(
            "def", "end", "class", "module", "if", "elsif", "else", "unless", "while", "until",
            "for", "return", "require", "include", "attr_accessor", "nil", "true", "false",
            "self", "begin", "rescue", "ensure", "yield", "do",
        )
        "php" -> setOf(
            "function", "class", "public", "private", "protected", "static", "return", "if",
            "else", "foreach", "while", "for", "new", "echo", "namespace", "use", "try",
            "catch", "throw", "null", "true", "false", "extends", "implements",
        )
        "swift" -> setOf(
            "func", "let", "var", "class", "struct", "enum", "protocol", "extension", "import",
            "return", "if", "else", "for", "while", "guard", "switch", "case", "default",
            "break", "continue", "in", "self", "nil", "true", "false", "private", "public",
            "internal", "fileprivate", "override", "static", "async", "await", "throws", "try",
        )
        "css" -> setOf("important", "media", "keyframes", "root", "var", "calc")
        else -> keywords[lang] ?: emptySet()
    }

    private fun lineCommentPrefix(lang: String): String? = when (lang) {
        "python", "shell", "yaml", "toml", "ruby" -> "#"
        "sql" -> "--"
        "json", "markdown", "xml", "html", "text" -> null
        else -> "//"
    }

    private fun hasBlockComment(lang: String): Boolean =
        lang !in setOf("python", "shell", "yaml", "toml", "json", "markdown", "text", "ruby", "html", "xml")

    /**
     * 单遍分词：注释/字符串优先，其次数字/注解/关键字/类型（大写开头）/
     * 函数调用（标识符后跟左括号）/JSON·YAML 键名。返回按起点排序的跨度。
     */
    fun highlight(text: String, language: String): List<CodeSpan> {
        val spans = mutableListOf<CodeSpan>()
        val kws = keywordsFor(language)
        val linePrefix = lineCommentPrefix(language)
        val block = hasBlockComment(language)
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            // 块注释
            if (block && c == '/' && i + 1 < n && text[i + 1] == '*') {
                val end = text.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                spans.add(CodeSpan(i, end, SpanType.COMMENT)); i = end; continue
            }
            // 行注释（shell/python 的 # 须在行首或空白后，避免误伤颜色值/锚点）
            if (linePrefix != null && text.startsWith(linePrefix, i) &&
                (linePrefix != "#" || i == 0 || text[i - 1] in " \t\n;|&(")
            ) {
                var end = text.indexOf('\n', i).let { if (it < 0) n else it }
                if (end == i) end = i + linePrefix.length
                spans.add(CodeSpan(i, end, SpanType.COMMENT)); i = end; continue
            }
            // 字符串（单/双/反引号，含转义；不跨行除模板字符串）
            if (c == '"' || c == '\'' || c == '`') {
                var j = i + 1
                while (j < n) {
                    val ch = text[j]
                    if (ch == '\\') { j += 2; continue }
                    if (ch == c) { j++; break }
                    if (ch == '\n' && c != '`') break
                    j++
                }
                val end = minOf(j, n)
                // JSON/YAML 键名：字符串后跟冒号 -> PROPERTY
                var k = end
                while (k < n && text[k] in " \t") k++
                val type = if ((language == "json" || language == "yaml") &&
                    k < n && text[k] == ':'
                ) SpanType.PROPERTY else SpanType.STRING
                spans.add(CodeSpan(i, end, type)); i = end; continue
            }
            // 注解/装饰器
            if (c == '@' && i + 1 < n && (text[i + 1].isLetter() || text[i + 1] == '_')) {
                var j = i + 1
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '.')) j++
                spans.add(CodeSpan(i, j, SpanType.ANNOTATION)); i = j; continue
            }
            // 数字
            if (c.isDigit() && (i == 0 || !(text[i - 1].isLetterOrDigit() || text[i - 1] == '_'))) {
                var j = i
                if (c == '0' && j + 1 < n && text[j + 1] in "xXbBoO") {
                    j += 2
                    while (j < n && (text[j].isLetterOrDigit() || text[j] == '_')) j++
                } else {
                    while (j < n && (text[j].isDigit() || text[j] == '_' ||
                            (text[j] == '.' && j + 1 < n && text[j + 1].isDigit()) ||
                            text[j] in "eE" || text[j] in "fFdDlLuU")) j++
                }
                spans.add(CodeSpan(i, j, SpanType.NUMBER)); i = j; continue
            }
            // 标识符
            if (c.isLetter() || c == '_' || c == '$') {
                var j = i
                while (j < n && (text[j].isLetterOrDigit() || text[j] == '_' || text[j] == '$')) j++
                val word = text.substring(i, j)
                var k = j
                while (k < n && text[k] in " \t") k++
                val type = when {
                    word in kws || word.lowercase() in kws && language == "sql" -> SpanType.KEYWORD
                    language == "yaml" && k < n && text[k] == ':' -> SpanType.PROPERTY
                    k < n && text[k] == '(' -> SpanType.FUNCTION
                    word.first().isUpperCase() -> SpanType.TYPE
                    else -> null
                }
                if (type != null) spans.add(CodeSpan(i, j, type))
                i = j; continue
            }
            i++
        }
        return spans
    }

    /**
     * 文件大纲粗提取：Markdown 标题；代码的类/接口/对象/函数定义行。
     * 只做行级模式匹配，不解析 AST，够跳转导航用。
     */
    fun outline(text: String, language: String): List<OutlineItem> {
        val out = mutableListOf<OutlineItem>()
        val lines = text.split('\n')
        val mdHeading = Regex("""^(#{1,6})\s+(.+)$""")
        val decl = Regex(
            """^\s*(?:public\s+|private\s+|internal\s+|protected\s+|static\s+|final\s+|abstract\s+|open\s+|sealed\s+|data\s+|suspend\s+|async\s+|pub\s+|export\s+|default\s+)*""" +
                """(class|interface|object|enum|struct|trait|protocol|module|fun|func|fn|def|function)\s+([A-Za-z_$][\w$]*)"""
        )
        var inFence = false
        for ((idx, raw) in lines.withIndex()) {
            val line = raw.trimEnd()
            if (language == "markdown") {
                if (line.trimStart().startsWith("```")) { inFence = !inFence; continue }
                if (inFence) continue
                mdHeading.find(line)?.let { m ->
                    out.add(OutlineItem(idx, m.groupValues[1].length, m.groupValues[2].trim()))
                }
                continue
            }
            decl.find(line)?.let { m ->
                val kind = m.groupValues[1]
                val level = if (kind in setOf("fun", "func", "fn", "def", "function")) 2 else 1
                out.add(OutlineItem(idx, level, "$kind ${m.groupValues[2]}"))
            }
        }
        return out
    }

    /** 文本查找：返回全部命中起点（大小写不敏感可关），上限防爆。 */
    fun findAll(text: String, query: String, ignoreCase: Boolean = true, limit: Int = 500): List<Int> {
        if (query.isEmpty()) return emptyList()
        val out = mutableListOf<Int>()
        var from = 0
        while (out.size < limit) {
            val idx = text.indexOf(query, from, ignoreCase)
            if (idx < 0) break
            out.add(idx)
            from = idx + query.length.coerceAtLeast(1)
        }
        return out
    }

    /** 字符偏移 -> 行号（0 起）。 */
    fun lineOf(text: String, offset: Int): Int =
        text.take(offset.coerceIn(0, text.length)).count { it == '\n' }
}
