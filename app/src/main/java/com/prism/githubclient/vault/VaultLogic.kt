package com.prism.githubclient.vault

import com.prism.githubclient.core.ExportLogic
import java.net.URI
import java.net.URLDecoder
import java.util.Base64

/**
 * Vault 纯逻辑（无 Android 依赖，JVM 可单测）：恢复预览/冲突策略、
 * 备份命名与保留（retention）、WebDAV 地址校验、PROPFIND 解析、
 * 自动备份触发判定。加密信封本身在 core/ExportLogic（口令
 * PBKDF2-HMAC-SHA256 + AES-256-GCM），网络在 net/WebDavClient，
 * 落盘/凭据在 vault/VaultStore。
 *
 * 冲突处理口径（恢复时，文档化于此并由单测钉死）：
 * - [ConflictStrategy.OVERWRITE]（默认）：同名条目以备份覆盖现值，
 *   与旧版导入行为一致；恢复前先备份当前数据（见 VaultStore），
 *   失败自动回滚；
 * - [ConflictStrategy.SKIP_EXISTING]：同名且内容不同的条目跳过，
 *   只补新增；内容相同的条目视为无变化；
 * - [ConflictStrategy.FAIL_ON_CONFLICT]：存在同名不同内容即整批
 *   拒绝、一条不应用（最保守，适合先人工核对）。
 * 三种策略下条目名都先过 ExportLogic 白名单，非法即整批拒绝。
 */
object VaultLogic {

    const val RETENTION_KEEP = 5
    const val BACKUP_PREFIX = "prism-github-vault-"
    const val BACKUP_SUFFIX = ".json"
    const val SIDECAR_SUFFIX = ".sha256"
    const val AUTO_BACKUP_MIN_INTERVAL_MS = 24L * 60 * 60 * 1000

    enum class ConflictStrategy { OVERWRITE, SKIP_EXISTING, FAIL_ON_CONFLICT }

    /**
     * 恢复预览：只解密+分类+比对，绝不应用。
     * [entries] 为解密后全部条目；[toApply] 按策略算出的实际应用集；
     * [conflicts] 同名不同内容；[added] 本地没有的新增；
     * [unchanged] 同名同内容。
     */
    data class RestorePreview(
        val entries: Map<String, String>,
        val toApply: Map<String, String>,
        val conflicts: List<String>,
        val added: List<String>,
        val unchanged: List<String>,
        val skipped: List<String>,
        val strategy: ConflictStrategy,
    ) {
        val summaryText: String
            get() = ExportLogic.summaryText(entries) +
                "\n新增 ${added.size} 项，覆盖 ${conflicts.size} 项" +
                "（策略 $strategy），无变化 ${unchanged.size} 项" +
                if (skipped.isEmpty()) "" else "，跳过 ${skipped.size} 项"
    }

    /** 解密信封并生成预览（不应用）；口令错误/篡改抛 IllegalArgumentException。 */
    fun previewRestore(
        envelope: String,
        password: String,
        current: Map<String, String>,
        strategy: ConflictStrategy = ConflictStrategy.OVERWRITE,
    ): RestorePreview = planRestore(
        ExportLogic.decryptExport(envelope, password), current, strategy,
    )

    /** 对已解密条目做冲突规划（纯函数）。 */
    fun planRestore(
        incoming: Map<String, String>,
        current: Map<String, String>,
        strategy: ConflictStrategy = ConflictStrategy.OVERWRITE,
    ): RestorePreview {
        for (name in incoming.keys) {
            require(ExportLogic.validateEntryName(name)) { "条目名非法：$name" }
        }
        val conflicts = mutableListOf<String>()
        val added = mutableListOf<String>()
        val unchanged = mutableListOf<String>()
        for ((name, value) in incoming) {
            val cur = current[name]
            when {
                cur == null -> added.add(name)
                cur == value -> unchanged.add(name)
                else -> conflicts.add(name)
            }
        }
        if (strategy == ConflictStrategy.FAIL_ON_CONFLICT && conflicts.isNotEmpty()) {
            throw IllegalStateException(
                "存在 ${conflicts.size} 项冲突，已整批拒绝恢复：" +
                    conflicts.sorted().joinToString("、"),
            )
        }
        val skipped = if (strategy == ConflictStrategy.SKIP_EXISTING) {
            conflicts.sorted()
        } else {
            emptyList()
        }
        val toApply = incoming.filterKeys { name ->
            name !in unchanged && name !in skipped
        }
        return RestorePreview(
            entries = incoming,
            toApply = toApply,
            conflicts = conflicts.sorted(),
            added = added.sorted(),
            unchanged = unchanged.sorted(),
            skipped = skipped,
            strategy = strategy,
        )
    }

    /**
     * 事务式应用：先 [snapshot] 备份当前（调用方负责持久化备份，
     * 见 VaultStore.backupCurrent），再 [apply]；apply 抛错时以
     * [restore] 回滚快照后原样抛出；回滚也失败时把回滚异常挂到
     * suppressed，绝不吞错。各存储自身原子落盘，整批为
     * "备份+回滚"级原子（跨异构存储无法真事务，口径在此明示）。
     */
    fun <T> applyWithRollback(
        snapshot: () -> T,
        apply: () -> Unit,
        restore: (T) -> Unit,
    ) {
        val backup = snapshot()
        try {
            apply()
        } catch (e: Throwable) {
            try {
                restore(backup)
            } catch (rollbackError: Throwable) {
                e.addSuppressed(rollbackError)
            }
            throw e
        }
    }

    // ---- 备份命名 / 保留 ----

    private val backupNameRegex = Regex(
        "^" + Regex.escape(BACKUP_PREFIX) +
            "(\\d{8}T\\d{6}Z)-([0-9a-f]{6})" + Regex.escape(BACKUP_SUFFIX) + "$",
    )

    fun isBackupName(name: String): Boolean = backupNameRegex.matches(name)

    fun isSidecarName(name: String): Boolean =
        name.endsWith(SIDECAR_SUFFIX) &&
            isBackupName(name.removeSuffix(SIDECAR_SUFFIX))

    fun sidecarName(backupName: String): String = backupName + SIDECAR_SUFFIX

    /**
     * 备份文件名：UTC 时间戳（可字典序排序）+ 随机后缀防同秒撞名。
     * [utcStamp] 形如 20261231T195617Z，由调用方格式化（纯逻辑不碰时钟格式）。
     */
    fun backupName(utcStamp: String, randomHex6: String): String {
        require(utcStamp.matches(Regex("\\d{8}T\\d{6}Z"))) { "时间戳格式非法" }
        require(randomHex6.matches(Regex("[0-9a-f]{6}"))) { "随机后缀非法" }
        return BACKUP_PREFIX + utcStamp + "-" + randomHex6 + BACKUP_SUFFIX
    }

    data class RetentionPlan(val keep: List<String>, val delete: List<String>)

    /**
     * 保留最近 [keep] 份备份（按文件名时间戳倒序），其余连同
     * .sha256 sidecar 一并列入删除；非备份文件永不触碰，
     * 无主 sidecar（对应备份已不在）一并清理。
     */
    fun retentionPlan(names: List<String>, keep: Int = RETENTION_KEEP): RetentionPlan {
        require(keep >= 1) { "至少保留 1 份" }
        val backups = names.filter { isBackupName(it) }.sortedDescending()
        val kept = backups.take(keep)
        val expired = backups.drop(keep)
        val delete = mutableListOf<String>()
        delete.addAll(expired)
        for (name in names) {
            if (isSidecarName(name)) {
                val owner = name.removeSuffix(SIDECAR_SUFFIX)
                if (owner !in kept) delete.add(name)
            }
        }
        return RetentionPlan(keep = kept, delete = delete.distinct().sorted())
    }

    // ---- WebDAV 地址 / 凭据（纯校验，网络层再执行） ----

    data class WebDavEndpoint(
        /** 规范化集合 URL：https、带尾斜杠、无 userinfo/query/fragment。 */
        val baseUrl: String,
        val host: String,
    )

    /**
     * 校验用户填写的 WebDAV 地址：只允许 https（http 一律拒绝，
     * 不提供明文 opt-in——Basic 凭据与备份密文都不走明文通道）；
     * 拒绝 URL 内嵌 userinfo（凭据单独填、单独加密存储）、
     * query/fragment；host 必填。返回规范化 endpoint 或抛
     * IllegalArgumentException（中文原因，可直接展示）。
     */
    fun validateWebDavUrl(raw: String): WebDavEndpoint {
        val trimmed = raw.trim()
        require(trimmed.isNotEmpty()) { "WebDAV 地址不能为空" }
        require(trimmed.none { it.code < 0x20 || it == ' ' }) { "WebDAV 地址含非法字符" }
        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            throw IllegalArgumentException("WebDAV 地址格式非法")
        }
        require(uri.scheme?.lowercase() == "https") {
            "WebDAV 只支持 https 地址（拒绝明文 http）"
        }
        require(uri.userInfo == null) { "地址中不要内嵌账号密码，请单独填写" }
        require(uri.query == null && uri.fragment == null) {
            "WebDAV 地址不要带 ?query 或 #fragment"
        }
        val host = uri.host?.lowercase()
            ?: throw IllegalArgumentException("WebDAV 地址缺少主机名")
        require(host.isNotBlank()) { "WebDAV 地址缺少主机名" }
        require(uri.port == -1 || uri.port in 1..65535) { "WebDAV 端口非法" }
        val portPart = if (uri.port in 1..65535 && uri.port != 443) {
            ":${uri.port}"
        } else {
            ""
        }
        val hostPart = if (host.contains(':')) "[$host]" else host
        var path = uri.rawPath ?: ""
        if (path.isEmpty()) path = "/"
        if (!path.endsWith("/")) path += "/"
        // 路径段拒绝穿越（服务端路径由用户负责，但 .. 不放行）
        require(path.split('/').none { it == ".." }) { "WebDAV 路径非法" }
        require(path.all { it.code < 128 }) {
            "WebDAV 路径含非 ASCII 字符，请使用 percent 编码地址"
        }
        return WebDavEndpoint(
            baseUrl = "https://$hostPart$portPart$path",
            host = host,
        )
    }

    /** 集合内文件 URL：文件名只允许备份命名类安全字符。 */
    fun fileUrl(endpoint: WebDavEndpoint, fileName: String): String {
        require(
            fileName.isNotEmpty() && !fileName.contains('/') &&
                !fileName.contains('\\') && !fileName.contains("..") &&
                fileName.all {
                    it.isLetterOrDigit() || it in "._-"
                },
        ) { "文件名非法" }
        return endpoint.baseUrl + fileName
    }

    /** HTTP Basic 凭据头（UTF-8）；调用方绝不记录返回值。 */
    fun basicAuthHeader(username: String, password: String): String {
        require(username.isNotBlank()) { "WebDAV 账号不能为空" }
        require(password.isNotEmpty()) { "WebDAV 密码不能为空" }
        require(!username.contains(':')) { "WebDAV 账号不能含冒号" }
        val raw = "$username:$password".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.getEncoder().encodeToString(raw)
    }

    /**
     * 解析 PROPFIND multistatus 响应，提取 href 的文件名（basename，
     * percent 解码）。只认 <href> 元素文本，不执行/不展开任何
     * 外部实体（纯正则扫描，无 XXE 面）；集合自身（尾斜杠）跳过。
     */
    fun parsePropfindNames(xml: String): List<String> {
        val hrefRegex = Regex(
            "<(?:[A-Za-z0-9_-]+:)?href\\s*>([^<]*)</(?:[A-Za-z0-9_-]+:)?href\\s*>",
            RegexOption.IGNORE_CASE,
        )
        val names = linkedSetOf<String>()
        for (m in hrefRegex.findAll(xml)) {
            val href = m.groupValues[1].trim()
            if (href.isEmpty() || href.endsWith("/")) continue
            val base = href.substringAfterLast('/')
            if (base.isEmpty()) continue
            val decoded = try {
                URLDecoder.decode(base.replace("+", "%2B"), "UTF-8")
            } catch (_: Exception) {
                base
            }
            if (decoded.isNotEmpty() && !decoded.contains('/')) names.add(decoded)
        }
        return names.toList()
    }

    // ---- 自动备份触发判定 ----

    enum class AutoBackupDecision {
        RUN, DISABLED, NOT_CONFIGURED, TOO_SOON, NEEDS_PASSPHRASE,
    }

    /**
     * 自动备份是否该跑：开关开、已配置、距上次成功 >= 最小间隔
     * （或从未备份）、且本次能拿到备份口令（口令不落盘存储，
     * 由调用方在触发时提供；拿不到则跳过并提示，绝不降级为
     * 无口令/明文备份）。
     */
    fun autoBackupDecision(
        enabled: Boolean,
        configured: Boolean,
        lastSuccessMs: Long,
        nowMs: Long,
        passphraseAvailable: Boolean,
        minIntervalMs: Long = AUTO_BACKUP_MIN_INTERVAL_MS,
    ): AutoBackupDecision = when {
        !enabled -> AutoBackupDecision.DISABLED
        !configured -> AutoBackupDecision.NOT_CONFIGURED
        !passphraseAvailable -> AutoBackupDecision.NEEDS_PASSPHRASE
        lastSuccessMs > 0 && nowMs - lastSuccessMs < minIntervalMs ->
            AutoBackupDecision.TOO_SOON
        else -> AutoBackupDecision.RUN
    }
}
