package com.prism.githubclient.auth

import java.io.File
import java.io.FileOutputStream
import java.security.SecureRandom

/**
 * 原子落盘：同目录唯一临时文件写满+fsync 后 rename 覆盖目标。
 * rename 失败直接抛错并清理临时文件（绝不静默丢数据、绝不退化为
 * 非原子直写目标）；旧文件在 rename 成功前始终完整。
 */
internal object AtomicFile {
    private val random = SecureRandom()

    fun write(target: File, bytes: ByteArray) {
        val parent = target.parentFile
            ?: throw IllegalStateException("目标无父目录：${target.name}")
        parent.mkdirs()
        val suffix = ByteArray(6).also { random.nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val tmp = File(parent, target.name + ".tmp." + suffix)
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (!tmp.renameTo(target)) {
                throw IllegalStateException("原子写入失败：${target.name}")
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }
}

/**
 * 存储 id 校验：id 会拼进文件名（导入包/外部输入可控），只允许
 * 安全字符且拒绝 ".."，防路径穿越写出存储目录。
 */
internal fun requireSafeStoreId(id: String) {
    require(
        id.isNotEmpty() && id.length <= 128 && !id.contains("..") &&
            id.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' },
    ) { "存储 id 非法" }
}
