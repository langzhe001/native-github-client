package com.prism.githubclient.auth

import android.content.Context
import com.prism.githubclient.core.OpsTemplate
import com.prism.githubclient.core.OpsTemplates
import java.io.File
import java.security.SecureRandom

/**
 * 运维模板存储：每套模板经全应用唯一主密钥（MasterKey）AES-256-GCM
 * 信封加密后落 noBackupFilesDir/templates/（旧独立别名只读迁移、绝不
 * 删除；退出登录不清模板）。模板只含引用与非敏感配置，加密是纵深防御；
 * 无明文回退：解密/解码失败的模板跳过不展示。
 */
class OpsTemplateStore(context: Context) {
    private val dir = File(context.noBackupFilesDir, "templates").apply { mkdirs() }

    fun newId(): String {
        val rand = ByteArray(6).also { SecureRandom().nextBytes(it) }
        return System.currentTimeMillis().toString(36) + "-" +
            rand.joinToString("") { "%02x".format(it) }
    }

    fun save(template: OpsTemplate) {
        requireSafeStoreId(template.id)
        val plain = OpsTemplates.encode(template).toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(
                File(dir, template.id + ".bin"),
                MasterKey.encrypt(plain, purpose(template.id)),
            )
        } finally {
            plain.fill(0)
        }
    }

    /** 全部模板，按更新时间倒序；解密/解码失败的跳过。 */
    fun list(): List<OpsTemplate> {
        val files = dir.listFiles { f -> f.name.endsWith(".bin") } ?: return emptyList()
        return files.mapNotNull { load(it) }.sortedByDescending { it.updatedAtMs }
    }

    private fun load(file: File): OpsTemplate? {
        return try {
            val result = MasterKey.decrypt(
                file.readBytes(), LEGACY_ALIAS, purpose(file.nameWithoutExtension),
            ) ?: return null
            val plain = result.plain
            try {
                val template = OpsTemplates.decode(plain.toString(Charsets.UTF_8))
                if (result.needsReencrypt && template != null) {
                    runCatching { save(template) } // 迁入主密钥
                }
                template
            } finally {
                plain.fill(0)
            }
        } catch (e: Exception) {
            null
        }
    }

    fun delete(id: String) {
        requireSafeStoreId(id)
        File(dir, "$id.bin").delete()
    }

    companion object {
        private const val LEGACY_ALIAS = "ops_templates_key_v1"
        private fun purpose(id: String) = "templates/$id"
    }
}
