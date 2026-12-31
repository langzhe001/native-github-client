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
 * 口令加密导出/导入纯逻辑（vault 切片，同 PixEz 口径并升级 v2）：
 * 全部本地数据打包为命名条目 JSON，PBKDF2-HMAC-SHA256 派生密钥 +
 * AES-256-GCM 加密。令牌明文永不入包（账号只导出 login/类型元信息，
 * 导入后需重新登录）。纯 JVM 可单测（Android 同算法可用）。
 *
 * v2 信封相对 v1 的变化（v1 只读兼容解密，永不再产出）：
 * - KDF 迭代 210_000 -> [KDF_ITERATIONS]（600_000，OWASP 对
 *   PBKDF2-HMAC-SHA256 的推荐量级；下限验收 310_000）；
 * - salt 16B -> 32B，IV 恒 12B（96-bit，GCM 推荐），每次随机生成，
 *   同一口令两次导出 salt/IV/密文必然不同；
 * - AAD 绑定信封头（magic|版本|kdf|迭代|salt|iv），改头即解密失败，
 *   防降迭代/换 salt 的降级篡改；
 * - 信封内嵌密文 SHA-256（"sha256" 字段），解密前先常数时间比对，
 *   与包内条目完整性哈希（长度前缀规范化，防拼接歧义）双重校验；
 * - 解密严格校验 magic/版本/kdf 名/迭代区间/salt 与 IV 长度，
 *   任一异常统一失败（fail-closed，无明文回退、不区分口令错误与损坏）。
 */
object ExportLogic {

    const val MAGIC = "prism-github-export"
    const val VERSION = 2

    /** 仍可解密的最旧信封版本（只读兼容）。 */
    const val MIN_READABLE_VERSION = 1
    const val KDF_NAME = "PBKDF2WithHmacSHA256"

    /** 新导出迭代数（>=310_000 要求之上取 OWASP 推荐 600_000）。 */
    const val KDF_ITERATIONS = 600_000

    /** v2 信封验收迭代下限；低于此视为降级篡改直接拒绝。 */
    const val KDF_MIN_ITERATIONS_V2 = 310_000

    /** v1 信封验收迭代下限（v1 产出恒为 210_000）。 */
    const val KDF_MIN_ITERATIONS_V1 = 210_000

    /** 迭代上限，防恶意信封把解密拖成 DoS。 */
    const val KDF_MAX_ITERATIONS = 2_000_000
    const val SALT_BYTES = 32
    const val IV_BYTES = 12
    const val MIN_PASSWORD_LEN = 12
    const val MAX_PASSWORD_LEN = 1024
    const val MAX_ENTRIES = 4096
    const val MAX_ENTRY_NAME_LEN = 512

    /** 条目名白名单前缀（导入防路径穿越与任意文件写入）。 */
    val allowedPrefixes = listOf(
        "accounts-meta.json", "signing/", "templates/", "radar/",
        "theme.json", "downloads-records.json", "editor-drafts.json",
        "editor-workspace/", "ui-sections.json",
    )

    fun validateEntryName(name: String): Boolean {
        if (name.isEmpty() || name.length > MAX_ENTRY_NAME_LEN) return false
        if (name.startsWith("/") || name.contains('\\')) return false
        if (name.any { it.code < 0x20 || it.code == 0x7f }) return false
        // 逐段校验：拒绝空段、"."、".."（"a..b" 这类合法文件名放行）
        if (name.split('/').any { it.isEmpty() || it == "." || it == ".." }) {
            return false
        }
        return allowedPrefixes.any { prefix ->
            if (prefix.endsWith("/")) {
                name.startsWith(prefix) && name.length > prefix.length
            } else {
                name == prefix
            }
        }
    }

    /**
     * 新设口令校验（导出/备份时）；解密旧包不套用（旧口令可短于现行下限）。
     * 返回 null 表示可用，否则为中文原因。
     */
    fun validatePassword(password: String): String? = when {
        password.isBlank() -> "口令不能为空"
        password.length < MIN_PASSWORD_LEN -> "口令至少 $MIN_PASSWORD_LEN 位"
        password.length > MAX_PASSWORD_LEN -> "口令过长（至多 $MAX_PASSWORD_LEN 位）"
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

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** 常数时间哈希比对（大小写不敏感的十六进制）。 */
    fun verifySha256Hex(bytes: ByteArray, expectedHex: String?): Boolean {
        if (expectedHex.isNullOrBlank()) return false
        val actual = sha256Hex(bytes).toByteArray(Charsets.UTF_8)
        val expected = expectedHex.trim().lowercase().toByteArray(Charsets.UTF_8)
        return MessageDigest.isEqual(actual, expected)
    }

    /**
     * v2 规范化：长度前缀逐条拼接，杜绝 v1 "key\nvalue" 拼接歧义
     * （value 内嵌换行+伪 key 可与另一组条目撞出同一规范串）。
     */
    private fun canonicalV2(entries: Map<String, String>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        for ((k, v) in entries.toSortedMap()) {
            val kb = k.toByteArray(Charsets.UTF_8)
            val vb = v.toByteArray(Charsets.UTF_8)
            out.write(kb.size.toString().toByteArray(Charsets.UTF_8))
            out.write(':'.code)
            out.write(kb)
            out.write(vb.size.toString().toByteArray(Charsets.UTF_8))
            out.write(':'.code)
            out.write(vb)
        }
        return out.toByteArray()
    }

    private fun canonicalV1(entries: Map<String, String>): String =
        entries.toSortedMap().entries.joinToString("\n") { "${it.key}\n${it.value}" }

    /** 当前版本（v2）条目完整性哈希。 */
    fun integrityOf(entries: Map<String, String>): String =
        sha256Hex(canonicalV2(entries))

    private fun integrityOfVersion(entries: Map<String, String>, version: Int): String =
        if (version >= 2) integrityOf(entries)
        else sha256Hex(canonicalV1(entries).toByteArray(Charsets.UTF_8))

    /** 打包明文 JSON（加密前）；条目名先过白名单。 */
    fun packPlain(entries: Map<String, String>, createdAtMs: Long): String {
        require(entries.size <= MAX_ENTRIES) { "条目过多" }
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
        val version = (o.long("v") ?: 0L).toInt()
        require(version in MIN_READABLE_VERSION..VERSION) {
            "导出包版本不支持，请先升级应用"
        }
        val entriesObj = o.obj("entries")
            ?: throw IllegalArgumentException("导出包无数据条目")
        require(entriesObj.map.size <= MAX_ENTRIES) { "导出包条目过多" }
        val entries = entriesObj.map.mapValues { (_, v) ->
            (v as? Json.Str)?.value
                ?: throw IllegalArgumentException("导出包条目损坏")
        }
        for (name in entries.keys) {
            require(validateEntryName(name)) { "导出包含非法条目：$name" }
        }
        val expected = o.str("sha256")
            ?: throw IllegalArgumentException("导出包缺完整性校验")
        val actual = integrityOfVersion(entries, version)
            .toByteArray(Charsets.UTF_8)
        require(
            MessageDigest.isEqual(
                actual, expected.lowercase().toByteArray(Charsets.UTF_8),
            ),
        ) { "完整性校验失败，导出包已损坏或被篡改" }
        return entries
    }

    private fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        return try {
            SecretKeyFactory.getInstance(KDF_NAME)
                .generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** v2 AAD：绑定信封头全部参数，任何改动都使 GCM 校验失败。 */
    private fun aad(
        version: Int, iterations: Int, saltB64: String, ivB64: String,
    ): ByteArray =
        "$MAGIC|v$version|$KDF_NAME|$iterations|$saltB64|$ivB64"
            .toByteArray(Charsets.UTF_8)

    /** 口令加密导出包（v2 JSON 信封文本）。 */
    fun encryptExport(
        entries: Map<String, String>,
        password: String,
        createdAtMs: Long,
        random: SecureRandom = SecureRandom(),
    ): String {
        validatePassword(password)?.let { throw IllegalArgumentException(it) }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val b64 = Base64.getEncoder()
        val saltB64 = b64.encodeToString(salt)
        val ivB64 = b64.encodeToString(iv)
        val key = deriveKey(password, salt, KDF_ITERATIONS)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, iv),
            )
            cipher.updateAAD(aad(VERSION, KDF_ITERATIONS, saltB64, ivB64))
            val ct = cipher.doFinal(
                packPlain(entries, createdAtMs).toByteArray(Charsets.UTF_8),
            )
            return Json.objOf(
                "magic" to MAGIC,
                "v" to VERSION,
                "kdf" to KDF_NAME,
                "iterations" to KDF_ITERATIONS,
                "salt" to saltB64,
                "iv" to ivB64,
                "sha256" to sha256Hex(ct),
                "data" to b64.encodeToString(ct),
            ).render()
        } finally {
            key.fill(0)
        }
    }

    /**
     * 口令解密导出包（v2 + v1 只读兼容）；口令错误/篡改/格式损坏统一抛
     * IllegalArgumentException（不区分原因，防试探；无明文回退）。
     */
    fun decryptExport(envelope: String, password: String): Map<String, String> {
        val o = try {
            Json.parse(envelope) as? Json.Obj
        } catch (_: Exception) {
            null
        } ?: throw IllegalArgumentException("不是有效的导出包文件")
        require(o.str("magic") == MAGIC) { "不是本应用的导出包" }
        val version = (o.long("v") ?: 0L).toInt()
        require(version in MIN_READABLE_VERSION..VERSION) {
            "导出包版本不支持，请先升级应用"
        }
        require(o.str("kdf") == KDF_NAME) { "导出包参数异常" }
        val iterations = (o.long("iterations") ?: 0L).toInt()
        val minIterations =
            if (version >= 2) KDF_MIN_ITERATIONS_V2 else KDF_MIN_ITERATIONS_V1
        require(iterations in minIterations..KDF_MAX_ITERATIONS) {
            "导出包参数异常"
        }
        val saltB64 = o.str("salt") ?: throw IllegalArgumentException("导出包已损坏")
        val ivB64 = o.str("iv") ?: throw IllegalArgumentException("导出包已损坏")
        val dataB64 = o.str("data") ?: throw IllegalArgumentException("导出包已损坏")
        val b64 = Base64.getDecoder()
        val salt: ByteArray
        val iv: ByteArray
        val ct: ByteArray
        try {
            salt = b64.decode(saltB64)
            iv = b64.decode(ivB64)
            ct = b64.decode(dataB64)
        } catch (_: Exception) {
            throw IllegalArgumentException("导出包已损坏")
        }
        require(salt.size in 16..64) { "导出包参数异常" }
        require(iv.size == IV_BYTES) { "导出包参数异常" }
        require(ct.size > 16) { "导出包已损坏" } // 至少 GCM tag + 1B 明文
        if (version >= 2) {
            // 内嵌密文哈希：解密前先验，截断/替换密文直接拒绝
            require(verifySha256Hex(ct, o.str("sha256"))) {
                "完整性校验失败，导出包已损坏或被篡改"
            }
        }
        val key = deriveKey(password, salt, iterations)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"),
                GCMParameterSpec(128, iv),
            )
            if (version >= 2) {
                cipher.updateAAD(aad(version, iterations, saltB64, ivB64))
            }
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

    /**
     * 超额提示文案（over-quota notice path）：别名清单只用于展示残留，
     * 应用绝不删除任何密钥；residualAliases 为主别名之外的全部别名。
     */
    fun excessNotice(aliases: List<String>): String? {
        if (status(aliases.size) != Status.EXCESS) return null
        val residual = aliases.filter { it != MASTER_ALIAS }
        return statusText(aliases.size) +
            if (residual.isEmpty()) "" else
                "\n残留别名（只提示、绝不删除）：${residual.joinToString("、")}"
    }

    const val EXCESS_GUIDANCE =
        "检测到本应用 Keystore 中有多把密钥。应用绝不删除任何密钥；" +
            "多余密钥多为旧版本独立密钥残留，数据已迁入主密钥。\n\n" +
            "处理方法：先在「我的 → 数据与密钥」导出全部数据，" +
            "再卸载本应用（由系统清除全部密钥），重装后导入数据并重新登录。\n\n" +
            "不处理也可继续使用，只是每次打开会提醒。"
}
