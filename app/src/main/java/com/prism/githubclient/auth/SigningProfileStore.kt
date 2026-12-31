package com.prism.githubclient.auth

import android.content.Context
import com.prism.githubclient.core.Json
import java.io.File
import java.security.SecureRandom
import java.util.Base64

/**
 * 软件签名档案存储：每套档案（钥匙文件字节 + 两个密码 + 元信息）整体经
 * 全应用唯一主密钥（MasterKey）AES-256-GCM 信封加密后落 noBackupFilesDir/signing/
 * （退出登录不清签名档案；旧独立密钥只读迁移，绝不删除）。
 * 无明文回退：解密失败的档案跳过不展示。
 */
data class SigningProfile(
    val id: String,
    val label: String,
    val alias: String,
    val dnSummary: String,
    val fingerprintSha256: String,
    val createdAtMs: Long,
    val notAfterMs: Long,
    val keystoreBytes: ByteArray,
    val storePassword: String,
    val keyPassword: String,
) {
    // data class 默认 toString 会打印两个密码，必须脱敏
    override fun toString(): String =
        "SigningProfile(id=$id, label=$label, alias=$alias, passwords=***)"
}

class SigningProfileStore(context: Context) {
    private val dir = File(context.noBackupFilesDir, "signing").apply { mkdirs() }

    fun newId(): String {
        val rand = ByteArray(6).also { SecureRandom().nextBytes(it) }
        return System.currentTimeMillis().toString(36) + "-" +
            rand.joinToString("") { "%02x".format(it) }
    }

    fun save(profile: SigningProfile) {
        requireSafeStoreId(profile.id)
        val json = Json.objOf(
            "id" to profile.id,
            "label" to profile.label,
            "alias" to profile.alias,
            "dn" to profile.dnSummary,
            "fingerprint" to profile.fingerprintSha256,
            "createdAt" to profile.createdAtMs,
            "notAfter" to profile.notAfterMs,
            "keystore" to Base64.getEncoder().encodeToString(profile.keystoreBytes),
            "storePassword" to profile.storePassword,
            "keyPassword" to profile.keyPassword,
        ).render()
        val plain = json.toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(
                File(dir, profile.id + ".bin"),
                MasterKey.encrypt(plain, purpose(profile.id)),
            )
        } finally {
            plain.fill(0)
        }
    }

    /** 全部档案，按创建时间倒序；解密失败的跳过。 */
    fun list(): List<SigningProfile> {
        val files = dir.listFiles { f -> f.name.endsWith(".bin") } ?: return emptyList()
        return files.mapNotNull { load(it) }.sortedByDescending { it.createdAtMs }
    }

    private fun load(file: File): SigningProfile? {
        return try {
        val result = MasterKey.decrypt(
            file.readBytes(), LEGACY_ALIAS, purpose(file.nameWithoutExtension),
        ) ?: return null
        val plain = result.plain
        try {
            val o = Json.parse(plain.toString(Charsets.UTF_8)) as Json.Obj
            val profile = SigningProfile(
                id = o.str("id") ?: return null,
                label = o.str("label") ?: "",
                alias = o.str("alias") ?: "",
                dnSummary = o.str("dn") ?: "",
                fingerprintSha256 = o.str("fingerprint") ?: "",
                createdAtMs = o.long("createdAt") ?: 0L,
                notAfterMs = o.long("notAfter") ?: 0L,
                keystoreBytes = Base64.getDecoder().decode(o.str("keystore") ?: return null),
                storePassword = o.str("storePassword") ?: return null,
                keyPassword = o.str("keyPassword") ?: return null,
            )
            if (result.needsReencrypt) runCatching { save(profile) } // 迁入主密钥 v2 信封
            profile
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
        private const val LEGACY_ALIAS = "signing_profiles_key_v1"
        private fun purpose(id: String) = "signing/$id"
    }
}
