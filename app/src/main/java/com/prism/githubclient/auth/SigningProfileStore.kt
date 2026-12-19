package com.prism.githubclient.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.prism.githubclient.core.Json
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 软件签名档案存储：每套档案（钥匙文件字节 + 两个密码 + 元信息）整体经
 * AndroidKeyStore AES-256-GCM 信封加密后落 noBackupFilesDir/signing/，
 * 与 TokenStore 同一路子、独立密钥别名（退出登录不清签名档案）。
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
)

class SigningProfileStore(context: Context) {
    private val dir = File(context.noBackupFilesDir, "signing").apply { mkdirs() }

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

    fun save(profile: SigningProfile) {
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
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain)
            val tmp = File(dir, profile.id + ".bin.tmp")
            tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + ct)
            tmp.renameTo(File(dir, profile.id + ".bin"))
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
        val raw = file.readBytes()
        val ivLen = raw[0].toInt()
        val iv = raw.copyOfRange(1, 1 + ivLen)
        val ct = raw.copyOfRange(1 + ivLen, raw.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(ct)
        try {
            val o = Json.parse(plain.toString(Charsets.UTF_8)) as Json.Obj
            SigningProfile(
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

    companion object { private const val ALIAS = "signing_profiles_key_v1" }
}
