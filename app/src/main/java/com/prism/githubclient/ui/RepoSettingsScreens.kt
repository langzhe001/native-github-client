package com.prism.githubclient.ui

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.RepoSettings
import com.prism.githubclient.api.createRepo
import com.prism.githubclient.api.deleteRepo
import com.prism.githubclient.api.listBranches
import com.prism.githubclient.api.repoSettings
import com.prism.githubclient.api.replaceTopics
import com.prism.githubclient.api.transferRepo
import com.prism.githubclient.api.updateRepoSettings
import com.prism.githubclient.api.UploadFile
import com.prism.githubclient.api.atomicCommit
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.ProjectTemplates

/**
 * 仓库设置屏 + 新建仓库屏（1b 第一批）。
 *
 * 安全分工：普通「保存」只提交普通字段，绝不带 private/archived/visibility；
 * topics 单独走 replaceTopics；改可见性/归档/转移/删除全部在危险区，
 * 各自单独请求并经 confirm / confirmTyped 把关。
 */

fun MainActivity.repoSettingsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val settings = api.repoSettings(repo.owner, repo.name)
        buildSettingsForm(repo, settings)
    }
    return scroll
}

private fun MainActivity.buildSettingsForm(repo: Repo, initial: RepoSettings): View {
    // current 随保存/危险操作成功而更新，危险区确认文本与按钮文案以它为准
    // （改名后 expected 必须是新名）。
    var current = initial
    fun expected() = "${repo.owner}/${current.name}"

    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView(
        "${repo.owner}/${initial.name} · ${if (initial.private) "私有" else "公开"}" +
            (if (initial.archived) " · 已归档" else ""),
        14f, p.textDim,
    ))

    // ---- 基本 ----
    col.addView(sectionTitle(p, "基本"))
    val basic = card(p)
    val nameInput = input(p, "仓库名", initial.name, mono = true)
    val descInput = input(p, "描述（可空）", initial.description ?: "", minLines = 2)
    val homepageInput = input(p, "主页 URL（可空）", initial.homepage ?: "", mono = true)
    val topicsInput = input(p, "topics，逗号分隔，如 kotlin, android", initial.topics.joinToString(", "))
    basic.addView(fieldLabel(p, "名称"))
    basic.addView(nameInput)
    basic.addView(fieldLabel(p, "描述"))
    basic.addView(descInput)
    basic.addView(fieldLabel(p, "主页"))
    basic.addView(homepageInput)
    basic.addView(fieldLabel(p, "Topics"))
    basic.addView(topicsInput)
    col.addView(basic)

    // ---- 功能开关 ----
    col.addView(sectionTitle(p, "功能"))
    val features = card(p)
    val (issuesRow, issuesSw) = switchRow(p, "Issues", null, initial.hasIssues)
    val (projectsRow, projectsSw) = switchRow(p, "Projects", null, initial.hasProjects)
    val (wikiRow, wikiSw) = switchRow(p, "Wiki", null, initial.hasWiki)
    val (discussionsRow, discussionsSw) = switchRow(p, "Discussions", null, initial.hasDiscussions)
    val (templateRow, templateSw) = switchRow(
        p, "模板仓库", "他人可由此仓库生成新仓库", initial.isTemplate,
    )
    val (signoffRow, signoffSw) = switchRow(
        p, "Web 提交要求签名确认", "web_commit_signoff_required", initial.webCommitSignoffRequired,
    )
    listOf(issuesRow, projectsRow, wikiRow, discussionsRow, templateRow, signoffRow)
        .forEach { features.addView(it) }
    col.addView(features)

    // ---- 合并选项 ----
    col.addView(sectionTitle(p, "合并选项"))
    val merge = card(p)
    val (squashRow, squashSw) = switchRow(p, "允许 Squash 合并", null, initial.allowSquashMerge)
    val (mergeCommitRow, mergeCommitSw) = switchRow(p, "允许 Merge commit", null, initial.allowMergeCommit)
    val (rebaseRow, rebaseSw) = switchRow(p, "允许 Rebase 合并", null, initial.allowRebaseMerge)
    val (autoMergeRow, autoMergeSw) = switchRow(
        p, "允许 Auto-merge", "检查通过后自动合并 PR", initial.allowAutoMerge,
    )
    val (deleteBranchRow, deleteBranchSw) = switchRow(
        p, "合并后删除分支", "PR 合并后自动删源分支", initial.deleteBranchOnMerge,
    )
    listOf(squashRow, mergeCommitRow, rebaseRow, autoMergeRow, deleteBranchRow)
        .forEach { merge.addView(it) }
    col.addView(merge)

    // ---- 默认分支 ----
    col.addView(sectionTitle(p, "默认分支"))
    val branchCard = card(p)
    val branchInput = input(p, "默认分支名", initial.defaultBranch, mono = true)
    val branchHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    branchCard.addView(branchInput)
    branchCard.addView(spacer(8))
    branchCard.addView(ghostButton("列出分支") {
        branchHolder.removeAllViews()
        async(branchHolder) {
            val branches = api.listBranches(repo.owner, current.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (branches.isEmpty()) {
                inner.addView(textView("暂无分支（空仓库？）", 14f, p.textDim))
            }
            for (branch in branches) {
                inner.addView(ghostButton(branch) { branchInput.setText(branch) })
            }
            inner
        }
    })
    branchCard.addView(branchHolder)
    col.addView(branchCard)

    // ---- 保存（普通字段）----
    val status = textView("", 14f, p.textDim)
    col.addView(primaryButton("保存设置") {
        val newName = nameInput.text.toString().trim()
        if (newName.isEmpty() || newName.any { it == '/' || it.isWhitespace() }) {
            status.text = "仓库名不能为空，且不能含空格或斜杠"
            return@primaryButton
        }
        val topics = topicsInput.text.toString()
            .split(',')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
        val description = descInput.text.toString().trim()
        val homepage = homepageInput.text.toString().trim()
        val defaultBranch = branchInput.text.toString().trim()
        runBg(status, "保存中…", work = {
            // 手动构造 Obj：描述/主页清空时显式传 null（objOf 会跳过 null，清不掉旧值）。
            // 只含普通字段，绝不带 private/archived/visibility。
            val fields = linkedMapOf<String, Json>(
                "name" to Json.Str(newName),
                "description" to if (description.isEmpty()) Json.Null else Json.Str(description),
                "homepage" to if (homepage.isEmpty()) Json.Null else Json.Str(homepage),
                "has_issues" to Json.Bool(issuesSw.isChecked),
                "has_projects" to Json.Bool(projectsSw.isChecked),
                "has_wiki" to Json.Bool(wikiSw.isChecked),
                "has_discussions" to Json.Bool(discussionsSw.isChecked),
                "allow_squash_merge" to Json.Bool(squashSw.isChecked),
                "allow_merge_commit" to Json.Bool(mergeCommitSw.isChecked),
                "allow_rebase_merge" to Json.Bool(rebaseSw.isChecked),
                "allow_auto_merge" to Json.Bool(autoMergeSw.isChecked),
                "delete_branch_on_merge" to Json.Bool(deleteBranchSw.isChecked),
                "is_template" to Json.Bool(templateSw.isChecked),
                "web_commit_signoff_required" to Json.Bool(signoffSw.isChecked),
            )
            if (defaultBranch.isNotEmpty()) fields["default_branch"] = Json.Str(defaultBranch)
            val updated = api.updateRepoSettings(repo.owner, current.name, Json.Obj(fields))
            current = updated
            var topicsMsg = ""
            if (topics != updated.topics) {
                // 改名后 topics 必须打新名；topics 单独一个请求，不进普通 PATCH。
                api.replaceTopics(repo.owner, updated.name, topics)
                current = updated.copy(topics = topics)
                topicsMsg = "，topics 已更新"
            }
            "已保存$topicsMsg（${repo.owner}/${updated.name}）"
        })
    })
    col.addView(status)

    // ---- 危险区 ----
    col.addView(textView("危险区", 17f, p.danger, bold = true).apply {
        setPadding(0, dp(14), 0, dp(8))
    })
    val danger = card(p)
    val dangerStatus = textView("", 14f, p.textDim)

    var visibilityBtn: Button? = null
    fun visibilityLabel() = if (current.private) "改为公开仓库" else "改为私有仓库"
    visibilityBtn = ghostButton(visibilityLabel()) {
        val toPrivate = !current.private
        confirmTyped(
            title = if (toPrivate) "改为私有仓库" else "改为公开仓库",
            message = if (toPrivate) {
                "改为私有后，非协作者将无法访问本仓库；已有的公开 fork 不受影响，" +
                    "GitHub Pages 等公开面可能随之失效。此操作可再改回公开。"
            } else {
                "改为公开后，任何人都能看到本仓库的全部代码与提交历史，包括历史中" +
                    "曾经提交过的敏感内容。此操作可再改回私有，但已被他人克隆/缓存的内容无法收回。"
            },
            expected = expected(),
            confirmLabel = if (toPrivate) "改为私有" else "改为公开",
        ) {
            runBg(dangerStatus, "修改可见性中…", work = {
                current = api.updateRepoSettings(
                    repo.owner, current.name, Json.objOf("private" to toPrivate),
                )
                if (current.private) "已改为私有仓库" else "已改为公开仓库"
            }, after = { visibilityBtn?.text = visibilityLabel() })
        }
    }
    danger.addView(visibilityBtn)

    var archiveBtn: Button? = null
    fun archiveLabel() = if (current.archived) "取消归档" else "归档仓库"
    archiveBtn = ghostButton(archiveLabel()) {
        val toArchived = !current.archived
        confirm(
            title = if (toArchived) "归档仓库" else "取消归档",
            message = if (toArchived) {
                "归档后仓库变为只读：不能推送、不能新建 Issue/PR，协作者也不能写入。" +
                    "归档可随时取消，数据不删除。"
            } else {
                "取消归档后仓库恢复可写，协作者可重新推送与新建 Issue/PR。"
            },
            confirmLabel = if (toArchived) "归档" else "取消归档",
        ) {
            runBg(dangerStatus, if (toArchived) "归档中…" else "取消归档中…", work = {
                current = api.updateRepoSettings(
                    repo.owner, current.name, Json.objOf("archived" to toArchived),
                )
                if (current.archived) "已归档（只读）" else "已取消归档"
            }, after = { archiveBtn?.text = archiveLabel() })
        }
    }
    danger.addView(archiveBtn)

    val newOwnerInput = input(p, "新 owner（用户名或组织名）", "", mono = true)
    val newNameInput = input(p, "新仓库名（可空，保持原名）", "", mono = true)
    danger.addView(fieldLabel(p, "转移仓库"))
    danger.addView(newOwnerInput)
    danger.addView(spacer(8))
    danger.addView(newNameInput)
    danger.addView(spacer(8))
    danger.addView(ghostButton("转移仓库") {
        val newOwner = newOwnerInput.text.toString().trim()
        val newName = newNameInput.text.toString().trim()
        if (newOwner.isEmpty()) {
            dangerStatus.text = "请先填写新 owner"
            return@ghostButton
        }
        confirmTyped(
            title = "转移仓库",
            message = "将 ${expected()} 转移给 $newOwner" +
                (if (newName.isNotEmpty()) " 并改名为 $newName" else "") +
                "。转移后你将失去对本仓库的控制权（除非对方再转回），" +
                "原地址会重定向到新地址，协作者与权限可能被重置。此操作不能由你单方面撤销。",
            expected = expected(),
            confirmLabel = "转移",
        ) {
            runBg(dangerStatus, "转移中…", work = {
                api.transferRepo(
                    repo.owner, current.name, newOwner,
                    newName.takeIf { it.isNotEmpty() },
                )
                "已转移给 $newOwner"
            }, after = {
                toast("仓库已转移给 $newOwner")
                // 仓库已不在原 owner 名下，连退两层回根（设置屏 + 详情屏）。
                onBackPressed()
                onBackPressed()
            })
        }
    })

    danger.addView(spacer(8))
    danger.addView(dangerButton(p, "删除仓库") {
        confirmTyped(
            title = "删除仓库",
            message = "将永久删除 ${expected()}，包括全部代码、提交历史、Issue、PR、" +
                "Release 与协作者权限。此操作不可逆，删除后无法恢复（同名仓库可重建，但数据不回来）。",
            expected = expected(),
            confirmLabel = "永久删除",
        ) {
            runBg(dangerStatus, "删除中…", work = {
                api.deleteRepo(repo.owner, current.name)
                "已删除"
            }, after = {
                toast("仓库 ${expected()} 已删除")
                // 连退两层回根（设置屏 + 详情屏），详情屏指向的仓库已不存在。
                onBackPressed()
                onBackPressed()
            })
        }
    })
    danger.addView(dangerStatus)
    col.addView(danger)

    return col
}

/**
 * 新建仓库屏。创建成功后 push 到新仓库详情（不回退），
 * 从详情返回会回到本表单，可继续建下一个。
 */
fun MainActivity.createRepoView(): View {
    val (scroll, col) = scrollColumn(p)
    val cardView = card(p)

    val nameInput = input(p, "仓库名，如 my-project", "", mono = true)
    val descInput = input(p, "描述（可空）", "", minLines = 2)
    val gitignoreInput = input(p, "gitignore 模板名（可空，如 Kotlin）", "", mono = true)
    val licenseInput = input(p, "license 模板名（可空，如 mit）", "", mono = true)
    val (privateRow, privateSw) = switchRow(p, "私有仓库", "关闭即公开，任何人可见", true)
    val (autoInitRow, autoInitSw) = switchRow(
        p, "初始化 README", "创建初始提交；填了模板时会自动开启", true,
    )

    var selectedTemplate: ProjectTemplates.Template? = null
    cardView.addView(fieldLabel(p, "语言项目模板（可选，建仓后套模板开编）"))
    val templateRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
    }
    fun templateChip(label: String, selected: Boolean, onClick: () -> Unit): View =
        textView(label, 13.5f, if (selected) p.accent else p.text, bold = selected)
            .apply {
                background = if (selected) rounded(p.accentSoft, Palette.R_PILL)
                    else glass(p, Palette.R_PILL)
                setPadding(dp(13), dp(7), dp(13), dp(7))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(7) }
                isClickable = true
                setOnClickListener { onClick() }
            }
    fun refreshTemplates() {
        templateRow.removeAllViews()
        templateRow.addView(templateChip("无模板", selectedTemplate == null) {
            selectedTemplate = null; refreshTemplates()
        })
        for (t in ProjectTemplates.all) {
            templateRow.addView(templateChip(t.title, selectedTemplate?.id == t.id) {
                selectedTemplate = t; refreshTemplates()
            })
        }
    }
    refreshTemplates()
    cardView.addView(android.widget.HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(templateRow)
    })
    cardView.addView(fieldLabel(p, "名称"))
    cardView.addView(nameInput)
    cardView.addView(fieldLabel(p, "描述"))
    cardView.addView(descInput)
    cardView.addView(privateRow)
    cardView.addView(autoInitRow)
    cardView.addView(fieldLabel(p, "gitignore 模板"))
    cardView.addView(gitignoreInput)
    cardView.addView(fieldLabel(p, "License 模板"))
    cardView.addView(licenseInput)
    col.addView(cardView)

    val status = textView("", 14f, p.textDim)
    col.addView(primaryButton("创建仓库") {
        val name = nameInput.text.toString().trim()
        if (name.isEmpty() || name.any { it == '/' || it.isWhitespace() }) {
            status.text = "仓库名不能为空，且不能含空格或斜杠"
            return@primaryButton
        }
        val description = descInput.text.toString().trim()
        val gitignore = gitignoreInput.text.toString().trim()
        val license = licenseInput.text.toString().trim()
        // 模板文件只随初始提交落仓：填了模板就强制 auto_init，避免模板被静默忽略。
        val autoInit = autoInitSw.isChecked || gitignore.isNotEmpty() || license.isNotEmpty() || selectedTemplate != null
        var created: Repo? = null
        runBg(status, "创建中…", work = {
            val repo = api.createRepo(
                name = name,
                description = description.takeIf { it.isNotEmpty() },
                private = privateSw.isChecked,
                autoInit = autoInit,
                gitignoreTemplate = gitignore.takeIf { it.isNotEmpty() },
                licenseTemplate = license.takeIf { it.isNotEmpty() },
            )
            val template = selectedTemplate
            if (template != null) {
                api.atomicCommit(
                    repo.owner, repo.name, repo.defaultBranch,
                    template.files.map { (path, content) ->
                        UploadFile(path, content.toByteArray(Charsets.UTF_8))
                    },
                    "init: ${template.title} template",
                )
            }
            created = repo
            "已创建 ${repo.fullName}" +
                (template?.let { "（已套 ${it.title} 模板）" } ?: "")
        }, after = {
            created?.let { repo ->
                toast("仓库 ${repo.fullName} 已创建")
                push(repo.fullName) { repoDetailView(repo) }
            }
        })
    })
    col.addView(status)
    return scroll
}
