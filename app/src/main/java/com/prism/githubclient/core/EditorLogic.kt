package com.prism.githubclient.core

/**
 * 原生编辑器纯逻辑（IDE-1，v0.26.0）：多标签会话、查找替换、补全、
 * 符号键插入、撤销历史、自动保存判定、草稿编解码、文件树排序。
 * 全部纯 Kotlin 可单测；UI 在 ui/EditorScreens.kt，语言运行时不在本期。
 */
object EditorLogic {

    // ---------- 文档与标签会话 ----------

    enum class DocKind { LOCAL_FILE, SAF_FILE, REPO_FILE, SCRATCH }

    data class Doc(
        val key: String,
        val title: String,
        val kind: DocKind,
        /** 本地相对路径 / SAF Uri 字符串 / 仓库内路径，SCRATCH 为空。 */
        val locator: String = "",
        val repoOwner: String = "",
        val repoName: String = "",
        val branch: String = "",
        /** 仓库文件 blob sha（乐观锁）；本地文件为空。 */
        val sha: String = "",
        val text: String = "",
        val savedText: String = "",
        val cursor: Int = 0,
    ) {
        val dirty: Boolean get() = text != savedText
        val language: String get() = CodeView.languageOf(title)
    }

    data class Session(val docs: List<Doc> = emptyList(), val active: Int = -1) {
        val activeDoc: Doc? get() = docs.getOrNull(active)
    }

    /** 打开文档：同 key 已开则聚焦并保留其编辑状态，不重复开标签。 */
    fun open(session: Session, doc: Doc): Session {
        val idx = session.docs.indexOfFirst { it.key == doc.key }
        if (idx >= 0) return session.copy(active = idx)
        return Session(session.docs + doc, session.docs.size)
    }

    fun activate(session: Session, index: Int): Session =
        if (index in session.docs.indices) session.copy(active = index) else session

    /** 关闭标签；活动标签被关时落到相邻标签，无标签时 active=-1。 */
    fun close(session: Session, index: Int): Session {
        if (index !in session.docs.indices) return session
        val docs = session.docs.toMutableList().also { it.removeAt(index) }
        val active = when {
            docs.isEmpty() -> -1
            index < session.active -> session.active - 1
            index == session.active -> minOf(index, docs.lastIndex)
            else -> session.active
        }
        return Session(docs, active)
    }

    fun closeOthers(session: Session, index: Int): Session {
        val doc = session.docs.getOrNull(index) ?: return session
        return Session(listOf(doc), 0)
    }

    fun updateDoc(session: Session, key: String, transform: (Doc) -> Doc): Session =
        session.copy(docs = session.docs.map { if (it.key == key) transform(it) else it })

    fun dirtyCount(session: Session): Int = session.docs.count { it.dirty }

    /** 标签标题：脏标记用圆点前缀（非 emoji，排版符号）。 */
    fun tabLabel(doc: Doc): String = (if (doc.dirty) "● " else "") + doc.title

    fun scratchKey(n: Int): String = "scratch:$n"
    fun localKey(relPath: String): String = "local:$relPath"
    fun safKey(uri: String): String = "saf:$uri"
    fun repoKey(owner: String, repo: String, branch: String, path: String): String =
        "repo:$owner/$repo@$branch:$path"

    // ---------- 查找替换 ----------

    data class FindOptions(
        val caseSensitive: Boolean = false,
        val wholeWord: Boolean = false,
        val regex: Boolean = false,
    )

    data class Hit(val start: Int, val end: Int)

    /** 全部命中区间；正则非法返回 null（UI 提示），空查询返回空。 */
    fun findAll(text: String, query: String, opts: FindOptions, limit: Int = 1000): List<Hit>? {
        if (query.isEmpty()) return emptyList()
        val pattern = buildPattern(query, opts) ?: return null
        val hits = mutableListOf<Hit>()
        for (m in pattern.findAll(text)) {
            if (m.range.isEmpty()) continue
            hits.add(Hit(m.range.first, m.range.last + 1))
            if (hits.size >= limit) break
        }
        return hits
    }

    private fun buildPattern(query: String, opts: FindOptions): Regex? {
        if (query.length > 500) return null // 超长正则易回溯卡死，按非法处理
        val base = if (opts.regex) query else Regex.escape(query)
        val wrapped = if (opts.wholeWord) "(?<![A-Za-z0-9_])$base(?![A-Za-z0-9_])" else base
        val options = if (opts.caseSensitive) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return try {
            Regex(wrapped, options)
        } catch (_: Exception) {
            null
        }
    }

    /** 下一个命中下标（从光标后找，绕回开头）；无命中 -1。 */
    fun nextHit(hits: List<Hit>, cursor: Int, forward: Boolean = true): Int {
        if (hits.isEmpty()) return -1
        return if (forward) {
            hits.indexOfFirst { it.start >= cursor }.takeIf { it >= 0 } ?: 0
        } else {
            hits.indexOfLast { it.end <= cursor }.takeIf { it >= 0 } ?: hits.lastIndex
        }
    }

    data class ReplaceResult(val text: String, val count: Int, val cursor: Int)

    /** 全部替换；正则模式 replacement 支持 $1 分组引用。非法正则返回 null。 */
    fun replaceAll(
        text: String, query: String, replacement: String, opts: FindOptions,
    ): ReplaceResult? {
        if (query.isEmpty()) return ReplaceResult(text, 0, 0)
        val pattern = buildPattern(query, opts) ?: return null
        var count = 0
        val out = pattern.replace(text) { m ->
            count++
            if (opts.regex) expandReplacement(replacement, m) else replacement
        }
        return ReplaceResult(out, count, 0)
    }

    private fun expandReplacement(replacement: String, m: MatchResult): String {
        val sb = StringBuilder()
        var i = 0
        while (i < replacement.length) {
            val c = replacement[i]
            if (c == '$' && i + 1 < replacement.length && replacement[i + 1].isDigit()) {
                val g = replacement[i + 1] - '0'
                sb.append(m.groupValues.getOrNull(g) ?: "")
                i += 2
            } else if (c == '\\' && i + 1 < replacement.length && replacement[i + 1] == '$') {
                sb.append('$')
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    /** 替换单个命中，返回新文本与替换后光标位置。 */
    fun replaceOne(text: String, hit: Hit, replacement: String): ReplaceResult {
        val out = text.substring(0, hit.start) + replacement + text.substring(hit.end)
        return ReplaceResult(out, 1, hit.start + replacement.length)
    }

    // ---------- 补全 ----------

    /** 光标前正在输入的标识符前缀与起始位置。 */
    fun prefixAt(text: String, cursor: Int): Pair<String, Int> {
        var i = cursor.coerceIn(0, text.length)
        while (i > 0 && (text[i - 1].isLetterOrDigit() || text[i - 1] == '_')) i--
        return text.substring(i, cursor.coerceIn(0, text.length)) to i
    }

    private val snippetWords: Map<String, List<String>> = mapOf(
        "kotlin" to listOf(
            "fun", "val", "var", "class", "object", "interface", "when", "if", "else",
            "for", "while", "return", "import", "package", "private", "override",
            "data", "sealed", "companion", "init", "try", "catch", "println", "listOf",
            "mapOf", "mutableListOf", "suspend", "lateinit", "null", "true", "false",
        ),
        "java" to listOf(
            "class", "interface", "enum", "public", "private", "static", "final",
            "void", "int", "long", "boolean", "new", "return", "if", "else", "for",
            "while", "try", "catch", "import", "package", "extends", "implements",
            "System.out.println", "String", "List", "Map",
        ),
        "javascript" to listOf(
            "const", "let", "var", "function", "return", "if", "else", "for", "while",
            "class", "import", "export", "async", "await", "console.log", "Promise",
            "JSON.stringify", "JSON.parse", "document", "window",
        ),
        "typescript" to listOf(
            "const", "let", "var", "function", "return", "interface", "type", "enum",
            "import", "export", "async", "await", "console.log", "string", "number",
            "boolean", "Promise",
        ),
        "python" to listOf(
            "def", "class", "return", "if", "elif", "else", "for", "while", "import",
            "from", "with", "try", "except", "print", "len", "range", "self", "None",
            "True", "False", "lambda", "async", "await",
        ),
        "go" to listOf(
            "func", "var", "const", "type", "struct", "interface", "map", "chan",
            "return", "if", "else", "for", "range", "import", "package", "fmt.Println",
            "nil", "true", "false",
        ),
        "rust" to listOf(
            "fn", "let", "mut", "struct", "enum", "impl", "trait", "pub", "use",
            "match", "if", "else", "for", "while", "return", "println!", "Vec",
            "String", "Option", "Result",
        ),
        "shell" to listOf(
            "echo", "if", "then", "else", "fi", "for", "while", "do", "done",
            "function", "export", "local", "return", "exit", "set", "case", "esac",
        ),
        "html" to listOf(
            "div", "span", "section", "header", "footer", "main", "nav", "button",
            "input", "form", "script", "style", "class", "id", "href", "src",
        ),
        "xml" to listOf(
            "div", "span", "section", "LinearLayout", "TextView", "Button",
            "android:layout_width", "android:layout_height", "android:id",
        ),
        "css" to listOf(
            "display", "flex", "grid", "margin", "padding", "color", "background",
            "font-size", "border-radius", "width", "height", "position", "absolute",
            "relative", "justify-content", "align-items",
        ),
        "json" to listOf("true", "false", "null"),
        "yaml" to listOf(
            "name", "on", "jobs", "runs-on", "steps", "uses", "with", "env",
            "permissions", "contents", "true", "false",
        ),
        "php" to listOf(
            "function", "class", "public", "private", "static", "return", "if",
            "else", "foreach", "while", "echo", "new", "namespace", "use",
            "try", "catch", "throw", "null", "true", "false", "array",
        ),
        "markdown" to listOf(
            "# ", "## ", "### ", "- ", "1. ", "```", "**", "[]()", "---", "> ",
        ),
    )

    /**
     * 补全候选：语言关键字/常用片段 + 文档内标识符（按频次）。
     * 前缀为空返回空；候选不含前缀本身；关键字优先，其次高频标识符。
     */
    fun completions(
        text: String, cursor: Int, language: String, limit: Int = 12,
    ): List<String> {
        val (prefix, _) = prefixAt(text, cursor)
        if (prefix.isEmpty()) return emptyList()
        val keywords = snippetWords[language] ?: emptyList()
        val kwHits = keywords.filter {
            it.startsWith(prefix, ignoreCase = true) && !it.equals(prefix, true)
        }
        val freq = mutableMapOf<String, Int>()
        for (m in Regex("[A-Za-z_][A-Za-z0-9_]{1,}").findAll(text.take(60_000))) {
            val w = m.value
            if (w.startsWith(prefix) && w != prefix) freq[w] = (freq[w] ?: 0) + 1
        }
        val idHits = freq.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key.length }.thenBy { it.key })
            .map { it.key }
        return (kwHits + idHits).distinct().take(limit)
    }

    /** 应用补全：替换前缀为候选，返回新文本与光标。 */
    fun applyCompletion(text: String, cursor: Int, candidate: String): ReplaceResult {
        val (prefix, start) = prefixAt(text, cursor)
        val out = text.substring(0, start) + candidate + text.substring(cursor)
        return ReplaceResult(out, 1, start + candidate.length)
    }

    // ---------- 符号键与编辑动作 ----------

    /** 工具栏符号键（顺序即展示顺序）；配对符号插入后光标居中。 */
    val symbolKeys: List<String> = listOf(
        "Tab", "{ }", "( )", "[ ]", "< >", "\" \"", "' '", "` `",
        ";", ":", "=", "+", "-", "*", "/", "_", "#", "$", "@", "!",
        "?", "|", "&", "\\", "~", ",", ".", "->", "=>", "::", "//",
    )

    private val pairs = mapOf(
        "{ }" to ("{" to "}"), "( )" to ("(" to ")"), "[ ]" to ("[" to "]"),
        "< >" to ("<" to ">"), "\" \"" to ("\"" to "\""), "' '" to ("'" to "'"),
        "` `" to ("`" to "`"),
    )

    /** 插入符号键；有选区时配对符号包裹选区。返回新文本与光标。 */
    fun insertSymbol(
        text: String, selStart: Int, selEnd: Int, key: String,
    ): ReplaceResult {
        val start = selStart.coerceIn(0, text.length)
        val end = selEnd.coerceIn(start, text.length)
        if (key == "Tab") {
            val out = text.substring(0, start) + "    " + text.substring(end)
            return ReplaceResult(out, 1, start + 4)
        }
        val pair = pairs[key]
        if (pair != null) {
            val selected = text.substring(start, end)
            val out = text.substring(0, start) + pair.first + selected +
                pair.second + text.substring(end)
            val cursor = if (selected.isEmpty()) start + pair.first.length
                else start + pair.first.length + selected.length + pair.second.length
            return ReplaceResult(out, 1, cursor)
        }
        val out = text.substring(0, start) + key + text.substring(end)
        return ReplaceResult(out, 1, start + key.length)
    }

    fun lineCommentPrefix(language: String): String = when (language) {
        "python", "shell", "yaml", "toml", "ruby" -> "# "
        "sql" -> "-- "
        "xml", "html", "markdown" -> "<!-- "
        else -> "// "
    }

    /** 切换光标所在行注释；已注释则取消。 */
    fun toggleLineComment(text: String, cursor: Int, language: String): ReplaceResult {
        val prefix = lineCommentPrefix(language)
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val indent = line.takeWhile { it == ' ' || it == '\t' }
        val body = line.substring(indent.length)
        return if (body.startsWith(prefix.trim())) {
            val removed = if (body.startsWith(prefix)) prefix.length else prefix.trim().length
            val out = text.substring(0, lineStart) + indent +
                body.substring(removed) + text.substring(lineEnd)
            ReplaceResult(out, 1, (cursor - removed).coerceAtLeast(lineStart))
        } else {
            val out = text.substring(0, lineStart) + indent + prefix + body +
                text.substring(lineEnd)
            ReplaceResult(out, 1, cursor + prefix.length)
        }
    }

    /** 复制光标所在行到下一行。 */
    fun duplicateLine(text: String, cursor: Int): ReplaceResult {
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
        val lineEnd = text.indexOf('\n', cursor).let { if (it < 0) text.length else it }
        val line = text.substring(lineStart, lineEnd)
        val out = text.substring(0, lineEnd) + "\n" + line + text.substring(lineEnd)
        return ReplaceResult(out, 1, cursor + line.length + 1)
    }

    /** 当前行与上一行/下一行交换；到边界不动。 */
    fun moveLine(text: String, cursor: Int, up: Boolean): ReplaceResult {
        val lines = text.split("\n").toMutableList()
        var idx = 0
        var pos = 0
        for ((i, line) in lines.withIndex()) {
            if (cursor <= pos + line.length) { idx = i; break }
            pos += line.length + 1
            idx = i
        }
        val target = if (up) idx - 1 else idx + 1
        if (target !in lines.indices) return ReplaceResult(text, 0, cursor)
        val col = cursor - lines.take(idx).sumOf { it.length + 1 }
        val tmp = lines[idx]; lines[idx] = lines[target]; lines[target] = tmp
        val out = lines.joinToString("\n")
        val newCursor = lines.take(target).sumOf { it.length + 1 } +
            col.coerceAtMost(lines[target].length)
        return ReplaceResult(out, 1, newCursor)
    }

    /** 回车自动缩进：沿用当前行缩进，行尾为 { 时加一级。 */
    fun newlineIndent(text: String, cursor: Int): String {
        val lineStart = text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
        val before = text.substring(lineStart, cursor.coerceIn(0, text.length))
        val indent = before.takeWhile { it == ' ' || it == '\t' }
        return if (before.trimEnd().endsWith("{")) indent + "    " else indent
    }

    // ---------- 撤销历史 ----------

    data class Snapshot(val text: String, val cursor: Int)

    /**
     * 撤销/重做栈：连续小编辑合并（间隔内同类输入只记一次），
     * 上限封顶防大文件吃内存。
     */
    class History(private val cap: Int = 100) {
        private val undoStack = mutableListOf<Snapshot>()
        private val redoStack = mutableListOf<Snapshot>()
        private var lastPushMs: Long = 0L

        fun push(snapshot: Snapshot, nowMs: Long, coalesceMs: Long = 800L) {
            if (undoStack.lastOrNull()?.text == snapshot.text) return
            if (nowMs - lastPushMs < coalesceMs && undoStack.isNotEmpty()) {
                // 合并：保留合并前快照，不新增
                lastPushMs = nowMs
                return
            }
            undoStack.add(snapshot)
            if (undoStack.size > cap) undoStack.removeAt(0)
            redoStack.clear()
            lastPushMs = nowMs
        }

        /** 强制记一次（符号插入/替换等离散动作）。 */
        fun pushDiscrete(snapshot: Snapshot, nowMs: Long) {
            lastPushMs = 0L
            push(snapshot, nowMs, coalesceMs = 0L)
        }

        fun undo(current: Snapshot): Snapshot? {
            val prev = undoStack.removeLastOrNull() ?: return null
            redoStack.add(current)
            lastPushMs = 0L
            return prev
        }

        fun redo(current: Snapshot): Snapshot? {
            val next = redoStack.removeLastOrNull() ?: return null
            undoStack.add(current)
            lastPushMs = 0L
            return next
        }

        val canUndo: Boolean get() = undoStack.isNotEmpty()
        val canRedo: Boolean get() = redoStack.isNotEmpty()
    }

    // ---------- 自动保存与草稿 ----------

    /** 自动保存判定：脏、停笔够久、未在保存中、且文档可落盘。 */
    fun shouldAutosave(
        dirty: Boolean, lastEditMs: Long, nowMs: Long,
        saving: Boolean, kind: DocKind, delayMs: Long = 2_000L,
    ): Boolean {
        if (!dirty || saving) return false
        if (kind == DocKind.REPO_FILE) return false // 仓库文件只存草稿，不自动提交
        return nowMs - lastEditMs >= delayMs
    }

    /** 草稿应保存的文档：全部脏文档 + SCRATCH（关应用不丢）。 */
    fun draftDocs(session: Session): List<Doc> =
        session.docs.filter { it.dirty || it.kind == DocKind.SCRATCH }

    fun encodeDrafts(docs: List<Doc>, activeKey: String?): String =
        Json.objOf(
            "v" to 1,
            "active" to activeKey,
            "docs" to docs.map { d ->
                Json.objOf(
                    "key" to d.key, "title" to d.title, "kind" to d.kind.name,
                    "locator" to d.locator, "owner" to d.repoOwner,
                    "repo" to d.repoName, "branch" to d.branch, "sha" to d.sha,
                    "text" to d.text, "saved" to d.savedText, "cursor" to d.cursor,
                )
            },
        ).render()

    fun decodeDrafts(raw: String): Pair<List<Doc>, String?> {
        val o = try {
            Json.parse(raw) as? Json.Obj ?: return emptyList<Doc>() to null
        } catch (_: Exception) {
            return emptyList<Doc>() to null
        }
        val docs = o.arr("docs").mapNotNull { item ->
            val d = item as? Json.Obj ?: return@mapNotNull null
            val key = d.str("key") ?: return@mapNotNull null
            val kind = try {
                DocKind.valueOf(d.str("kind") ?: "SCRATCH")
            } catch (_: Exception) {
                DocKind.SCRATCH
            }
            Doc(
                key = key,
                title = d.str("title") ?: "未命名",
                kind = kind,
                locator = d.str("locator") ?: "",
                repoOwner = d.str("owner") ?: "",
                repoName = d.str("repo") ?: "",
                branch = d.str("branch") ?: "",
                sha = d.str("sha") ?: "",
                text = d.str("text") ?: "",
                savedText = d.str("saved") ?: "",
                cursor = (d.long("cursor") ?: 0L).toInt(),
            )
        }
        return docs to o.str("active")
    }

    // ---------- 文件树 ----------

    data class TreeEntry(val name: String, val isDir: Boolean, val size: Long = 0L)

    /** 目录在前、名称自然序（不分大小写），隐藏文件默认不显。 */
    fun sortTree(entries: List<TreeEntry>, showHidden: Boolean = false): List<TreeEntry> =
        entries
            .filter { showHidden || !it.name.startsWith(".") }
            .sortedWith(compareByDescending<TreeEntry> { it.isDir }
                .thenBy { it.name.lowercase() })

    /** 本地文件名校验：非空、无路径分隔与穿越。 */
    fun validateFileName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "文件名不能为空"
        if (n.contains('/') || n.contains('\\')) return "文件名不能含路径分隔符"
        if (n == "." || n == "..") return "文件名非法"
        if (n.length > 200) return "文件名过长"
        return null
    }

    /** 文本文件判定（编辑器可打开）：扩展名白名单 + 无扩展名常见文件。 */
    fun isTextFile(name: String): Boolean {
        val lower = name.lowercase()
        if (lower in setOf(
            "readme", "license", "makefile", "dockerfile", ".gitignore",
            ".gitattributes", "gradlew", "changelog", "authors",
        )) return true
        val ext = lower.substringAfterLast('.', "")
        return ext in setOf(
            "kt", "kts", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "py",
            "go", "rs", "c", "h", "cpp", "cc", "cxx", "hpp", "cs", "rb", "php",
            "swift", "sh", "bash", "zsh", "json", "yml", "yaml", "toml", "ini",
            "properties", "gradle", "xml", "html", "htm", "css", "scss", "sql",
            "md", "markdown", "txt", "log", "csv", "env", "gitignore", "pro",
            "vue", "svelte", "dart", "lua", "pl", "r", "scala", "hs", "ml",
        )
    }

    /** 二进制内容粗判：含 NUL 即非文本。 */
    fun looksBinary(bytes: ByteArray): Boolean =
        bytes.take(8192).any { it == 0.toByte() }

    const val MAX_EDIT_BYTES = 2 * 1024 * 1024

    fun statusLine(doc: Doc, line: Int, col: Int): String {
        val state = if (doc.dirty) "未保存" else "已保存"
        val where = when (doc.kind) {
            DocKind.LOCAL_FILE -> "本地"
            DocKind.SAF_FILE -> "外部目录"
            DocKind.REPO_FILE -> "${doc.repoOwner}/${doc.repoName}@${doc.branch}"
            DocKind.SCRATCH -> "草稿"
        }
        return "$where · ${doc.language} · 行 $line 列 $col · $state"
    }

    /** 光标行列（1 起）。 */
    fun lineCol(text: String, cursor: Int): Pair<Int, Int> {
        val c = cursor.coerceIn(0, text.length)
        val before = text.substring(0, c)
        val line = before.count { it == '\n' } + 1
        val col = c - (before.lastIndexOf('\n'))
        return line to col
    }
}
