package com.prism.githubclient.auth

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.prism.githubclient.core.MasterKeyLogic
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 全应用唯一主密钥（同 PixEz 口径）：
 * - 正常只有 1 把（[MasterKeyLogic.MASTER_ALIAS]），令牌/签名档案/
 *   运维模板/页面缓存/WebDAV 凭据/恢复前备份全部经它信封加密；
 *   全仓 KeyGenerator 创建点仅此一处（crypto/Pkcs12 的 RSA 是内存
 *   临时密钥对、不入 Keystore、无别名，不计入主密钥数量）；
 * - 历史独立别名只读解密迁移（解出即以主密钥重加密落盘），
 *   永不再创建、**绝不删除任何密钥**（无 deleteEntry 调用）；
 * - 打开时检测数量，≥2 把只提示超额与处理方法（导出→卸载由系统
 *   清除→重装导入），不自动处理（见 [overQuotaNotice]）。
 * 创建走同步双检：已有绝不重建，防并发双建。
 *
 * 信封格式 v2：magic "NGM2"(4B) + ivLen(1B) + iv(12B) + 密文，
 * AES-256-GCM（128-bit tag，IV 由 Keystore 随机生成、
 * setRandomizedEncryptionRequired(true) 强制），AAD 绑定调用方
 * purpose（如 "token/accounts-v1"、"signing/<id>"）：密文被搬到
 * 另一存储槽位即解密失败。旧格式 ivLen+iv+密文（无 AAD）只读
 * 兼容，解出后 [DecryptResult.needsReencrypt]=true，调用方须以
 * v2 格式重加密落盘完成迁移。任一失败返回 null（fail-closed，
 * 无明文回退）。
 */
object MasterKey {
    private val lock = Any()
    @Volatile private var cached: SecretKey? = null

    /** v2 信封魔数；旧格式首字节是 ivLen（12），不会撞魔数。 */
    private val MAGIC_V2 = byteArrayOf('N'.code.toByte(), 'G'.code.toByte(),
        'M'.code.toByte(), '2'.code.toByte())

    /** 未指定 purpose 的旧调用默认 AAD（新代码应传具体 purpose）。 */
    const val DEFAULT_PURPOSE = "app/default-v1"

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** 本应用 Keystore 全部别名（系统按 UID 隔离，只含本应用的）。 */
    fun aliases(): List<String> = try {
        keyStore().aliases().toList()
    } catch (_: Exception) {
        emptyList()
    }

    fun count(): Int = aliases().size

    /** 主别名之外的残留别名（只读展示，绝不删除）。 */
    fun residualAliases(): List<String> =
        aliases().filter { it != MasterKeyLogic.MASTER_ALIAS }

    /** 超额（≥2 把）提示；正常/未创建返回 null。只提示，绝不删除。 */
    fun overQuotaNotice(): String? = MasterKeyLogic.excessNotice(aliases())

    private fun existing(alias: String): SecretKey? = try {
        (keyStore().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    } catch (_: Exception) {
        null
    }

    /** 主密钥：已有直接用，没有才生成（StrongBox 优先，失败回退 TEE）。 */
    fun key(): SecretKey {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            existing(MasterKeyLogic.MASTER_ALIAS)?.let {
                cached = it
                return it
            }
            val gen = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore",
            )
            fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(
                MasterKeyLogic.MASTER_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
                .apply {
                    if (strongBox) try {
                        setIsStrongBoxBacked(true)
                    } catch (_: Exception) { }
                }
                .build()
            val created = try {
                gen.init(spec(true)); gen.generateKey()
            } catch (_: Exception) {
                // 并发/竞态下可能已被创建，先复查再生成
                existing(MasterKeyLogic.MASTER_ALIAS) ?: run {
                    gen.init(spec(false)); gen.generateKey()
                }
            }
            cached = created
            return created
        }
    }

    /**
     * 以主密钥加密（v2 信封）：[purpose] 作 AAD 绑定存储槽位，
     * 解密时必须传同一 purpose。输出 MAGIC_V2 + ivLen + iv + 密文。
     */
    fun encrypt(plain: ByteArray, purpose: String = DEFAULT_PURPOSE): ByteArray {
        require(purpose.isNotBlank()) { "purpose 不能为空" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        require(iv.size in 1..255) { "IV 长度异常" }
        return MAGIC_V2 + byteArrayOf(iv.size.toByte()) + iv +
            cipher.doFinal(plain)
    }

    data class DecryptResult(
        val plain: ByteArray,
        val usedLegacy: Boolean,
        /** 旧格式/旧密钥解出：调用方应以 v2 主密钥信封重加密落盘。 */
        val needsReencrypt: Boolean = usedLegacy,
    )

    /**
     * 解密：v2 信封先主密钥+purpose AAD；旧格式先主密钥（无 AAD），
     * 失败再试历史别名（只读）。全部失败返回 null（不回退明文）。
     */
    fun decrypt(
        raw: ByteArray,
        legacyAlias: String?,
        purpose: String = DEFAULT_PURPOSE,
    ): DecryptResult? {
        if (raw.isEmpty()) return null
        val isV2 = raw.size > MAGIC_V2.size &&
            MAGIC_V2.indices.all { raw[it] == MAGIC_V2[it] }
        val headerLen = if (isV2) MAGIC_V2.size else 0
        if (raw.size <= headerLen) return null
        val ivLen = raw[headerLen].toInt() and 0xff
        // GCM IV 验收 12..16B（AndroidKeyStore 随机 IV 恒 12B）；
        // 密文至少含 16B tag，空明文不产出
        if (ivLen !in 12..16) return null
        if (headerLen + 1 + ivLen + 16 > raw.size) return null
        val iv = raw.copyOfRange(headerLen + 1, headerLen + 1 + ivLen)
        val ct = raw.copyOfRange(headerLen + 1 + ivLen, raw.size)
        fun tryKey(k: SecretKey, aad: ByteArray?): ByteArray? = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            if (aad != null) cipher.updateAAD(aad)
            cipher.doFinal(ct)
        } catch (_: Exception) {
            null
        }
        val aad = if (isV2) purpose.toByteArray(Charsets.UTF_8) else null
        // 主密钥生成/读取失败不外抛：降级为解密失败（视为未登录），不闪退
        val master = try { key() } catch (_: Throwable) { null }
        if (master != null) {
            tryKey(master, aad)?.let {
                return DecryptResult(it, usedLegacy = false,
                    needsReencrypt = !isV2)
            }
        }
        if (!isV2 && legacyAlias != null &&
            legacyAlias != MasterKeyLogic.MASTER_ALIAS
        ) {
            existing(legacyAlias)?.let { legacy ->
                tryKey(legacy, null)?.let {
                    return DecryptResult(it, usedLegacy = true,
                        needsReencrypt = true)
                }
            }
        }
        return null
    }
}
