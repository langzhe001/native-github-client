package com.prism.githubclient.ui

import android.content.Context
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.auth.MasterKey
import com.prism.githubclient.core.ExportLogic
import com.prism.githubclient.core.MasterKeyLogic
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 保险库与 WebDAV 备份 UI（Slice B）。
 *
 * Slice A 开工时尚未落盘，UI 只依赖下方本地接口 [VaultBackupGateway]，
 * 编译期不引用 vault/net 包，可独立编译。Slice A 实际落盘形态（供适配）：
 * vault/VaultStore（WebDavConfig: baseUrl/username/password/autoBackupEnabled/
 * lastBackupSuccessMs，https-only，保留最近 5 份，自动备份最小间隔 24 小时，
 * 备份口令不落盘）+ net/WebDavBackupService（backupNow(entries, passphrase)/
 * listBackups(): List<String> 文件名/previewRestore(fileName, passphrase,
 * current) 含 sidecar 哈希校验）+ net/WebDavClient.testConnection()。
 * 故 UI 不提供远程目录/间隔/保留数/HTTP 开关等 Slice A 不支持的假可配项，
 * 固定策略以只读行展示；地址字段本身可含目录路径。
 *
 * TODO(协调者/Slice A 接线)：Slice A 落盘后，在应用启动处把其实现注册进来：
 *   VaultBackupGatewayHolder.gateway = <VaultManager/WebDavBackup 适配器>
 * 适配器需把 Slice A 的类型映射到本文件的数据类；所有方法在后台线程调用，
 * 失败抛异常且异常文案不得包含密码/口令（UI 侧还会再脱敏一遍）。
 * 注册前：设置中的非密字段（地址/账号/目录/开关）保存在本机界面层，
 * 密码与备份口令绝不落盘；测试/备份/版本/恢复等动作显式报「尚未接入」，
 * 不假装成功。注册后以网关为数据源，界面层只镜像非密字段供入口摘要。
 *
 * 密文约定：密码/口令恒掩码、无显示切换、永不写入状态文案/日志/键值行；
 * 保存成功后清空密码框，页面销毁时清空全部密文字段。
 */

// ---------- Slice A 契约（本地接口） ----------

data class WebDavSettingsUi(
    val address: String = "",
    val username: String = "",
    val hasPassword: Boolean = false,
    val autoBackup: Boolean = false,
    val lastBackupAtMs: Long = 0L,
    val lastResult: String? = null,
)

/** password 为 null 表示保留已保存密码；非 null（含空串由 UI 拦截）为新密码。 */
data class WebDavSettingsInput(
    val address: String,
    val username: String,
    val password: String?,
    val autoBackup: Boolean,
)

data class BackupVersionUi(
    val id: String,
    val label: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val sha256: String,
)

data class BackupReceiptUi(
    val versionId: String,
    val createdAtMs: Long,
    val sizeBytes: Long,
    val sha256: String,
)

data class VerifyResultUi(
    val ok: Boolean,
    val expectedSha256: String,
    val actualSha256: String,
    val message: String,
)

data class RestorePreviewUi(
    val summary: String,
    val itemCount: Int,
    val hashOk: Boolean,
    val createdAtMs: Long,
)

data class VaultStatusUi(
    val extraLines: List<String> = emptyList(),
    val lastBackupAtMs: Long = 0L,
    val lastResult: String? = null,
)

interface VaultBackupGateway {
    fun status(): VaultStatusUi
    fun loadWebDav(): WebDavSettingsUi
    /** 返回给用户看的结果文案；密码由 Slice A 以主密钥加密保存。 */
    fun saveWebDav(input: WebDavSettingsInput): String
    fun testConnection(): String
    fun backupNow(passphrase: String): BackupReceiptUi
    fun listVersions(): List<BackupVersionUi>
    fun verify(versionId: String, passphrase: String): VerifyResultUi
    fun previewRestore(versionId: String, passphrase: String): RestorePreviewUi
    fun restore(versionId: String, passphrase: String): String
}

object VaultBackupGatewayHolder {
    @Volatile
    var gateway: VaultBackupGateway? = null
}

// ---------- 纯逻辑（校验/格式化/脱敏） ----------

object VaultUiLogic {
    /** 与 Slice A VaultLogic.validateWebDavUrl 同口径：https-only。 */
    fun validateAddress(address: String): String? {
        val a = address.trim()
        if (a.isEmpty()) return "请填写 WebDAV 服务器地址"
        if (a.any { it.isWhitespace() }) return "服务器地址不能含空格"
        val uri = runCatching { URI(a) }.getOrNull()
            ?: return "服务器地址格式不正确"
        if (uri.scheme?.lowercase() != "https") {
            return "WebDAV 只支持 https 地址（拒绝明文 http）"
        }
        if (uri.host.isNullOrBlank()) return "服务器地址缺少主机名"
        if (uri.userInfo != null) return "地址中不要内嵌账号密码，请填到下方账号/密码字段"
        if (uri.query != null || uri.fragment != null) return "服务器地址不要带查询参数"
        return null
    }

    fun shortHash(sha256: String): String =
        if (sha256.length <= 16) sha256 else sha256.take(16) + "…"

    fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        else -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    }

    fun formatTime(ms: Long): String =
        if (ms <= 0L) "从未" else SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
            .format(Date(ms))

    /** 错误文案脱敏：去掉密文原串、只取首行并截断，绝不回显密码/口令。 */
    fun redact(message: String?, secrets: List<String>): String {
        var text = message?.lineSequence()?.firstOrNull()?.trim().orEmpty()
        if (text.isEmpty()) text = "未知错误"
        for (secret in secrets) {
            if (secret.isNotEmpty()) text = text.replace(secret, "•••")
        }
        return text.take(200)
    }
}

// ---------- 界面层非密设置存储（网关未接入时也可用） ----------

object VaultUiStore {
    private const val PREFS = "vault_webdav_ui"

    fun load(ctx: Context): WebDavSettingsUi {
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WebDavSettingsUi(
            address = prefs.getString("address", "") ?: "",
            username = prefs.getString("username", "") ?: "",
            hasPassword = false, // 界面层永不存密码
            autoBackup = prefs.getBoolean("autoBackup", false),
        )
    }

    fun saveNonSecret(ctx: Context, input: WebDavSettingsInput) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("address", input.address)
            .putString("username", input.username)
            .putBoolean("autoBackup", input.autoBackup)
            .apply()
    }

    /** 入口行摘要（数据与密钥页 trailing）。 */
    fun summary(ctx: Context): String {
        val s = load(ctx)
        if (s.address.isBlank()) return "未配置"
        return if (s.autoBackup) "已配置 · 自动备份已开" else "已配置 · 手动备份"
    }
}

// ---------- 保险库页 ----------

fun MainActivity.vaultView(): View {
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val status = textView("", Palette.T_BODY_SMALL, p.textDim)

    col.addView(pageHeader(
        p, "保险库",
        "主密钥状态、口令加密导出与导入、WebDAV 云端备份。",
    ))
    col.addView(groupLabel(p, "保险库状态", R.drawable.ic_key))
    col.addView(vaultStatusCard())
    col.addView(groupedSection(p, "口令导出与导入", R.drawable.ic_download, listOf(
        navRow(
            p, R.drawable.ic_download, "导出全部数据",
            "导出为口令加密包（PBKDF2 + AES-GCM，含完整性校验）；令牌不在包内。",
        ) { exportFlow(status) },
        navRow(
            p, R.drawable.ic_offline, "导入数据（校验并预览）",
            "先校验并预览内容，确认后才覆盖恢复；导入后需重新登录。",
        ) { importFlow(status) },
    )))
    col.addView(groupedSection(p, "云端备份", R.drawable.ic_offline, listOf(
        navRow(
            p, R.drawable.ic_offline, "WebDAV 备份",
            "服务器 · 自动备份 · 历史版本恢复",
            trailing = VaultUiStore.summary(this),
        ) { push("WebDAV 备份") { webDavBackupView() } },
    )))
    col.addView(status)
    return scroll
}

private fun MainActivity.vaultStatusCard(): View {
    val count = MasterKey.count()
    val legacyPresent = MasterKey.aliases()
        .filter { it in MasterKeyLogic.legacyAliases }
    val kind = when (MasterKeyLogic.status(count)) {
        MasterKeyLogic.Status.OK -> BannerKind.SUCCESS
        MasterKeyLogic.Status.NONE -> BannerKind.WARNING
        MasterKeyLogic.Status.EXCESS -> BannerKind.DANGER
    }
    val gatewayReady = VaultBackupGatewayHolder.gateway != null
    return heroCard(p).apply {
        addView(textView("主密钥", Palette.T_HEADLINE, p.text, bold = true))
        addView(spacer(Palette.SPACE_S))
        addView(banner(p, MasterKeyLogic.statusText(count), kind))
        addView(groupCard(p, listOf(
            keyValueRow(p, "主密钥数量", "$count 把（正常 1 把）"),
            keyValueRow(
                p, "残留旧密钥",
                if (legacyPresent.isEmpty()) "无" else "${legacyPresent.size} 把残留",
                valueColor = if (legacyPresent.isEmpty()) p.text else p.danger,
            ),
            keyValueRow(
                p, "备份服务",
                if (gatewayReady) "已接入" else "尚未接入",
                valueColor = if (gatewayReady) p.success else p.warning,
            ),
        )))
        addView(textView(
            "令牌、签名档案、运维模板、页面缓存共用唯一主密钥加密。" +
                "应用绝不删除任何密钥；残留旧密钥只读迁移，数据迁入主密钥后停用。",
            Palette.T_BODY_SMALL, p.textDim,
        ))
        if (count >= 2) {
            addView(spacer(Palette.SPACE_S))
            addView(banner(p, MasterKeyLogic.EXCESS_GUIDANCE, BannerKind.DANGER))
        }
        if (!gatewayReady) {
            addView(textView(
                "WebDAV 备份服务尚未接入：可先填写并保存非密设置，" +
                    "密码不会被界面层保存，备份/恢复动作会显式报错。",
                Palette.T_BODY_SMALL, p.warning,
            ))
        }
    }
}

// ---------- WebDAV 备份页 ----------

fun MainActivity.webDavBackupView(): View {
    window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val initial = VaultUiStore.load(this)
    val hasSavedPassword = AtomicBoolean(false)
    var busy = false

    val status = textView("", Palette.T_BODY_SMALL, p.textDim)
    val resultBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val versionsBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val actionButtons = mutableListOf<Button>()

    fun showResult(text: String, kind: BannerKind) {
        resultBox.removeAllViews()
        resultBox.addView(banner(p, text, kind))
    }

    // ---- 服务器表单 ----
    val (addressBox, addressInput) = labeledInput(
        p, "服务器地址", "https://dav.example.com/dav/",
        initial = initial.address, uri = true, mono = true,
        helper = "https 地址，可含目录路径，如 https://dav.example.com/dav/备份目录/；不要内嵌账号密码。",
    )
    val (usernameBox, usernameInput) = labeledInput(
        p, "账号", "WebDAV 账号", initial = initial.username,
        helper = "账号可见可改；密码单独掩码保存。",
    )
    val (passwordBox, passwordInput) = labeledInput(
        p, "密码", "WebDAV 密码", password = true,
        helper = "恒掩码显示；已保存时留空表示不修改。",
    )
    col.addView(pageHeader(
        p, "WebDAV 备份",
        "服务器设置、自动备份、备份口令与历史版本校验恢复。",
    ))
    col.addView(groupLabel(p, "WebDAV 服务器", R.drawable.ic_offline))
    col.addView(card(p).apply {
        addView(addressBox)
        addView(usernameBox)
        addView(passwordBox)
    })

    // ---- 自动备份 ----
    val (autoRow, autoSwitch) = switchRow(
        p, "自动备份", "开关已保存；自动触发尚未接线（口令不落盘，触发方式待定），现阶段请手动立即备份", initial.autoBackup,
    )
    col.addView(groupedSection(p, "自动备份", R.drawable.ic_health, listOf(
        autoRow,
        keyValueRow(p, "自动备份间隔", "至少 24 小时"),
        keyValueRow(p, "保留历史版本", "最近 5 份"),
    )))
    col.addView(banner(
        p,
        "间隔与保留份数为备份服务固定策略。自动备份口令不落盘保存：" +
            "触发时拿不到口令会跳过，绝不降级为无口令备份。" +
            "口令变更后旧版本仍需旧口令恢复。",
        BannerKind.WARNING,
    ))

    // ---- 备份口令 ----
    val (passphraseBox, passphraseInput) = labeledInput(
        p, "备份口令", "至少 12 位，加密备份包", password = true,
        helper = "与 WebDAV 密码相互独立；丢失口令将无法恢复备份。",
    )
    val (passphrase2Box, passphrase2Input) = labeledInput(
        p, "再次输入备份口令", "立即备份时校验一致", password = true,
    )
    col.addView(groupLabel(p, "备份口令", R.drawable.ic_key))
    col.addView(card(p).apply {
        addView(passphraseBox)
        addView(passphrase2Box)
    })

    // ---- 校验与动作 ----
    fun collectInput(): Pair<WebDavSettingsInput?, String?> {
        val address = addressInput.text.toString().trim()
        VaultUiLogic.validateAddress(address)
            ?.let { return null to it }
        val username = usernameInput.text.toString().trim()
        if (username.isEmpty()) return null to "请填写 WebDAV 账号"
        val password = passwordInput.text.toString()
        if (password.isEmpty() && !hasSavedPassword.get()) {
            return null to "请填写 WebDAV 密码（首次保存必填；已保存后可留空）"
        }
        return WebDavSettingsInput(
            address = address,
            username = username,
            password = password.ifEmpty { null },
            autoBackup = autoSwitch.isChecked,
        ) to null
    }

    fun secrets(): List<String> = listOf(
        passwordInput.text.toString(),
        passphraseInput.text.toString(),
        passphrase2Input.text.toString(),
    )

    /** 后台线程内：先保存当前表单（防用旧配置动作），网关缺失时抛显式错误。 */
    fun ensureSaved(input: WebDavSettingsInput): VaultBackupGateway {
        VaultUiStore.saveNonSecret(this, input)
        val gateway = VaultBackupGatewayHolder.gateway
            ?: throw IllegalStateException(
                "备份服务尚未接入（Slice A 未注册）：非密设置已保存，密码未保存",
            )
        gateway.saveWebDav(input)
        if (input.password != null) hasSavedPassword.set(true)
        return gateway
    }

    fun runAction(
        working: String,
        requirePassphrase: Boolean = false,
        confirmPassphrase: Boolean = false,
        work: (VaultBackupGateway, WebDavSettingsInput, String) -> Pair<String, BannerKind>,
        after: (() -> Unit)? = null,
    ) {
        if (busy) {
            status.text = "正在处理，请稍候"
            return
        }
        val (input, error) = collectInput()
        if (input == null) {
            showResult(error ?: "设置不完整", BannerKind.DANGER)
            status.text = error ?: "设置不完整"
            return
        }
        val passphrase = passphraseInput.text.toString()
        if (requirePassphrase) {
            ExportLogic.validatePassword(passphrase)?.let {
                showResult("备份口令：$it", BannerKind.DANGER)
                status.text = "备份口令：$it"
                return
            }
            if (confirmPassphrase && passphrase != passphrase2Input.text.toString()) {
                showResult("两次备份口令不一致，未执行", BannerKind.DANGER)
                status.text = "两次备份口令不一致，未执行"
                return
            }
        }
        val secretSnapshot = secrets()
        busy = true
        actionButtons.forEach { it.isEnabled = false; it.alpha = 0.55f }
        status.text = working
        Thread {
            try {
                val gateway = ensureSaved(input)
                val (message, kind) = work(gateway, input, passphrase)
                runOnUiThread {
                    busy = false
                    actionButtons.forEach { it.isEnabled = true; it.alpha = 1f }
                    status.text = message
                    showResult(message, kind)
                    if (input.password != null) passwordInput.text.clear()
                    after?.invoke()
                }
            } catch (e: Exception) {
                val detail = VaultUiLogic.redact(e.message, secretSnapshot)
                runOnUiThread {
                    busy = false
                    actionButtons.forEach { it.isEnabled = true; it.alpha = 1f }
                    status.text = "失败：$detail"
                    showResult("失败：$detail", BannerKind.DANGER)
                }
            }
        }.start()
    }

    fun renderVersions(versions: List<BackupVersionUi>) {
        versionsBox.removeAllViews()
        if (versions.isEmpty()) {
            versionsBox.addView(emptyState(p, "服务器上暂无备份版本"))
            return
        }
        for (version in versions) {
            val rows = mutableListOf<View>()
            rows.add(keyValueRow(p, "备份时间", VaultUiLogic.formatTime(version.createdAtMs)))
            rows.add(keyValueRow(
                p, "大小",
                if (version.sizeBytes > 0) VaultUiLogic.formatBytes(version.sizeBytes) else "未知",
            ))
            rows.add(keyValueRow(
                p, "SHA-256",
                if (version.sha256.isBlank()) "校验/预览时验证"
                else VaultUiLogic.shortHash(version.sha256),
                monoValue = version.sha256.isNotBlank(),
            ))
            rows.add(navRow(p, R.drawable.ic_check, "校验哈希", "校验此版本的 SHA-256") {
                    runAction("正在校验哈希…", requirePassphrase = true,
                        work = { gateway, _, passphrase ->
                            val result = gateway.verify(version.id, passphrase)
                            val text = if (result.ok) {
                                "哈希校验通过：${VaultUiLogic.shortHash(result.actualSha256)}" +
                                    "（${result.message}）"
                            } else {
                                "哈希校验失败：期望 ${VaultUiLogic.shortHash(result.expectedSha256)}，" +
                                    "实际 ${VaultUiLogic.shortHash(result.actualSha256)}" +
                                    "（${result.message}）"
                            }
                            text to (if (result.ok) BannerKind.SUCCESS else BannerKind.DANGER)
                        })
            })
            rows.add(navRow(p, R.drawable.ic_note, "预览恢复", "校验口令与哈希并预览内容摘要") {
                previewVersion(version, { w, work, after ->
                    runAction(w, requirePassphrase = true, work = work, after = after)
                }, ::showResult)
            })
            rows.add(navRow(
                p, R.drawable.ic_offline, "恢复此版本",
                "预览校验通过后确认覆盖本机数据", danger = true,
            ) {
                    previewVersion(version, { w, work, after ->
                        runAction(w, requirePassphrase = true, work = work, after = after)
                    }, ::showResult) { preview ->
                        confirm(
                            "确认恢复（覆盖本机数据）",
                            preview.summary +
                                "\n\n共 ${preview.itemCount} 项；哈希校验" +
                                (if (preview.hashOk) "通过" else "未通过") +
                                "。同名数据将被覆盖，账号令牌不在包内，" +
                                "恢复后需重新登录。确认恢复？",
                            "确认恢复",
                        ) {
                            runAction("正在恢复…", requirePassphrase = true,
                                work = { gateway, _, passphrase ->
                                    gateway.restore(version.id, passphrase) to
                                        BannerKind.SUCCESS
                                })
                        }
                    }
            })
            versionsBox.addView(groupedSection(
                p, version.label.ifBlank { "备份版本" }, R.drawable.ic_offline, rows,
            ))
        }
    }

    col.addView(groupLabel(p, "操作", R.drawable.ic_check))
    run {
        val saveButton = outlineButton(p, "保存设置") {
            val (input, error) = collectInput()
            if (input == null) {
                showResult(error ?: "设置不完整", BannerKind.DANGER)
                status.text = error ?: "设置不完整"
            } else if (busy) {
                status.text = "正在处理，请稍候"
            } else {
                val secretSnapshot = secrets()
                busy = true
                actionButtons.forEach { it.isEnabled = false; it.alpha = 0.55f }
                status.text = "正在保存设置…"
                Thread {
                    try {
                        VaultUiStore.saveNonSecret(this@webDavBackupView, input)
                        val gateway = VaultBackupGatewayHolder.gateway
                        val message = if (gateway == null) {
                            "非密设置已保存；备份服务尚未接入，密码未保存"
                        } else {
                            gateway.saveWebDav(input)
                        }
                        if (input.password != null && gateway != null) {
                            hasSavedPassword.set(true)
                        }
                        runOnUiThread {
                            busy = false
                            actionButtons.forEach { it.isEnabled = true; it.alpha = 1f }
                            status.text = message
                            showResult(
                                message,
                                if (gateway == null) BannerKind.WARNING
                                else BannerKind.SUCCESS,
                            )
                            if (gateway != null && input.password != null) {
                                passwordInput.text.clear()
                            }
                        }
                    } catch (e: Exception) {
                        val detail = VaultUiLogic.redact(e.message, secretSnapshot)
                        runOnUiThread {
                            busy = false
                            actionButtons.forEach { it.isEnabled = true; it.alpha = 1f }
                            status.text = "保存失败：$detail"
                            showResult("保存失败：$detail", BannerKind.DANGER)
                        }
                    }
                }.start()
            }
        }
        val testButton = outlineButton(p, "测试连接") {
            runAction("正在测试连接…", work = { gateway, _, _ ->
                gateway.testConnection() to BannerKind.SUCCESS
            })
        }
        val backupButton = primaryButton("立即备份") {
            runAction(
                "正在备份…", requirePassphrase = true, confirmPassphrase = true,
                work = { gateway, _, passphrase ->
                    val receipt = gateway.backupNow(passphrase)
                    "备份完成：${VaultUiLogic.formatTime(receipt.createdAtMs)}" +
                        (if (receipt.sizeBytes > 0) {
                            " · ${VaultUiLogic.formatBytes(receipt.sizeBytes)}"
                        } else {
                            ""
                        }) +
                        " · SHA-256 ${VaultUiLogic.shortHash(receipt.sha256)}" to
                        BannerKind.SUCCESS
                },
                after = {
                    passphraseInput.text.clear()
                    passphrase2Input.text.clear()
                },
            )
        }
        val listButton = outlineButton(p, "刷新版本列表") {
            var loaded: List<BackupVersionUi> = emptyList()
            runAction(
                "正在载入版本列表…",
                work = { gateway, _, _ ->
                    loaded = gateway.listVersions()
                    "已载入 ${loaded.size} 个备份版本" to BannerKind.SUCCESS
                },
                after = { renderVersions(loaded) },
            )
        }
        actionButtons += listOf(saveButton, testButton, backupButton, listButton)
        status.setPadding(dp(16), dp(8), dp(16), dp(8))
        status.tag = Palette.PAD_CARD_H
        col.addView(groupedSection(p, "备份与连接", R.drawable.ic_check, listOf(
            backupButton, saveButton, testButton, listButton, status, resultBox,
        )))
    }

    col.addView(groupLabel(p, "历史版本", R.drawable.ic_note))
    if (VaultBackupGatewayHolder.gateway == null) {
        versionsBox.addView(banner(
            p, "备份服务尚未接入，暂不能列出/校验/恢复历史版本。", BannerKind.WARNING,
        ))
    } else {
        versionsBox.addView(emptyState(p, "尚未载入版本列表，点上方「刷新版本列表」"))
    }
    col.addView(versionsBox)

    // 网关已接入时以网关设置刷新表单（密码永不回填，只标已保存）。
    VaultBackupGatewayHolder.gateway?.let { gateway ->
        Thread {
            runCatching { gateway.loadWebDav() }.onSuccess { loaded ->
                runOnUiThread {
                    if (!scroll.isAttachedToWindow) return@runOnUiThread
                    addressInput.setText(loaded.address)
                    usernameInput.setText(loaded.username)
                    autoSwitch.isChecked = loaded.autoBackup
                    hasSavedPassword.set(loaded.hasPassword)
                    if (loaded.hasPassword) {
                        passwordInput.hint = "已保存密码，留空不修改"
                    }
                    val last = loaded.lastResult
                    status.text = "上次备份：${VaultUiLogic.formatTime(loaded.lastBackupAtMs)}" +
                        if (last.isNullOrBlank()) "" else " · $last"
                }
            }.onFailure { e ->
                runOnUiThread {
                    if (!scroll.isAttachedToWindow) return@runOnUiThread
                    val detail = VaultUiLogic.redact(e.message, emptyList())
                    showResult("载入备份设置失败：$detail", BannerKind.DANGER)
                }
            }
        }.start()
    }

    // 页面销毁即清空全部密文字段，不留残影。
    val secretFields = listOf(passwordInput, passphraseInput, passphrase2Input)
    scroll.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) = Unit
        override fun onViewDetachedFromWindow(v: View) {
            secretFields.forEach { it.text.clear() }
        }
    })
    return scroll
}

/** 预览恢复：先校验口令与哈希并拿到内容摘要，再由调用方决定是否确认恢复。 */
private fun MainActivity.previewVersion(
    version: BackupVersionUi,
    runAction: (
        String,
        (VaultBackupGateway, WebDavSettingsInput, String) -> Pair<String, BannerKind>,
        (() -> Unit)?,
    ) -> Unit,
    showResult: (String, BannerKind) -> Unit,
    onPreview: ((RestorePreviewUi) -> Unit)? = null,
) {
    var preview: RestorePreviewUi? = null
    runAction(
        "正在校验并预览…",
        { gateway, _, passphrase ->
            val result = gateway.previewRestore(version.id, passphrase)
            preview = result
            val text = "恢复预览（${VaultUiLogic.formatTime(result.createdAtMs)}，" +
                "共 ${result.itemCount} 项，哈希校验" +
                (if (result.hashOk) "通过" else "未通过") + "）：\n" + result.summary
            text to (if (result.hashOk) BannerKind.SUCCESS else BannerKind.WARNING)
        },
        {
            val result = preview
            if (result != null) {
                if (onPreview != null) {
                    if (result.hashOk) {
                        onPreview(result)
                    } else {
                        showResult(
                            "哈希校验未通过，已阻止恢复；请先校验哈希或换一个版本。",
                            BannerKind.DANGER,
                        )
                    }
                } // 仅预览：结果已在横幅中展示
            }
        },
    )
}
