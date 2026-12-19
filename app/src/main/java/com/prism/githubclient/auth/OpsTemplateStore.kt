package com.prism.githubclient.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.prism.githubclient.core.OpsTemplate
import com.prism.githubclient.core.OpsTemplates
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 运维模板存储：每套模板经 AndroidKeyStore AES-256-GCM 信封加密后落
 * noBackupFilesDir/templates/，与 SigningProfileStore 同一路子、独立密钥别名
 * （退出登录不清模板）。模板本身只含引用与非敏感配置，加密是纵深防御；
 * 无明文回退：解密/解码失败的模板跳过不展示。
 */
class OpsTemplateStore(context: Context) {
    private val dir = File(context.noBackupFilesDir, "templates").apply { mkdirs() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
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
        return try {
            gen.init(spec(true)); gen.generateKey()
        } catch (e: Exception) {
            gen.init(spec(false)); gen.generateKey()
        }
    }

    fun newId(): String {
        val rand = ByteArray(6).also { SecureRandom().nextBytes(it) }
        return System.currentTimeMillis().toString(36) + "-" +
            rand.joinToString("") { "%02x".format(it) }
    }

    fun save(template: OpsTemplate) {
        val plain = OpsTemplates.encode(template).toByteArray(Charsets.UTF_8)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain)
            val tmp = File(dir, template.id + ".bin.tmp")
            tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + ct)
            tmp.renameTo(File(dir, template.id + ".bin"))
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
            val raw = file.readBytes()
            val ivLen = raw[0].toInt()
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ct = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(ct)
            try {
                OpsTemplates.decode(plain.toString(Charsets.UTF_8))
            } finally {
                plain.fill(0)
            }
        } catch (e: Exception) {
            null
        }
    }

    fun delete(id: String) {
        File(dir, "$id.bin").delete()
    }

    companion object { private const val ALIAS = "ops_templates_key_v1" }
}
