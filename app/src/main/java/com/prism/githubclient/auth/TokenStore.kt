package com.prism.githubclient.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Token 存储：Keystore AES-256-GCM 信封加密，密文落 noBackupFilesDir。
 * 无明文回退：密钥失效/解密失败 = 视为未登录，须重登。
 */
class TokenStore(context: Context) {
    private val file = File(context.noBackupFilesDir, "token.bin")

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .apply {
                // StrongBox 优先，设备不支持时回退 TEE（生成失败重试一次）
                try { setIsStrongBoxBacked(true) } catch (_: Exception) { }
            }
            .build()
        return try {
            gen.init(spec); gen.generateKey()
        } catch (e: Exception) {
            val fallback = KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(fallback); gen.generateKey()
        }
    }

    fun save(token: String, kind: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val plain = "$kind\n$token".toByteArray(Charsets.UTF_8)
        val ct = cipher.doFinal(plain)
        plain.fill(0)
        val tmp = File(file.parentFile, "token.bin.tmp")
        tmp.writeBytes(byteArrayOf(iv.size.toByte()) + iv + ct)
        tmp.renameTo(file)
    }

    /** 返回 (kind, token)，失败返回 null（不回退明文）。 */
    fun load(): Pair<String, String>? {
        if (!file.exists()) return null
        return try {
            val raw = file.readBytes()
            val ivLen = raw[0].toInt()
            val iv = raw.copyOfRange(1, 1 + ivLen)
            val ct = raw.copyOfRange(1 + ivLen, raw.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(ct).toString(Charsets.UTF_8)
            val kind = plain.substringBefore('\n', "pat")
            val token = plain.substringAfter('\n', "")
            if (token.isEmpty()) null else kind to token
        } catch (e: Exception) {
            null
        }
    }

    fun clear() {
        file.delete()
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
        } catch (_: Exception) { }
    }

    companion object { private const val ALIAS = "github_token_key_v1" }
}
