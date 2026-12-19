package com.prism.githubclient.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.BatchResult
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.SecretInfo
import com.prism.githubclient.api.SecretNames
import com.prism.githubclient.api.VariableInfo
import com.prism.githubclient.api.createVariable
import com.prism.githubclient.api.deleteSecret
import com.prism.githubclient.api.deleteVariable
import com.prism.githubclient.api.listSecrets
import com.prism.githubclient.api.listVariables
import com.prism.githubclient.api.putSecret
import com.prism.githubclient.api.putSecretBatch
import com.prism.githubclient.api.putVariableBatch
import com.prism.githubclient.api.updateVariable
import com.prism.githubclient.net.ApiException

/**
 * Secrets / Variables 管理屏（仓库级 + 多仓批量同步）。
 *
 * 明文纪律：Secret 值只存在于密码输入框与点击保存时拷出的 CharArray 中，
 * 保存即清空输入框、请求结束清零 CharArray；不入日志、不做状态保存、不落盘。
 * 进屏设 FLAG_SECURE（禁截屏/录屏/最近任务预览）；离开清理由主集成方负责
 * （返回上一层不经 showShell，集成时需在导航返回路径 clearFlags）。
 */
fun MainActivity.secretsView(repo: Repo): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)

    col.addView(card(p).apply {
        addView(textView("保密说明", 16f, p.text, bold = true))
        addView(textView(
            "Secrets 的值经 sealed box 加密后上传，GitHub 端不可读回，本应用不保存明文、不写日志；" +
                "保存后只能覆盖或删除。本屏已禁止截屏与录屏。粘贴值后请清空剪贴板。\n" +
                "Variables 非保密：值明文存储，仓库协作者与 Actions 日志均可见，不要放密钥。",
            14f, p.textDim,
        ))
    })

    col.addView(ghostButton("本仓可用组织 Secrets/Variables（只读）") {
        push("组织 Secrets 只读") { repoOrgSecretsReadView(repo) }
    })
    col.addView(ghostButton("Dependabot Secrets") {
        push("Dependabot Secrets") { repoDependabotSecretsView(repo) }
    })

    // ---------- Secrets ----------
    col.addView(sectionTitle(p, "Secrets（${repo.fullName}）"))
    val secretsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(secretsHolder)

    val secretNameInput = input(p, "名称，如 API_TOKEN", mono = true)
    val secretValueInput = input(p, "值（加密上传，不可读回）", password = true)
    val secretStatus = textView("", 14f, p.textDim)

    fun loadSecrets() {
        secretsHolder.removeAllViews()
        async(secretsHolder) {
            val items = api.listSecrets(repo.owner, repo.name)
            secretRows(repo, items, secretStatus,
                onChanged = { loadSecrets() },
                onPickName = { secretNameInput.setText(it) })
        }
    }
    loadSecrets()

    val secretSaveBtn = primaryButton("加密保存 Secret") {}
    secretSaveBtn.setOnClickListener {
        val name = secretNameInput.text.toString().trim()
        SecretNames.validate(name)?.let { secretStatus.text = it; return@setOnClickListener }
        val chars = CharArray(secretValueInput.text.length).also {
            secretValueInput.text.getChars(0, it.size, it, 0)
        }
        if (chars.isEmpty()) {
            secretStatus.text = "值不能为空"
            return@setOnClickListener
        }
        secretValueInput.setText("")
        secretSaveBtn.isEnabled = false
        secretStatus.text = "正在加密并保存…"
        Thread {
            try {
                api.putSecret(repo.owner, repo.name, name, chars)
                runOnUiThread {
                    secretStatus.text = "已保存 $name（加密上传，明文未落盘）"
                    loadSecrets()
                }
            } catch (e: Exception) {
                runOnUiThread { secretStatus.text = "失败：${e.message}" }
            } finally {
                chars.fill('\u0000')
                runOnUiThread { secretSaveBtn.isEnabled = true }
            }
        }.start()
    }
    col.addView(card(p).apply {
        addView(textView("新增 / 更新 Secret", 16f, p.text, bold = true))
        addView(fieldLabel(p, "名称"))
        addView(secretNameInput)
        addView(fieldLabel(p, "值"))
        addView(secretValueInput)
        addView(spacer(10))
        addView(secretSaveBtn)
        addView(secretStatus)
    })

    // ---------- Variables ----------
    col.addView(sectionTitle(p, "Variables（非保密）"))
    val variablesHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(variablesHolder)

    val varNameInput = input(p, "名称，如 DEPLOY_ENV", mono = true)
    val varValueInput = input(p, "值（明文可见）")
    val varStatus = textView("", 14f, p.textDim)

    fun loadVariables() {
        variablesHolder.removeAllViews()
        async(variablesHolder) {
            val items = api.listVariables(repo.owner, repo.name)
            variableRows(repo, items, varStatus,
                onChanged = { loadVariables() },
                onPick = { n, v -> varNameInput.setText(n); varValueInput.setText(v) })
        }
    }
    loadVariables()

    val varSaveBtn = primaryButton("保存 Variable") {}
    varSaveBtn.setOnClickListener {
        val name = varNameInput.text.toString().trim()
        SecretNames.validate(name)?.let { varStatus.text = it; return@setOnClickListener }
        val value = varValueInput.text.toString()
        varSaveBtn.isEnabled = false
        varStatus.text = "正在保存…"
        Thread {
            try {
                // 先 update，不存在（404）再 create；其余错误原样上报。
                val msg = try {
                    api.updateVariable(repo.owner, repo.name, name, value)
                    "已更新 $name"
                } catch (e: ApiException) {
                    if (e.status == 404) {
                        api.createVariable(repo.owner, repo.name, name, value)
                        "已新建 $name"
                    } else throw e
                }
                runOnUiThread {
                    varStatus.text = msg
                    varValueInput.setText("")
                    loadVariables()
                }
            } catch (e: Exception) {
                runOnUiThread { varStatus.text = "失败：${e.message}" }
            } finally {
                runOnUiThread { varSaveBtn.isEnabled = true }
            }
        }.start()
    }
    col.addView(card(p).apply {
        addView(textView("新增 / 更新 Variable", 16f, p.text, bold = true))
        addView(fieldLabel(p, "名称"))
        addView(varNameInput)
        addView(fieldLabel(p, "值（非保密，协作者可见）"))
        addView(varValueInput)
        addView(spacer(10))
        addView(varSaveBtn)
        addView(varStatus)
    })

    // ---------- 批量同步 ----------
    col.addView(sectionTitle(p, "批量同步到多个仓库"))
    val batchReposInput = input(
        p, "每行一个 owner/repo", initial = repo.fullName + "\n", mono = true, minLines = 4,
    )
    val batchNameInput = input(p, "名称，如 API_TOKEN", mono = true)
    val batchValueInput = input(p, "值（不保存，执行后清空）", password = true)
    val batchStatus = textView("", 14f, p.textDim)
    val batchReceipts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var batchAsSecret = true
    var lastFailed: List<String> = emptyList()

    val secretTypeBtn = ghostButton("Secret（加密）") {}
    val variableTypeBtn = ghostButton("Variable（非保密）") {}
    fun refreshTypeButtons() {
        for ((btn, selected) in listOf(secretTypeBtn to batchAsSecret, variableTypeBtn to !batchAsSecret)) {
            btn.background = rounded(if (selected) p.accent else p.surface, Palette.R_PILL, if (selected) null else p.border)
            btn.setTextColor(if (selected) p.onAccent else p.textDim)
            btn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { bottomMargin = dp(10) }
        }
    }
    secretTypeBtn.setOnClickListener { batchAsSecret = true; refreshTypeButtons() }
    variableTypeBtn.setOnClickListener { batchAsSecret = false; refreshTypeButtons() }
    refreshTypeButtons()

    val retryFailedBtn = ghostButton("只保留失败的仓库，改值后重跑") {
        if (lastFailed.isNotEmpty()) {
            batchReposInput.setText(lastFailed.joinToString("\n") + "\n")
            batchStatus.text = "已只保留失败的 ${lastFailed.size} 个仓库；明文未保存，请重新输入值后执行"
        }
    }.apply { visibility = View.GONE }

    val batchRunBtn = primaryButton("执行批量同步") {}
    batchRunBtn.setOnClickListener {
        val name = batchNameInput.text.toString().trim()
        SecretNames.validate(name)?.let { batchStatus.text = it; return@setOnClickListener }
        val (repos, parseError) = parseRepoLines(batchReposInput.text.toString())
        if (parseError != null) {
            batchStatus.text = parseError
            return@setOnClickListener
        }
        if (repos.isEmpty()) {
            batchStatus.text = "仓库列表为空"
            return@setOnClickListener
        }
        val chars = CharArray(batchValueInput.text.length).also {
            batchValueInput.text.getChars(0, it.size, it, 0)
        }
        if (chars.isEmpty()) {
            batchStatus.text = "值不能为空"
            return@setOnClickListener
        }
        batchValueInput.setText("")
        batchRunBtn.isEnabled = false
        retryFailedBtn.visibility = View.GONE
        batchReceipts.removeAllViews()
        batchStatus.text = "正在同步到 ${repos.size} 个仓库…"
        val asSecret = batchAsSecret
        Thread {
            try {
                val onProgress: (BatchResult) -> Unit = { r ->
                    runOnUiThread { batchReceipts.addView(receiptRow(r)) }
                }
                val results = if (asSecret) {
                    api.putSecretBatch(repos, name, chars, onProgress)
                } else {
                    api.putVariableBatch(repos, name, String(chars), onProgress)
                }
                val failed = results.filter { !it.ok }
                runOnUiThread {
                    lastFailed = failed.map { it.repo }
                    batchStatus.text =
                        "完成：成功 ${results.size - failed.size} / 失败 ${failed.size}" +
                            if (failed.isEmpty()) "" else "。失败项可改值后重跑（明文未保存）"
                    retryFailedBtn.visibility = if (failed.isEmpty()) View.GONE else View.VISIBLE
                    if (asSecret) loadSecrets() else loadVariables()
                }
            } catch (e: Exception) {
                runOnUiThread { batchStatus.text = "失败：${e.message}" }
            } finally {
                chars.fill('\u0000')
                runOnUiThread { batchRunBtn.isEnabled = true }
            }
        }.start()
    }

    col.addView(card(p).apply {
        addView(fieldLabel(p, "目标仓库（每行一个 owner/repo）"))
        addView(batchReposInput)
        addView(fieldLabel(p, "类型"))
        addView(LinearLayout(this@secretsView).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(secretTypeBtn)
            addView(spacer(0).apply {
                layoutParams = LinearLayout.LayoutParams(dp(8), 1)
            })
            addView(variableTypeBtn)
        })
        addView(fieldLabel(p, "名称"))
        addView(batchNameInput)
        addView(fieldLabel(p, "值"))
        addView(batchValueInput)
        addView(spacer(10))
        addView(batchRunBtn)
        addView(retryFailedBtn)
        addView(batchStatus)
        addView(batchReceipts)
    })

    return scroll
}

// ---- 列表行 ----

private fun MainActivity.secretRows(
    repo: Repo,
    items: List<SecretInfo>,
    status: TextView,
    onChanged: () -> Unit,
    onPickName: (String) -> Unit,
): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) inner.addView(textView("暂无 Secret", 15f, p.textDim))
    for (item in items) {
        inner.addView(card(p).apply {
            val row = LinearLayout(this@secretRows).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(this@secretRows).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(textView(item.name, 15f, p.text, bold = true, mono = true))
                addView(textView(
                    "更新于 ${fmtTime(item.updatedAt)} · 值不可读回", 13f, p.textDim,
                ))
            }
            row.addView(texts)
            row.addView(deleteButton {
                confirm(
                    "删除 Secret",
                    "删除 ${repo.fullName} 的 Secret「${item.name}」？删除后不可恢复，引用它的工作流将拿不到值。",
                    confirmLabel = "删除",
                ) {
                    runBg(status, "正在删除 ${item.name}…", {
                        api.deleteSecret(repo.owner, repo.name, item.name)
                        "已删除 ${item.name}"
                    }) { onChanged() }
                }
            })
            addView(row)
            setOnClickListener { onPickName(item.name) }
        })
    }
    return inner
}

private fun MainActivity.variableRows(
    repo: Repo,
    items: List<VariableInfo>,
    status: TextView,
    onChanged: () -> Unit,
    onPick: (String, String) -> Unit,
): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) inner.addView(textView("暂无 Variable", 15f, p.textDim))
    for (item in items) {
        inner.addView(card(p).apply {
            val row = LinearLayout(this@variableRows).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val texts = LinearLayout(this@variableRows).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                addView(textView("${item.name} = ${item.value}", 15f, p.text, mono = true))
                addView(textView(
                    "非保密 · 更新于 ${fmtTime(item.updatedAt)}", 13f, p.textDim,
                ))
            }
            row.addView(texts)
            row.addView(deleteButton {
                confirm(
                    "删除 Variable",
                    "删除 ${repo.fullName} 的 Variable「${item.name}」？",
                    confirmLabel = "删除",
                ) {
                    runBg(status, "正在删除 ${item.name}…", {
                        api.deleteVariable(repo.owner, repo.name, item.name)
                        "已删除 ${item.name}"
                    }) { onChanged() }
                }
            })
            addView(row)
            setOnClickListener { onPick(item.name, item.value) }
        })
    }
    return inner
}

private fun MainActivity.deleteButton(onClick: () -> Unit): Button = Button(this).apply {
    text = "删除"
    setTextColor(p.danger)
    background = rounded(p.surfaceMuted, 10, p.border)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    setOnClickListener { onClick() }
}

private fun MainActivity.receiptRow(r: BatchResult): TextView =
    if (r.ok) textView("成功  ${r.repo}", 14f, p.success, mono = true)
    else textView("失败  ${r.repo}：${r.error ?: "未知错误"}", 14f, p.danger, mono = true)

/** 解析多仓输入：每行 owner/repo，空行跳过、去重；任一行格式不对整批拒绝并指出该行。 */
private fun parseRepoLines(text: String): Pair<List<Pair<String, String>>, String?> {
    val out = mutableListOf<Pair<String, String>>()
    val seen = mutableSetOf<String>()
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val parts = line.split('/')
        if (parts.size != 2 || parts[0].isBlank() || parts[1].isBlank() ||
            parts.any { it.any { c -> c.isWhitespace() } }
        ) {
            return emptyList<Pair<String, String>>() to "仓库格式不对：「$line」，应为每行一个 owner/repo"
        }
        val key = line.lowercase()
        if (seen.add(key)) out.add(parts[0] to parts[1])
    }
    return out to null
}

/** ISO8601 → "2026-12-19 12:34"；解析不了原样返回。 */
private fun fmtTime(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)
