package com.prism.githubclient.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.prism.githubclient.core.CacheBackend
import com.prism.githubclient.core.PageCache
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 页面缓存加密落盘：Keystore 只存一把主密钥（进程内取一次句柄），
 * 每条缓存用该密钥 AES-256-GCM 加密落 noBackupFilesDir，按账号哈希分目录隔离。
 * 解密失败视为无缓存（不回退明文），条目文件随手删除。
 */
class PageCacheStore(context: Context) {
    private val root = File(context.noBackupFilesDir, "page-cache")
    @Volatile private var masterKey: SecretKey? = null

    private fun key(): SecretKey {
        masterKey?.let { return it }
        synchronized(this) {
            masterKey?.let { return it }
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val existing = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
            val k = existing ?: run {
                val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                fun spec(strongBox: Boolean) = KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .apply { if (strongBox) try { setIsStrongBoxBacked(true) } catch (_: Exception) { } }
                    .build()
                try { gen.init(spec(true)); gen.generateKey() }
                catch (_: Exception) { gen.init(spec(false)); gen.generateKey() }
            }
            masterKey = k
            return k
        }
    }

    private fun accountDir(token: String): File {
        val id = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(16)
        return File(root, id).apply { mkdirs() }
    }

    /** 为当前账号建缓存实例；token 只用于派生目录名，不落盘。 */
    fun cacheFor(token: String): PageCache = PageCache(EncryptedBackend(accountDir(token)))

    /** 退出登录：清该账号缓存目录。 */
    fun clearAccount(token: String) {
        accountDir(token).deleteRecursively()
    }

    private inner class EncryptedBackend(private val dir: File) : CacheBackend {
        private fun file(key: String) = File(dir, "$key.bin")

        override fun load(key: String): ByteArray? {
            val f = file(key)
            if (!f.exists()) return null
            return try {
                val raw = f.readBytes()
                val ivLen = raw[0].toInt()
                val iv = raw.copyOfRange(1, 1 + ivLen)
                val ct = raw.copyOfRange(1 + ivLen, raw.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
                cipher.doFinal(ct)
            } catch (_: Exception) {
                f.delete()
                null
            }
        }

        override fun save(key: String, data: ByteArray) {
            try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key())
                val iv = cipher.iv
                val ct = cipher.doFinal(data)
                val tmp = File(dir, "$key.tmp")
                tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + ct)
                tmp.renameTo(file(key))
            } catch (_: Exception) { /* 缓存写失败不影响功能 */ }
        }

        override fun delete(key: String) { file(key).delete() }

        override fun keys(): List<String> =
            dir.listFiles()?.filter { it.name.endsWith(".bin") }
                ?.map { it.name.removeSuffix(".bin") } ?: emptyList()

        override fun clear() {
            dir.listFiles()?.forEach { it.delete() }
        }

        override fun totalBytes(): Long =
            dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    companion object { private const val ALIAS = "page_cache_key_v1" }
}
