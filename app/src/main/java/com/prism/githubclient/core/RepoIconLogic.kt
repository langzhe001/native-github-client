package com.prism.githubclient.core

/**
 * 仓库列表图标自适应纯逻辑（UI4 Slice B）：不依赖 Android，可 JVM 单测。
 *
 * 候选链（顺序即优先级，加载层逐个懒加载、命中即停、正负结果都缓存，
 * 不对每行发重型 API 请求）：
 * 1. 仓库自带图标：默认分支根目录 icon.png / logo.png
 *    （raw.githubusercontent.com 直链；该域在令牌白名单内，私有仓也能取）；
 * 2. owner 头像：API 模型带 owner.avatar_url 时用它（只接受官方头像域），
 *    否则按 login 推导 github.com/<login>.png（官方重定向到头像域）；
 * 3. 全部落空 -> 首字母 + 语言色片（[chip]），按仓库/语言变化，不再千行一面。
 */
object RepoIconLogic {

    /** 仓库自带图标的已知路径（有界探测，最多 2 次 404，结果负缓存）。 */
    val ICON_PATHS: List<String> = listOf("icon.png", "logo.png")

    private val AVATAR_HOSTS = setOf(
        "avatars.githubusercontent.com",
        "avatars0.githubusercontent.com",
        "avatars1.githubusercontent.com",
        "avatars2.githubusercontent.com",
        "avatars3.githubusercontent.com",
    )

    private val LOGIN = Regex("""^[A-Za-z0-9](?:[A-Za-z0-9-]*[A-Za-z0-9])?$""")

    /** 路径段百分号编码（unreserved 原样，其余 UTF-8 %XX；空格不是 +）。 */
    fun encodeSegment(s: String): String {
        val sb = StringBuilder()
        for (b in s.toByteArray(Charsets.UTF_8)) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' ||
                ch == '-' || ch == '.' || ch == '_' || ch == '~'
            ) {
                sb.append(ch)
            } else {
                sb.append('%').append("%02X".format(c))
            }
        }
        return sb.toString()
    }

    private fun validRepoPart(s: String?): Boolean =
        !s.isNullOrBlank() && '/' !in s && s != "." && s != ".." &&
            s.none { it.code < 0x20 }

    /**
     * owner 头像 URL：API 给的 avatar_url 只接受官方头像域 https 直链
     * （防模型数据被污染时把列表行变成任意外连；网络层白名单是第二道）；
     * 缺失时按合法 login 推导。两者都不可用返回 null。
     */
    fun avatarUrl(owner: String?, apiAvatarUrl: String?): String? {
        val api = apiAvatarUrl?.trim()?.takeIf { it.isNotEmpty() }
        if (api != null) {
            val host = api.removePrefix("https://").substringBefore('/').substringBefore('?')
            if (api.startsWith("https://") && host.lowercase() in AVATAR_HOSTS) {
                return when {
                    "s=" in api.substringAfter('?', "") -> api
                    '?' in api -> "$api&s=96"
                    else -> "$api?s=96"
                }
            }
            // 非官方域的 avatar_url 直接弃用，落到 login 推导
        }
        val login = owner?.trim().orEmpty()
        return if (LOGIN.matches(login)) "https://github.com/$login.png?size=96" else null
    }

    /**
     * 图标候选 URL 链：仓库自带图标在前（每仓不同），owner 头像兜底
     * （同 owner 多仓共享、缓存命中率高）。owner/name 不合法时不拼 raw 链。
     */
    fun candidates(
        owner: String?, name: String?, defaultBranch: String?,
        apiAvatarUrl: String?,
    ): List<String> {
        val out = mutableListOf<String>()
        if (validRepoPart(owner) && validRepoPart(name)) {
            val branch = defaultBranch?.trim()?.takeIf { it.isNotEmpty() } ?: "main"
            // 分支名可含 /，逐段编码保留斜杠
            val ref = branch.split('/').joinToString("/") { encodeSegment(it) }
            val base = "https://raw.githubusercontent.com/" +
                "${encodeSegment(owner!!)}/${encodeSegment(name!!)}/$ref"
            ICON_PATHS.forEach { out.add("$base/$it") }
        }
        avatarUrl(owner, apiAvatarUrl)?.let { out.add(it) }
        return out
    }

    /** 片上首字母：仓库名首个字母/数字（跳过 . - _ 等前缀符号），大写。 */
    fun initial(name: String?, owner: String?): String {
        val fromName = name?.firstOrNull { it.isLetterOrDigit() }
        val ch = fromName ?: owner?.firstOrNull { it.isLetterOrDigit() }
        return ch?.uppercase() ?: "?"
    }

    /** GitHub linguist 常用语言色（ARGB），未知语言返回 null。 */
    fun languageColorArgb(lang: String?): Int? = when (lang?.trim()) {
        "Kotlin" -> 0xFFA97BFF.toInt()
        "Java" -> 0xFFB07219.toInt()
        "TypeScript" -> 0xFF3178C6.toInt()
        "JavaScript" -> 0xFFDCC43C.toInt()
        "Python" -> 0xFF3572A5.toInt()
        "Go" -> 0xFF00ADD8.toInt()
        "Rust" -> 0xFFDEA584.toInt()
        "C", "C++" -> 0xFFF34B7D.toInt()
        "HTML" -> 0xFFE34C26.toInt()
        "CSS" -> 0xFF563D7C.toInt()
        "Shell" -> 0xFF89E051.toInt()
        "Vue" -> 0xFF41B883.toInt()
        "Dart" -> 0xFF00B4AB.toInt()
        "Swift" -> 0xFFF05138.toInt()
        else -> null
    }

    /** 无语言/未知语言时的身份色板（按 fullName 哈希确定性取色）。 */
    private val FALLBACK_COLORS = intArrayOf(
        0xFF3565D6.toInt(), 0xFF6B4FC4.toInt(), 0xFFC2437B.toInt(),
        0xFFC65A2E.toInt(), 0xFF9A6B12.toInt(), 0xFF2E7D52.toInt(),
        0xFF177E73.toInt(), 0xFF1F6FA8.toInt(),
    )

    data class Chip(val initial: String, val bg: Int, val fg: Int)

    private fun blend(fg: Int, bg: Int, fgRatio: Float): Int {
        fun ch(shift: Int): Int {
            val f = (fg shr shift) and 0xFF
            val b = (bg shr shift) and 0xFF
            return (f * fgRatio + b * (1f - fgRatio)).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun luminance(c: Int): Float {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return (0.299f * r + 0.587f * g + 0.114f * b) / 255f
    }

    /**
     * 兜底片配色：已知语言用语言色，未知/无语言按 fullName 哈希取身份色；
     * 底 = 身份色向卡面方向稀释（浅色 16% / 深色 30%），
     * 前景 = 身份色向墨色/白色校正到可读（亮黄类语言色在浅底上自动压暗）。
     */
    fun chip(
        owner: String?, name: String?, language: String?, dark: Boolean,
    ): Chip {
        val base = languageColorArgb(language)
            ?: FALLBACK_COLORS[((("${owner.orEmpty()}/${name.orEmpty()}").hashCode() % 8) + 8) % 8]
        val surface = if (dark) 0xFF272D3A.toInt() else 0xFFFFFFFF.toInt()
        val bg = blend(base, surface, if (dark) 0.30f else 0.16f)
        val fg = if (dark) {
            blend(base, 0xFFFFFFFF.toInt(), 0.55f)
        } else if (luminance(base) > 0.55f) {
            blend(base, 0xFF1E232E.toInt(), 0.55f)
        } else {
            base
        }
        return Chip(initial(name, owner), bg, fg)
    }
}
