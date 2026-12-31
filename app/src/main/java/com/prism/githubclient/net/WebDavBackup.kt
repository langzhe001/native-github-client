package com.prism.githubclient.net

import com.prism.githubclient.core.ExportLogic
import com.prism.githubclient.vault.VaultLogic
import com.prism.githubclient.vault.VaultStore
import com.prism.githubclient.vault.WebDavConfig
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * WebDAV 备份服务：备份文件即口令加密导出信封（ExportLogic v2），
 * 另附 .sha256 sidecar（整文件 SHA-256）。上传顺序 sidecar 先行、
 * 备份文件后行——备份文件存在即代表完整落盘；恢复时先验 sidecar
 * （有则必验）再验信封内嵌密文哈希与包内完整性哈希。
 * 保留最近 [VaultLogic.RETENTION_KEEP] 份，旧份连 sidecar 删除。
 * 全部阻塞调用，调用方须在后台线程执行；不记录任何日志/秘密。
 */
class WebDavBackupService(
    private val store: VaultStore,
    private val clientFactory: (WebDavConfig) -> WebDavClient = { cfg ->
        WebDavClient(cfg.baseUrl, cfg.username, cfg.password)
    },
    private val random: SecureRandom = SecureRandom(),
) {
    data class BackupResult(
        val fileName: String,
        val sha256Hex: String,
        val pruned: List<String>,
    )

    sealed class AutoBackupResult {
        data class Done(val result: BackupResult) : AutoBackupResult()
        data class Skipped(val decision: VaultLogic.AutoBackupDecision) :
            AutoBackupResult()
    }

    private fun config(): WebDavConfig =
        when (val load = store.loadConfig()) {
            is VaultStore.ConfigLoad.Ok -> load.config
            VaultStore.ConfigLoad.Missing ->
                throw IllegalStateException("尚未配置 WebDAV")
            VaultStore.ConfigLoad.Corrupt ->
                throw IllegalStateException("WebDAV 配置损坏（解密失败），请清除后重新填写")
        }

    private fun utcStamp(nowMs: Long): String =
        SimpleDateFormat("yyyyMMdd'T'HHmmss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date(nowMs))

    /**
     * 立即备份：口令加密打包 -> sidecar+备份上传 -> 保留清理 ->
     * 记录成功时间。任一步失败抛错且不更新成功时间；
     * 已上传的新备份不回删（保留清理下次再做）。
     */
    fun backupNow(
        entries: Map<String, String>,
        passphrase: String,
        nowMs: Long = System.currentTimeMillis(),
    ): BackupResult {
        val cfg = config()
        val envelope = ExportLogic.encryptExport(entries, passphrase, nowMs, random)
        val bytes = envelope.toByteArray(Charsets.UTF_8)
        val hash = ExportLogic.sha256Hex(bytes)
        val randHex = ByteArray(3).also { random.nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        val fileName = VaultLogic.backupName(utcStamp(nowMs), randHex)
        val client = clientFactory(cfg)
        client.put(
            VaultLogic.sidecarName(fileName),
            (hash + "  " + fileName + "\n").toByteArray(Charsets.UTF_8),
            contentType = "text/plain; charset=utf-8",
        )
        client.put(fileName, bytes, contentType = "application/json")
        val plan = VaultLogic.retentionPlan(client.listNames())
        for (name in plan.delete) {
            // 单个旧文件删失败不拖垮本次备份，下次保留清理再试
            runCatching { client.delete(name) }
        }
        store.markBackupSuccess(nowMs)
        return BackupResult(fileName, hash, plan.delete)
    }

    /** 列服务端备份（新到旧）。 */
    fun listBackups(): List<String> =
        clientFactory(config()).listNames()
            .filter { VaultLogic.isBackupName(it) }
            .sortedDescending()

    /**
     * 下载并校验一份备份，解密生成恢复预览（只预览不应用；
     * 应用走 VaultStore.restoreWithRollback）。
     * sidecar 存在则必验整文件哈希；sidecar 缺失时靠信封内嵌
     * 密文哈希+包内完整性哈希（v2），不静默放行篡改。
     */
    fun previewRestore(
        fileName: String,
        passphrase: String,
        current: Map<String, String>,
        strategy: VaultLogic.ConflictStrategy =
            VaultLogic.ConflictStrategy.OVERWRITE,
    ): VaultLogic.RestorePreview {
        require(VaultLogic.isBackupName(fileName)) { "备份文件名非法" }
        val client = clientFactory(config())
        val bytes = client.get(fileName)
            ?: throw IllegalStateException("备份文件不存在：$fileName")
        val sidecar = client.get(VaultLogic.sidecarName(fileName))
        if (sidecar != null) {
            val expected = sidecar.toString(Charsets.UTF_8)
                .trim().split(Regex("\\s+")).firstOrNull()
            require(ExportLogic.verifySha256Hex(bytes, expected)) {
                "备份文件 SHA-256 校验失败，已损坏或被篡改"
            }
        }
        return VaultLogic.previewRestore(
            bytes.toString(Charsets.UTF_8), passphrase, current, strategy,
        )
    }

    /**
     * 自动备份触发钩子：应用启动/数据变更后调用（后台线程）。
     * 开关关、未配置、未到间隔、或本次拿不到备份口令
     * （[passphrase] 为 null——口令不落盘）时跳过并返回原因，
     * 绝不降级为无口令备份。force=true 跳过间隔判定（手动触发）。
     */
    fun maybeAutoBackup(
        entries: Map<String, String>,
        passphrase: String?,
        nowMs: Long = System.currentTimeMillis(),
        force: Boolean = false,
    ): AutoBackupResult {
        val load = store.loadConfig()
        val cfg = (load as? VaultStore.ConfigLoad.Ok)?.config
        val decision = VaultLogic.autoBackupDecision(
            enabled = cfg?.autoBackupEnabled ?: false,
            configured = cfg != null,
            lastSuccessMs = cfg?.lastBackupSuccessMs ?: 0L,
            nowMs = nowMs,
            passphraseAvailable = !passphrase.isNullOrEmpty(),
            minIntervalMs = if (force) 0L
                else VaultLogic.AUTO_BACKUP_MIN_INTERVAL_MS,
        )
        if (decision != VaultLogic.AutoBackupDecision.RUN) {
            return AutoBackupResult.Skipped(decision)
        }
        return AutoBackupResult.Done(backupNow(entries, passphrase!!, nowMs))
    }
}
