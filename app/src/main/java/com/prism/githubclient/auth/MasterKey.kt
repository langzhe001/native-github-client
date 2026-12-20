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
 * 全应用唯一主密钥（v0.28.0，同 PixEz 口径）：
 * - 正常只有 1 把（[MasterKeyLogic.MASTER_ALIAS]），令牌/签名档案/
 *   运维模板/页面缓存全部经它信封加密；
 * - 历史独立别名只读解密迁移（解出即以主密钥重加密落盘），
 *   永不再创建、**绝不删除任何密钥**；
 * - 打开时检测数量，≥2 把只提示超额与处理方法（导出→卸载由系统
 *   清除→重装导入），不自动处理。
 * 创建走同步双检：已有绝不重建，防并发双建。
 */
object MasterKey {
    private val lock = Any()
    @Volatile private var cached: SecretKey? = null

    private fun keyStore(): KeyStore =
        KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    /** 本应用 Keystore 全部别名（系统按 UID 隔离，只含本应用的）。 */
    fun aliases(): List<String> = try {
        keyStore().aliases().toList()
    } catch (_: Exception) {
        emptyList()
    }

    fun count(): Int = aliases().size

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

    /** 以主密钥加密：输出 ivLen(1B) + iv + 密文。 */
    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        return byteArrayOf(iv.size.toByte()) + iv + cipher.doFinal(plain)
    }

    data class DecryptResult(val plain: ByteArray, val usedLegacy: Boolean)

    /**
     * 解密：先主密钥，失败再试历史别名（只读）。
     * usedLegacy=true 时调用方应以主密钥重加密落盘完成迁移。
     * 全部失败返回 null（不回退明文）。
     */
    fun decrypt(raw: ByteArray, legacyAlias: String?): DecryptResult? {
        if (raw.isEmpty()) return null
        val ivLen = raw[0].toInt()
        if (ivLen <= 0 || 1 + ivLen >= raw.size) return null
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val ct = raw.copyOfRange(1 + ivLen, raw.size)
        fun tryKey(k: SecretKey): ByteArray? = try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        } catch (_: Exception) {
            null
        }
        // 主密钥生成/读取失败不外抛：降级为解密失败（视为未登录），不闪退
        val master = try { key() } catch (_: Throwable) { null }
        if (master != null) {
            tryKey(master)?.let { return DecryptResult(it, usedLegacy = false) }
        }
        if (legacyAlias != null && legacyAlias != MasterKeyLogic.MASTER_ALIAS) {
            existing(legacyAlias)?.let { legacy ->
                tryKey(legacy)?.let { return DecryptResult(it, usedLegacy = true) }
            }
        }
        return null
    }
}
