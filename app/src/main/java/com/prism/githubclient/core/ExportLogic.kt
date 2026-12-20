package com.prism.githubclient.core

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 口令加密导出/导入纯逻辑（v0.28.0，同 PixEz 口径）：
 * 全部本地数据打包为命名条目 JSON，PBKDF2-HMAC-SHA256 派生密钥 +
 * AES-256-GCM 加密，内含 SHA-256 完整性校验。令牌明文永不入包
 * （账号只导出 login/类型元信息，导入后需重新登录）。
 * 纯 JVM 可单测（Android 同算法可用）。
 */
object ExportLogic {

    const val MAGIC = "prism-github-export"
    const val VERSION = 1
    const val KDF_ITERATIONS = 210_000
    const val MIN_PASSWORD_LEN = 8

    /** 条目名白名单前缀（导入防路径穿越与任意文件写入）。 */
    val allowedPrefixes = listOf(
        "accounts-meta.json", "signing/", "templates/", "radar/",
        "theme.json", "downloads-records.json", "editor-drafts.json",
        "editor-workspace/", "ui-sections.json",
    )

    fun validateEntryName(name: String): Boolean {
        if (name.isEmpty() || name.contains("..") || name.startsWith("/") ||
            name.contains('\\')
        ) return false
        return allowedPrefixes.any { name == it || name.startsWith(it) }
    }

    fun validatePassword(password: String): String? = when {
        password.length < MIN_PASSWORD_LEN -> "口令至少 $MIN_PASSWORD_LEN 位"
        password.isBlank() -> "口令不能为空"
        else -> null
    }

    /** 条目分类汇总（导出/导入确认框展示）。 */
    fun summarize(entries: Map<String, String>): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        for (name in entries.keys) {
            val cat = when {
                name == "accounts-meta.json" -> "账号配置（不含令牌）"
                name.startsWith("signing/") -> "签名档案"
                name.startsWith("templates/") -> "运维模板"
                name.startsWith("radar/") -> "更新雷达"
                name == "theme.json" -> "主题设置"
                name == "downloads-records.json" -> "下载记录"
                name == "editor-drafts.json" -> "编辑器草稿"
                name.startsWith("editor-workspace/") -> "编辑器本地文件"
                name == "ui-sections.json" -> "界面分区状态"
                else -> "其他"
            }
            counts[cat] = (counts[cat] ?: 0) + 1
        }
        return counts
    }

    fun summaryText(entries: Map<String, String>): String =
        summarize(entries).entries.joinToString("\n") { "${it.key}：${it.value} 项" }

    private fun canonical(entries: Map<String, String>): String =
        entries.toSortedMap().entries.joinToString("\n") { "${it.key}\n${it.value}" }

    fun integrityOf(entries: Map<String, String>): String =
        MessageDigest.getInstance("SHA-256")
            .digest(canonical(entries).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** 打包明文 JSON（加密前）；条目名先过白名单。 */
    fun packPlain(entries: Map<String, String>, createdAtMs: Long): String {
        for (name in entries.keys) {
            require(validateEntryName(name)) { "条目名非法：$name" }
        }
        return Json.objOf(
            "magic" to MAGIC,
            "v" to VERSION,
            "createdAt" to createdAtMs,
            "sha256" to integrityOf(entries),
            "entries" to Json.objOf(
                *entries.toSortedMap().map { it.key to it.value }.toTypedArray(),
            ),
        ).render()
    }

    /** 解包明文 JSON 并验完整性；失败抛 IllegalArgumentException。 */
    fun unpackPlain(plain: String): Map<String, String> {
        val o = try {
            Json.parse(plain) as? Json.Obj
        } catch (_: Exception) {
            null
        } ?: throw IllegalArgumentException("导出包格式损坏")
        require(o.str("magic") == MAGIC) { "不是本应用的导出包" }
        require((o.long("v") ?: 0L) <= VERSION) { "导出包版本过新，请先升级应用" }
        val entriesObj = o.obj("entries")
            ?: throw IllegalArgumentException("导出包无数据条目")
        val entries = entriesObj.map.mapValues { (_, v) ->
            (v as? Json.Str)?.value
                ?: throw IllegalArgumentException("导出包条目损坏")
        }
        for (name in entries.keys) {
            require(validateEntryName(name)) { "导出包含非法条目：$name" }
        }
        require(o.str("sha256") == integrityOf(entries)) {
            "完整性校验失败，导出包已损坏或被篡改"
        }
        return entries
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** 口令加密导出包（JSON 信封文本）。 */
    fun encryptExport(
        entries: Map<String, String>,
        password: String,
        createdAtMs: Long,
        random: SecureRandom = SecureRandom(),
    ): String {
        validatePassword(password)?.let { throw IllegalArgumentException(it) }
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = deriveKey(password, salt, KDF_ITERATIONS)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, iv),
            )
            val ct = cipher.doFinal(
                packPlain(entries, createdAtMs).toByteArray(Charsets.UTF_8),
            )
            val b64 = Base64.getEncoder()
            return Json.objOf(
                "magic" to MAGIC,
                "v" to VERSION,
                "kdf" to "PBKDF2WithHmacSHA256",
                "iterations" to KDF_ITERATIONS,
                "salt" to b64.encodeToString(salt),
                "iv" to b64.encodeToString(iv),
                "data" to b64.encodeToString(ct),
            ).render()
        } finally {
            key.fill(0)
        }
    }

    /**
     * 口令解密导出包；口令错误/篡改/格式损坏统一抛
     * IllegalArgumentException（不区分原因，防试探）。
     */
    fun decryptExport(envelope: String, password: String): Map<String, String> {
        val o = try {
            Json.parse(envelope) as? Json.Obj
        } catch (_: Exception) {
            null
        } ?: throw IllegalArgumentException("不是有效的导出包文件")
        require(o.str("magic") == MAGIC) { "不是本应用的导出包" }
        val iterations = (o.long("iterations") ?: 0L).toInt()
        require(iterations in 10_000..2_000_000) { "导出包参数异常" }
        val b64 = Base64.getDecoder()
        val salt: ByteArray
        val iv: ByteArray
        val ct: ByteArray
        try {
            salt = b64.decode(o.str("salt") ?: throw IllegalArgumentException("x"))
            iv = b64.decode(o.str("iv") ?: throw IllegalArgumentException("x"))
            ct = b64.decode(o.str("data") ?: throw IllegalArgumentException("x"))
        } catch (_: Exception) {
            throw IllegalArgumentException("导出包已损坏")
        }
        val key = deriveKey(password, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, iv),
            )
            val plain = cipher.doFinal(ct).toString(Charsets.UTF_8)
            return unpackPlain(plain)
        } catch (e: IllegalArgumentException) {
            throw e
        } catch (_: Exception) {
            throw IllegalArgumentException("口令错误或导出包已损坏")
        } finally {
            key.fill(0)
        }
    }
}

/** 主密钥数量判定（同 PixEz 口径：正常 1 把，≥2 把超额只提示绝不删除）。 */
object MasterKeyLogic {
    /** 全应用唯一主密钥别名（原令牌密钥升格，其余存储迁入）。 */
    const val MASTER_ALIAS = "github_token_key_v1"

    /** 全应用唯一创建别名：任何模块不得另建密钥（单测钉死，防再出多把）。 */
    val creationAliases = listOf(MASTER_ALIAS)

    /** 历史独立别名：只读解密迁移用，永不再创建、永不删除。 */
    val legacyAliases = listOf(
        "signing_profiles_key_v1", "ops_templates_key_v1", "page_cache_key_v1",
    )

    enum class Status { NONE, OK, EXCESS }

    fun status(count: Int): Status = when {
        count <= 0 -> Status.NONE
        count == 1 -> Status.OK
        else -> Status.EXCESS
    }

    fun statusText(count: Int): String = when (status(count)) {
        Status.NONE -> "主密钥尚未创建（首次登录/保存时自动生成 1 把）"
        Status.OK -> "主密钥 1 把（正常）"
        Status.EXCESS -> "主密钥超额：共 $count 把（正常应为 1 把）"
    }

    const val EXCESS_GUIDANCE =
        "检测到本应用 Keystore 中有多把密钥。应用绝不删除任何密钥；" +
            "多余密钥多为旧版本独立密钥残留，数据已迁入主密钥。\n\n" +
            "处理方法：先在「我的 → 数据与密钥」导出全部数据，" +
            "再卸载本应用（由系统清除全部密钥），重装后导入数据并重新登录。\n\n" +
            "不处理也可继续使用，只是每次打开会提醒。"
}
