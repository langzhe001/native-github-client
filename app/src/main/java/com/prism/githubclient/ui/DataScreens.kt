package com.prism.githubclient.ui

import android.app.AlertDialog
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.auth.MasterKey
import com.prism.githubclient.auth.OpsTemplateStore
import com.prism.githubclient.auth.SigningProfile
import com.prism.githubclient.auth.SigningProfileStore
import com.prism.githubclient.core.ExportLogic
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.MasterKeyLogic
import com.prism.githubclient.core.OpsTemplates
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.download.DownloadManager
import java.io.File
import java.util.Base64

/**
 * 数据与密钥（v0.28.0，同 PixEz 口径；Slice B 加保险库/WebDAV 入口）：
 * 主密钥数量检测（正常 1 把，≥2 把提示超额、绝不删除）、
 * 口令加密导出全部本地数据、导入恢复（校验口令与完整性），
 * 以及保险库状态页与 WebDAV 备份页入口（见 VaultScreens.kt）。
 * 令牌明文永不入导出包，导入后账号需重新登录。
 */
fun MainActivity.dataKeyView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", Palette.T_LABEL, p.textDim)
    val count = MasterKey.count()
    col.addView(groupLabel(p, "主密钥", R.drawable.ic_key))
    col.addView(sectionCard(p, "主密钥").apply {
        addView(spacer(Palette.SPACE_XS))
        addView(banner(
            p, MasterKeyLogic.statusText(count),
            when (MasterKeyLogic.status(count)) {
                MasterKeyLogic.Status.OK -> BannerKind.SUCCESS
                MasterKeyLogic.Status.NONE -> BannerKind.WARNING
                MasterKeyLogic.Status.EXCESS -> BannerKind.DANGER
            },
        ))
        addView(textView(
            "令牌、签名档案、运维模板、页面缓存共用这把主密钥加密。" +
                "应用绝不删除任何密钥；超额处理见下方说明。",
            Palette.T_BODY_SMALL, p.textDim,
        ))
        if (count >= 2) {
            addView(spacer(Palette.SPACE_S))
            addView(banner(p, MasterKeyLogic.EXCESS_GUIDANCE, BannerKind.DANGER))
        }
    })
    col.addView(groupLabel(p, "保险库与备份", R.drawable.ic_offline))
    col.addView(groupCard(p, listOf(
        navRow(
            p, R.drawable.ic_key, "保险库",
            "主密钥状态 · 残留密钥警告 · 口令导出/导入",
            trailing = MasterKeyLogic.statusText(count),
        ) { push("保险库") { vaultView() } },
        navRow(
            p, R.drawable.ic_offline, "WebDAV 备份",
            "服务器 · 自动备份 · 历史版本校验与恢复",
            trailing = VaultUiStore.summary(this),
        ) { push("WebDAV 备份") { webDavBackupView() } },
    )))
    col.addView(groupLabel(p, "本地导出与导入", R.drawable.ic_download))
    col.addView(sectionCard(
        p, "导出全部数据",
        "账号配置（不含令牌）、签名档案、运维模板、更新雷达、主题、" +
            "下载记录、编辑器草稿与本地文件，口令加密（PBKDF2 + AES-GCM）。" +
            "口令丢失无法找回，请妥善保管导出文件与口令。",
    ).apply {
        addView(spacer(Palette.SPACE_S))
        addView(primaryButton("导出全部数据") { exportFlow(status) })
    })
    col.addView(sectionCard(
        p, "导入数据",
        "选择导出包并输入口令，先校验完整性并预览内容，确认后覆盖恢复。" +
            "账号令牌不在包内，导入后需重新登录。",
    ).apply {
        addView(spacer(Palette.SPACE_S))
        addView(ghostButton("导入数据（校验并预览）") { importFlow(status) })
    })
    col.addView(status)
    return scroll
}

/** 汇总全部本地数据条目（导出/WebDAV 备份共用，故 internal）。 */
internal fun MainActivity.gatherEntries(): Map<String, String> {
    val entries = linkedMapOf<String, String>()
    // 账号配置（只元信息，无令牌）
    val vault = tokenStoreRef.vault()
    entries["accounts-meta.json"] = Json.objOf(
        "active" to vault.active?.login,
        "accounts" to vault.accounts.map { a ->
            Json.objOf("login" to a.login, "kind" to a.kind)
        },
    ).render()
    // 签名档案（含钥匙与密码，靠导出包口令保护）
    for (profile in SigningProfileStore(this).list()) {
        entries["signing/${profile.id}.json"] = Json.objOf(
            "id" to profile.id, "label" to profile.label,
            "alias" to profile.alias, "dn" to profile.dnSummary,
            "fingerprint" to profile.fingerprintSha256,
            "createdAt" to profile.createdAtMs, "notAfter" to profile.notAfterMs,
            "keystore" to Base64.getEncoder().encodeToString(profile.keystoreBytes),
            "storePassword" to profile.storePassword,
            "keyPassword" to profile.keyPassword,
        ).render()
    }
    for (template in OpsTemplateStore(this).list()) {
        entries["templates/${template.id}.json"] = OpsTemplates.encode(template)
    }
    noBackupFilesDir.listFiles { f ->
        f.name.startsWith("radar") && f.name.endsWith(".json")
    }?.forEach { f ->
        entries["radar/${f.name}"] = f.readText(Charsets.UTF_8)
    }
    entries["theme.json"] = Json.objOf(
        *ThemeSettingsLogic.toMap(ThemeStore.load(this))
            .map { it.key to it.value }.toTypedArray(),
    ).render()
    val records = File(filesDir, "downloads/records.json")
    if (records.exists()) {
        entries["downloads-records.json"] = records.readText(Charsets.UTF_8)
    }
    val drafts = File(noBackupFilesDir, "editor-drafts.json")
    if (drafts.exists()) {
        entries["editor-drafts.json"] = drafts.readText(Charsets.UTF_8)
    }
    val workspace = File(filesDir, "editor-workspace")
    var workspaceBytes = 0L
    workspace.walkTopDown().filter { it.isFile }.forEach { f ->
        if (workspaceBytes + f.length() > 5L * 1024 * 1024) return@forEach
        val rel = f.relativeTo(workspace).path
        runCatching {
            entries["editor-workspace/$rel"] = f.readText(Charsets.UTF_8)
            workspaceBytes += f.length()
        }
    }
    val sections = getSharedPreferences("ui_sections", android.content.Context.MODE_PRIVATE).all
    if (sections.isNotEmpty()) {
        entries["ui-sections.json"] = Json.objOf(
            *sections.map { it.key to (it.value as? Boolean ?: false) }
                .toTypedArray(),
        ).render()
    }
    return entries
}

/**
 * 口令导出流程（保险库页共用，故 internal）。
 * 汇总条目涉及文件遍历与解密读取，放后台线程（旧版在主线程同步汇总，
 * 数据多时会卡住界面）；汇总完成回主线程弹预览+口令框。
 */
internal fun MainActivity.exportFlow(status: android.widget.TextView) {
    status.text = "正在汇总本地数据…"
    Thread {
        try {
            val entries = gatherEntries()
            runOnUiThread {
                status.text = ""
                showExportDialog(entries, status)
            }
        } catch (e: Exception) {
            runOnUiThread { status.text = "导出汇总失败：${e.message}" }
        }
    }.start()
}

private fun MainActivity.showExportDialog(
    entries: Map<String, String>,
    status: android.widget.TextView,
) {
    val pw1 = input(p, "设置导出包口令（至少 12 位）", password = true)
    val pw2 = input(p, "再次输入口令", password = true)
    val box = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(textView(
            ExportLogic.summaryText(entries) +
                "\n\n令牌不在包内。口令丢失将无法恢复导出包。",
            14f, p.textDim,
        ))
        addView(spacer(8))
        addView(pw1)
        addView(spacer(8))
        addView(pw2)
    }
    AlertDialog.Builder(this)
        .setTitle("导出全部数据")
        .setView(box)
        .setNegativeButton("取消", null)
        .setPositiveButton("继续") { _, _ ->
            val password = pw1.text.toString()
            ExportLogic.validatePassword(password)?.let {
                status.text = it
                return@setPositiveButton
            }
            if (password != pw2.text.toString()) {
                status.text = "两次口令不一致，未导出"
                return@setPositiveButton
            }
            // 二次确认
            confirm(
                "确认导出",
                "将生成口令加密导出包，含签名档案钥匙与密码（靠口令保护）。" +
                    "请把导出文件与口令分开保管。确认继续？",
                "生成导出包",
            ) {
                status.text = "正在加密打包…"
                Thread {
                    try {
                        val envelope = ExportLogic.encryptExport(
                            entries, password, System.currentTimeMillis(),
                        )
                        runOnUiThread {
                            saveFile("prism-github-export.json") { uri ->
                                if (uri == null) {
                                    status.text = "已取消保存"
                                    return@saveFile
                                }
                                Thread {
                                    try {
                                        contentResolver.openOutputStream(uri)
                                            ?.use {
                                                it.write(envelope.toByteArray(
                                                    Charsets.UTF_8))
                                            } ?: throw IllegalStateException("无法写入")
                                        runOnUiThread {
                                            status.text =
                                                "导出完成（${entries.size} 项）"
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            status.text = "导出失败：${e.message}"
                                        }
                                    }
                                }.start()
                            }
                        }
                    } catch (e: Exception) {
                        runOnUiThread { status.text = "导出失败：${e.message}" }
                    }
                }.start()
            }
        }
        .show()
}

/** 口令导入流程（保险库页共用，故 internal）：校验完整性后预览，确认才覆盖。 */
internal fun MainActivity.importFlow(status: android.widget.TextView) {
    pickFiles(multiple = false) { uris ->
        val uri = uris.firstOrNull() ?: return@pickFiles
        val pw = input(p, "导出包口令", password = true)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(pw)
        }
        AlertDialog.Builder(this)
            .setTitle("导入数据")
            .setView(box)
            .setNegativeButton("取消", null)
            .setPositiveButton("校验并预览") { _, _ ->
                val password = pw.text.toString()
                if (password.isEmpty()) {
                    status.text = "请先输入导出包口令，未导入"
                    return@setPositiveButton
                }
                status.text = "正在解密校验…"
                Thread {
                    try {
                        val envelope = contentResolver.openInputStream(uri)
                            ?.use { it.readBytes().toString(Charsets.UTF_8) }
                            ?: throw IllegalStateException("无法读取文件")
                        val entries = ExportLogic.decryptExport(envelope, password)
                        runOnUiThread {
                            confirm(
                                "确认导入（覆盖恢复）",
                                ExportLogic.summaryText(entries) +
                                    "\n\n同名数据将被覆盖。账号令牌不在包内，" +
                                    "导入后需重新登录。确认导入？",
                                "确认导入",
                            ) {
                                applyEntries(entries, status)
                            }
                        }
                    } catch (e: Exception) {
                        runOnUiThread {
                            status.text = "导入校验失败：${e.message}"
                        }
                    }
                }.start()
            }
            .show()
    }
}

/** 应用导入/恢复条目（覆盖恢复，WebDAV 适配器共用，故 internal）。 */
internal fun MainActivity.applyEntries(
    entries: Map<String, String>,
    status: android.widget.TextView,
) {
    status.text = "正在导入…"
    Thread {
        val (done, failed) = applyEntriesSync(entries)
        runOnUiThread {
            status.text = "导入完成 ${done.size} 项" +
                if (failed.isEmpty()) "。账号请重新登录。"
                else "；失败 ${failed.size} 项：${failed.joinToString("、")}"
            toast(status.text.toString())
        }
    }.start()
}

/** 同步应用条目（调用方后台线程）；返回 done/failed，WebDAV 恢复回滚共用。 */
internal fun MainActivity.applyEntriesSync(
    entries: Map<String, String>,
): Pair<List<String>, List<String>> {
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()
        for ((name, text) in entries) {
            try {
                when {
                    name.startsWith("signing/") -> {
                        val o = Json.parse(text) as Json.Obj
                        SigningProfileStore(this).save(SigningProfile(
                            id = o.str("id") ?: throw IllegalStateException("id"),
                            label = o.str("label") ?: "",
                            alias = o.str("alias") ?: "",
                            dnSummary = o.str("dn") ?: "",
                            fingerprintSha256 = o.str("fingerprint") ?: "",
                            createdAtMs = o.long("createdAt") ?: 0L,
                            notAfterMs = o.long("notAfter") ?: 0L,
                            keystoreBytes = Base64.getDecoder()
                                .decode(o.str("keystore") ?: ""),
                            storePassword = o.str("storePassword") ?: "",
                            keyPassword = o.str("keyPassword") ?: "",
                        ))
                    }
                    name.startsWith("templates/") -> {
                        val template = OpsTemplates.decode(text)
                            ?: throw IllegalStateException("模板损坏")
                        OpsTemplateStore(this).save(template)
                    }
                    name.startsWith("radar/") -> {
                        val fileName = name.removePrefix("radar/")
                        require(fileName.startsWith("radar") &&
                            fileName.endsWith(".json") &&
                            !fileName.contains('/')) { "雷达文件名非法" }
                        File(noBackupFilesDir, fileName)
                            .writeText(text, Charsets.UTF_8)
                    }
                    name == "theme.json" -> {
                        val o = Json.parse(text) as Json.Obj
                        val map = o.map.mapValues {
                            (it.value as? Json.Str)?.value
                        }
                        runOnUiThread { applyTheme(ThemeSettingsLogic.fromMap(map)) }
                    }
                    name == "downloads-records.json" -> {
                        val dir = File(filesDir, "downloads").apply { mkdirs() }
                        File(dir, "records.json").writeText(text, Charsets.UTF_8)
                        DownloadManager.init(this)
                    }
                    name == "editor-drafts.json" ->
                        File(noBackupFilesDir, "editor-drafts.json")
                            .writeText(text, Charsets.UTF_8)
                    name.startsWith("editor-workspace/") -> {
                        val rel = name.removePrefix("editor-workspace/")
                        val target = File(File(filesDir, "editor-workspace"), rel)
                        val root = File(filesDir, "editor-workspace")
                            .canonicalPath
                        require(target.canonicalPath.startsWith(root)) {
                            "路径穿越"
                        }
                        target.parentFile?.mkdirs()
                        target.writeText(text, Charsets.UTF_8)
                    }
                    name == "ui-sections.json" -> {
                        val o = Json.parse(text) as Json.Obj
                        val editor = getSharedPreferences(
                            "ui_sections", android.content.Context.MODE_PRIVATE,
                        ).edit()
                        for ((k, v) in o.map) {
                            (v as? Json.Bool)?.let { editor.putBoolean(k, it.value) }
                        }
                        editor.apply()
                    }
                    name == "accounts-meta.json" -> Unit // 只提示，不恢复令牌
                    else -> throw IllegalStateException("未知条目")
                }
                done.add(name)
            } catch (e: Exception) {
                failed.add("$name（${e.message}）")
            }
        }
        return done to failed
}
