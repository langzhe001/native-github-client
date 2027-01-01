package com.prism.githubclient.ui

import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.createOrUpdateFile
import com.prism.githubclient.api.createRepo
import com.prism.githubclient.api.createVariable
import com.prism.githubclient.api.dispatchWorkflow
import com.prism.githubclient.api.fileSha
import com.prism.githubclient.api.putSecret
import com.prism.githubclient.api.replaceTopics
import com.prism.githubclient.api.updateRepoSettings
import com.prism.githubclient.api.updateVariable
import com.prism.githubclient.api.workflows
import com.prism.githubclient.auth.OpsTemplateStore
import com.prism.githubclient.auth.SigningProfile
import com.prism.githubclient.auth.SigningProfileStore
import com.prism.githubclient.core.DeployItem
import com.prism.githubclient.core.DeployKind
import com.prism.githubclient.core.DeployPlanner
import com.prism.githubclient.core.DeployReceipt
import com.prism.githubclient.core.OpsTemplate
import com.prism.githubclient.core.OpsTemplates
import com.prism.githubclient.core.RepoSettingsTemplate
import com.prism.githubclient.core.TemplateSecret
import com.prism.githubclient.core.TemplateVariable
import com.prism.githubclient.core.TimeFmt
import com.prism.githubclient.core.WorkflowForm
import com.prism.githubclient.core.WorkflowGen
import com.prism.githubclient.net.ApiException
import java.security.MessageDigest
import java.util.Base64

/**
 * 批量运维台 / 模板中心：模板（签名档案引用 + 工作流表单 + 仓库设置项 +
 * Secrets/Variables 清单）加密存本机，选多仓一键下发逐项回执、失败重试；
 * 新仓向导建仓→套模板→下发→可选触发首次构建。
 *
 * 安全口径：本分区 FLAG_SECURE（下发时要现填 Secret 值）；
 * 模板不存 Secret 值，下发时现填经 sealed box 直达仓库、用后清零；
 * 危险项（可见性/归档/转移/删除/改名/默认分支）不进模板。
 */

fun MainActivity.opsHomeView(): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val store = OpsTemplateStore(this)

    col.addView(pageHeader(
        p, "批量运维台",
        "把签名档案、工作流表单、仓库设置与 Secrets/Variables 清单打包成模板，" +
            "选多个仓库一键下发，逐仓逐项回执。模板加密存本机，只存引用与非敏感配置；" +
            "Secret 值下发时现填，不进模板。危险项（可见性/转移/删除等）不进模板。",
    ))
    col.addView(groupedSection(p, "开始", R.drawable.ic_code, listOf(
        navRow(p, R.drawable.ic_code, "新建模板", "打包签名、工作流、设置与 Secrets/Variables 清单") {
            push("新建模板") { opsTemplateEditView(null) }
        },
        navRow(p, R.drawable.ic_repo, "新仓向导", "建仓 → 套模板 → 下发") {
            push("新仓向导") { opsWizardView() }
        },
    )))

    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        holder.addView(textView("正在读取模板…", 14f, p.textDim))
        Thread {
            val templates = store.list()
            runOnUiThread {
                holder.removeAllViews()
                holder.addView(groupLabel(p, "运维模板（${templates.size}）", R.drawable.ic_code))
                if (templates.isEmpty()) {
                    holder.addView(emptyState(
                        p, "暂无模板，点上方「新建模板」把签名+工作流+设置打包成第一套。",
                    ))
                }
                for (t in templates) {
                    holder.addView(opsTemplateCard(t, store, status) { load() })
                }
            }
        }.start()
    }
    load()
    return scroll
}

private fun MainActivity.opsTemplateCard(
    t: OpsTemplate,
    store: OpsTemplateStore,
    status: TextView,
    onChanged: () -> Unit,
): View {
    val rows = mutableListOf<View>()
    rows.add(keyValueRow(p, "内容", t.summary()))
    rows.add(keyValueRow(p, "更新", TimeFmt.format(t.updatedAtMs)))
    rows.add(navRow(p, R.drawable.ic_play, "下发到多仓", "选目标仓库一键下发，逐项回执") {
        push("下发模板") { opsDeployView(t) }
    })
    rows.add(navRow(p, R.drawable.ic_text, "编辑", "修改模板打包项") {
        push("编辑模板") { opsTemplateEditView(t) }
    })
    rows.add(navRow(p, R.drawable.ic_note, "复制", "复制为「${t.name} 副本」") {
        Thread {
            val now = System.currentTimeMillis()
            store.save(
                t.copy(
                    id = store.newId(),
                    name = t.name + " 副本",
                    createdAtMs = now,
                    updatedAtMs = now,
                )
            )
            runOnUiThread {
                status.text = "已复制模板「${t.name}」"
                onChanged()
            }
        }.start()
    })
    rows.add(navRow(
        p, R.drawable.ic_note, "删除",
        "只删本机模板，已下发到仓库的签名/工作流/设置不受影响", danger = true,
    ) {
        confirm(
            "删除模板",
            "删除模板「${t.name}」？只删本机模板，已下发到仓库的签名/工作流/设置不受影响。",
            confirmLabel = "删除",
        ) {
            Thread {
                store.delete(t.id)
                runOnUiThread {
                    status.text = "已删除模板「${t.name}」"
                    onChanged()
                }
            }.start()
        }
    })
    return groupedSection(p, t.name, R.drawable.ic_code, rows)
}

// ---------- 模板编辑 ----------

fun MainActivity.opsTemplateEditView(existing: OpsTemplate?): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val store = OpsTemplateStore(this)
    val base = existing ?: OpsTemplate(
        id = store.newId(), name = "",
        createdAtMs = System.currentTimeMillis(),
        updatedAtMs = System.currentTimeMillis(),
    )

    col.addView(pageHeader(
        p, if (existing == null) "新建运维模板" else "编辑模板",
        "勾选要打包的项；未勾选的项下发时不碰。Secrets 只填名字，值下发时现填；" +
            "Variables 值随模板保存（非保密）。",
    ))

    val nameInput = input(p, "模板名称，如 安卓应用标准模板", initial = base.name)
    col.addView(groupLabel(p, "模板名称", R.drawable.ic_text))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "模板名称")); addView(nameInput)
    })

    // 签名档案（单选，含「不下发」）
    col.addView(groupLabel(p, "签名档案", R.drawable.ic_key))
    val signingHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(signingHolder)
    var selectedProfile: SigningProfile? = null
    val profileBoxes = mutableListOf<Pair<SigningProfile?, CheckBox>>()
    Thread {
        val profiles = SigningProfileStore(this).list()
        runOnUiThread {
            signingHolder.removeAllViews()
            profileBoxes.clear()
            val choiceRows = mutableListOf<View>()
            fun addChoice(profile: SigningProfile?, label: String, checked: Boolean) {
                val box = CheckBox(this).apply {
                    text = label
                    setTextColor(p.text)
                    textSize = 15f * ThemeRuntime.settings.textScale
                    isChecked = checked
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    tag = Palette.PAD_CARD_H
                }
                if (checked) selectedProfile = profile
                box.setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        selectedProfile = profile
                        for ((_, other) in profileBoxes) if (other !== box) other.isChecked = false
                    } else if (selectedProfile === profile) {
                        // 不允许全不选：回弹
                        box.isChecked = true
                    }
                }
                profileBoxes.add(profile to box)
                choiceRows.add(box)
            }
            addChoice(null, "不下发签名", base.signingProfileId == null)
            for (profile in profiles) {
                addChoice(
                    profile,
                    "${profile.label}（别名 ${profile.alias}）",
                    profile.id == base.signingProfileId,
                )
            }
            if (profiles.isEmpty()) {
                choiceRows.add(keyValueRow(
                    p, "签名档案", "暂无，先到「软件签名」生成一套再回来绑定",
                ))
            }
            if (base.signingProfileId != null && profiles.none { it.id == base.signingProfileId }) {
                choiceRows.add(keyValueRow(
                    p, "原绑定档案", "已不存在，下发签名将失败；请重新选择",
                    valueColor = p.danger,
                ))
            }
            signingHolder.addView(groupedSection(
                p, "下发签名", R.drawable.ic_key, choiceRows,
            ))
        }
    }.start()

    // 工作流表单
    val wfDefaults = base.workflow ?: WorkflowForm()
    val (wfRow, wfSwitch) = switchRow(
        p, "下发打包工作流", "保存到各仓库 .github/workflows/build.yml（已存在将覆盖）",
        base.workflow != null,
    )
    val branchInput = input(p, "触发/保存分支", initial = wfDefaults.branch, mono = true)
    val jdkInput = input(p, "JDK 版本", initial = wfDefaults.jdkVersion, mono = true)
    val gradleInput = input(p, "Gradle 版本", initial = wfDefaults.gradleVersion, mono = true)
    val cmdInput = input(p, "构建命令", initial = wfDefaults.buildCommand, mono = true)
    val moduleInput = input(p, "模块目录", initial = wfDefaults.moduleDir, mono = true)
    val apkDirInput = input(p, "APK 输出目录", initial = wfDefaults.apkDir, mono = true)
    val releaseNameInput = input(
        p, "发布包命名，{repo}/{version} 占位",
        initial = wfDefaults.releaseName, mono = true,
    )
    val (publishRow, publishSwitch) = switchRow(
        p, "发布到 GitHub Release", "按 versionName 打标签上传签名包", wfDefaults.publishRelease,
    )
    col.addView(groupLabel(p, "工作流", R.drawable.ic_play))
    col.addView(card(p).apply {
        addView(wfRow)
        addView(fieldLabel(p, "触发/保存分支")); addView(branchInput)
        addView(fieldLabel(p, "JDK 版本")); addView(jdkInput)
        addView(fieldLabel(p, "Gradle 版本")); addView(gradleInput)
        addView(fieldLabel(p, "构建命令")); addView(cmdInput)
        addView(fieldLabel(p, "模块目录（build.gradle 所在目录）")); addView(moduleInput)
        addView(fieldLabel(p, "APK 输出目录")); addView(apkDirInput)
        addView(fieldLabel(p, "发布包命名")); addView(releaseNameInput)
        addView(publishRow)
    })

    // 仓库设置（非危险项；分组开关决定是否下发该组）
    val s0 = base.settings
    val descInput = input(
        p, "描述（留空 = 不改）", initial = s0.description ?: "", minLines = 2,
    )
    val homepageInput = input(
        p, "主页 URL（留空 = 不改）", initial = s0.homepage ?: "", mono = true,
    )
    val topicsInput = input(
        p, "Topics 逗号分隔（留空 = 不改）",
        initial = s0.topics?.joinToString(", ") ?: "",
    )
    val featuresOn = listOf(
        s0.hasIssues, s0.hasProjects, s0.hasWiki, s0.hasDiscussions,
        s0.isTemplate, s0.webCommitSignoffRequired,
    ).any { it != null }
    val (featRow, featSwitch) = switchRow(p, "下发功能开关", "Issues/Projects/Wiki 等整组应用", featuresOn)
    val (issuesRow, issuesSw) = switchRow(p, "Issues", null, s0.hasIssues ?: true)
    val (projectsRow, projectsSw) = switchRow(p, "Projects", null, s0.hasProjects ?: true)
    val (wikiRow, wikiSw) = switchRow(p, "Wiki", null, s0.hasWiki ?: true)
    val (discRow, discSw) = switchRow(p, "Discussions", null, s0.hasDiscussions ?: false)
    val (tplRow, tplSw) = switchRow(p, "模板仓库", null, s0.isTemplate ?: false)
    val (signoffRow, signoffSw) = switchRow(
        p, "Web 提交要求签名确认", null, s0.webCommitSignoffRequired ?: false,
    )
    val mergeOn = listOf(
        s0.allowSquashMerge, s0.allowMergeCommit, s0.allowRebaseMerge,
        s0.allowAutoMerge, s0.deleteBranchOnMerge,
    ).any { it != null }
    val (mergeRow, mergeSwitch) = switchRow(p, "下发合并选项", "合并方式整组应用", mergeOn)
    val (squashRow, squashSw) = switchRow(p, "允许 Squash 合并", null, s0.allowSquashMerge ?: true)
    val (mergeCommitRow, mergeCommitSw) = switchRow(p, "允许 Merge commit", null, s0.allowMergeCommit ?: true)
    val (rebaseRow, rebaseSw) = switchRow(p, "允许 Rebase 合并", null, s0.allowRebaseMerge ?: true)
    val (autoMergeRow, autoMergeSw) = switchRow(p, "允许 Auto-merge", null, s0.allowAutoMerge ?: false)
    val (delBranchRow, delBranchSw) = switchRow(
        p, "合并后删除分支", null, s0.deleteBranchOnMerge ?: false,
    )
    col.addView(groupLabel(p, "仓库设置（非危险项）", R.drawable.ic_repo))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "描述")); addView(descInput)
        addView(fieldLabel(p, "主页")); addView(homepageInput)
        addView(fieldLabel(p, "Topics")); addView(topicsInput)
    })
    col.addView(groupedSection(
        p, "功能开关", R.drawable.ic_check,
        listOf(featRow, issuesRow, projectsRow, wikiRow, discRow, tplRow, signoffRow),
    ))
    col.addView(groupedSection(
        p, "合并选项", R.drawable.ic_code,
        listOf(mergeRow, squashRow, mergeCommitRow, rebaseRow, autoMergeRow, delBranchRow),
    ))
    col.addView(banner(
        p,
        "可见性、归档、转移、删除、改名、默认分支属危险项，不进模板，仍在各仓库设置页单独操作。",
        BannerKind.WARNING,
    ))

    // Secrets / Variables 清单
    val secretsInput = input(
        p, "每行一个 Secret 名字，如 API_TOKEN",
        initial = base.secrets.joinToString("\n") { it.name },
        mono = true, minLines = 3,
    )
    val variablesInput = input(
        p, "每行一个 NAME=value，如 CHANNEL=stable",
        initial = base.variables.joinToString("\n") { "${it.name}=${it.value}" },
        mono = true, minLines = 3,
    )
    col.addView(groupLabel(p, "Secrets / Variables 清单", R.drawable.ic_key))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "Secrets（只存名字，值下发时现填）")); addView(secretsInput)
        addView(fieldLabel(p, "Variables（NAME=value，非保密）")); addView(variablesInput)
    })

    val status = textView("", 14f, p.textDim)
    val saveBtn = primaryButton(if (existing == null) "保存模板" else "保存修改") {}
    col.addView(saveBtn)
    col.addView(status)

    saveBtn.setOnClickListener {
        val topics = topicsInput.text.toString().split(',')
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val settings = RepoSettingsTemplate(
            description = descInput.text.toString().trim().takeIf { it.isNotEmpty() },
            homepage = homepageInput.text.toString().trim().takeIf { it.isNotEmpty() },
            topics = topics.takeIf { it.isNotEmpty() },
            hasIssues = if (featSwitch.isChecked) issuesSw.isChecked else null,
            hasProjects = if (featSwitch.isChecked) projectsSw.isChecked else null,
            hasWiki = if (featSwitch.isChecked) wikiSw.isChecked else null,
            hasDiscussions = if (featSwitch.isChecked) discSw.isChecked else null,
            isTemplate = if (featSwitch.isChecked) tplSw.isChecked else null,
            webCommitSignoffRequired = if (featSwitch.isChecked) signoffSw.isChecked else null,
            allowSquashMerge = if (mergeSwitch.isChecked) squashSw.isChecked else null,
            allowMergeCommit = if (mergeSwitch.isChecked) mergeCommitSw.isChecked else null,
            allowRebaseMerge = if (mergeSwitch.isChecked) rebaseSw.isChecked else null,
            allowAutoMerge = if (mergeSwitch.isChecked) autoMergeSw.isChecked else null,
            deleteBranchOnMerge = if (mergeSwitch.isChecked) delBranchSw.isChecked else null,
        )
        val secrets = secretsInput.text.toString().lines()
            .map { it.trim() }.filter { it.isNotEmpty() }
            .map { TemplateSecret(it) }
        val variables = mutableListOf<TemplateVariable>()
        for (line in variablesInput.text.toString().lines()) {
            val t = line.trim()
            if (t.isEmpty()) continue
            val eq = t.indexOf('=')
            if (eq <= 0) {
                status.text = "Variables 格式不对：「$t」，应为每行 NAME=value"
                return@setOnClickListener
            }
            variables += TemplateVariable(t.substring(0, eq).trim(), t.substring(eq + 1))
        }
        val template = base.copy(
            name = nameInput.text.toString().trim(),
            updatedAtMs = System.currentTimeMillis(),
            signingProfileId = selectedProfile?.id,
            signingLabel = selectedProfile?.label,
            workflow = if (wfSwitch.isChecked) WorkflowForm(
                targetRepo = "",
                branch = branchInput.text.toString().trim(),
                jdkVersion = jdkInput.text.toString().trim(),
                gradleVersion = gradleInput.text.toString().trim(),
                buildCommand = cmdInput.text.toString().trim(),
                moduleDir = moduleInput.text.toString().trim().trim('/'),
                apkDir = apkDirInput.text.toString().trim().trim('/'),
                publishRelease = publishSwitch.isChecked,
                releaseName = releaseNameInput.text.toString().trim(),
            ) else null,
            settings = settings,
            secrets = secrets,
            variables = variables,
        )
        val errors = OpsTemplates.validate(template)
        if (errors.isNotEmpty()) {
            status.text = "校验未通过：\n" + errors.joinToString("\n")
            return@setOnClickListener
        }
        saveBtn.isEnabled = false
        Thread {
            try {
                store.save(template)
                runOnUiThread {
                    status.text = "已保存模板「${template.name}」，返回上一页即可下发。"
                    saveBtn.isEnabled = true
                }
            } catch (e: Exception) {
                runOnUiThread {
                    status.text = "保存失败：${e.message}"
                    saveBtn.isEnabled = true
                }
            }
        }.start()
    }
    return scroll
}

// ---------- 下发执行 ----------

/**
 * 单项下发执行器（后台线程调用，抛异常即该项失败）。
 * [secretValues] 为下发时现填的值，调用方负责用后清零。
 */
private fun MainActivity.executeDeployItem(
    template: OpsTemplate,
    profile: SigningProfile?,
    secretValues: Map<String, CharArray>,
    item: DeployItem,
) {
    val owner = item.repo.substringBefore('/')
    val name = item.repo.substringAfter('/')
    when (item.kind) {
        DeployKind.SIGNING -> {
            val p0 = profile ?: throw IllegalStateException(
                "模板绑定的签名档案不存在（可能已删除），请编辑模板重新选择"
            )
            val values: List<Pair<String, CharArray>> = listOf(
                "KEYSTORE_BASE64" to Base64.getEncoder()
                    .encodeToString(p0.keystoreBytes).toCharArray(),
                "KEYSTORE_SHA256" to MessageDigest.getInstance("SHA-256")
                    .digest(p0.keystoreBytes)
                    .joinToString("") { "%02x".format(it) }.toCharArray(),
                "KEYSTORE_PASSWORD" to p0.storePassword.toCharArray(),
                "KEY_ALIAS" to p0.alias.toCharArray(),
                "KEY_PASSWORD" to p0.keyPassword.toCharArray(),
            )
            try {
                for ((secretName, value) in values) {
                    api.putSecret(owner, name, secretName, value)
                }
            } finally {
                values.forEach { it.second.fill('\u0000') }
            }
        }
        DeployKind.WORKFLOW -> {
            val wf = template.workflow ?: throw IllegalStateException("模板未含工作流")
            val form = wf.copy(targetRepo = item.repo)
            val errors = WorkflowGen.validateForm(form)
            if (errors.isNotEmpty()) throw IllegalStateException(errors.joinToString("；"))
            val yaml = WorkflowGen.generate(form)
            val yamlErrors = WorkflowGen.validateYaml(yaml)
            if (yamlErrors.isNotEmpty()) throw IllegalStateException(yamlErrors.joinToString("；"))
            val sha = api.fileSha(owner, name, ".github/workflows/build.yml", form.branch)
            api.createOrUpdateFile(
                owner, name, ".github/workflows/build.yml",
                yaml.toByteArray(Charsets.UTF_8),
                if (sha == null) "ci: 添加打包工作流（运维模板下发）"
                else "ci: 更新打包工作流（运维模板下发）",
                form.branch, sha,
            )
        }
        DeployKind.SETTINGS -> {
            val fields = template.settings.patchFields()
            if (fields.map.isNotEmpty()) api.updateRepoSettings(owner, name, fields)
            template.settings.topics?.let { api.replaceTopics(owner, name, it) }
        }
        DeployKind.SECRET -> {
            val value = secretValues[item.entryName]
                ?: throw IllegalStateException("未填写 ${item.entryName} 的值")
            if (value.isEmpty()) throw IllegalStateException("${item.entryName} 的值为空")
            api.putSecret(owner, name, item.entryName, value)
        }
        DeployKind.VARIABLE -> {
            val v = template.variables.firstOrNull { it.name == item.entryName }
                ?: throw IllegalStateException("模板中无 Variable ${item.entryName}")
            try {
                api.updateVariable(owner, name, v.name, v.value)
            } catch (e: ApiException) {
                if (e.status == 404) api.createVariable(owner, name, v.name, v.value) else throw e
            }
        }
    }
}

/** 触发仓库 build.yml 工作流（新仓向导可选步，后台线程调用）。 */
private fun MainActivity.triggerBuildWorkflow(repoFullName: String, branch: String) {
    val owner = repoFullName.substringBefore('/')
    val name = repoFullName.substringAfter('/')
    val wf = api.workflows(owner, name)
        .firstOrNull { it.path == ".github/workflows/build.yml" }
        ?: throw IllegalStateException("未找到 build.yml 工作流（保存后 GitHub 可能尚未索引，稍后到 Actions 手动触发）")
    api.dispatchWorkflow(owner, name, wf.id, branch, emptyMap())
}

/**
 * 跑一轮下发（后台线程）：逐项回执回调到主线程渲染；
 * 结束后回调全部回执（供失败重试）。Secret 现填值用后清零。
 */
private fun MainActivity.runDeploy(
    template: OpsTemplate,
    items: List<DeployItem>,
    secretInputs: Map<String, EditText>,
    receiptsHolder: LinearLayout,
    status: TextView,
    onDone: (List<DeployReceipt>) -> Unit,
) {
    // 现填值只在内存组装为 CharArray，本轮结束清零
    val secretValues: Map<String, CharArray> = secretInputs.mapValues { (_, input) ->
        CharArray(input.text.length).also { input.text.getChars(0, it.size, it, 0) }
    }
    Thread {
        val profile = template.signingProfileId?.let { id ->
            SigningProfileStore(this).list().firstOrNull { it.id == id }
        }
        try {
            val receipts = DeployPlanner.run(
                items,
                executor = { item -> executeDeployItem(template, profile, secretValues, item) },
                onReceipt = { r ->
                    runOnUiThread {
                        receiptsHolder.addView(textView(
                            (if (r.ok) "成功  " else "失败  ") +
                                "${r.item.repo} · ${r.item.label}" +
                                (if (r.ok) "" else "：${r.error}"),
                            14f, if (r.ok) p.success else p.danger, mono = true,
                        ))
                    }
                },
            )
            val okCount = receipts.count { it.ok }
            runOnUiThread {
                status.text = "完成：$okCount / ${receipts.size} 项成功。" +
                    if (okCount == receipts.size) "全部下发到位。"
                    else "失败项见回执，可点「重试失败项」（Secret 值仍在本页输入框，未保存）。"
                onDone(receipts)
            }
        } finally {
            secretValues.values.forEach { it.fill('\u0000') }
        }
    }.start()
}

/** Secret 现填输入区（下发/向导共用），返回名字→输入框。 */
private fun MainActivity.secretPromptInputs(
    template: OpsTemplate,
    holder: LinearLayout,
): Map<String, EditText> {
    val inputs = linkedMapOf<String, EditText>()
    if (template.secrets.isEmpty()) return inputs
    holder.addView(groupLabel(p, "填写 Secret 值（现填，不保存）", R.drawable.ic_key))
    val cardView = card(p)
    for (s in template.secrets) {
        val input = input(p, "${s.name} 的值", password = true, mono = true)
        inputs[s.name] = input
        cardView.addView(fieldLabel(p, s.name))
        cardView.addView(input)
    }
    cardView.addView(textView(
        "值经 sealed box 加密直达各仓库 Secrets，GitHub 端不可读回；离开本页即消失。",
        13f, p.textDim,
    ))
    holder.addView(cardView)
    return inputs
}

// ---------- 多仓下发 ----------

fun MainActivity.opsDeployView(template: OpsTemplate): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)

    col.addView(pageHeader(
        p, "下发模板", "「${template.name}」 · ${template.summary()}",
    ))
    col.addView(heroCard(p).apply {
        addView(textView("逐仓依次下发", 15f, p.text, bold = true))
        addView(textView(
            "签名 → 工作流 → 仓库设置 → Secrets → Variables。" +
                "工作流保存将覆盖各仓库现有 build.yml 并触发构建；同名 Secrets/Variables 被覆盖。",
            14f, p.textDim,
        ))
    })

    val status = textView("", 14f, p.textDim)
    val receipts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupLabel(p, "选择目标仓库（可多选）", R.drawable.ic_repo))
    col.addView(holder)
    async(holder) {
        // async 重执行 work：先清旧勾选框（原有防护，保留）
        boxes.clear()
        val repos = mutableListOf<com.prism.githubclient.api.Repo>()
        var page = 1
        while (page <= 4) {
            val result = api.myRepos(page)
            repos.addAll(result.items)
            if (result.nextUrl == null || result.items.isEmpty()) break
            page++
        }
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) inner.addView(emptyState(p, "暂无仓库，可在下方手动填写。"))
        val rows = mutableListOf<View>()
        for (repo in repos) {
            val box = CheckBox(this).apply {
                text = repo.fullName + if (repo.private) "（私有）" else ""
                setTextColor(p.text)
                textSize = 15f * ThemeRuntime.settings.textScale
                setPadding(dp(16), dp(8), dp(16), dp(8))
                tag = Palette.PAD_CARD_H
            }
            boxes.add(repo.fullName to box)
            rows.add(box)
        }
        if (rows.isNotEmpty()) {
            inner.addView(groupedSection(p, "我的仓库（${rows.size}）", R.drawable.ic_repo, rows))
        }
        inner
    }

    val manualInput = input(p, "手动补充：每行一个 owner/repo", mono = true, minLines = 3)
    col.addView(groupLabel(p, "手动补充仓库", R.drawable.ic_text))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "手动补充仓库（每行一个 owner/repo）"))
        addView(manualInput)
    })

    val secretHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(secretHolder)
    val secretInputs = secretPromptInputs(template, secretHolder)
    col.addView(spacer(10))

    val deployBtn = primaryButton("一键下发到所选仓库") {}
    val retryBtn = ghostButton("重试失败项") {}.apply { isEnabled = false }
    col.addView(deployBtn)
    col.addView(retryBtn)
    col.addView(status)
    col.addView(receipts)

    var lastReceipts: List<DeployReceipt> = emptyList()

    fun startRun(items: List<DeployItem>) {
        deployBtn.isEnabled = false
        retryBtn.isEnabled = false
        status.text = "正在下发 ${items.size} 项…"
        runDeploy(template, items, secretInputs, receipts, status) { done ->
            lastReceipts = done
            deployBtn.isEnabled = true
            retryBtn.isEnabled = done.any { !it.ok }
        }
    }

    deployBtn.setOnClickListener {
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
        val items = DeployPlanner.plan(template, targets.toList())
        if (items.isEmpty()) {
            status.text = "模板为空，没有可下发项"
            return@setOnClickListener
        }
        confirm(
            "一键下发",
            "把模板「${template.name}」下发到 ${targets.size} 个仓库（共 ${items.size} 项）：\n" +
                targets.joinToString("\n") +
                "\n\n工作流将覆盖各仓库现有 build.yml 并触发构建，同名 Secrets/Variables 被覆盖。确认下发？",
            confirmLabel = "下发",
        ) {
            receipts.removeAllViews()
            startRun(items)
        }
    }

    retryBtn.setOnClickListener {
        val failed = DeployPlanner.failedItems(lastReceipts)
        if (failed.isEmpty()) return@setOnClickListener
        receipts.addView(textView("—— 重试失败项（${failed.size}）——", 14f, p.textDim))
        startRun(failed)
    }
    return scroll
}

// ---------- 新仓向导 ----------

fun MainActivity.opsWizardView(): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val store = OpsTemplateStore(this)

    col.addView(pageHeader(
        p, "新仓向导",
        "建仓 → 套模板下发（签名/工作流/设置/Secrets/Variables）→ 可选触发首次构建，一条龙完成。" +
            "工作流保存本身也会触发一轮构建。",
    ))

    val nameInput = input(p, "仓库名，如 my-project", mono = true)
    val descInput = input(p, "描述（可空）", minLines = 2)
    val (privateRow, privateSw) = switchRow(p, "私有仓库", "关闭即公开，任何人可见", true)
    val (triggerRow, triggerSw) = switchRow(
        p, "下发后触发首次构建", "手动触发 build.yml（工作流保存已触发一轮时可关）", false,
    )
    col.addView(groupLabel(p, "新仓库", R.drawable.ic_repo))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "名称")); addView(nameInput)
        addView(fieldLabel(p, "描述")); addView(descInput)
    })
    col.addView(groupedSection(
        p, "建仓选项", R.drawable.ic_check, listOf(privateRow, triggerRow),
    ))

    col.addView(groupLabel(p, "选择模板（可不选，只建仓）", R.drawable.ic_code))
    val templateHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(templateHolder)
    val secretHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(secretHolder)

    var selected: OpsTemplate? = null
    var secretInputs: Map<String, EditText> = emptyMap()
    val templateBoxes = mutableListOf<Pair<OpsTemplate?, CheckBox>>()
    Thread {
        val templates = store.list()
        runOnUiThread {
            templateHolder.removeAllViews()
            templateBoxes.clear()
            val choiceRows = mutableListOf<View>()
            fun addChoice(t: OpsTemplate?, label: String, checked: Boolean) {
                val box = CheckBox(this).apply {
                    text = label
                    setTextColor(p.text)
                    textSize = 15f * ThemeRuntime.settings.textScale
                    isChecked = checked
                    setPadding(dp(16), dp(8), dp(16), dp(8))
                    tag = Palette.PAD_CARD_H
                }
                if (checked) {
                    selected = t
                    secretHolder.removeAllViews()
                    secretInputs = t?.let { secretPromptInputs(it, secretHolder) } ?: emptyMap()
                }
                box.setOnCheckedChangeListener { _, isChecked ->
                    if (isChecked) {
                        selected = t
                        for ((_, other) in templateBoxes) if (other !== box) other.isChecked = false
                        secretHolder.removeAllViews()
                        secretInputs = t?.let { secretPromptInputs(it, secretHolder) } ?: emptyMap()
                    } else if (selected === t) {
                        box.isChecked = true
                    }
                }
                templateBoxes.add(t to box)
                choiceRows.add(box)
            }
            addChoice(null, "不套模板，只建仓", templates.isEmpty())
            for (t in templates) {
                addChoice(t, "${t.name}（${t.summary()}）", false)
            }
            if (templates.isEmpty()) {
                choiceRows.add(keyValueRow(
                    p, "模板", "暂无，先回运维台新建一套再来走新仓向导",
                ))
            }
            templateHolder.addView(groupedSection(
                p, "运维模板", R.drawable.ic_code, choiceRows,
            ))
        }
    }.start()

    val status = textView("", 14f, p.textDim)
    val receipts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val startBtn = primaryButton("建仓并下发") {}
    col.addView(spacer(10))
    col.addView(startBtn)
    col.addView(status)
    col.addView(receipts)

    startBtn.setOnClickListener {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty() || name.any { it == '/' || it.isWhitespace() }) {
            status.text = "仓库名不能为空，且不能含空格或斜杠"
            return@setOnClickListener
        }
        val template = selected
        confirm(
            "新仓向导",
            "创建${if (privateSw.isChecked) "私有" else "公开"}仓库「$name」" +
                (template?.let { "，并套模板「${it.name}」下发（${it.summary()}）" } ?: "（不套模板）") +
                (if (triggerSw.isChecked && template?.workflow != null) "，下发后触发首次构建" else "") +
                "。确认？",
            confirmLabel = "开始",
        ) {
            startBtn.isEnabled = false
            receipts.removeAllViews()
            status.text = "正在建仓…"
            Thread {
                try {
                    val repo = api.createRepo(
                        name = name,
                        description = descInput.text.toString().trim().takeIf { it.isNotEmpty() },
                        private = privateSw.isChecked,
                        autoInit = true,
                        gitignoreTemplate = null,
                        licenseTemplate = null,
                    )
                    runOnUiThread {
                        receipts.addView(textView(
                            "成功  已创建 ${repo.fullName}", 14f, p.success, mono = true,
                        ))
                    }
                    if (template == null) {
                        runOnUiThread {
                            status.text = "仓库 ${repo.fullName} 已创建。"
                            startBtn.isEnabled = true
                        }
                        return@Thread
                    }
                    val items = DeployPlanner.plan(template, listOf(repo.fullName))
                    runOnUiThread {
                        status.text = "已建仓，正在套模板下发 ${items.size} 项…"
                        runDeploy(template, items, secretInputs, receipts, status) { done ->
                            val allOk = done.all { it.ok }
                            if (triggerSw.isChecked && template.workflow != null) {
                                Thread {
                                    try {
                                        triggerBuildWorkflow(
                                            repo.fullName,
                                            template.workflow.branch,
                                        )
                                        runOnUiThread {
                                            receipts.addView(textView(
                                                "成功  ${repo.fullName} · 已触发首次构建",
                                                14f, p.success, mono = true,
                                            ))
                                            status.text = "新仓 ${repo.fullName} 就绪，首次构建已触发。"
                                        }
                                    } catch (e: Exception) {
                                        runOnUiThread {
                                            receipts.addView(textView(
                                                "失败  触发首次构建：${e.message}",
                                                14f, p.danger, mono = true,
                                            ))
                                            status.text = "下发完成，但触发构建失败，见回执。"
                                        }
                                    } finally {
                                        runOnUiThread { startBtn.isEnabled = true }
                                    }
                                }.start()
                            } else {
                                status.text = if (allOk) {
                                    "新仓 ${repo.fullName} 就绪，模板全部下发到位。"
                                } else {
                                    "新仓 ${repo.fullName} 已建，模板下发有失败项，见回执；" +
                                        "可在运维台对该仓库重新下发。"
                                }
                                startBtn.isEnabled = true
                            }
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        receipts.addView(textView(
                            "失败  建仓：${e.message}", 14f, p.danger, mono = true,
                        ))
                        status.text = "建仓失败，见回执。"
                        startBtn.isEnabled = true
                    }
                }
            }.start()
        }
    }
    return scroll
}
