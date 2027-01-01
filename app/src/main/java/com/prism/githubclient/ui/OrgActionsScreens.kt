package com.prism.githubclient.ui

import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.RunnerGroup
import com.prism.githubclient.api.addOrgActionsSelectedRepo
import com.prism.githubclient.api.addRepoToRunnerGroup
import com.prism.githubclient.api.addRunnerToGroup
import com.prism.githubclient.api.createOrgRunnerGroup
import com.prism.githubclient.api.deleteOrgRunner
import com.prism.githubclient.api.deleteOrgRunnerGroup
import com.prism.githubclient.api.orgActionsPermissions
import com.prism.githubclient.api.orgActionsSelectedRepos
import com.prism.githubclient.api.orgArtifactRetention
import com.prism.githubclient.api.orgBillingActions
import com.prism.githubclient.api.orgBillingSharedStorage
import com.prism.githubclient.api.orgCacheRetentionLimit
import com.prism.githubclient.api.orgCacheStorageLimit
import com.prism.githubclient.api.orgCacheUsage
import com.prism.githubclient.api.orgCacheUsageByRepo
import com.prism.githubclient.api.orgForkApproval
import com.prism.githubclient.api.orgForkPrivate
import com.prism.githubclient.api.orgRunnerDownloads
import com.prism.githubclient.api.orgRunnerGroup
import com.prism.githubclient.api.orgRunnerGroupRepos
import com.prism.githubclient.api.orgRunnerGroupRunners
import com.prism.githubclient.api.orgRunnerGroups
import com.prism.githubclient.api.orgRunnerRegistrationToken
import com.prism.githubclient.api.orgRunnerRemoveToken
import com.prism.githubclient.api.orgRunners
import com.prism.githubclient.api.orgSelectedActions
import com.prism.githubclient.api.orgWorkflowPermissions
import com.prism.githubclient.api.removeOrgActionsSelectedRepo
import com.prism.githubclient.api.removeRepoFromRunnerGroup
import com.prism.githubclient.api.removeRunnerFromGroup
import com.prism.githubclient.api.setOrgActionsPermissions
import com.prism.githubclient.api.setOrgActionsSelectedRepos
import com.prism.githubclient.api.setOrgArtifactRetention
import com.prism.githubclient.api.setOrgCacheRetentionLimit
import com.prism.githubclient.api.setOrgCacheStorageLimit
import com.prism.githubclient.api.setOrgForkApproval
import com.prism.githubclient.api.setOrgForkPrivate
import com.prism.githubclient.api.setOrgRunnerGroupRepos
import com.prism.githubclient.api.setOrgRunnerGroupRunners
import com.prism.githubclient.api.setOrgSelectedActions
import com.prism.githubclient.api.setOrgWorkflowPermissions
import com.prism.githubclient.api.updateOrgRunnerGroup
import com.prism.githubclient.core.ActionsTailLogic

/**
 * 组织级 Actions 屏（v0.18.0）：组织 Actions 权限与选定仓库、选定清单、
 * 默认 workflow 权限、保留期、fork 审批、组织缓存用量/上限、自托管 Runner、
 * Runner 组、账单用量只读。入口挂组织详情现有页。
 *
 * 纪律：多需组织管理员权限，无权限如实显示；runner token 只展示一次不落盘
 * （共享 actRunnersView）；危险操作红色确认。
 */

// ---- 组织 Actions 总入口 ----

fun MainActivity.orgActionsHubView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "组织 Actions",
        "@$org · 以下功能多需组织管理员权限；无权限时各页如实显示失败原因。",
    ))
    col.addView(groupedSection(p, "功能", R.drawable.ic_play, listOf(
        navRow(
            p, R.drawable.ic_key, "组织 Actions 权限",
            "启用范围/选定仓库/选定清单/workflow 权限/保留期/fork 审批",
        ) { push("组织 Actions 权限") { orgActionsPermsView(org) } },
        navRow(p, R.drawable.ic_circle, "组织缓存", "总用量、按仓库拆分、存储与保留上限") {
            push("组织缓存") { orgCacheView(org) }
        },
        navRow(
            p, R.drawable.ic_play, "组织自托管 Runner",
            "列表/删除、注册与移除 token、下载包信息",
        ) { push("组织 Runner") { orgRunnersView(org) } },
        navRow(
            p, R.drawable.ic_book, "Runner 组",
            "新建/编辑/删除、组内 Runner 与可访问仓库",
        ) { push("Runner 组") { orgRunnerGroupsView(org) } },
        navRow(
            p, R.drawable.ic_bar, "用量统计",
            "Actions 分钟与共享存储账单用量（只读）",
        ) { push("组织用量") { orgBillingView(org) } },
    )))
    return scroll
}

// ---- 组织权限页 ----

fun MainActivity.orgActionsPermsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val perms = api.orgActionsPermissions(org)
                val (enabledPicker, enabledValue) = actCyclePicker(
                    "启用范围 enabled_repositories（点击切换）",
                    ActionsTailLogic.enabledRepositoriesOptions,
                    perms.str("enabled_repositories") ?: "all",
                )
                val (allowedPicker, allowedValue) = actCyclePicker(
                    "允许的 Actions allowed_actions（点击切换）",
                    ActionsTailLogic.allowedActionsOptions,
                    perms.str("allowed_actions") ?: "all",
                )
                val shaPinning = perms.bool("sha_pinning_required")
                val shaPair = if (shaPinning != null) {
                    switchRow(
                        p, "要求 Actions 钉完整 SHA",
                        "sha_pinning_required", shaPinning,
                    )
                } else null
                val scopeRows = mutableListOf<View>()
                scopeRows.add(enabledPicker)
                scopeRows.add(allowedPicker)
                shaPair?.let { scopeRows.add(it.first) }
                scopeRows.add(actButtonRow(primaryButton("保存启用范围") {
                        confirm(
                            "保存组织 Actions 权限",
                            "启用范围：${enabledValue()}\nallowed_actions：${allowedValue()}" +
                                (shaPair?.let {
                                    "\n要求钉 SHA：${if (it.second.isChecked) "是" else "否"}"
                                } ?: ""),
                            confirmLabel = "保存",
                        ) {
                            runBg(status, "正在保存…", {
                                api.setOrgActionsPermissions(
                                    org, enabledValue(), allowedValue(),
                                    shaPair?.second?.isChecked,
                                )
                                "已保存组织 Actions 启用范围"
                            }) { load() }
                        }
                }))
                inner.addView(groupedSection(
                    p, "组织 Actions 启用范围", R.drawable.ic_play, scopeRows,
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("组织 Actions 权限", e))
            }
            // 选定启用仓库（enabled_repositories = selected 时生效）
            try {
                val selected = api.orgActionsSelectedRepos(org)
                val idsInput = input(
                    p, "仓库 ID 列表，逗号分隔",
                    selected.joinToString(", ") { it.id.toString() }, mono = true,
                    minLines = 2,
                )
                val addInput = input(p, "要加入的仓库 ID", mono = true)
                val selectedRows = mutableListOf<View>()
                selectedRows.add(actDescRow(
                    "仅启用范围为 selected 时生效。当前 ${selected.size} 个。",
                ))
                if (selected.isEmpty()) {
                    selectedRows.add(keyValueRow(p, "选定仓库", "暂无"))
                }
                for (repo in selected) {
                    selectedRows.add(navRow(
                        p, R.drawable.ic_repo, repo.fullName,
                        "ID ${repo.id} · 移出选定名单",
                        trailing = "移出", danger = true,
                    ) {
                            confirm(
                                "移出选定仓库",
                                "把 ${repo.fullName} 移出 Actions 选定启用名单？" +
                                    "启用范围为 selected 时其工作流将停止运行。",
                                confirmLabel = "移出",
                            ) {
                                runBg(status, "正在移出…", {
                                    api.removeOrgActionsSelectedRepo(org, repo.id)
                                    "已移出 ${repo.fullName}"
                                }) { load() }
                            }
                    })
                }
                selectedRows.add(actPadRow {
                    addView(fieldLabel(p, "整表设置（仓库 ID 列表）"))
                    addView(idsInput)
                })
                selectedRows.add(actButtonRow(primaryButton("整表保存选定仓库") {
                        val ids = ActionsTailLogic.parseIdList(idsInput.text.toString())
                        if (ids == null) {
                            status.text = "仓库 ID 列表格式不对：逗号分隔的正整数"
                            return@primaryButton
                        }
                        confirm(
                            "整表保存选定仓库",
                            "选定启用仓库整表改为 ${ids.size} 个，未列出的将移出。确认保存？",
                            confirmLabel = "保存",
                        ) {
                            runBg(status, "正在保存…", {
                                api.setOrgActionsSelectedRepos(org, ids)
                                "已保存选定启用仓库（${ids.size} 个）"
                            }) { load() }
                        }
                }))
                selectedRows.add(actPadRow {
                    addView(fieldLabel(p, "加入单个仓库（ID）"))
                    addView(addInput)
                })
                selectedRows.add(navRow(
                    p, R.drawable.ic_repo, "加入选定", "把上方仓库 ID 加入选定名单",
                ) {
                        val id = addInput.text.toString().trim().toLongOrNull()
                        if (id == null || id <= 0) {
                            status.text = "仓库 ID 必须是正整数"
                            return@navRow
                        }
                        runBg(status, "正在加入…", {
                            api.addOrgActionsSelectedRepo(org, id)
                            "已加入仓库 ID $id"
                        }) { load() }
                })
                inner.addView(groupedSection(
                    p, "选定启用仓库", R.drawable.ic_repo, selectedRows,
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("选定启用仓库", e))
            }
            inner.addView(actSelectedActionsCard(
                status,
                get = { api.orgSelectedActions(org) },
                set = { gh, ver, patterns ->
                    api.setOrgSelectedActions(org, gh, ver, patterns)
                },
                reload = { load() },
            ))
            inner.addView(actWorkflowPermCard(
                status,
                get = { api.orgWorkflowPermissions(org) },
                set = { perm, approve -> api.setOrgWorkflowPermissions(org, perm, approve) },
                reload = { load() },
            ))
            inner.addView(actRetentionCard(
                status,
                get = { api.orgArtifactRetention(org) },
                set = { days -> api.setOrgArtifactRetention(org, days) },
                reload = { load() },
            ))
            inner.addView(actForkApprovalCard(
                status,
                get = { api.orgForkApproval(org) },
                set = { policy -> api.setOrgForkApproval(org, policy) },
                reload = { load() },
            ))
            inner.addView(actForkPrivateCard(
                status,
                get = { api.orgForkPrivate(org) },
                set = { run, token, secret, approval ->
                    api.setOrgForkPrivate(org, run, token, secret, approval)
                },
                reload = { load() },
            ))
            inner
        }
    }
    col.addView(pageHeader(
        p, "组织 Actions 权限",
        "@$org · 需要组织管理员权限；保存后自动回读。",
    ))
    col.addView(groupedSection(p, "操作", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_key, "刷新组织权限", "重新读取全部组织权限") { load() },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- 组织缓存 ----

fun MainActivity.orgCacheView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val usage = api.orgCacheUsage(org)
                inner.addView(groupedSection(p, "组织缓存总用量", R.drawable.ic_circle, listOf(
                    keyValueRow(
                        p, "活跃缓存",
                        "${usage.long("total_active_caches_count") ?: 0} 个 · " +
                            ActionsTailLogic.fmtBytes(
                                usage.long("total_active_caches_size_in_bytes") ?: 0,
                            ),
                    ),
                    actDescRow("用量约 5 分钟刷新一次。"),
                )))
            } catch (e: Exception) {
                inner.addView(actErrorCard("组织缓存用量", e))
            }
            try {
                val byRepo = api.orgCacheUsageByRepo(org)
                if (byRepo.isEmpty()) {
                    inner.addView(groupLabel(p, "按仓库拆分", R.drawable.ic_repo))
                    inner.addView(emptyState(p, "暂无仓库缓存用量"))
                } else {
                    inner.addView(groupedSection(
                        p, "按仓库拆分（${byRepo.size}）", R.drawable.ic_repo,
                        byRepo.map { row ->
                            keyValueRow(
                                p, row.str("full_name") ?: "",
                                "${row.long("active_caches_count") ?: 0} 个 · " +
                                    ActionsTailLogic.fmtBytes(
                                        row.long("active_caches_size_in_bytes") ?: 0,
                                    ),
                            )
                        },
                    ))
                }
            } catch (e: Exception) {
                inner.addView(actErrorCard("按仓库缓存用量", e))
            }
            inner.addView(actCacheLimitsCard(
                status,
                getStorage = { api.orgCacheStorageLimit(org) },
                setStorage = { gb -> api.setOrgCacheStorageLimit(org, gb) },
                getRetention = { api.orgCacheRetentionLimit(org) },
                setRetention = { days -> api.setOrgCacheRetentionLimit(org, days) },
                reload = { load() },
            ))
            inner.addView(banner(
                p, "单个缓存的列表与删除在各仓库的 Actions 缓存页操作。",
            ))
            inner
        }
    }
    col.addView(pageHeader(p, "组织缓存", "@$org · 总用量、按仓库拆分与上限。"))
    col.addView(groupedSection(p, "操作", R.drawable.ic_circle, listOf(
        navRow(p, R.drawable.ic_circle, "刷新组织缓存", "重新读取用量与上限") { load() },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- 组织 Runner ----

fun MainActivity.orgRunnersView(org: String): View = actRunnersView(
    title = "@$org 组织自托管 Runner",
    list = { api.orgRunners(org) },
    delete = { id -> api.deleteOrgRunner(org, id) },
    registrationToken = { api.orgRunnerRegistrationToken(org) },
    removeToken = { api.orgRunnerRemoveToken(org) },
    downloads = { api.orgRunnerDownloads(org) },
)

// ---- Runner 组 ----

fun MainActivity.orgRunnerGroupsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val groups = api.orgRunnerGroups(org)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (groups.isEmpty()) {
                inner.addView(emptyState(p, "暂无 Runner 组"))
            } else {
                inner.addView(groupedSection(
                    p, "Runner 组（${groups.size}）", R.drawable.ic_book,
                    groups.map { group ->
                        navRow(
                            p, R.drawable.ic_book, group.name,
                            "可见性 ${group.visibility}" +
                                (if (group.isDefault) " · 默认组" else "") +
                                (if (group.allowsPublicRepositories) " · 允许公开仓" else ""),
                            trailing = if (group.isDefault) "默认" else null,
                        ) { push(group.name) { orgRunnerGroupDetailView(org, group) } }
                    },
                ))
            }
            inner
        }
    }
    col.addView(pageHeader(
        p, "Runner 组",
        "@$org · Runner 组控制哪些仓库可使用组内自托管 Runner。需要组织管理员权限。",
    ))
    col.addView(groupedSection(p, "操作", R.drawable.ic_book, listOf(
        navRow(p, R.drawable.ic_book, "刷新 Runner 组", "重新读取 Runner 组列表") { load() },
    )))
    col.addView(holder)
    // 新建组表单
    val nameInput = input(p, "组名，如 linux-builders", mono = true)
    val (visPicker, visValue) = actCyclePicker(
        "可见性 visibility（点击切换）",
        ActionsTailLogic.runnerGroupVisibilityOptions, "all",
    )
    val (publicRow, publicSwitch) = switchRow(
        p, "允许公开仓库使用", "allows_public_repositories（公开仓 fork 代码将在自托管机器运行，慎开）",
        false,
    )
    val repoIdsInput = input(
        p, "选定仓库 ID 列表（visibility=selected 时，逗号分隔）", mono = true,
    )
    col.addView(groupedSection(p, "新建 Runner 组", R.drawable.ic_book, listOf(
        actPadRow {
            addView(fieldLabel(p, "组名"))
            addView(nameInput)
        },
        visPicker,
        publicRow,
        actPadRow {
            addView(fieldLabel(p, "选定仓库 ID"))
            addView(repoIdsInput)
        },
        actButtonRow(primaryButton("新建 Runner 组") {
            val name = nameInput.text.toString().trim()
            if (name.isEmpty()) {
                status.text = "组名不能为空"
                return@primaryButton
            }
            val ids = ActionsTailLogic.parseIdList(repoIdsInput.text.toString())
            if (ids == null) {
                status.text = "仓库 ID 列表格式不对：逗号分隔的正整数"
                return@primaryButton
            }
            confirm(
                "新建 Runner 组",
                "组名：$name\n可见性：${visValue()}\n" +
                    "允许公开仓：${if (publicSwitch.isChecked) "是" else "否"}",
                confirmLabel = "新建",
            ) {
                runBg(status, "正在新建…", {
                    val group = api.createOrgRunnerGroup(
                        org, name, visValue(), publicSwitch.isChecked, ids,
                    )
                    "已新建 Runner 组 ${group.name}"
                }) { load() }
            }
        }),
    )))
    col.addView(status)
    load()
    return scroll
}

fun MainActivity.orgRunnerGroupDetailView(org: String, group0: RunnerGroup): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val group = api.orgRunnerGroup(org, group0.id)
            val runners = api.orgRunnerGroupRunners(org, group.id)
            // 可见性为 all 时仓库名单接口可能拒绝读取，不拖垮整个详情页
            val reposResult = runCatching { api.orgRunnerGroupRepos(org, group.id) }
            val repos = reposResult.getOrDefault(emptyList())
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            // 编辑组设置
            val nameInput = input(p, "组名", group.name, mono = true)
            val (visPicker, visValue) = actCyclePicker(
                "可见性 visibility（点击切换）",
                ActionsTailLogic.runnerGroupVisibilityOptions, group.visibility,
            )
            val (publicRow, publicSwitch) = switchRow(
                p, "允许公开仓库使用", "allows_public_repositories",
                group.allowsPublicRepositories,
            )
            inner.addView(heroCard(p).apply {
                addView(textView(group.name, 17f, p.text, bold = true))
                addView(spacer(6))
                addView(LinearLayout(this@orgRunnerGroupDetailView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    addView(badge(
                        p, "可见性 ${group.visibility}", p.accentSoft, p.accent,
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { rightMargin = dp(6) }
                    })
                    if (group.isDefault) {
                        addView(badge(p, "默认组", p.successSoft, p.success).apply {
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            ).apply { rightMargin = dp(6) }
                        })
                    }
                    if (group.allowsPublicRepositories) {
                        addView(badge(p, "允许公开仓", p.amberSoft, p.amber))
                    }
                })
            })
            val settingRows = mutableListOf<View>()
            settingRows.add(actPadRow {
                addView(fieldLabel(p, "组名"))
                addView(nameInput)
            })
            settingRows.add(visPicker)
            settingRows.add(publicRow)
            settingRows.add(actButtonRow(primaryButton("保存组设置") {
                    val name = nameInput.text.toString().trim()
                    if (name.isEmpty()) {
                        status.text = "组名不能为空"
                        return@primaryButton
                    }
                    confirm(
                        "保存组设置",
                        "组名：$name\n可见性：${visValue()}\n" +
                            "允许公开仓：${if (publicSwitch.isChecked) "是" else "否"}",
                        confirmLabel = "保存",
                    ) {
                        runBg(status, "正在保存…", {
                            api.updateOrgRunnerGroup(
                                org, group.id, name, visValue(), publicSwitch.isChecked,
                            )
                            "已保存 Runner 组设置"
                        }) { load() }
                    }
            }))
            if (!group.isDefault) {
                settingRows.add(navRow(
                    p, R.drawable.ic_book, "删除该 Runner 组",
                    "组内 Runner 将回到默认组", danger = true,
                ) {
                        confirm(
                            "删除 Runner 组",
                            "删除 Runner 组「${group.name}」？组内 Runner 将回到默认组，" +
                                "依赖该组的仓库将无法调度这些 Runner。",
                            confirmLabel = "删除",
                        ) {
                            status.text = "正在删除…"
                            Thread {
                                try {
                                    api.deleteOrgRunnerGroup(org, group.id)
                                    runOnUiThread {
                                        toast("已删除 Runner 组 ${group.name}")
                                        onBackPressed()
                                    }
                                } catch (e: Exception) {
                                    runOnUiThread {
                                        status.text = "删除失败：${e.message}"
                                    }
                                }
                            }.start()
                        }
                })
            }
            inner.addView(groupedSection(p, "组设置", R.drawable.ic_book, settingRows))
            // 组内 Runner
            val runnerIdsInput = input(
                p, "Runner ID 列表，逗号分隔",
                runners.joinToString(", ") { it.id.toString() }, mono = true,
                minLines = 2,
            )
            val addRunnerInput = input(p, "要加入的 Runner ID", mono = true)
            val runnerRows = mutableListOf<View>()
            if (runners.isEmpty()) {
                runnerRows.add(keyValueRow(p, "组内 Runner", "暂无"))
            }
            for (runner in runners) {
                runnerRows.add(navRow(
                    p, R.drawable.ic_play, runner.name,
                    "ID ${runner.id} · ${runner.os} · ${runner.status} · 移出组",
                    trailing = "移出", danger = true,
                ) {
                        confirm(
                            "移出 Runner 组",
                            "把 Runner「${runner.name}」移出组「${group.name}」？",
                            confirmLabel = "移出",
                        ) {
                            runBg(status, "正在移出…", {
                                api.removeRunnerFromGroup(org, group.id, runner.id)
                                "已移出 ${runner.name}"
                            }) { load() }
                        }
                })
            }
            runnerRows.add(actPadRow {
                addView(fieldLabel(p, "整表设置（Runner ID 列表）"))
                addView(runnerIdsInput)
            })
            runnerRows.add(actButtonRow(primaryButton("整表保存组内 Runner") {
                    val ids = ActionsTailLogic.parseIdList(runnerIdsInput.text.toString())
                    if (ids == null) {
                        status.text = "Runner ID 列表格式不对：逗号分隔的正整数"
                        return@primaryButton
                    }
                    confirm(
                        "整表保存组内 Runner",
                        "组内 Runner 整表改为 ${ids.size} 个，未列出的将移出。确认保存？",
                        confirmLabel = "保存",
                    ) {
                        runBg(status, "正在保存…", {
                            api.setOrgRunnerGroupRunners(org, group.id, ids)
                            "已保存组内 Runner（${ids.size} 个）"
                        }) { load() }
                    }
            }))
            runnerRows.add(actPadRow {
                addView(fieldLabel(p, "加入单个 Runner（ID）"))
                addView(addRunnerInput)
            })
            runnerRows.add(navRow(
                p, R.drawable.ic_play, "加入组", "把上方 Runner ID 加入此组",
            ) {
                    val id = addRunnerInput.text.toString().trim().toLongOrNull()
                    if (id == null || id <= 0) {
                        status.text = "Runner ID 必须是正整数"
                        return@navRow
                    }
                    runBg(status, "正在加入…", {
                        api.addRunnerToGroup(org, group.id, id)
                        "已加入 Runner ID $id"
                    }) { load() }
            })
            inner.addView(groupedSection(
                p, "组内 Runner（${runners.size}）", R.drawable.ic_play, runnerRows,
            ))
            // 组可访问仓库
            val repoIdsInput = input(
                p, "仓库 ID 列表，逗号分隔",
                repos.joinToString(", ") { it.id.toString() }, mono = true,
                minLines = 2,
            )
            val addRepoInput = input(p, "要加入的仓库 ID", mono = true)
            val repoRows = mutableListOf<View>()
            repoRows.add(actDescRow(
                "仅可见性为 selected 时按此名单限制；all 时全部仓库可用。",
            ))
            reposResult.exceptionOrNull()?.let {
                repoRows.add(actDescRow(
                    "仓库名单读取失败：${it.message}（整表保存前请先确认名单）",
                    p.danger,
                ))
            }
            if (repos.isEmpty()) {
                repoRows.add(keyValueRow(p, "选定仓库", "暂无"))
            }
            for (repo in repos) {
                repoRows.add(navRow(
                    p, R.drawable.ic_repo, repo.fullName,
                    "ID ${repo.id} · 移出可访问名单",
                    trailing = "移出", danger = true,
                ) {
                        confirm(
                            "移出可访问仓库",
                            "把 ${repo.fullName} 移出组「${group.name}」可访问名单？",
                            confirmLabel = "移出",
                        ) {
                            runBg(status, "正在移出…", {
                                api.removeRepoFromRunnerGroup(org, group.id, repo.id)
                                "已移出 ${repo.fullName}"
                            }) { load() }
                        }
                })
            }
            repoRows.add(actPadRow {
                addView(fieldLabel(p, "整表设置（仓库 ID 列表）"))
                addView(repoIdsInput)
            })
            repoRows.add(actButtonRow(primaryButton("整表保存可访问仓库") {
                    val ids = ActionsTailLogic.parseIdList(repoIdsInput.text.toString())
                    if (ids == null) {
                        status.text = "仓库 ID 列表格式不对：逗号分隔的正整数"
                        return@primaryButton
                    }
                    confirm(
                        "整表保存可访问仓库",
                        "可访问仓库整表改为 ${ids.size} 个，未列出的将移出。确认保存？",
                        confirmLabel = "保存",
                    ) {
                        runBg(status, "正在保存…", {
                            api.setOrgRunnerGroupRepos(org, group.id, ids)
                            "已保存可访问仓库（${ids.size} 个）"
                        }) { load() }
                    }
            }))
            repoRows.add(actPadRow {
                addView(fieldLabel(p, "加入单个仓库（ID）"))
                addView(addRepoInput)
            })
            repoRows.add(navRow(
                p, R.drawable.ic_repo, "加入可访问", "把上方仓库 ID 加入可访问名单",
            ) {
                    val id = addRepoInput.text.toString().trim().toLongOrNull()
                    if (id == null || id <= 0) {
                        status.text = "仓库 ID 必须是正整数"
                        return@navRow
                    }
                    runBg(status, "正在加入…", {
                        api.addRepoToRunnerGroup(org, group.id, id)
                        "已加入仓库 ID $id"
                    }) { load() }
            })
            inner.addView(groupedSection(
                p, "组可访问仓库（${repos.size}）", R.drawable.ic_repo, repoRows,
            ))
            inner
        }
    }
    col.addView(pageHeader(p, group0.name, "@$org · Runner 组详情"))
    col.addView(groupedSection(p, "操作", R.drawable.ic_book, listOf(
        navRow(p, R.drawable.ic_book, "刷新组详情", "重新读取组设置、Runner 与仓库") {
            load()
        },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- 组织账单用量 ----

fun MainActivity.orgBillingView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val billing = api.orgBillingActions(org)
                val lines = ActionsTailLogic.billingActionsLines(billing)
                inner.addView(groupedSection(
                    p, "Actions 分钟用量", R.drawable.ic_bar,
                    if (lines.isEmpty()) listOf(keyValueRow(p, "用量", "暂无数据"))
                    else lines.map { actDescRow(it, p.text) },
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("Actions 用量", e))
            }
            try {
                val storage = api.orgBillingSharedStorage(org)
                val lines = ActionsTailLogic.billingStorageLines(storage)
                inner.addView(groupedSection(
                    p, "共享存储用量", R.drawable.ic_circle,
                    if (lines.isEmpty()) listOf(keyValueRow(p, "用量", "暂无数据"))
                    else lines.map { actDescRow(it, p.text) },
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("共享存储用量", e))
            }
            inner.addView(banner(
                p,
                "用量为只读统计；付款方式与套餐变更无公开 API，请在网页版设置处理。" +
                    "仓库级用量见各运行/工作流的 timing。",
            ))
            inner
        }
    }
    col.addView(pageHeader(p, "组织用量", "@$org · Actions 分钟与共享存储（只读）。"))
    col.addView(groupedSection(p, "操作", R.drawable.ic_bar, listOf(
        navRow(p, R.drawable.ic_bar, "刷新用量", "重新读取账单用量") { load() },
    )))
    col.addView(holder)
    load()
    return scroll
}
