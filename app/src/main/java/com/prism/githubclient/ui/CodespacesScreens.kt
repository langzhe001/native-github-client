package com.prism.githubclient.ui

import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Codespace
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.createRepoCodespace
import com.prism.githubclient.api.deleteCodespace
import com.prism.githubclient.api.deleteOrgCodespaceSecret
import com.prism.githubclient.api.deleteOrgDependabotSecret
import com.prism.githubclient.api.deleteRepoDependabotSecret
import com.prism.githubclient.api.deleteUserCodespaceSecret
import com.prism.githubclient.api.exportCodespace
import com.prism.githubclient.api.codespace
import com.prism.githubclient.api.codespaceExport
import com.prism.githubclient.api.myCodespaces
import com.prism.githubclient.api.orgCodespaceSecretRepos
import com.prism.githubclient.api.orgCodespaceSecrets
import com.prism.githubclient.api.orgCodespaces
import com.prism.githubclient.api.orgDependabotSecretRepos
import com.prism.githubclient.api.orgDependabotSecrets
import com.prism.githubclient.api.putOrgCodespaceSecret
import com.prism.githubclient.api.putOrgDependabotSecret
import com.prism.githubclient.api.putRepoDependabotSecret
import com.prism.githubclient.api.putUserCodespaceSecret
import com.prism.githubclient.api.repoCodespaceMachines
import com.prism.githubclient.api.repoCodespaces
import com.prism.githubclient.api.repoDependabotSecrets
import com.prism.githubclient.api.setOrgCodespaceSecretRepos
import com.prism.githubclient.api.setOrgDependabotSecretRepos
import com.prism.githubclient.api.startCodespace
import com.prism.githubclient.api.stopCodespace
import com.prism.githubclient.api.userCodespaceSecrets
import com.prism.githubclient.core.FinalTailLogic

/**
 * Codespaces 与 Codespaces/Dependabot Secrets UI（v0.20.0）。
 * 编辑器跳 github.com 官方页；Secret 明文只在密码框与 CharArray 中短暂停留，
 * 保存即清框、请求结束清零；进屏 FLAG_SECURE 禁截屏。
 */

/**
 * 分段选择行（本批新屏共用，签名保持不变）。
 * 实现收敛到地基 segmentedControl（持久安全、自身重建）；
 * selected=-1 表示本行无选中。
 */
internal fun MainActivity.finalSegmentRow(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
): View = segmentedControl(p, labels, selected, onSelect)

/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.csFieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

private fun MainActivity.csStatusRow(status: TextView): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(10))
        addView(status)
    }

private fun MainActivity.csNote(text: String): View =
    textView(text, Palette.T_CAPTION, p.textFaint).apply {
        setPadding(dp(6), dp(2), dp(6), dp(10))
    }

// ---------------------------------------------------------------- Codespaces 枢纽与列表

/** Codespaces 枢纽（我的页入口）。 */
fun MainActivity.codespacesHubView(): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Codespaces", "云端开发环境与密钥"))
    col.addView(groupedSection(p, "实例", R.drawable.ic_play, listOf(
        navRow(p, R.drawable.ic_play, "我的 Codespaces", "列表 / 启停 / 删除 / 导出") {
            push("我的 Codespaces") { myCodespacesView() }
        },
    )))
    col.addView(groupedSection(p, "Secrets", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_key, "我的 Codespaces Secrets", "注入到我的 Codespaces 的密钥") {
            push("Codespaces Secrets") { userCodespaceSecretsView() }
        },
    )))
    col.addView(csNote(
        "仓库级 Codespaces 在仓库页「运维」里创建；组织级在组织页里。" +
            "编辑器本身跳 github.com 官方页打开，本应用不内嵌编辑器、不带 Token 跳转。",
    ))
    return scroll
}

/** 单个实例：分组段（信息行 + 详情/启动/停止导航行），状态决定启停行是否出现。 */
private fun MainActivity.codespaceCard(
    cs: Codespace, status: TextView, reload: () -> Unit,
): View {
    val rows = mutableListOf<View>()
    rows.add(navRow(
        p, R.drawable.ic_play, cs.displayName ?: cs.name,
        listOfNotNull(
            FinalTailLogic.codespaceStateLabel(cs.state),
            cs.repoFullName,
            cs.branch?.let { "分支 $it" },
            cs.machine,
            cs.location,
            cs.lastUsedAt?.let { "最近使用 ${relativeTime(it, withTime = true)}" },
        ).joinToString(" · "),
        trailing = FinalTailLogic.codespaceStateLabel(cs.state),
    ) {
        push(cs.displayName ?: cs.name) { codespaceDetailView(cs.name) }
    })
    if (FinalTailLogic.codespaceCanStart(cs.state)) {
        rows.add(navRow(p, R.drawable.ic_play, "启动", cs.name) {
            runBg(status, "启动中…", {
                api.startCodespace(cs.name)
                "已请求启动 ${cs.name}"
            }) { reload() }
        })
    }
    if (FinalTailLogic.codespaceCanStop(cs.state)) {
        rows.add(navRow(p, R.drawable.ic_circle, "停止", cs.name) {
            confirm("停止 Codespace", "停止 ${cs.name}？未保存的编辑器状态可能丢失。", "停止") {
                runBg(status, "停止中…", {
                    api.stopCodespace(cs.name)
                    "已请求停止 ${cs.name}"
                }) { reload() }
            }
        })
    }
    return groupedSection(p, cs.name, R.drawable.ic_play, rows)
}

fun MainActivity.myCodespacesView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "我的 Codespaces", "需要 codespace 权限；无权限或未开通时服务端会报错并如实显示。"))
    col.addView(csStatusRow(status))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.myCodespaces()
            val inner = LinearLayout(this@myCodespacesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无 Codespaces。到仓库页「运维 → Codespaces」创建。"))
            }
            for (cs in items) inner.addView(codespaceCard(cs, status) { load() })
            inner
        }
    }
    load()
    return scroll
}

fun MainActivity.codespaceDetailView(name: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "Codespace 详情", name))
    col.addView(csStatusRow(status))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val cs = api.codespace(name)
            val inner = LinearLayout(this@codespaceDetailView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(heroCard(p).apply {
                addView(textView(cs.displayName ?: cs.name, Palette.T_TITLE, p.text, bold = true))
                addView(textView(cs.name, Palette.T_CAPTION, p.textFaint, mono = true))
                addView(spacer(Palette.SPACE_S))
                addView(badge(
                    p, FinalTailLogic.codespaceStateLabel(cs.state),
                    p.accentSoft, p.accent,
                ))
            })
            val kvRows = mutableListOf<View>()
            kvRows.add(keyValueRow(p, "状态", FinalTailLogic.codespaceStateLabel(cs.state)))
            cs.repoFullName?.let { kvRows.add(keyValueRow(p, "仓库", it)) }
            cs.branch?.let { kvRows.add(keyValueRow(p, "分支", it)) }
            cs.machine?.let { kvRows.add(keyValueRow(p, "机器", it)) }
            cs.location?.let { kvRows.add(keyValueRow(p, "区域", it)) }
            cs.idleTimeoutMinutes?.let { kvRows.add(keyValueRow(p, "空闲超时", "$it 分钟")) }
            cs.createdAt?.let {
                kvRows.add(keyValueRow(p, "创建", relativeTime(it, withTime = true)))
            }
            cs.lastUsedAt?.let {
                kvRows.add(keyValueRow(p, "最近使用", relativeTime(it, withTime = true)))
            }
            cs.retentionExpiresAt?.let {
                kvRows.add(keyValueRow(p, "保留到期", relativeTime(it, withTime = true)))
            }
            inner.addView(groupedSection(p, "实例信息", R.drawable.ic_play, kvRows))
            inner.addView(primaryButton("在网页打开编辑器") {
                openGithubWeb("codespaces/${cs.name}")
            })
            val actionRows = mutableListOf<View>()
            if (FinalTailLogic.codespaceCanStart(cs.state)) {
                actionRows.add(navRow(p, R.drawable.ic_play, "启动", cs.name) {
                    runBg(status, "启动中…", {
                        api.startCodespace(cs.name); "已请求启动"
                    }) { load() }
                })
            }
            if (FinalTailLogic.codespaceCanStop(cs.state)) {
                actionRows.add(navRow(p, R.drawable.ic_circle, "停止", cs.name) {
                    confirm("停止 Codespace", "停止 ${cs.name}？", "停止") {
                        runBg(status, "停止中…", {
                            api.stopCodespace(cs.name); "已请求停止"
                        }) { load() }
                    }
                })
            }
            actionRows.add(navRow(p, R.drawable.ic_download, "导出未提交改动", "导出为新分支，服务端异步执行") {
                confirm(
                    "导出改动",
                    "把 ${cs.name} 的未提交改动导出为新分支？导出在服务端异步执行。",
                    "导出",
                ) {
                    runBg(status, "导出中…", {
                        val id = api.exportCodespace(cs.name)
                        val st = runCatching { api.codespaceExport(cs.name, id) }.getOrNull()
                        "已创建导出 #$id" +
                            (st?.str("state")?.let { "（状态 $it）" } ?: "")
                    })
                }
            })
            if (actionRows.isNotEmpty()) {
                inner.addView(groupedSection(p, "操作", R.drawable.ic_play, actionRows))
            }
            inner.addView(groupedSection(p, "危险区", R.drawable.ic_key, listOf(
                navRow(p, R.drawable.ic_key, "删除 Codespace", "实例与未提交改动全部丢失", danger = true) {
                confirmTyped(
                    "删除 Codespace",
                    "删除 ${cs.name} 后实例与未提交改动全部丢失，不可恢复。",
                    cs.name, "删除",
                ) {
                    runBg(status, "删除中…", {
                        api.deleteCodespace(cs.name); "已删除 ${cs.name}"
                    }) { onBackPressed() }
                }
                },
            )))
            inner
        }
    }
    load()
    return scroll
}

/** 仓库 Codespaces：列表 + 机器类型 + 创建表单。 */
fun MainActivity.repoCodespacesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, "仓库 Codespaces",
        "${repo.fullName} · 创建需要仓库写权限与 codespace 权限；计费按 GitHub 规则走账号额度。",
    ))
    col.addView(csStatusRow(status))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = runCatching { api.repoCodespaces(repo.owner, repo.name) }
                .getOrDefault(emptyList())
            val machines = runCatching { api.repoCodespaceMachines(repo.owner, repo.name) }
                .getOrDefault(emptyList())
            val inner = LinearLayout(this@repoCodespacesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(groupLabel(p, "本仓库 Codespaces ${items.size}", R.drawable.ic_play))
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无（或无权限查看全部）。"))
            }
            for (cs in items) inner.addView(codespaceCard(cs, status) { load() })
            if (machines.isNotEmpty()) {
                inner.addView(groupedSection(
                    p, "可用机器类型", R.drawable.ic_code,
                    machines.map { m ->
                        keyValueRow(
                            p, m.displayName ?: m.name,
                            listOfNotNull(
                                m.cpus?.let { "$it 核" },
                                m.memoryGb?.let { "内存 ${it}GB" },
                                m.storageGb?.let { "存储 ${it}GB" },
                                m.prebuildAvailability?.let { "预构建 $it" },
                            ).joinToString(" · ").ifBlank { m.name },
                        )
                    },
                ))
            }
            inner
        }
    }
    load()

    val refInput = input(p, "分支/ref（空=${repo.defaultBranch}）")
    val machineInput = input(p, "机器名（空=默认，如 basicLinux32gb）", mono = true)
    val locationInput = input(p, "区域（空=自动，如 EastUs）")
    val displayInput = input(p, "显示名（可空）")
    val idleInput = input(p, "空闲超时分钟 5..240（可空）")
    col.addView(groupedSection(p, "创建 Codespace", R.drawable.ic_play, listOf(
        csFieldRow("分支 / ref", refInput),
        csFieldRow("机器类型", machineInput),
        csFieldRow("区域", locationInput),
        csFieldRow("显示名", displayInput),
        csFieldRow("空闲超时（分钟）", idleInput),
    )))
    col.addView(primaryButton("创建") {
        val idleText = idleInput.text.toString().trim()
        val idle = if (idleText.isEmpty()) null else idleText.toIntOrNull()
        if (idleText.isNotEmpty() && idle == null) {
            status.text = "空闲超时须为数字"
            return@primaryButton
        }
        confirm(
            "创建 Codespace",
            "在 ${repo.fullName} 创建 Codespace？将按 GitHub 计费规则占用额度。",
            "创建",
        ) {
            runBg(status, "创建中…", {
                val cs = api.createRepoCodespace(
                    repo.owner, repo.name,
                    ref = refInput.text.toString().trim().ifBlank { null },
                    machine = machineInput.text.toString().trim().ifBlank { null },
                    location = locationInput.text.toString().trim().ifBlank { null },
                    displayName = displayInput.text.toString().trim().ifBlank { null },
                    idleTimeoutMinutes = idle,
                )
                "已创建 ${cs.name}（${FinalTailLogic.codespaceStateLabel(cs.state)}）"
            }) { load() }
        }
    })
    return scroll
}

/** 组织 Codespaces 列表（需组织管理员）。 */
fun MainActivity.orgCodespacesView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, "组织 Codespaces",
        "组织 @$org 的全部 Codespaces；需要组织管理员权限，无权限如实报错。",
    ))
    col.addView(csStatusRow(status))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.orgCodespaces(org)
            val inner = LinearLayout(this@orgCodespacesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) inner.addView(emptyState(p, "组织内暂无 Codespaces。"))
            for (cs in items) inner.addView(codespaceCard(cs, status) { load() })
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- Secrets 作用域通用屏

private data class SecretRowUi(
    val name: String,
    val visibility: String?,
    val updatedAt: String?,
)

/**
 * 通用 Secrets 屏：[orgStyle] 时带 visibility 三档与可见仓管理；
 * 否则（用户/仓库级）可选填可见仓库 ID（用户级）或不填（仓库级）。
 */
private fun MainActivity.scopedSecretsView(
    title: String,
    note: String,
    orgStyle: Boolean,
    allowRepoIds: Boolean,
    load: () -> List<SecretRowUi>,
    put: (String, CharArray, String, List<Long>) -> Unit,
    delete: (String) -> Unit,
    reposLoad: ((String) -> List<Repo>)? = null,
    reposSet: ((String, List<Long>) -> Unit)? = null,
): View {
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, title, note))
    col.addView(banner(
        p,
        "值经 sealed box 加密上传，GitHub 端不可读回；本屏已禁止截屏。" +
            "保存后只能覆盖或删除。粘贴值后请清空剪贴板。",
        BannerKind.WARNING,
    ))
    col.addView(csStatusRow(status))
    col.addView(holder)

    val nameInput = input(p, "名称，如 API_TOKEN", mono = true)
    val valueInput = input(p, "值（加密上传，不可读回）", password = true)
    val repoIdsInput = input(p, "可见仓库 ID，逗号分隔（selected 时必填）", mono = true)
    var visibilityIdx = 1 // 0 all 1 private 2 selected（组织级默认 private 更稳妥）
    val visibilities = listOf("all", "private", "selected")
    val visLabels = listOf("全部仓库", "仅私有仓", "选定仓库")
    val visHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun renderVis() {
        visHolder.removeAllViews()
        visHolder.addView(finalSegmentRow(visLabels, visibilityIdx) { idx ->
            visibilityIdx = idx
            renderVis()
        })
    }

    fun loadList() {
        holder.removeAllViews()
        async(holder) {
            val items = load()
            val inner = LinearLayout(this@scopedSecretsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) {
                inner.addView(groupLabel(p, "Secrets", R.drawable.ic_key))
                inner.addView(emptyState(p, "暂无 Secrets。"))
            }
            for (item in items) {
                val rows = mutableListOf<View>()
                rows.add(navRow(
                    p, R.drawable.ic_key, item.name,
                    listOfNotNull(
                        item.visibility?.let { "可见性 $it" },
                        item.updatedAt?.let { "更新 ${relativeTime(it)}" },
                    ).joinToString(" · ").ifBlank { "值不可读回" } + " · 点按覆盖",
                ) { nameInput.setText(item.name) })
                if (reposLoad != null && reposSet != null) {
                    rows.add(navRow(p, R.drawable.ic_repo, "可见仓库（selected）", item.name) {
                        push("可见仓库") {
                            secretReposView(item.name, reposLoad, reposSet)
                        }
                    })
                }
                rows.add(navRow(p, R.drawable.ic_key, "删除", item.name, danger = true) {
                    confirm(
                        "删除 Secret",
                        "删除 ${item.name}？依赖它的工作流/Codespaces 将拿不到该值。",
                        "删除",
                    ) {
                        runBg(status, "删除中…", {
                            delete(item.name); "已删除 ${item.name}"
                        }) { loadList() }
                    }
                })
                inner.addView(groupedSection(p, item.name, R.drawable.ic_key, rows))
            }
            inner
        }
    }
    loadList()

    val formRows = mutableListOf<View>()
    formRows.add(csFieldRow("名称", nameInput))
    formRows.add(csFieldRow("值", valueInput))
    if (orgStyle) {
        renderVis()
        formRows.add(csFieldRow("可见性", visHolder))
    }
    if (orgStyle || allowRepoIds) {
        formRows.add(csFieldRow("可见仓库 ID", repoIdsInput))
    }
    col.addView(groupedSection(p, "新增 / 更新", R.drawable.ic_key, formRows))
    val saveBtn = primaryButton("加密保存") {}
    saveBtn.setOnClickListener {
        val name = nameInput.text.toString().trim()
        com.prism.githubclient.api.SecretNames.validate(name)?.let {
            status.text = it
            return@setOnClickListener
        }
        val repoIds = FinalTailLogic.parseRepoIds(repoIdsInput.text.toString())
        if (repoIds == null) {
            status.text = "可见仓库 ID 格式不对（逗号分隔正整数）"
            return@setOnClickListener
        }
        val visibility = if (orgStyle) visibilities[visibilityIdx] else "private"
        if (orgStyle) {
            FinalTailLogic.validateSecretVisibility(visibility, repoIds)?.let {
                status.text = it
                return@setOnClickListener
            }
        }
        val chars = CharArray(valueInput.text.length).also {
            valueInput.text.getChars(0, it.size, it, 0)
        }
        if (chars.isEmpty()) {
            status.text = "值不能为空"
            return@setOnClickListener
        }
        valueInput.setText("")
        saveBtn.isEnabled = false
        status.text = "正在加密并保存…"
        Thread {
            try {
                put(name, chars, visibility, repoIds)
                runOnUiThread {
                    status.text = "已保存 $name（加密上传，明文未落盘）"
                    loadList()
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "失败：${e.message}" }
            } finally {
                chars.fill('\u0000')
                runOnUiThread { saveBtn.isEnabled = true }
            }
        }.start()
    }
    col.addView(saveBtn)
    return scroll
}

private fun MainActivity.secretReposView(
    secretName: String,
    reposLoad: (String) -> List<Repo>,
    reposSet: (String, List<Long>) -> Unit,
): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, "可见仓库",
        "Secret $secretName 当前可见仓库（visibility=selected 时生效）。",
    ))
    col.addView(csStatusRow(status))
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val repos = reposLoad(secretName)
            val inner = LinearLayout(this@secretReposView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (repos.isEmpty()) {
                inner.addView(emptyState(p, "暂无可见仓库。"))
            } else {
                inner.addView(groupedSection(
                    p, "当前可见仓库 ${repos.size}", R.drawable.ic_repo,
                    repos.map { r -> keyValueRow(p, r.fullName, "ID ${r.id}", monoValue = true) },
                ))
            }
            inner
        }
    }
    load()
    val idsInput = input(p, "整表替换：仓库 ID 逗号分隔", mono = true)
    col.addView(groupedSection(p, "整表替换可见仓库", R.drawable.ic_repo, listOf(
        csFieldRow("仓库 ID（逗号分隔）", idsInput),
    )))
    col.addView(primaryButton("保存整表") {
        val ids = FinalTailLogic.parseRepoIds(idsInput.text.toString())
        if (ids == null || ids.isEmpty()) {
            status.text = "请填写至少一个仓库 ID"
            return@primaryButton
        }
        confirm("替换可见仓库", "把 $secretName 的可见仓库整表替换为 ${ids.size} 个？", "保存") {
            runBg(status, "保存中…", {
                reposSet(secretName, ids); "已更新可见仓库"
            }) { load() }
        }
    })
    return scroll
}

fun MainActivity.userCodespaceSecretsView(): View = scopedSecretsView(
    title = "我的 Codespaces Secrets",
    note = "注入到我创建的 Codespaces 环境变量。填可见仓库 ID 则只对这些仓库的 Codespaces 生效，留空全部生效。",
    orgStyle = false,
    allowRepoIds = true,
    load = {
        api.userCodespaceSecrets().map { SecretRowUi(it.name, null, it.updatedAt) }
    },
    put = { name, chars, _, repoIds -> api.putUserCodespaceSecret(name, chars, repoIds) },
    delete = { name -> api.deleteUserCodespaceSecret(name) },
)

fun MainActivity.orgCodespaceSecretsView(org: String): View = scopedSecretsView(
    title = "组织 Codespaces Secrets（@$org）",
    note = "注入到组织仓库的 Codespaces。需要组织管理员权限。",
    orgStyle = true,
    allowRepoIds = true,
    load = {
        api.orgCodespaceSecrets(org).map { SecretRowUi(it.name, it.visibility, it.updatedAt) }
    },
    put = { name, chars, vis, repoIds ->
        api.putOrgCodespaceSecret(org, name, chars, vis, repoIds)
    },
    delete = { name -> api.deleteOrgCodespaceSecret(org, name) },
    reposLoad = { name -> api.orgCodespaceSecretRepos(org, name) },
    reposSet = { name, ids -> api.setOrgCodespaceSecretRepos(org, name, ids) },
)

fun MainActivity.orgDependabotSecretsView(org: String): View = scopedSecretsView(
    title = "组织 Dependabot Secrets（@$org）",
    note = "供 Dependabot 访问私有注册表等。需要组织管理员权限。",
    orgStyle = true,
    allowRepoIds = true,
    load = {
        api.orgDependabotSecrets(org).map { SecretRowUi(it.name, it.visibility, it.updatedAt) }
    },
    put = { name, chars, vis, repoIds ->
        api.putOrgDependabotSecret(org, name, chars, vis, repoIds)
    },
    delete = { name -> api.deleteOrgDependabotSecret(org, name) },
    reposLoad = { name -> api.orgDependabotSecretRepos(org, name) },
    reposSet = { name, ids -> api.setOrgDependabotSecretRepos(org, name, ids) },
)

fun MainActivity.repoDependabotSecretsView(repo: Repo): View = scopedSecretsView(
    title = "Dependabot Secrets（${repo.fullName}）",
    note = "供本仓库 Dependabot 使用（如私有包注册表凭据）。需要仓库管理员权限。",
    orgStyle = false,
    allowRepoIds = false,
    load = {
        api.repoDependabotSecrets(repo.owner, repo.name)
            .map { SecretRowUi(it.name, null, it.updatedAt) }
    },
    put = { name, chars, _, _ ->
        api.putRepoDependabotSecret(repo.owner, repo.name, name, chars)
    },
    delete = { name -> api.deleteRepoDependabotSecret(repo.owner, repo.name, name) },
)
