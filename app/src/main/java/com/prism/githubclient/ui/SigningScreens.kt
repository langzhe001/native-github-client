package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.createOrUpdateFile
import com.prism.githubclient.api.fileSha
import com.prism.githubclient.api.putSecret
import com.prism.githubclient.core.SigningSecrets
import com.prism.githubclient.core.WorkflowForm
import com.prism.githubclient.core.WorkflowGen
import com.prism.githubclient.auth.SigningProfile
import com.prism.githubclient.auth.SigningProfileStore
import com.prism.githubclient.crypto.Pkcs12Keystore
import com.prism.githubclient.crypto.SigningForm
import com.prism.githubclient.crypto.SigningValidation
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale

/**
 * 软件签名（设置分区）：表单生成 PKCS12 签名钥匙、加密档案管理、
 * 一键把五项签名 Secrets 推送到指定仓库供云端构建动态签名。
 *
 * 安全口径：本分区全部屏 FLAG_SECURE；私钥唯一外发路径是 sealed box
 * 加密写进用户自己仓库的 Secrets；密码不明文落盘（档案整体 Keystore
 * 信封加密）、不入日志；推送用 CharArray 并在结束后清零。
 */

private val SIGNING_SECRET_NAMES = SigningSecrets.NAMES

fun MainActivity.signingHomeView(): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val store = SigningProfileStore(this)

    col.addView(card(p).apply {
        addView(textView("软件签名", 16f, p.text, bold = true))
        addView(textView(
            "在本机生成安卓签名钥匙（PKCS12），加密保存为档案；选仓库一键推送五项签名 Secrets，" +
                "该仓库云端构建即自动用这把钥匙签名。私钥只经加密通道进您自己仓库的 Secrets，不去任何第三方。",
            14f, p.textDim,
        ))
    })
    col.addView(primaryButton("生成新签名") { push("生成签名") { signingFormView() } })

    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val profiles = store.list()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(sectionTitle(p, "签名档案（${profiles.size}）"))
            if (profiles.isEmpty()) {
                inner.addView(textView("暂无档案，点上方「生成新签名」创建第一套。", 15f, p.textDim))
            }
            for (profile in profiles) {
                inner.addView(signingProfileCard(profile, store, status) { load() })
            }
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.signingProfileCard(
    profile: SigningProfile,
    store: SigningProfileStore,
    status: TextView,
    onChanged: () -> Unit,
): View = card(p).apply {
    addView(textView(profile.label, 16f, p.text, bold = true))
    addView(textView("别名 ${profile.alias} · ${profile.dnSummary}", 14f, p.textDim))
    addView(textView("指纹 ${profile.fingerprintSha256.take(23)}…", 13f, p.textDim, mono = true))
    addView(textView(
        "创建 ${fmtDate(profile.createdAtMs)} · 到期 ${fmtDate(profile.notAfterMs)}",
        13f, p.textDim,
    ))
    addView(spacer(8))
    addView(primaryButton("推送到仓库") {
        push("推送签名到仓库") { signingPushView(profile) }
    })
    addView(ghostButton("工作流生成器") {
        push("工作流生成器") { signingWorkflowView(profile) }
    })
    val row = LinearLayout(this@signingProfileCard).apply { orientation = LinearLayout.HORIZONTAL }
    row.addView(ghostButton("导出备份") {}.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { bottomMargin = dp(10); rightMargin = dp(8) }
        setOnClickListener {
            confirm(
                "导出钥匙文件",
                "将把「${profile.label}」的 .p12 钥匙文件导出到您选择的位置。文件本身有密码保护，" +
                    "但请勿分享给任何人；两个密码仍只存在本机档案里，导出后请自行妥善保管。",
                confirmLabel = "导出",
            ) {
                saveFile("${profile.label}.p12") { uri ->
                    if (uri == null) return@saveFile
                    Thread {
                        try {
                            contentResolver.openOutputStream(uri)?.use { it.write(profile.keystoreBytes) }
                                ?: throw IllegalStateException("无法打开目标文件")
                            runOnUiThread { status.text = "已导出 ${profile.label}.p12" }
                        } catch (e: Exception) {
                            runOnUiThread { status.text = "导出失败：${e.message}" }
                        }
                    }.start()
                }
            }
        }
    })
    row.addView(dangerButton(p, "删除档案") {}.apply {
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { bottomMargin = dp(10) }
        setOnClickListener {
            confirmTyped(
                "删除签名档案",
                "删除「${profile.label}」后本机不再保留这把钥匙与密码；已推送到仓库的 Secrets 不受影响，" +
                    "但之后无法再从本机重推或导出。已用此钥匙签名的应用，换钥匙将无法覆盖安装。",
                expected = profile.alias,
                confirmLabel = "删除",
            ) {
                store.delete(profile.id)
                status.text = "已删除档案「${profile.label}」"
                onChanged()
            }
        }
    })
    addView(row)
}

// ---------- 生成表单 ----------

fun MainActivity.signingFormView(): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)

    col.addView(card(p).apply {
        addView(textView("生成签名钥匙", 16f, p.text, bold = true))
        addView(textView(
            "RSA 2048 + SHA256withRSA 自签名证书，PKCS12 格式，Gradle/apksigner 通用；" +
                "全程本机生成、不联网。密码已自动生成强密码，可改；请勿把密码发给任何人。",
            14f, p.textDim,
        ))
    })

    val labelInput = input(p, "档案名称，如 通用签名", initial = "通用签名")
    val aliasInput = input(p, "别名，如 release", initial = "release", mono = true)
    val yearsInput = input(p, "有效期（年）", initial = "30", mono = true)
    val cnInput = input(p, "姓名 CN，如 Android", initial = "Android")
    val ouInput = input(p, "部门 OU（可空）")
    val oInput = input(p, "组织 O（可空）")
    val lInput = input(p, "城市 L（可空）")
    val stInput = input(p, "省份 ST（可空）")
    val cInput = input(p, "国家代码 C，如 CN", initial = "CN", mono = true)
    val storePwInput = input(p, "钥匙库密码", password = true, mono = true)
    val keyPwInput = input(p, "别名密码", password = true, mono = true)
    storePwInput.setText(String(SigningValidation.generatePassword()))
    keyPwInput.setText(String(SigningValidation.generatePassword()))

    val status = textView("", 14f, p.textDim)
    val generateBtn = primaryButton("生成并保存档案") {}

    col.addView(card(p).apply {
        addView(fieldLabel(p, "档案名称")); addView(labelInput)
        addView(fieldLabel(p, "别名")); addView(aliasInput)
        addView(fieldLabel(p, "有效期（年，建议 25 年以上）")); addView(yearsInput)
        addView(fieldLabel(p, "姓名 CN")); addView(cnInput)
        addView(fieldLabel(p, "部门 OU")); addView(ouInput)
        addView(fieldLabel(p, "组织 O")); addView(oInput)
        addView(fieldLabel(p, "城市 L")); addView(lInput)
        addView(fieldLabel(p, "省份 ST")); addView(stInput)
        addView(fieldLabel(p, "国家代码 C")); addView(cInput)
    })
    col.addView(card(p).apply {
        addView(fieldLabel(p, "钥匙库密码（KEYSTORE_PASSWORD）"))
        addView(storePwInput)
        addView(ghostButton("重新生成钥匙库密码") {
            storePwInput.setText(String(SigningValidation.generatePassword()))
        })
        addView(fieldLabel(p, "别名密码（KEY_PASSWORD）"))
        addView(keyPwInput)
        addView(ghostButton("重新生成别名密码") {
            keyPwInput.setText(String(SigningValidation.generatePassword()))
        })
        addView(textView(
            "密码限 ASCII 可打印字符、无空格、至少 8 位，保证各工具互读。密码随档案加密存本机，不明文落盘。",
            13f, p.textDim,
        ))
    })
    col.addView(generateBtn)
    col.addView(status)

    generateBtn.setOnClickListener {
        val label = labelInput.text.toString().trim()
        if (label.isEmpty()) { status.text = "档案名称不能为空"; return@setOnClickListener }
        val years = yearsInput.text.toString().trim().toIntOrNull()
        if (years == null) { status.text = "有效期须为整数年"; return@setOnClickListener }
        val form = SigningForm(
            alias = aliasInput.text.toString(),
            validityYears = years,
            commonName = cnInput.text.toString(),
            organizationalUnit = ouInput.text.toString(),
            organization = oInput.text.toString(),
            locality = lInput.text.toString(),
            state = stInput.text.toString(),
            country = cInput.text.toString(),
        )
        SigningValidation.validateForm(form)?.let { status.text = it; return@setOnClickListener }
        val storePw = charsOf(storePwInput)
        val keyPw = charsOf(keyPwInput)
        SigningValidation.validatePassword("钥匙库密码", storePw)?.let {
            status.text = it; storePw.fill('\u0000'); keyPw.fill('\u0000'); return@setOnClickListener
        }
        SigningValidation.validatePassword("别名密码", keyPw)?.let {
            status.text = it; storePw.fill('\u0000'); keyPw.fill('\u0000'); return@setOnClickListener
        }
        generateBtn.isEnabled = false
        status.text = "正在生成钥匙（RSA 2048，本机计算）…"
        Thread {
            try {
                val gen = Pkcs12Keystore.generate(form, storePw, keyPw)
                val store = SigningProfileStore(this)
                store.save(
                    SigningProfile(
                        id = store.newId(),
                        label = label,
                        alias = form.alias.trim(),
                        dnSummary = form.dnSummary(),
                        fingerprintSha256 = gen.fingerprintSha256,
                        createdAtMs = System.currentTimeMillis(),
                        notAfterMs = gen.notAfterEpochMs,
                        keystoreBytes = gen.bytes,
                        storePassword = String(storePw),
                        keyPassword = String(keyPw),
                    )
                )
                runOnUiThread {
                    storePwInput.setText("")
                    keyPwInput.setText("")
                    status.text = "已生成并加密保存「$label」，指纹 ${gen.fingerprintSha256.take(23)}… 返回上一页即可推送到仓库。"
                    generateBtn.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "生成失败：${e.message}"
                    generateBtn.isEnabled = true
                }
            } finally {
                storePw.fill('\u0000')
                keyPw.fill('\u0000')
            }
        }.start()
    }
    return scroll
}

// ---------- 推送到仓库 ----------

fun MainActivity.signingPushView(profile: SigningProfile): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)

    col.addView(card(p).apply {
        addView(textView(profile.label, 16f, p.text, bold = true))
        addView(textView("别名 ${profile.alias} · ${profile.dnSummary}", 14f, p.textDim))
        addView(textView(
            "将写入五项 Secrets：${SIGNING_SECRET_NAMES.joinToString("、")}。" +
                "同名旧值会被覆盖；写入经 sealed box 加密，GitHub 端不可读回。",
            14f, p.textDim,
        ))
    })

    val status = textView("", 14f, p.textDim)
    val receipts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(sectionTitle(p, "选择目标仓库（可多选）"))
    col.addView(holder)
    async(holder) {
        val repos = mutableListOf<com.prism.githubclient.api.Repo>()
        var page = 1
        while (page <= 4) {
            val result = api.myRepos(page)
            repos.addAll(result.items)
            if (result.nextUrl == null || result.items.isEmpty()) break
            page++
        }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) inner.addView(textView("暂无仓库，可在下方手动填写。", 15f, p.textDim))
        for (repo in repos) {
            val box = CheckBox(this).apply {
                text = repo.fullName + if (repo.private) "（私有）" else ""
                setTextColor(p.text)
                textSize = 15f * ThemeRuntime.settings.textScale
                setPadding(dp(8), dp(6), dp(8), dp(6))
            }
            boxes.add(repo.fullName to box)
            inner.addView(box)
        }
        inner
    }

    val manualInput = input(p, "手动补充：每行一个 owner/repo", mono = true, minLines = 3)
    col.addView(fieldLabel(p, "手动补充仓库"))
    col.addView(manualInput)
    col.addView(spacer(10))

    val pushBtn = primaryButton("推送五项签名 Secrets") {}
    col.addView(pushBtn)
    col.addView(status)
    col.addView(receipts)

    pushBtn.setOnClickListener {
        val targets = linkedSetOf<String>()
        for ((fullName, box) in boxes) if (box.isChecked) targets.add(fullName)
        for (raw in manualInput.text.toString().lines()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val parts = line.split('/')
            if (parts.size != 2 || parts.any { it.isBlank() || it.any { c -> c.isWhitespace() } }) {
                status.text = "仓库格式不对：「$line」，应为每行一个 owner/repo"
                return@setOnClickListener
            }
            targets.add(line)
        }
        if (targets.isEmpty()) {
            status.text = "请先勾选或填写至少一个目标仓库"
            return@setOnClickListener
        }
        confirm(
            "推送签名 Secrets",
            "把「${profile.label}」的五项签名 Secrets 写入 ${targets.size} 个仓库：\n" +
                targets.joinToString("\n") +
                "\n\n同名旧值将被覆盖，之后这些仓库的云端构建会用这把钥匙签名。确认推送？",
            confirmLabel = "推送",
        ) {
            pushBtn.isEnabled = false
            receipts.removeAllViews()
            status.text = "正在推送到 ${targets.size} 个仓库…"
            Thread {
                // 五项值只在内存组装为 CharArray，全部推送结束后清零
                val values: List<Pair<String, CharArray>> = listOf(
                    "KEYSTORE_BASE64" to Base64.getEncoder()
                        .encodeToString(profile.keystoreBytes).toCharArray(),
                    "KEYSTORE_SHA256" to MessageDigest.getInstance("SHA-256")
                        .digest(profile.keystoreBytes)
                        .joinToString("") { "%02x".format(it) }.toCharArray(),
                    "KEYSTORE_PASSWORD" to profile.storePassword.toCharArray(),
                    "KEY_ALIAS" to profile.alias.toCharArray(),
                    "KEY_PASSWORD" to profile.keyPassword.toCharArray(),
                )
                var okRepos = 0
                try {
                    for (fullName in targets) {
                        val owner = fullName.substringBefore('/')
                        val name = fullName.substringAfter('/')
                        var repoOk = true
                        for ((secretName, value) in values) {
                            try {
                                api.putSecret(owner, name, secretName, value)
                                runOnUiThread {
                                    receipts.addView(textView(
                                        "成功  $fullName · $secretName", 14f, p.success, mono = true,
                                    ))
                                }
                            } catch (e: Exception) {
                                repoOk = false
                                runOnUiThread {
                                    receipts.addView(textView(
                                        "失败  $fullName · $secretName：${e.message}",
                                        14f, p.danger, mono = true,
                                    ))
                                }
                            }
                        }
                        if (repoOk) okRepos++
                    }
                    runOnUiThread {
                        status.text = "完成：$okRepos / ${targets.size} 个仓库五项全部写入。" +
                            if (okRepos == targets.size) "去该仓库手动或推送触发一次构建即可验证签名。"
                            else "失败项见上方回执，可重试（明文未保存）。"
                    }
                } finally {
                    values.forEach { it.second.fill('\u0000') }
                    runOnUiThread { pushBtn.isEnabled = true }
                }
            }.start()
        }
    }
    return scroll
}

private fun charsOf(input: EditText): CharArray =
    CharArray(input.text.length).also { input.text.getChars(0, it.size, it, 0) }

private fun fmtDate(epochMs: Long): String =
    com.prism.githubclient.core.TimeFmt.formatDate(epochMs)

// ---------- 工作流生成器 ----------

/** 把档案五项 Secrets 写入单个仓库，逐项回调回执（成功 true）。明文用后清零。 */
private fun MainActivity.pushSigningSecrets(
    profile: SigningProfile,
    owner: String,
    name: String,
    receipt: (String, Boolean) -> Unit,
): Boolean {
    val values: List<Pair<String, CharArray>> = listOf(
        "KEYSTORE_BASE64" to Base64.getEncoder()
            .encodeToString(profile.keystoreBytes).toCharArray(),
        "KEYSTORE_SHA256" to MessageDigest.getInstance("SHA-256")
            .digest(profile.keystoreBytes)
            .joinToString("") { "%02x".format(it) }.toCharArray(),
        "KEYSTORE_PASSWORD" to profile.storePassword.toCharArray(),
        "KEY_ALIAS" to profile.alias.toCharArray(),
        "KEY_PASSWORD" to profile.keyPassword.toCharArray(),
    )
    var ok = true
    try {
        for ((secretName, value) in values) {
            try {
                api.putSecret(owner, name, secretName, value)
                receipt("成功  $owner/$name · $secretName", true)
            } catch (e: Exception) {
                ok = false
                receipt("失败  $owner/$name · $secretName：${e.message}", false)
            }
        }
    } finally {
        values.forEach { it.second.fill('\u0000') }
    }
    return ok
}

fun MainActivity.signingWorkflowView(profile: SigningProfile): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)

    col.addView(card(p).apply {
        addView(textView("工作流生成器 · ${profile.label}", 16f, p.text, bold = true))
        addView(textView(
            "按表单生成打包工作流，签名五项变量名与本档案推送的 Secrets 固定一致；" +
                "模块目录与 APK 输出目录按您的项目结构填，避免签名文件与目录不适配。" +
                "生成后可预览微调，保存到仓库 .github/workflows/build.yml，或与推送变量一键连做。",
            14f, p.textDim,
        ))
    })

    val defaults = WorkflowForm()
    val repoInput = input(p, "目标仓库 owner/repo", mono = true)
    val branchInput = input(p, "触发/保存分支", initial = defaults.branch, mono = true)
    val jdkInput = input(p, "JDK 版本", initial = defaults.jdkVersion, mono = true)
    val gradleInput = input(p, "Gradle 版本", initial = defaults.gradleVersion, mono = true)
    val cmdInput = input(p, "构建命令", initial = defaults.buildCommand, mono = true)
    val moduleInput = input(p, "模块目录", initial = defaults.moduleDir, mono = true)
    val apkDirInput = input(p, "APK 输出目录", initial = defaults.apkDir, mono = true)
    val releaseNameInput = input(p, "发布包命名，{repo}/{version} 占位", initial = defaults.releaseName, mono = true)
    val (publishRow, publishSwitch) = switchRow(p, "发布到 GitHub Release", "按 versionName 打标签上传签名包", true)

    col.addView(card(p).apply {
        addView(fieldLabel(p, "目标仓库")); addView(repoInput)
        addView(fieldLabel(p, "触发/保存分支")); addView(branchInput)
        addView(fieldLabel(p, "JDK 版本")); addView(jdkInput)
        addView(fieldLabel(p, "Gradle 版本")); addView(gradleInput)
        addView(fieldLabel(p, "构建命令")); addView(cmdInput)
        addView(fieldLabel(p, "模块目录（build.gradle 所在目录）")); addView(moduleInput)
        addView(fieldLabel(p, "APK 输出目录")); addView(apkDirInput)
        addView(fieldLabel(p, "发布包命名")); addView(releaseNameInput)
        addView(publishRow)
    })

    val status = textView("", 14f, p.textDim)
    val receipts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val preview = input(p, "点「生成预览」后在此查看/微调工作流内容", mono = true, minLines = 14)

    fun form() = WorkflowForm(
        targetRepo = repoInput.text.toString().trim(),
        branch = branchInput.text.toString().trim(),
        jdkVersion = jdkInput.text.toString().trim(),
        gradleVersion = gradleInput.text.toString().trim(),
        buildCommand = cmdInput.text.toString().trim(),
        moduleDir = moduleInput.text.toString().trim().trim('/'),
        apkDir = apkDirInput.text.toString().trim().trim('/'),
        publishRelease = publishSwitch.isChecked,
        releaseName = releaseNameInput.text.toString().trim(),
    )

    fun checkedYaml(): String? {
        val yaml = preview.text.toString()
        val errors = WorkflowGen.validateYaml(yaml)
        if (errors.isNotEmpty()) {
            status.text = "校验未通过：\n" + errors.joinToString("\n")
            return null
        }
        return yaml
    }

    fun addReceipt(line: String, ok: Boolean) {
        runOnUiThread {
            receipts.addView(textView(line, 14f, if (ok) p.success else p.danger, mono = true))
        }
    }

    /** 保存工作流到仓库（后台线程调用）；已存在须带 sha 更新。返回回执文案。 */
    fun saveWorkflow(f: WorkflowForm, yaml: String): String {
        val owner = f.targetRepo.substringBefore('/')
        val name = f.targetRepo.substringAfter('/')
        val sha = api.fileSha(owner, name, ".github/workflows/build.yml", f.branch)
        api.createOrUpdateFile(
            owner, name, ".github/workflows/build.yml",
            yaml.toByteArray(Charsets.UTF_8),
            if (sha == null) "ci: 添加打包工作流（软件签名生成）" else "ci: 更新打包工作流（软件签名生成）",
            f.branch, sha,
        )
        return if (sha == null) "成功  ${f.targetRepo} · .github/workflows/build.yml 已创建"
        else "成功  ${f.targetRepo} · .github/workflows/build.yml 已覆盖更新"
    }

    col.addView(primaryButton("生成预览") {
        val f = form()
        val errors = WorkflowGen.validateForm(f)
        if (errors.isNotEmpty()) {
            status.text = "表单校验未通过：\n" + errors.joinToString("\n")
        } else {
            preview.setText(WorkflowGen.generate(f))
            status.text = "已生成，可在下方预览微调；保存前会再校验签名变量名一致性。"
        }
    })
    col.addView(fieldLabel(p, "工作流预览（可微调）"))
    col.addView(preview)
    col.addView(spacer(10))

    val saveBtn = primaryButton("保存到仓库") {}
    val comboBtn = primaryButton("一键连做：推送签名变量 + 保存工作流") {}
    col.addView(saveBtn)
    col.addView(comboBtn)
    col.addView(ghostButton("导出 build.yml 文件") {
        val yaml = checkedYaml() ?: return@ghostButton
        saveFile("build.yml") { uri ->
            if (uri == null) return@saveFile
            Thread {
                try {
                    contentResolver.openOutputStream(uri)?.use {
                        it.write(yaml.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("无法打开目标文件")
                    runOnUiThread { status.text = "已导出 build.yml" }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "导出失败：${e.message}" }
                }
            }.start()
        }
    })
    col.addView(status)
    col.addView(receipts)

    saveBtn.setOnClickListener {
        val f = form()
        val formErrors = WorkflowGen.validateForm(f)
        if (formErrors.isNotEmpty()) {
            status.text = "表单校验未通过：\n" + formErrors.joinToString("\n")
            return@setOnClickListener
        }
        val yaml = checkedYaml() ?: return@setOnClickListener
        saveBtn.isEnabled = false
        status.text = "正在检查仓库现有工作流…"
        Thread {
            val owner = f.targetRepo.substringBefore('/')
            val name = f.targetRepo.substringAfter('/')
            val existing = try {
                api.fileSha(owner, name, ".github/workflows/build.yml", f.branch)
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "检查失败：${e.message}"
                    saveBtn.isEnabled = true
                }
                return@Thread
            }
            runOnUiThread {
                confirm(
                    if (existing == null) "保存工作流" else "覆盖现有工作流",
                    if (existing == null) {
                        "把工作流保存到 ${f.targetRepo} 的 .github/workflows/build.yml（分支 ${f.branch}）？" +
                            "保存即触发一轮构建。"
                    } else {
                        "${f.targetRepo} 已有 .github/workflows/build.yml，保存将覆盖现有文件并触发构建。确认覆盖？"
                    },
                    confirmLabel = if (existing == null) "保存" else "覆盖保存",
                ) {
                    status.text = "正在保存…"
                    Thread {
                        try {
                            addReceipt(saveWorkflow(f, yaml), true)
                            runOnUiThread {
                                status.text = "工作流已保存，构建已触发；若该仓库还没推送签名变量，请先推送或用一键连做。"
                            }
                        } catch (e: Exception) {
                            addReceipt("失败  保存工作流：${e.message}", false)
                            runOnUiThread { status.text = "保存失败，见回执。" }
                        } finally {
                            runOnUiThread { saveBtn.isEnabled = true }
                        }
                    }.start()
                }
                saveBtn.isEnabled = true
            }
        }.start()
    }

    comboBtn.setOnClickListener {
        val f = form()
        val formErrors = WorkflowGen.validateForm(f)
        if (formErrors.isNotEmpty()) {
            status.text = "表单校验未通过：\n" + formErrors.joinToString("\n")
            return@setOnClickListener
        }
        val yaml = checkedYaml() ?: return@setOnClickListener
        comboBtn.isEnabled = false
        status.text = "正在检查仓库现有工作流…"
        Thread {
            val owner = f.targetRepo.substringBefore('/')
            val name = f.targetRepo.substringAfter('/')
            val existing = try {
                api.fileSha(owner, name, ".github/workflows/build.yml", f.branch)
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "检查失败：${e.message}"
                    comboBtn.isEnabled = true
                }
                return@Thread
            }
            runOnUiThread {
                confirm(
                    "一键连做",
                    "把「${profile.label}」五项签名 Secrets 写入 ${f.targetRepo}，" +
                        (if (existing == null) "并创建" else "并覆盖现有") +
                        " .github/workflows/build.yml（分支 ${f.branch}），保存即触发签名构建。确认？",
                    confirmLabel = "连做",
                ) {
                    receipts.removeAllViews()
                    status.text = "正在推送签名变量并保存工作流…"
                    Thread {
                        try {
                            val secretsOk = pushSigningSecrets(profile, owner, name) { line, ok ->
                                addReceipt(line, ok)
                            }
                            var workflowOk = true
                            try {
                                addReceipt(saveWorkflow(f, yaml), true)
                            } catch (e: Exception) {
                                workflowOk = false
                                addReceipt("失败  保存工作流：${e.message}", false)
                            }
                            runOnUiThread {
                                status.text = if (secretsOk && workflowOk) {
                                    "连做完成：签名变量与工作流均已就绪，构建已触发，去仓库 Actions/Release 看签名包。"
                                } else {
                                    "连做未全成，失败项见回执，可重试（明文未保存）。"
                                }
                            }
                        } finally {
                            runOnUiThread { comboBtn.isEnabled = true }
                        }
                    }.start()
                }
                comboBtn.isEnabled = true
            }
        }.start()
    }
    return scroll
}
