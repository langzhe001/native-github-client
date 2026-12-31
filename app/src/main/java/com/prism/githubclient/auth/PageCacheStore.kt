package com.prism.githubclient.auth

import android.content.Context
import com.prism.githubclient.core.CacheBackend
import com.prism.githubclient.core.PageCache
import java.io.File
import java.security.MessageDigest

/**
 * 页面缓存加密落盘：全应用唯一主密钥（MasterKey，旧缓存密钥只读迁移），
 * 每条缓存用该密钥 AES-256-GCM 加密落 noBackupFilesDir，按账号哈希分目录隔离。
 * 解密失败视为无缓存（不回退明文），条目文件随手删除。
 */
class PageCacheStore(context: Context) {
    private val root = File(context.noBackupFilesDir, "page-cache")
    private fun accountDir(token: String): File {
        val id = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }.take(16)
        return File(root, id).apply { mkdirs() }
    }

    /** 为当前账号建缓存实例；token 只用于派生目录名，不落盘。 */
    fun cacheFor(token: String): PageCache = PageCache(EncryptedBackend(accountDir(token)))

    /** 主动迁移：逐条读全部缓存，旧密钥密文读时即以主密钥重加密（旧密钥停用不删）。 */
    fun migrateAll() {
        root.listFiles()?.filter { it.isDirectory }?.forEach { dir ->
            val backend = EncryptedBackend(dir)
            backend.keys().forEach { runCatching { backend.load(it) } }
        }
    }

    /** 退出登录：清该账号缓存目录。 */
    fun clearAccount(token: String) {
        accountDir(token).deleteRecursively()
    }

    private inner class EncryptedBackend(private val dir: File) : CacheBackend {
        private fun file(key: String) = File(dir, "$key.bin")

        override fun load(key: String): ByteArray? {
            if (runCatching { requireSafeStoreId(key) }.isFailure) return null
            val f = file(key)
            if (!f.exists()) return null
            return try {
                val result = MasterKey.decrypt(f.readBytes(), LEGACY_ALIAS, purpose(key))
                if (result == null) {
                    f.delete()
                    null
                } else {
                    if (result.needsReencrypt) {
                        runCatching {
                            AtomicFile.write(f, MasterKey.encrypt(result.plain, purpose(key)))
                        }
                    }
                    result.plain
                }
            } catch (_: Exception) {
                f.delete()
                null
            }
        }

        override fun save(key: String, data: ByteArray) {
            try {
                requireSafeStoreId(key)
                AtomicFile.write(file(key), MasterKey.encrypt(data, purpose(key)))
            } catch (_: Exception) { /* 缓存写失败不影响功能 */ }
        }

        private fun purpose(key: String) = "page-cache/${dir.name}/$key"

        override fun delete(key: String) {
            if (runCatching { requireSafeStoreId(key) }.isSuccess) file(key).delete()
        }

        override fun keys(): List<String> =
            dir.listFiles()?.filter { it.name.endsWith(".bin") }
                ?.map { it.name.removeSuffix(".bin") } ?: emptyList()

        override fun clear() {
            dir.listFiles()?.forEach { it.delete() }
        }

        override fun totalBytes(): Long =
            dir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    companion object { private const val LEGACY_ALIAS = "page_cache_key_v1" }
}
