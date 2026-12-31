package com.prism.githubclient.core

import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 用户与社交长尾纯逻辑（v0.19.0）：校验、指纹、趋势近似查询、时间线文案、
 * Lists 成员集合运算。无 Android 依赖，JVM 单测直跑。
 * 敏感口径：邮箱/密钥明文只在内存里校验与发送，不落盘、不打日志；
 * 展示只用指纹/必要字段（见 API 层模型，刻意不带 raw_key 全文）。
 */
object UserSocialLogic {

    // ---------- 邮箱 / 社交链接校验 ----------

    private val EMAIL_RE = Regex(
        "^[A-Za-z0-9.!#\$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?" +
            "(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+\$"
    )

    /** 邮箱格式校验：null=通过。只做格式，不验存在性（服务端发验证邮件）。 */
    fun validateEmail(email: String): String? {
        val e = email.trim()
        if (e.isEmpty()) return "邮箱不能为空"
        if (e.length > 254) return "邮箱过长"
        if (!EMAIL_RE.matches(e)) return "邮箱格式不正确"
        return null
    }

    /**
     * 社交账号链接校验：只收 https、主机须含点、无 userinfo、无空格。
     * GitHub 服务端还会按 provider 识别，识别不了会 422 原样报出。
     */
    fun validateSocialUrl(url: String): String? {
        val u = url.trim()
        if (u.isEmpty()) return "链接不能为空"
        if (u.length > 500) return "链接过长"
        if (u.any { it.isWhitespace() }) return "链接不能含空格"
        if (!u.startsWith("https://")) return "只接受 https:// 开头的链接"
        val rest = u.removePrefix("https://")
        val host = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (host.contains('@')) return "链接不能带账号信息"
        if (!host.contains('.') || host.startsWith(".") || host.endsWith(".")) return "链接域名不正确"
        if (rest.substringAfter('/', "").isBlank()) return "链接须指向具体账号页"
        return null
    }

    /** 社交链接的 provider 猜测（仅展示用，以服务端回的 provider 为准）。 */
    fun socialProviderGuess(url: String): String {
        val host = url.trim().removePrefix("https://").removePrefix("http://")
            .substringBefore('/').lowercase()
        fun isHost(domain: String) = host == domain || host.endsWith(".$domain")
        return when {
            isHost("twitter.com") || isHost("x.com") -> "twitter"
            isHost("mastodon.social") || host.contains("mastodon") -> "mastodon"
            isHost("linkedin.com") -> "linkedin"
            isHost("youtube.com") -> "youtube"
            isHost("twitch.tv") -> "twitch"
            isHost("facebook.com") -> "facebook"
            isHost("instagram.com") -> "instagram"
            isHost("reddit.com") -> "reddit"
            isHost("bsky.app") -> "bluesky"
            else -> "generic"
        }
    }

    // ---------- SSH / GPG 密钥校验与指纹 ----------

    val SSH_KEY_TYPES = listOf(
        "ssh-rsa", "ssh-dss", "ssh-ed25519",
        "ecdsa-sha2-nistp256", "ecdsa-sha2-nistp384", "ecdsa-sha2-nistp521",
        "sk-ssh-ed25519@openssh.com", "sk-ecdsa-sha2-nistp256@openssh.com",
    )

    /**
     * SSH 公钥校验：首段类型须在白名单、第二段 base64 可解、拒绝私钥。
     * 返回 null=通过。注释段可有可无，不校验。
     */
    fun validateSshPublicKey(key: String): String? {
        val k = key.trim()
        if (k.isEmpty()) return "公钥不能为空"
        if (k.contains("PRIVATE KEY")) return "这是私钥，绝不能上传；请粘贴公钥（.pub 文件内容）"
        if (k.contains('\n') && k.lines().count { it.isNotBlank() } > 1) {
            return "SSH 公钥应为单行（类型 + base64 + 可选注释）"
        }
        val parts = k.split(Regex("\\s+"))
        if (parts.size < 2) return "公钥格式不正确（应为「类型 base64」）"
        if (parts[0] !in SSH_KEY_TYPES) return "不支持的密钥类型：${parts[0]}"
        val blob = runCatching { Base64.getDecoder().decode(parts[1]) }.getOrNull()
            ?: return "公钥 base64 段无法解码"
        if (blob.size < 16) return "公钥内容过短，疑似粘贴不完整"
        // OpenSSH 线格式：前 4 字节大端长度 + 类型串，须与首段一致，防拼凑
        val typeLen = ((blob[0].toInt() and 0xff) shl 24) or ((blob[1].toInt() and 0xff) shl 16) or
            ((blob[2].toInt() and 0xff) shl 8) or (blob[3].toInt() and 0xff)
        if (typeLen <= 0 || typeLen > blob.size - 4) return "公钥内部结构不正确"
        val innerType = String(blob, 4, typeLen, Charsets.UTF_8)
        if (innerType != parts[0]) return "公钥类型与内部不一致（$innerType）"
        return null
    }

    /** SSH 公钥指纹（与 ssh-keygen -lf 同口径：SHA256:base64 去尾 =）。失败返回 null。 */
    fun sshFingerprint(key: String): String? {
        val parts = key.trim().split(Regex("\\s+"))
        if (parts.size < 2) return null
        val blob = runCatching { Base64.getDecoder().decode(parts[1]) }.getOrNull() ?: return null
        val digest = MessageDigest.getInstance("SHA-256").digest(blob)
        return "SHA256:" + Base64.getEncoder().encodeToString(digest).trimEnd('=')
    }

    /** GPG 公钥校验：须为 PGP PUBLIC KEY BLOCK，拒绝私钥块。 */
    fun validateGpgPublicKey(key: String): String? {
        val k = key.trim()
        if (k.isEmpty()) return "公钥不能为空"
        if (k.contains("PRIVATE KEY BLOCK")) return "这是 GPG 私钥，绝不能上传；请粘贴公钥块"
        if (!k.contains("-----BEGIN PGP PUBLIC KEY BLOCK-----")) {
            return "须粘贴完整的 PGP 公钥块（BEGIN PGP PUBLIC KEY BLOCK）"
        }
        if (!k.contains("-----END PGP PUBLIC KEY BLOCK-----")) return "公钥块不完整（缺 END 行）"
        if (k.length > 100_000) return "公钥块过大"
        return null
    }

    /** 密钥标题校验（SSH 认证/签名密钥共用）。 */
    fun validateKeyTitle(title: String): String? {
        val t = title.trim()
        if (t.isEmpty()) return "标题不能为空（用于日后辨认这把钥匙）"
        if (t.length > 100) return "标题过长（最多 100 字）"
        return null
    }

    // ---------- 反应 ----------

    val REACTION_CONTENTS = listOf(
        "+1", "-1", "laugh", "confused", "heart", "hooray", "rocket", "eyes",
    )

    fun validateReaction(content: String): String? =
        if (content in REACTION_CONTENTS) null else "不支持的反应：$content"

    // ---------- 趋势近似（search 口径，非官方 Trending）----------

    /**
     * 趋势近似查询：近 [days] 天新建、按星数降序（调用方 sort=stars）。
     * 明示口径：官方无 Trending 公开端点，这是 search 近似，新建仓星数
     * 天然偏低，与 github.com/trending 结果不同。
     */
    fun trendingQuery(days: Int, language: String?, nowMs: Long = System.currentTimeMillis()): String {
        val safeDays = days.coerceIn(1, 365)
        val since = Date(nowMs - safeDays * 24L * 60 * 60 * 1000)
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val lang = language?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { " language:" + it.replace(Regex("[\\s\"]"), "") } ?: ""
        return "created:>${fmt.format(since)} stars:>0$lang"
    }

    // ---------- Issue 时间线 / 事件文案 ----------

    /** timeline/event 的 event 字段转中文短句；未知原样返回，不编造。 */
    fun timelineLabel(event: String, actor: String?): String {
        val who = actor?.takeIf { it.isNotBlank() }?.let { "@$it " } ?: ""
        val what = when (event) {
            "commented" -> "发表了评论"
            "closed" -> "关闭了"
            "reopened" -> "重新打开了"
            "labeled" -> "添加了标签"
            "unlabeled" -> "移除了标签"
            "assigned" -> "指派了"
            "unassigned" -> "取消了指派"
            "milestoned" -> "设置了里程碑"
            "demilestoned" -> "移除了里程碑"
            "locked" -> "锁定了对话"
            "unlocked" -> "解锁了对话"
            "renamed" -> "改了标题"
            "referenced" -> "在提交中引用了"
            "cross-referenced" -> "被其他 Issue/PR 引用"
            "merged" -> "合并了"
            "head_ref_deleted" -> "删除了源分支"
            "head_ref_restored" -> "恢复了源分支"
            "review_requested" -> "请求了评审"
            "review_request_removed" -> "撤销了评审请求"
            "reviewed" -> "发表了评审"
            "review_dismissed" -> "驳回了评审"
            "ready_for_review" -> "标记为可评审"
            "convert_to_draft" -> "转为草稿"
            "pinned" -> "置顶了"
            "unpinned" -> "取消了置顶"
            "transferred" -> "转移了"
            "marked_as_duplicate" -> "标记为重复"
            "unmarked_as_duplicate" -> "取消了重复标记"
            "connected" -> "关联了 PR"
            "disconnected" -> "取消了 PR 关联"
            "subscribed" -> "订阅了"
            "unsubscribed" -> "取消了订阅"
            "mentioned" -> "被提及"
            "committed" -> "提交了代码"
            "line-commented" -> "发表了行内评论"
            "commit-commented" -> "评论了提交"
            "added_to_project" -> "加入了项目"
            "moved_columns_in_project" -> "在项目中移动了"
            "removed_from_project" -> "移出了项目"
            "parent_issue_added" -> "设置了父 Issue"
            "sub_issue_added" -> "添加了子 Issue"
            else -> event
        }
        return who + what
    }

    // ---------- 自定义 Lists ----------

    fun validateListName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) return "列表名不能为空"
        if (n.length > 50) return "列表名过长（最多 50 字）"
        return null
    }

    /**
     * updateUserListsForItem 是整表替换语义：算出增/删某列表后该条目
     * 应属的全部列表 ID 集合（保持原顺序、去重），避免误清其他列表归属。
     */
    fun listsAfterToggle(currentListIds: List<String>, targetListId: String, add: Boolean): List<String> {
        val out = LinkedHashSet(currentListIds)
        if (add) out.add(targetListId) else out.remove(targetListId)
        return out.toList()
    }

    // ---------- Packages / 账单 ----------

    val PACKAGE_TYPES = listOf("npm", "maven", "rubygems", "docker", "nuget", "container")

    fun validatePackageType(type: String): String? =
        if (type in PACKAGE_TYPES) null else "不支持的包类型：$type"

    /** 字节数人读（账单 shared-storage / Packages 大小共用）。 */
    fun humanBytes(bytes: Long): String = when {
        bytes < 0 -> "未知"
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024)
        else -> "%.2f GB".format(bytes / 1024.0 / 1024 / 1024)
    }

    /** 账单用量字段标签：已知字段中文，未知原样（不编造含义）。 */
    fun billingLabel(key: String): String = when (key) {
        "total_minutes_used" -> "已用分钟数"
        "total_paid_minutes_used" -> "付费分钟数"
        "included_minutes" -> "包含分钟数"
        "minutes_used_breakdown" -> "各系统分钟明细"
        "total_gigabytes_bandwidth_used" -> "已用带宽（GB）"
        "total_paid_gigabytes_bandwidth_used" -> "付费带宽（GB）"
        "included_gigabytes_bandwidth" -> "包含带宽（GB）"
        "days_left_in_billing_cycle" -> "本周期剩余天数"
        "estimated_paid_storage_for_month" -> "本月预估付费存储（GB）"
        "estimated_storage_for_month" -> "本月预估存储（GB）"
        else -> key
    }

    // ---------- 通知线程订阅 / 邀请 ----------

    /** 线程订阅状态文案：ignored 静音优先，其次 subscribed。 */
    fun threadSubscriptionLabel(subscribed: Boolean?, ignored: Boolean?): String = when {
        ignored == true -> "已静音此线程"
        subscribed == true -> "已订阅此线程"
        subscribed == false -> "未订阅"
        else -> "状态未知"
    }

    /** 仓库邀请权限文案。 */
    fun invitationPermissionLabel(permission: String?): String = when (permission) {
        "read" -> "只读"
        "write" -> "可写"
        "admin" -> "管理员"
        "maintain" -> "维护者"
        "triage" -> "分诊"
        null, "" -> "权限未知"
        else -> permission
    }
}
