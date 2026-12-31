package com.prism.githubclient.core

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Markdown 链接/图片纯逻辑（v0.24.0 对齐 GitHub）：
 * 项目内链接分类（相对文件/目录、Issue·PR 编号、锚点、github.com 同站链接）、
 * 相对路径解析、图片地址解析（只放行官方白名单域，外链图不直连）、
 * GitHub 标题锚点 slug、行内 spans（链接/图片/强调/代码/自动链接）。
 * 渲染层只按分类结果跳转，不自行猜 URL。
 */
object MarkdownLinks {

    /** 当前 Markdown 所在仓库上下文；baseDir 为文件所在目录（仓库根为 ""）。 */
    data class Ctx(val owner: String, val repo: String, val ref: String, val baseDir: String = "")

    sealed class Target {
        data class Anchor(val slug: String) : Target()
        data class RepoHome(val owner: String, val repo: String) : Target()
        data class RepoFile(val owner: String, val repo: String, val ref: String?, val path: String, val anchor: String?) : Target()
        data class RepoDir(val owner: String, val repo: String, val ref: String?, val path: String) : Target()
        data class Issue(val owner: String, val repo: String, val number: Long) : Target()
        data class External(val url: String, val host: String) : Target()
        data class Blocked(val reason: String) : Target()
    }

    data class Span(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val code: Boolean = false,
        val strike: Boolean = false,
        val link: String? = null,
        val imageUrl: String? = null,
        val imageAlt: String? = null,
    )

    private const val ISSUE_PREFIX = "gh-issue:"

    /** 相对路径规范化：处理 ./ ../ 与重复斜杠；逃出仓库根返回 null。 */
    fun resolvePath(baseDir: String, rel: String): String? {
        val decoded = urlDecode(rel.trim())
        val parts = mutableListOf<String>()
        if (!decoded.startsWith("/")) {
            parts.addAll(baseDir.split('/').filter { it.isNotEmpty() && it != "." })
        }
        for (seg in decoded.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        return parts.joinToString("/")
    }

    /** GitHub 标题锚点：小写、去标点、空格转连字符（中文保留）。 */
    fun slugify(heading: String): String {
        val plain = Markdown.inline(heading).trim().lowercase()
        val sb = StringBuilder()
        for (c in plain) {
            when {
                c.isLetterOrDigit() || c == '-' || c == '_' -> sb.append(c)
                c.isWhitespace() -> sb.append('-')
                else -> Unit
            }
        }
        return sb.toString().replace(Regex("-+"), "-").trim('-')
    }

    fun classify(rawUrl: String, ctx: Ctx?): Target {
        val url = rawUrl.trim().trim('<', '>')
        if (url.isEmpty()) return Target.Blocked("空链接")
        if (url.startsWith(ISSUE_PREFIX)) {
            val ref = url.removePrefix(ISSUE_PREFIX)
            val m = Regex("""^(?:([\w.-]+)/([\w.-]+))?#(\d+)$""").find(ref)
                ?: return Target.Blocked("Issue 引用无法解析")
            val owner = m.groupValues[1].ifEmpty { ctx?.owner ?: return Target.Blocked("无仓库上下文") }
            val repo = m.groupValues[2].ifEmpty { ctx?.repo ?: return Target.Blocked("无仓库上下文") }
            val num = m.groupValues[3].toLongOrNull()
                ?: return Target.Blocked("Issue 编号超出范围")
            return Target.Issue(owner, repo, num)
        }
        if (url.startsWith("#")) {
            val frag = urlDecode(url.drop(1))
            return if (frag.isEmpty()) Target.Blocked("空锚点") else Target.Anchor(frag.lowercase())
        }
        val scheme = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*):""").find(url)?.groupValues?.get(1)?.lowercase()
        if (scheme != null) {
            return when (scheme) {
                "http", "https" -> classifyAbsolute(url)
                "mailto" -> Target.External(url, "邮件")
                else -> Target.Blocked("不支持的链接协议：$scheme")
            }
        }
        if (url.startsWith("//")) return classifyAbsolute("https:$url")
        // 相对链接：同仓文件/目录（无上下文无法定位）
        if (ctx == null) return Target.Blocked("相对链接无仓库上下文")
        val frag = url.substringAfter('#', "").ifEmpty { null }
        val pathPart = url.substringBefore('#').substringBefore('?')
        if (pathPart.isEmpty()) {
            return if (frag != null) Target.Anchor(urlDecode(frag).lowercase())
            else Target.Blocked("空链接")
        }
        val resolved = resolvePath(ctx.baseDir, pathPart)
            ?: return Target.Blocked("相对路径超出仓库根")
        if (resolved.isEmpty()) return Target.RepoDir(ctx.owner, ctx.repo, ctx.ref, "")
        return if (pathPart.endsWith("/")) Target.RepoDir(ctx.owner, ctx.repo, ctx.ref, resolved)
        else Target.RepoFile(ctx.owner, ctx.repo, ctx.ref, resolved, frag?.let { urlDecode(it).lowercase() })
    }

    private fun classifyAbsolute(url: String): Target {
        val uri = try { URI(url) } catch (_: Exception) { return Target.Blocked("URL 无法解析") }
        val host = uri.host?.lowercase() ?: return Target.Blocked("URL 无域名")
        val segs = (uri.path ?: "").split('/').filter { it.isNotEmpty() }.map { urlDecode(it) }
        val frag = uri.fragment?.let { urlDecode(it).lowercase() }
        if (host == "raw.githubusercontent.com" && segs.size >= 4) {
            return Target.RepoFile(segs[0], segs[1], segs[2], segs.drop(3).joinToString("/"), frag)
        }
        if (host != "github.com") return Target.External(url, host)
        if (segs.size < 2) return Target.External(url, host)
        val owner = segs[0]; val repo = segs[1].removeSuffix(".git")
        return when {
            segs.size == 2 -> Target.RepoHome(owner, repo)
            segs.size == 4 && (segs[2] == "issues" || segs[2] == "pull") && segs[3].all { it.isDigit() } ->
                segs[3].toLongOrNull()?.let { Target.Issue(owner, repo, it) }
                    ?: Target.Blocked("Issue 编号超出范围")
            segs.size >= 5 && segs[2] == "blob" ->
                Target.RepoFile(owner, repo, segs[3], segs.drop(4).joinToString("/"), frag)
            segs.size >= 4 && segs[2] == "tree" ->
                Target.RepoDir(owner, repo, segs[3], segs.drop(4).joinToString("/"))
            else -> Target.External(url, host)
        }
    }

    /**
     * 图片地址解析：返回可直连的官方白名单 https URL，或 null（外链图拦截，不直连第三方）。
     * 相对路径按仓库 raw 解析；github.com blob 页转 raw。
     */
    fun resolveImage(rawUrl: String, ctx: Ctx?): String? {
        var url = rawUrl.trim().trim('<', '>')
        if (url.isEmpty() || url.startsWith("data:", true)) return null
        if (url.startsWith("//")) url = "https:$url"
        val scheme = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*):""").find(url)?.groupValues?.get(1)?.lowercase()
        if (scheme == null) {
            if (ctx == null) return null
            val pathPart = url.substringBefore('#').substringBefore('?')
            val resolved = resolvePath(ctx.baseDir, pathPart) ?: return null
            if (resolved.isEmpty()) return null
            val encoded = resolved.split('/').joinToString("/") { encodeSegment(it) }
            return "https://raw.githubusercontent.com/${ctx.owner}/${ctx.repo}/${encodeSegment(ctx.ref)}/$encoded"
        }
        if (scheme != "https" && scheme != "http") return null
        val t = classifyAbsolute(url)
        if (t is Target.RepoFile && t.ref != null) {
            val encoded = t.path.split('/').joinToString("/") { encodeSegment(it) }
            return "https://raw.githubusercontent.com/${t.owner}/${t.repo}/${encodeSegment(t.ref)}/$encoded"
        }
        val https = if (scheme == "http") "https://" + url.removePrefix("http://") else url
        return if (Whitelist.check(https).verdict == Whitelist.Verdict.OFFICIAL) https else null
    }

    // ---------- 行内 spans ----------

    private val LINKED_IMG = Regex("""\[!\[([^\]]*)\]\(([^)\s]+)[^)]*\)\]\(([^)\s]+)[^)]*\)""")
    private val IMG = Regex("""!\[([^\]]*)\]\(([^)\s]+)[^)]*\)""")
    private val LINK = Regex("""\[([^\]]+)\]\(([^)\s]+)[^)]*\)""")
    private val REF_LINK = Regex("""\[([^\]]+)\]\[([^\]]*)\]""")
    private val HTML_A = Regex("""(?is)<a\s+[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a>""")
    private val HTML_IMG = Regex("""(?is)<img\s+[^>]*>""")
    private val ATTR_SRC = Regex("""(?is)src\s*=\s*["']([^"']+)["']""")
    private val ATTR_ALT = Regex("""(?is)alt\s*=\s*["']([^"']*)["']""")

    /**
     * 行内解析为 spans。refs 为引用式链接定义（小写 id -> url）。
     * 裸 #123 / owner/repo#123 在有仓库上下文时自动链接为 Issue 引用；
     * 代码段内不解析链接与强调。
     */
    fun spans(text: String, ctx: Ctx? = null, refs: Map<String, String> = emptyMap()): List<Span> {
        val out = mutableListOf<Span>()
        parseInto(text, ctx, refs, Span(""), out)
        return out.filter { it.text.isNotEmpty() || it.imageUrl != null }
    }

    private fun parseInto(
        text: String, ctx: Ctx?, refs: Map<String, String>, base: Span, out: MutableList<Span>,
    ) {
        var i = 0
        val plain = StringBuilder()
        fun flush() {
            if (plain.isNotEmpty()) {
                emitPlain(plain.toString(), ctx, base, out)
                plain.clear()
            }
        }
        while (i < text.length) {
            val rest = text.substring(i)
            val linkedImg = LINKED_IMG.find(rest)?.takeIf { it.range.first == 0 }
            val img = if (linkedImg == null) IMG.find(rest)?.takeIf { it.range.first == 0 } else null
            val link = if (linkedImg == null && img == null) LINK.find(rest)?.takeIf { it.range.first == 0 } else null
            val refLink = if (linkedImg == null && img == null && link == null)
                REF_LINK.find(rest)?.takeIf { it.range.first == 0 } else null
            val htmlA = if (linkedImg == null && img == null && link == null && refLink == null)
                HTML_A.find(rest)?.takeIf { it.range.first == 0 } else null
            val htmlImg = if (linkedImg == null && img == null && link == null && refLink == null && htmlA == null)
                HTML_IMG.find(rest)?.takeIf { it.range.first == 0 } else null
            when {
                linkedImg != null -> {
                    flush()
                    out.add(base.copy(
                        text = linkedImg.groupValues[1].ifEmpty { "图" },
                        link = linkedImg.groupValues[3],
                        imageUrl = linkedImg.groupValues[2],
                        imageAlt = linkedImg.groupValues[1],
                    ))
                    i += linkedImg.value.length
                }
                img != null -> {
                    flush()
                    out.add(base.copy(
                        text = img.groupValues[1].ifEmpty { "图" },
                        imageUrl = img.groupValues[2],
                        imageAlt = img.groupValues[1],
                    ))
                    i += img.value.length
                }
                link != null -> {
                    flush()
                    parseInto(link.groupValues[1], ctx, refs, base.copy(link = link.groupValues[2]), out)
                    i += link.value.length
                }
                refLink != null && refs.containsKey(
                    refLink.groupValues[2].ifEmpty { refLink.groupValues[1] }.lowercase()
                ) -> {
                    flush()
                    val url = refs.getValue(
                        refLink.groupValues[2].ifEmpty { refLink.groupValues[1] }.lowercase()
                    )
                    parseInto(refLink.groupValues[1], ctx, refs, base.copy(link = url), out)
                    i += refLink.value.length
                }
                htmlA != null -> {
                    flush()
                    parseInto(htmlA.groupValues[2], ctx, refs, base.copy(link = htmlA.groupValues[1]), out)
                    i += htmlA.value.length
                }
                htmlImg != null -> {
                    flush()
                    val src = ATTR_SRC.find(htmlImg.value)?.groupValues?.get(1) ?: ""
                    val alt = ATTR_ALT.find(htmlImg.value)?.groupValues?.get(1) ?: ""
                    out.add(base.copy(text = alt.ifEmpty { "图" }, imageUrl = src, imageAlt = alt))
                    i += htmlImg.value.length
                }
                rest.startsWith("**") || rest.startsWith("__") -> {
                    val marker = rest.substring(0, 2)
                    val end = rest.indexOf(marker, 2)
                    if (end > 2) {
                        flush()
                        parseInto(rest.substring(2, end), ctx, refs, base.copy(bold = true), out)
                        i += end + 2
                    } else { plain.append(text[i]); i++ }
                }
                rest.startsWith("~~") -> {
                    val end = rest.indexOf("~~", 2)
                    if (end > 2) {
                        flush()
                        parseInto(rest.substring(2, end), ctx, refs, base.copy(strike = true), out)
                        i += end + 2
                    } else { plain.append(text[i]); i++ }
                }
                text[i] == '`' -> {
                    val ticks = rest.takeWhile { it == '`' }.length
                    val marker = "`".repeat(ticks)
                    val end = rest.indexOf(marker, ticks)
                    if (end > ticks) {
                        flush()
                        out.add(base.copy(text = rest.substring(ticks, end).trim(), code = true))
                        i += end + ticks
                    } else { plain.append(text[i]); i++ }
                }
                (text[i] == '*' || text[i] == '_') && i + 1 < text.length && !text[i + 1].isWhitespace() -> {
                    val end = rest.indexOf(text[i], 1)
                    if (end > 1) {
                        flush()
                        parseInto(rest.substring(1, end), ctx, refs, base.copy(italic = true), out)
                        i += end + 1
                    } else { plain.append(text[i]); i++ }
                }
                text[i] == '<' && Regex("""^<https?://[^>\s]+>""").containsMatchIn(rest) -> {
                    val m = Regex("""^<(https?://[^>\s]+)>""").find(rest)!!
                    flush()
                    out.add(base.copy(text = m.groupValues[1], link = m.groupValues[1]))
                    i += m.value.length
                }
                text[i] == '<' && Regex("""^</?[a-zA-Z][^>]*>""").containsMatchIn(rest) -> {
                    // 其余原始 HTML 标签剥除，内文保留为文本（不渲染 HTML）
                    val m = Regex("""^</?[a-zA-Z][^>]*>""").find(rest)!!
                    if (m.value.startsWith("<br", true)) plain.append('\n')
                    i += m.value.length
                }
                text[i] == '\\' && i + 1 < text.length && text[i + 1] in "\\`*_{}[]()#+-.!|<>~" -> {
                    plain.append(text[i + 1]); i += 2
                }
                else -> { plain.append(text[i]); i++ }
            }
        }
        flush()
    }

    /** 普通文本段：裸 URL 与 Issue 引用自动链接（已有 link/code 时不重复）。 */
    private fun emitPlain(text: String, ctx: Ctx?, base: Span, out: MutableList<Span>) {
        if (base.link != null || base.code) {
            out.add(base.copy(text = text)); return
        }
        val pattern = Regex(
            """(https?://[^\s<>\[\]()]+)|(?<![\w#/-])([\w.-]+/[\w.-]+)#(\d+)\b|(?<![\w#/-])#(\d+)\b"""
        )
        var last = 0
        for (m in pattern.findAll(text)) {
            val bareUrl = m.groupValues[1]
            val crossRepo = m.groupValues[2]
            val crossNum = m.groupValues[3]
            val sameNum = m.groupValues[4]
            if (sameNum.isNotEmpty() && ctx == null) continue
            if (m.range.first > last) out.add(base.copy(text = text.substring(last, m.range.first)))
            when {
                bareUrl.isNotEmpty() -> {
                    val trimmed = bareUrl.trimEnd('.', ',', ';', ':', '!', '?', '。', '，')
                    out.add(base.copy(text = trimmed, link = trimmed))
                    if (trimmed.length < bareUrl.length) {
                        out.add(base.copy(text = bareUrl.substring(trimmed.length)))
                    }
                }
                crossRepo.isNotEmpty() ->
                    out.add(base.copy(text = m.value, link = "$ISSUE_PREFIX$crossRepo#$crossNum"))
                else ->
                    out.add(base.copy(text = m.value, link = "$ISSUE_PREFIX#$sameNum"))
            }
            last = m.range.last + 1
        }
        if (last < text.length) out.add(base.copy(text = text.substring(last)))
    }

    private fun urlDecode(s: String): String =
        try { URLDecoder.decode(s.replace("+", "%2B"), "UTF-8") } catch (_: Exception) { s }

    private fun encodeSegment(s: String): String =
        URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
