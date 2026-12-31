package com.prism.githubclient.ui

import com.prism.githubclient.MainActivity
import com.prism.githubclient.auth.MasterKey
import com.prism.githubclient.core.MasterKeyLogic
import com.prism.githubclient.net.WebDavBackupService
import com.prism.githubclient.net.WebDavClient
import com.prism.githubclient.vault.VaultStore
import com.prism.githubclient.vault.WebDavConfig
import java.lang.ref.WeakReference
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Coordinator wiring: Slice B gateway <- Slice A VaultStore/WebDav.
 * All methods called on background threads by UI. Secrets never logged;
 * exception messages from Slice A contain no secrets by construction.
 */
class VaultGatewayAdapter(activity: MainActivity) : VaultBackupGateway {
    private val activityRef = WeakReference(activity)
    private val store = VaultStore(activity)
    private val service = WebDavBackupService(store)

    private fun activity(): MainActivity =
        activityRef.get() ?: throw IllegalStateException("页面已关闭")

    override fun status(): VaultStatusUi {
        val cfg = (store.loadConfig() as? VaultStore.ConfigLoad.Ok)?.config
        return VaultStatusUi(
            extraLines = listOf(
                MasterKeyLogic.statusText(MasterKey.count()),
                if (cfg == null) "WebDAV 未配置" else "WebDAV 已配置（https，保留最近 5 份）",
            ),
            lastBackupAtMs = cfg?.lastBackupSuccessMs ?: 0L,
        )
    }

    override fun loadWebDav(): WebDavSettingsUi =
        when (val load = store.loadConfig()) {
            is VaultStore.ConfigLoad.Ok -> WebDavSettingsUi(
                address = load.config.baseUrl,
                username = load.config.username,
                hasPassword = load.config.password.isNotEmpty(),
                autoBackup = load.config.autoBackupEnabled,
                lastBackupAtMs = load.config.lastBackupSuccessMs,
            )
            VaultStore.ConfigLoad.Missing -> WebDavSettingsUi()
            VaultStore.ConfigLoad.Corrupt -> throw IllegalStateException(
                "WebDAV 配置损坏（解密失败），请清除后重新填写",
            )
        }

    override fun saveWebDav(input: WebDavSettingsInput): String {
        val existing = (store.loadConfig() as? VaultStore.ConfigLoad.Ok)?.config
        val password = input.password ?: existing?.password
            ?: throw IllegalStateException("请填写 WebDAV 密码")
        store.saveConfig(
            WebDavConfig(
                baseUrl = input.address.trim(),
                username = input.username.trim(),
                password = password,
                autoBackupEnabled = input.autoBackup,
                lastBackupSuccessMs = existing?.lastBackupSuccessMs ?: 0L,
            ),
        )
        return "WebDAV 配置已加密保存"
    }

    override fun testConnection(): String {
        val cfg = (store.loadConfig() as? VaultStore.ConfigLoad.Ok)?.config
            ?: throw IllegalStateException("尚未配置 WebDAV")
        WebDavClient(cfg.baseUrl, cfg.username, cfg.password).testConnection()
        return "连接成功"
    }

    override fun backupNow(passphrase: String): BackupReceiptUi {
        val now = System.currentTimeMillis()
        val result = service.backupNow(activity().gatherEntries(), passphrase, now)
        return BackupReceiptUi(result.fileName, now, 0L, result.sha256Hex)
    }

    override fun listVersions(): List<BackupVersionUi> =
        service.listBackups().map { name ->
            BackupVersionUi(name, name, parseStamp(name), 0L, "")
        }

    override fun verify(versionId: String, passphrase: String): VerifyResultUi =
        try {
            val preview = service.previewRestore(
                versionId, passphrase, activity().gatherEntries(),
            )
            VerifyResultUi(true, "", "", "校验通过：${preview.summaryText}")
        } catch (e: Exception) {
            VerifyResultUi(false, "", "", e.message ?: "校验失败")
        }

    override fun previewRestore(
        versionId: String,
        passphrase: String,
    ): RestorePreviewUi {
        val preview = service.previewRestore(
            versionId, passphrase, activity().gatherEntries(),
        )
        return RestorePreviewUi(
            summary = preview.summaryText,
            itemCount = preview.entries.size,
            hashOk = true,
            createdAtMs = parseStamp(versionId),
        )
    }

    override fun restore(versionId: String, passphrase: String): String {
        val act = activity()
        val current = act.gatherEntries()
        val preview = service.previewRestore(versionId, passphrase, current)
        var failed: List<String> = emptyList()
        store.restoreWithRollback(
            preview = preview,
            currentEntries = current,
            nowMs = System.currentTimeMillis(),
            apply = { entries ->
                val (_, f) = act.applyEntriesSync(entries)
                failed = f
                if (f.isNotEmpty()) {
                    throw IllegalStateException("恢复失败 ${f.size} 项，已回滚")
                }
            },
            restore = { snapshot -> act.applyEntriesSync(snapshot) },
        )
        return "恢复完成 ${preview.toApply.size} 项，账号请重新登录"
    }

    private fun parseStamp(fileName: String): Long {
        val stamp = Regex("""(\d{8}T\d{6}Z)""").find(fileName)?.value ?: return 0L
        return runCatching {
            SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.parse(stamp)?.time ?: 0L
        }.getOrDefault(0L)
    }
}
