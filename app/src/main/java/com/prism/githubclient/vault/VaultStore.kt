package com.prism.githubclient.vault

import android.content.Context
import com.prism.githubclient.auth.AtomicFile
import com.prism.githubclient.auth.MasterKey
import com.prism.githubclient.core.ExportLogic
import com.prism.githubclient.core.Json
import java.io.File

/**
 * WebDAV 配置（用户填写的地址/账号/密码 + 自动备份开关与上次成功时间）。
 * 密码只存在于内存与主密钥信封内；toString 脱敏，绝不打日志。
 * 备份口令**不**在此存储：自动备份触发时由调用方提供（见
 * WebDavBackupService），拿不到口令就跳过，绝不降级明文备份。
 */
class WebDavConfig(
    val baseUrl: String,
    val username: String,
    val password: String,
    val autoBackupEnabled: Boolean = false,
    val lastBackupSuccessMs: Long = 0L,
) {
    fun copy(
        baseUrl: String = this.baseUrl,
        username: String = this.username,
        password: String = this.password,
        autoBackupEnabled: Boolean = this.autoBackupEnabled,
        lastBackupSuccessMs: Long = this.lastBackupSuccessMs,
    ): WebDavConfig = WebDavConfig(
        baseUrl, username, password, autoBackupEnabled, lastBackupSuccessMs,
    )

    override fun toString(): String =
        "WebDavConfig(baseUrl=$baseUrl, username=$username, password=***, " +
            "autoBackup=$autoBackupEnabled, lastBackupSuccessMs=$lastBackupSuccessMs)"
}

/**
 * Vault 落盘层（Android）：WebDAV 凭据与恢复前备份都经全应用唯一
 * 主密钥（MasterKey，AAD 绑定槽位）信封加密、原子落
 * noBackupFilesDir；损坏/解密失败 fail-closed（明确区分
 * Missing/Corrupt，绝不以空配置静默覆盖损坏文件）。
 */
class VaultStore(context: Context) {
    private val dir = context.noBackupFilesDir
    private val configFile = File(dir, "webdav-config.bin")
    private val preRestoreFile = File(dir, "vault-pre-restore.bin")

    sealed class ConfigLoad {
        data class Ok(val config: WebDavConfig) : ConfigLoad()
        object Missing : ConfigLoad()
        /** 文件存在但解密/解码失败：拒绝覆盖，须用户显式清除后重填。 */
        object Corrupt : ConfigLoad()
    }

    fun loadConfig(): ConfigLoad {
        if (!configFile.exists()) return ConfigLoad.Missing
        val result = try {
            MasterKey.decrypt(configFile.readBytes(), null, PURPOSE_CONFIG)
        } catch (_: Exception) {
            null
        } ?: return ConfigLoad.Corrupt
        return try {
            val o = Json.parse(result.plain.toString(Charsets.UTF_8)) as Json.Obj
            val baseUrl = o.str("baseUrl") ?: return ConfigLoad.Corrupt
            // 落盘后被篡改的地址在读出时再验一遍（https 口径不变）
            VaultLogic.validateWebDavUrl(baseUrl)
            ConfigLoad.Ok(
                WebDavConfig(
                    baseUrl = baseUrl,
                    username = o.str("username") ?: return ConfigLoad.Corrupt,
                    password = o.str("password") ?: return ConfigLoad.Corrupt,
                    autoBackupEnabled = o.bool("autoBackup") ?: false,
                    lastBackupSuccessMs = o.long("lastBackupSuccessMs") ?: 0L,
                ),
            )
        } catch (_: Exception) {
            ConfigLoad.Corrupt
        } finally {
            result.plain.fill(0)
        }
    }

    /** 保存配置：地址先过 https 校验；损坏旧文件拒绝静默覆盖。 */
    fun saveConfig(config: WebDavConfig) {
        val endpoint = VaultLogic.validateWebDavUrl(config.baseUrl)
        require(config.username.isNotBlank()) { "WebDAV 账号不能为空" }
        require(config.password.isNotEmpty()) { "WebDAV 密码不能为空" }
        if (loadConfig() is ConfigLoad.Corrupt) {
            throw IllegalStateException(
                "已有 WebDAV 配置损坏（解密失败），已拒绝覆盖；请先清除配置再重新填写",
            )
        }
        val json = Json.objOf(
            "baseUrl" to endpoint.baseUrl,
            "username" to config.username,
            "password" to config.password,
            "autoBackup" to config.autoBackupEnabled,
            "lastBackupSuccessMs" to config.lastBackupSuccessMs,
        ).render()
        val plain = json.toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(configFile, MasterKey.encrypt(plain, PURPOSE_CONFIG))
        } finally {
            plain.fill(0)
        }
    }

    /** 显式清除配置（用户动作）；不触碰主密钥。 */
    fun clearConfig() {
        configFile.delete()
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        val current = (loadConfig() as? ConfigLoad.Ok)?.config
            ?: throw IllegalStateException("尚未配置 WebDAV，无法设置自动备份")
        saveConfig(current.copy(autoBackupEnabled = enabled))
    }

    fun markBackupSuccess(nowMs: Long) {
        val current = (loadConfig() as? ConfigLoad.Ok)?.config ?: return
        saveConfig(current.copy(lastBackupSuccessMs = nowMs))
    }

    // ---- 恢复前备份（回滚源） ----

    data class PreRestoreBackup(val createdAtMs: Long, val entries: Map<String, String>)

    /** 恢复前把当前条目整包主密钥加密落盘（覆盖上一份恢复前备份）。 */
    fun backupCurrent(entries: Map<String, String>, nowMs: Long) {
        for (name in entries.keys) {
            require(ExportLogic.validateEntryName(name)) { "条目名非法：$name" }
        }
        val plain = ExportLogic.packPlain(entries, nowMs)
            .toByteArray(Charsets.UTF_8)
        try {
            AtomicFile.write(
                preRestoreFile, MasterKey.encrypt(plain, PURPOSE_PRE_RESTORE),
            )
        } finally {
            plain.fill(0)
        }
    }

    /** 读恢复前备份；无/损坏返回 null（损坏不回退明文）。 */
    fun loadPreRestoreBackup(): PreRestoreBackup? {
        if (!preRestoreFile.exists()) return null
        val result = try {
            MasterKey.decrypt(preRestoreFile.readBytes(), null, PURPOSE_PRE_RESTORE)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val text = result.plain.toString(Charsets.UTF_8)
            val o = Json.parse(text) as Json.Obj
            PreRestoreBackup(
                createdAtMs = o.long("createdAt") ?: 0L,
                entries = ExportLogic.unpackPlain(text),
            )
        } catch (_: Exception) {
            null
        } finally {
            result.plain.fill(0)
        }
    }

    fun clearPreRestoreBackup() {
        preRestoreFile.delete()
    }

    /**
     * 恢复编排：预览已确认后调用。顺序固定——
     * 1) 当前条目先备份（[backupCurrent]，失败则整批不应用）；
     * 2) [apply] 应用预览的 toApply；
     * 3) apply 失败自动以恢复前备份 [restore] 回滚并原样抛出。
     * [currentEntries] 与 [apply]/[restore] 由调用方按异构存储实现
     * （签名档案/模板/文件等），本层只保证顺序与回滚口径。
     */
    fun restoreWithRollback(
        preview: VaultLogic.RestorePreview,
        currentEntries: Map<String, String>,
        nowMs: Long,
        apply: (Map<String, String>) -> Unit,
        restore: (Map<String, String>) -> Unit,
    ) {
        VaultLogic.applyWithRollback(
            snapshot = {
                backupCurrent(currentEntries, nowMs)
                currentEntries
            },
            apply = { apply(preview.toApply) },
            restore = { snapshot -> restore(snapshot) },
        )
    }

    private companion object {
        const val PURPOSE_CONFIG = "webdav/config-v1"
        const val PURPOSE_PRE_RESTORE = "vault/pre-restore-v1"
    }
}
