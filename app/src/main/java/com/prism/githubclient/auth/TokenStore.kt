package com.prism.githubclient.auth

import android.content.Context
import java.io.File

/**
 * Token 存储（v0.15.0 多账号）：全应用唯一主密钥（MasterKey）AES-256-GCM 信封加密，
 * 全部账号令牌打包成保险库 JSON 整体加密落 noBackupFilesDir/accounts.bin。
 * 旧版单槽 token.bin 兼容读取，首次登录验证成功后迁入保险库并删除旧文件。
 * 无明文回退：密钥失效/解密失败 = 视为未登录，须重登。
 */
class TokenStore(context: Context) {
    private val dir = context.noBackupFilesDir
    private val file = File(dir, "token.bin")
    private val vaultFile = File(dir, "accounts.bin")

    fun save(token: String, kind: String) {
        val plain = "$kind\n$token".toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(file, MasterKey.encrypt(plain, PURPOSE_SINGLE))
        } finally {
            plain.fill(0)
        }
    }

    /** 返回当前账号 (kind, token)；保险库优先，旧单槽兼容，失败 null（不回退明文）。 */
    fun load(): Pair<String, String>? {
        val v = vault()
        v.active?.let { a -> v.tokenOf(a.id)?.let { return a.kind to it } }
        if (!file.exists()) return null
        return try {
            val result = MasterKey.decrypt(file.readBytes(), null, PURPOSE_SINGLE)
                ?: return null
            if (result.needsReencrypt) {
                runCatching {
                    AtomicFile.write(file, MasterKey.encrypt(result.plain, PURPOSE_SINGLE))
                }
            }
            val plain = result.plain.toString(Charsets.UTF_8)
            val kind = plain.substringBefore('\n', "pat")
            val token = plain.substringAfter('\n', "")
            if (token.isEmpty()) null else kind to token
        } catch (e: Exception) {
            null
        }
    }

    /** 只删令牌文件；绝不删除主密钥（v0.28.0 口径，清除靠卸载由系统处理）。 */
    fun clear() {
        file.delete()
        vaultFile.delete()
    }


    // ---- 多账号保险库 ----
    private fun encryptTo(target: File, plainText: String) {
        val plain = plainText.toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(target, MasterKey.encrypt(plain, PURPOSE_VAULT))
        } finally {
            plain.fill(0)
        }
    }

    private fun decryptFrom(source: File): String? {
        if (!source.exists()) return null
        return try {
            val result = MasterKey.decrypt(source.readBytes(), null, PURPOSE_VAULT)
                ?: return null
            if (result.needsReencrypt) {
                runCatching {
                    AtomicFile.write(source, MasterKey.encrypt(result.plain, PURPOSE_VAULT))
                }
            }
            result.plain.toString(Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    /** 读保险库；无保险库（旧版/未登录）返回空。解密失败也返回空（展示层）。 */
    fun vault(): com.prism.githubclient.core.AccountVault =
        decryptFrom(vaultFile)?.let { com.prism.githubclient.core.AccountLogic.decode(it) }
            ?: com.prism.githubclient.core.AccountVault()

    /**
     * 写路径专用：保险库文件存在却解密失败时 fail-closed 抛错，
     * 绝不以空保险库覆盖损坏文件（否则其余账号令牌被静默销毁）；
     * 用户须先显式 clear()（退出登录）才能重新写入。
     */
    private fun vaultForWrite(): com.prism.githubclient.core.AccountVault {
        if (!vaultFile.exists()) return com.prism.githubclient.core.AccountVault()
        val text = decryptFrom(vaultFile)
            ?: throw IllegalStateException(
                "账号保险库解密失败（密钥失效或文件损坏），已拒绝覆盖；请先退出登录清除后再登录")
        return com.prism.githubclient.core.AccountLogic.decode(text)
    }

    private fun persistVault(v: com.prism.githubclient.core.AccountVault) {
        if (v.accounts.isEmpty()) {
            vaultFile.delete()
        } else {
            encryptTo(vaultFile, com.prism.githubclient.core.AccountLogic.encode(v))
        }
        file.delete() // 迁入保险库后旧单槽不再保留
    }

    private companion object {
        const val PURPOSE_SINGLE = "token/single-v1"
        const val PURPOSE_VAULT = "token/accounts-v1"
    }

    /** 登录验证成功后写入账号并设为当前。 */
    fun saveAccount(
        login: String, kind: String, token: String,
        grant: com.prism.githubclient.core.TokenGrant? = null,
    ) {
        persistVault(vaultForWrite().upsert(login, kind, token, System.currentTimeMillis(), grant))
    }

    /** 续期成功后更新账号令牌组（refresh token 轮换一并保存）。 */
    fun updateGrant(login: String, grant: com.prism.githubclient.core.TokenGrant) {
        persistVault(vaultForWrite().updateGrant(login, grant))
    }

    /** 切换当前账号，返回 (kind, token)；账号不存在返回 null。 */
    fun switchAccount(login: String): Pair<String, String>? {
        val v = vaultForWrite().switchTo(login) ?: return null
        persistVault(v)
        val active = v.active ?: return null
        val tok = v.tokenOf(active.id) ?: return null
        return active.kind to tok
    }

    /** 移除账号（令牌一并删除），返回移除后的保险库。 */
    fun removeAccount(login: String): com.prism.githubclient.core.AccountVault {
        val v = vaultForWrite().remove(login)
        persistVault(v)
        return v
    }

}
