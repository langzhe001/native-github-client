package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Artifact
import com.prism.githubclient.api.Job
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.Workflow
import com.prism.githubclient.api.WorkflowRun
import com.prism.githubclient.api.actionsPermissions
import com.prism.githubclient.api.cancelRun
import com.prism.githubclient.api.deleteArtifact
import com.prism.githubclient.api.deleteRun
import com.prism.githubclient.api.dispatchWorkflow
import com.prism.githubclient.api.jobLogs
import com.prism.githubclient.api.rerunRun
import com.prism.githubclient.api.runArtifacts
import com.prism.githubclient.api.runJobs
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.api.setActionsEnabled
import com.prism.githubclient.api.setWorkflowPermissions
import com.prism.githubclient.api.workflowPermissions
import com.prism.githubclient.api.workflowRunsPaged
import com.prism.githubclient.api.workflows

/**
 * Actions 运维屏（第二批）：工作流列表/手动触发、最近运行、运行详情
 * （jobs/步骤、取消/重跑/删除、日志与产物下载）、仓库级 Actions 设置。
 *
 * 纪律：日志内容按敏感数据对待，单 job 日志只内存显示、不落盘、不复制；
 * 下载 zip 进下载中心（流式落盘、断点续传），不自动打开文件。
 * 仓库级 Secrets/Variables 在 SecretsScreens.kt，此处不重复。
 */

private const val JOB_LOG_MAX_CHARS = 100_000

// ---------- Actions 主页 ----------

fun MainActivity.actionsHomeView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val workflowsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val runsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val settingsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun loadWorkflows() {
        workflowsHolder.removeAllViews()
        async(workflowsHolder) {
            workflowRows(repo, api.workflows(repo.owner, repo.name))
        }
    }
    fun loadRuns() {
        runsHolder.removeAllViews()
        async(runsHolder) {
            runRows(repo, api.workflowRunsPaged(repo.owner, repo.name, 1))
        }
    }
    fun loadSettings() {
        settingsHolder.removeAllViews()
        async(settingsHolder) { actionsSettingsCard(repo, status) }
    }
    fun loadAll() {
        loadWorkflows(); loadRuns(); loadSettings()
    }

    col.addView(pageHeader(
        p, "Actions", "${repo.fullName} 的工作流、最近运行与仓库级 Actions 设置。",
    ))
    col.addView(groupedSection(p, "快捷入口", R.drawable.ic_play, listOf(
        navRow(p, R.drawable.ic_play, "刷新", "重新读取工作流、最近运行与设置") { loadAll() },
        navRow(
            p, R.drawable.ic_code, "Actions 长尾",
            "权限细项 / 缓存 / Runner / dispatch / 新建工作流",
        ) { push("Actions 长尾") { actionsTailHubView(repo) } },
    )))
    col.addView(groupLabel(p, "工作流", R.drawable.ic_play))
    col.addView(workflowsHolder)
    col.addView(groupLabel(p, "最近运行", R.drawable.ic_note))
    col.addView(runsHolder)
    col.addView(groupLabel(p, "Actions 设置（仓库级）", R.drawable.ic_check))
    col.addView(settingsHolder)
    col.addView(status)
    loadAll()
    return scroll
}

private fun MainActivity.workflowRows(repo: Repo, items: List<Workflow>): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) inner.addView(emptyState(p, "暂无工作流"))
    for (wf in items) {
        inner.addView(groupedSection(
            p, wf.name.ifBlank { wf.path }, R.drawable.ic_play,
            listOf(
                keyValueRow(p, "路径", wf.path, monoValue = true),
                keyValueRow(
                    p, "状态", wf.state,
                    valueColor = if (wf.state == "active") p.success else p.textDim,
                ),
                navRow(p, R.drawable.ic_play, "手动触发", "填写 ref 与 inputs 后触发运行") {
                    push("手动触发") { dispatchView(repo, wf) }
                },
                navRow(
                    p, R.drawable.ic_note, "详情 / 启用停用 / 该工作流运行 / 用量",
                    "查看该工作流的运行记录与用量",
                ) {
                    push(wf.name.ifBlank { wf.path }) { workflowDetailView(repo, wf) }
                },
            ),
        ))
    }
    return inner
}

private fun MainActivity.runRows(repo: Repo, items: List<WorkflowRun>): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) {
        inner.addView(emptyState(p, "暂无运行记录"))
        return inner
    }
    inner.addView(groupedSection(
        p, "运行记录（${items.size}）", R.drawable.ic_note,
        items.map { run ->
            navRow(
                p, R.drawable.ic_play, run.name.ifBlank { "运行 #${run.id}" },
                "${stateText(run.status, run.conclusion)} · ${run.branch ?: ""} · " +
                    "${run.event ?: ""} · ${fmtRunTime(run.createdAt)}",
                trailing = stateText(run.status, run.conclusion),
            ) { push("运行详情") { runDetailView(repo, run) } }
        },
    ))
    return inner
}

/** Actions 设置卡：读回显三开关，保存后重新读回并回显服务端值。无管理权限时只此卡报错。 */
private fun MainActivity.actionsSettingsCard(repo: Repo, status: TextView): View {
    val perms: com.prism.githubclient.core.Json.Obj
    val wfPerms: com.prism.githubclient.core.Json.Obj
    try {
        perms = api.actionsPermissions(repo.owner, repo.name)
        wfPerms = api.workflowPermissions(repo.owner, repo.name)
    } catch (e: Exception) {
        return card(p).apply {
            addView(textView("读取 Actions 设置失败：${e.message}", 14f, p.danger))
            addView(textView("此区需要仓库管理（Administration）权限。", 13f, p.textDim))
        }
    }
    val (enabledRow, enabledSwitch) = switchRow(
        p, "启用 Actions", "关闭后本仓库工作流不再运行", perms.bool("enabled") ?: false,
    )
    val (writeRow, writeSwitch) = switchRow(
        p, "默认 workflow 权限为写",
        "关 = read（只读），开 = write（GITHUB_TOKEN 可写仓库）",
        wfPerms.str("default_workflow_permissions") == "write",
    )
    val (approveRow, approveSwitch) = switchRow(
        p, "允许 Actions 创建并批准 PR",
        "can_approve_pull_request_reviews",
        wfPerms.bool("can_approve_pull_request_reviews") ?: false,
    )
    val saveBtn = primaryButton("保存 Actions 设置") {}
    saveBtn.setOnClickListener {
        val enabled = enabledSwitch.isChecked
        val write = writeSwitch.isChecked
        val approve = approveSwitch.isChecked
        confirm(
            "保存 Actions 设置",
            "Actions：${if (enabled) "启用" else "禁用"}\n" +
                "默认 workflow 权限：${if (write) "write" else "read"}\n" +
                "允许 Actions 创建并批准 PR：${if (approve) "是" else "否"}",
            confirmLabel = "保存",
        ) {
            saveBtn.isEnabled = false
            status.text = "正在保存 Actions 设置…"
            Thread {
                try {
                    // 启用时先开 Actions 再改 workflow 权限；禁用时反序，
                    // 避免在已禁用状态下改 workflow 权限被服务端拒绝。
                    if (enabled) {
                        api.setActionsEnabled(repo.owner, repo.name, true)
                        api.setWorkflowPermissions(
                            repo.owner, repo.name, if (write) "write" else "read", approve,
                        )
                    } else {
                        api.setWorkflowPermissions(
                            repo.owner, repo.name, if (write) "write" else "read", approve,
                        )
                        api.setActionsEnabled(repo.owner, repo.name, false)
                    }
                    val p2 = api.actionsPermissions(repo.owner, repo.name)
                    val w2 = api.workflowPermissions(repo.owner, repo.name)
                    runOnUiThread {
                        enabledSwitch.isChecked = p2.bool("enabled") ?: false
                        writeSwitch.isChecked =
                            w2.str("default_workflow_permissions") == "write"
                        approveSwitch.isChecked =
                            w2.bool("can_approve_pull_request_reviews") ?: false
                        status.text = "已保存并回读：Actions " +
                            (if (enabledSwitch.isChecked) "已启用" else "已禁用") +
                            " · 默认 workflow 权限 " +
                            (w2.str("default_workflow_permissions") ?: "未知") +
                            " · 允许 Actions 创建并批准 PR：" +
                            if (approveSwitch.isChecked) "是" else "否"
                    }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "保存失败：${e.message}" }
                } finally {
                    runOnUiThread { saveBtn.isEnabled = true }
                }
            }.start()
        }
    }
    val rows = mutableListOf<View>()
    perms.str("allowed_actions")?.let {
        rows.add(keyValueRow(p, "允许的 Actions 范围", "$it（本屏不修改此项）"))
    }
    rows.add(enabledRow)
    rows.add(writeRow)
    rows.add(approveRow)
    rows.add(LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        (saveBtn.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = 0
        addView(saveBtn)
    })
    return groupedSection(p, "仓库级设置", R.drawable.ic_check, rows)
}

// ---------- 手动触发 ----------

fun MainActivity.dispatchView(repo: Repo, workflow: Workflow): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "手动触发",
        "${workflow.name.ifBlank { workflow.path }} · ${workflow.path}",
    ))
    col.addView(groupedSection(p, "工作流", R.drawable.ic_play, listOf(
        keyValueRow(p, "路径", workflow.path, monoValue = true),
        keyValueRow(p, "状态", workflow.state),
        navRow(
            p, R.drawable.ic_note, "触发条件",
            "仅声明了 workflow_dispatch 的工作流可手动触发，否则服务端会报错。",
        ) {},
    )))
    val refInput = input(p, "分支或标签，如 main", initial = repo.defaultBranch, mono = true)
    val inputsInput = input(
        p, "每行一个 key=value，可空", mono = true, minLines = 4,
    )
    val status = textView("", 14f, p.textDim)
    val triggerBtn = primaryButton("手动触发") {}
    triggerBtn.setOnClickListener {
        val ref = refInput.text.toString().trim()
        if (ref.isEmpty()) {
            status.text = "ref 不能为空"
            return@setOnClickListener
        }
        val (inputs, parseError) = parseDispatchInputs(inputsInput.text.toString())
        if (parseError != null) {
            status.text = parseError
            return@setOnClickListener
        }
        // 确认框只列 inputs 的键，不回显值（值可能敏感）。
        confirm(
            "手动触发工作流",
            "工作流：${workflow.name.ifBlank { workflow.path }}\nref：$ref\n" +
                if (inputs.isEmpty()) "inputs：无"
                else "inputs 键：${inputs.keys.joinToString(", ")}",
            confirmLabel = "触发",
        ) {
            triggerBtn.isEnabled = false
            status.text = "正在触发…"
            Thread {
                try {
                    api.dispatchWorkflow(repo.owner, repo.name, workflow.id, ref, inputs)
                    runOnUiThread {
                        toast("已触发 ${workflow.name.ifBlank { workflow.path }}，运行稍后出现在最近运行中")
                        onBackPressed()
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        status.text = "触发失败：${e.message}"
                        triggerBtn.isEnabled = true
                    }
                }
            }.start()
        }
    }
    col.addView(card(p).apply {
        addView(fieldLabel(p, "ref（分支或标签）"))
        addView(refInput)
        addView(fieldLabel(p, "inputs（每行 key=value，布尔/数字也按文本写）"))
        addView(inputsInput)
        addView(spacer(10))
        addView(triggerBtn)
        addView(status)
    })
    return scroll
}

/** 解析 inputs 多行输入：空行跳过，值可含 =；格式错或键重复整批拒绝并指出该行。 */
private fun parseDispatchInputs(text: String): Pair<Map<String, String>, String?> {
    val out = LinkedHashMap<String, String>()
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        val eq = line.indexOf('=')
        if (eq <= 0) {
            return emptyMap<String, String>() to "inputs 格式不对：「$line」，应为每行一个 key=value"
        }
        val key = line.substring(0, eq).trim()
        if (key.isEmpty() || key.any { it.isWhitespace() }) {
            return emptyMap<String, String>() to "inputs 键不对：「$line」"
        }
        if (out.containsKey(key)) {
            return emptyMap<String, String>() to "inputs 键重复：$key"
        }
        out[key] = line.substring(eq + 1).trim()
    }
    return out to null
}

// ---------- 运行详情 ----------

fun MainActivity.runDetailView(repo: Repo, run: WorkflowRun): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val jobsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val artifactsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun loadJobs() {
        jobsHolder.removeAllViews()
        async(jobsHolder) { jobRows(repo, api.runJobs(repo.owner, repo.name, run.id)) }
    }
    fun loadArtifacts() {
        artifactsHolder.removeAllViews()
        async(artifactsHolder) {
            artifactRows(repo, api.runArtifacts(repo.owner, repo.name, run.id), status) {
                loadArtifacts()
            }
        }
    }
    fun reload() {
        loadJobs(); loadArtifacts()
    }

    col.addView(pageHeader(
        p, run.name.ifBlank { "运行 #${run.id}" },
        "分支 ${run.branch ?: "未知"} · 事件 ${run.event ?: "未知"} · 运行 ID ${run.id}",
    ))
    col.addView(heroCard(p).apply {
        addView(LinearLayout(this@runDetailView).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(textView(
                stateText(run.status, run.conclusion), 17f,
                stateColor(run.status, run.conclusion), bold = true,
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            })
            addView(badge(
                p, stateText(run.status, run.conclusion),
                when (run.conclusion ?: run.status) {
                    "success" -> p.successSoft
                    "failure", "timed_out", "startup_failure", "action_required" ->
                        p.dangerSoft
                    "in_progress", "queued", "waiting", "pending", "requested" ->
                        p.accentSoft
                    else -> p.surfaceMuted
                },
                stateColor(run.status, run.conclusion),
            ))
        })
        addView(spacer(6))
        addView(textView("创建 ${fmtRunTime(run.createdAt)}", 13f, p.textDim))
        addView(textView("上方为列表快照，状态变化请点刷新查看 jobs。", 12f, p.textDim))
    })

    col.addView(groupedSection(p, "操作", R.drawable.ic_play, listOf(
        navRow(p, R.drawable.ic_play, "刷新 jobs 与产物", "重新读取 jobs 与产物列表") { reload() },
        navRow(
            p, R.drawable.ic_code, "运行长尾",
            "详情 / 尝试 / 批准 / 待审部署 / 强制取消 / 删日志 / 用量",
        ) { push("运行长尾") { runTailView(repo, run) } },
        navRow(p, R.drawable.ic_circle, "取消运行", "仅排队中/运行中的运行可取消") {
            confirm(
                "取消运行",
                "取消运行 #${run.id}？仅排队中/运行中的运行可取消。",
                confirmLabel = "取消运行",
            ) {
                runBg(status, "正在请求取消…", {
                    api.cancelRun(repo.owner, repo.name, run.id)
                    "已请求取消（异步生效，稍后刷新查看）"
                }) { reload() }
            }
        },
        navRow(p, R.drawable.ic_download, "下载全部日志 zip", downloadEntrySubtitle()) {
            enqueueDownload(DownloadRecord(
                id = "", kind = DownloadKind.RUN_LOGS,
                owner = repo.owner, repo = repo.name, refId = run.id,
                fileName = "run-${run.id}-logs.zip",
            ))
        },
        navRow(p, R.drawable.ic_play, "重跑全部", "仅已完成的运行可重跑") {
            confirm(
                "重跑全部",
                "重跑运行 #${run.id} 的全部 job？仅已完成的运行可重跑。",
                confirmLabel = "重跑",
            ) {
                runBg(status, "正在请求重跑…", {
                    api.rerunRun(repo.owner, repo.name, run.id, failedOnly = false)
                    "已请求重跑全部（稍后刷新查看）"
                }) { reload() }
            }
        },
        navRow(p, R.drawable.ic_play, "重跑失败的 job", "无失败 job 时服务端会报错") {
            confirm(
                "重跑失败的 job",
                "只重跑运行 #${run.id} 中失败的 job？无失败 job 时服务端会报错。",
                confirmLabel = "重跑",
            ) {
                runBg(status, "正在请求重跑失败的 job…", {
                    api.rerunRun(repo.owner, repo.name, run.id, failedOnly = true)
                    "已请求重跑失败的 job（稍后刷新查看）"
                }) { reload() }
            }
        },
        navRow(p, R.drawable.ic_note, "删除运行", "删除运行及其日志与产物，不可恢复", danger = true) {
        confirm(
            "删除运行",
            "删除运行 #${run.id} 及其日志与产物？删除后不可恢复。",
            confirmLabel = "删除",
        ) {
            status.text = "正在删除运行…"
            Thread {
                try {
                    api.deleteRun(repo.owner, repo.name, run.id)
                    runOnUiThread {
                        toast("已删除运行 #${run.id}")
                        onBackPressed()
                    }
                } catch (e: Exception) {
                    runOnUiThread { status.text = "删除失败：${e.message}" }
                }
            }.start()
        }
        },
    )))
    col.addView(status)

    col.addView(groupLabel(p, "Jobs", R.drawable.ic_play))
    col.addView(jobsHolder)
    col.addView(groupLabel(p, "产物", R.drawable.ic_download))
    col.addView(artifactsHolder)
    reload()
    return scroll
}

private fun MainActivity.jobRows(repo: Repo, items: List<Job>): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) inner.addView(emptyState(p, "暂无 job"))
    for (job in items) {
        val rows = mutableListOf<View>()
        rows.add(keyValueRow(
            p, "状态", stateText(job.status, job.conclusion),
            valueColor = stateColor(job.status, job.conclusion),
        ))
        if (job.steps.isEmpty()) {
            rows.add(keyValueRow(p, "步骤", "暂无步骤记录"))
        } else {
            for (step in job.steps) {
                rows.add(keyValueRow(
                    p, "${step.number}. ${step.name}",
                    stateText(step.status, step.conclusion),
                    valueColor = stateColor(step.status, step.conclusion),
                ))
            }
        }
        rows.add(navRow(p, R.drawable.ic_note, "查看日志", "仅在本屏内存显示，不落盘") {
            push("job 日志") { jobLogView(repo, job) }
        })
        rows.add(navRow(p, R.drawable.ic_play, "Job 详情 / 重跑", "查看 job 详情或重跑") {
            push("Job 详情") { jobDetailView(repo, job.id) }
        })
        inner.addView(groupedSection(
            p, job.name.ifBlank { "job #${job.id}" }, R.drawable.ic_play, rows,
        ))
    }
    return inner
}

private fun MainActivity.artifactRows(
    repo: Repo, items: List<Artifact>, status: TextView, onChanged: () -> Unit,
): View {
    val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    if (items.isEmpty()) inner.addView(emptyState(p, "暂无产物"))
    for (artifact in items) {
        val rows = mutableListOf<View>()
        rows.add(keyValueRow(
            p, "大小 / 创建",
            "${fmtSize(artifact.sizeBytes)} · ${fmtRunTime(artifact.createdAt)}" +
                if (artifact.expired) " · 已过期" else "",
            valueColor = if (artifact.expired) p.danger else p.textDim,
        ))
        run {
            val deleteRow = navRow(
                p, R.drawable.ic_note, "删除产物", "删除后不可恢复", danger = true,
            ) {
                confirm(
                    "删除产物",
                    "删除产物「${artifact.name}」？删除后不可恢复。",
                    confirmLabel = "删除",
                ) {
                    runBg(status, "正在删除产物…", {
                        api.deleteArtifact(repo.owner, repo.name, artifact.id)
                        "已删除产物 ${artifact.name}"
                    }) { onChanged() }
                }
            }
            if (!artifact.expired) {
                rows.add(navRow(p, R.drawable.ic_download, "下载 zip", downloadEntrySubtitle()) {
                    enqueueDownload(DownloadRecord(
                        id = "", kind = DownloadKind.ARTIFACT,
                        owner = repo.owner, repo = repo.name, refId = artifact.id,
                        fileName = safeZipName(artifact.name),
                        totalBytes = artifact.sizeBytes,
                    ))
                })
            }
            rows.add(deleteRow)
        }
        inner.addView(groupedSection(p, artifact.name, R.drawable.ic_download, rows))
    }
    return inner
}

/** 单 job 日志屏：只内存显示不落盘；超上限截断并明示。 */
private fun MainActivity.jobLogView(repo: Repo, job: Job): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "job 日志", job.name.ifBlank { "job #${job.id}" }))
    col.addView(banner(
        p, "日志可能包含敏感信息，仅在本屏内存显示，不落盘；离开本屏即释放。",
        BannerKind.DANGER,
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val raw = api.jobLogs(repo.owner, repo.name, job.id)
            .replace(Regex("\u001B\\[[0-9;]*[A-Za-z]"), "")
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (raw.isEmpty()) {
            inner.addView(emptyState(p, "日志为空"))
        } else {
            if (raw.length > JOB_LOG_MAX_CHARS) {
                inner.addView(banner(
                    p,
                    "日志共 ${raw.length} 字符，仅显示前 $JOB_LOG_MAX_CHARS 字符（已截断）。" +
                        "完整日志请在运行详情下载全部日志 zip。",
                    BannerKind.WARNING,
                ))
            }
            inner.addView(groupLabel(p, "日志内容", R.drawable.ic_note))
            inner.addView(card(p).apply {
                addView(textView(raw.take(JOB_LOG_MAX_CHARS), 12f, p.text, mono = true))
            })
        }
        inner
    }
    return scroll
}

// ---------- 小工具 ----------

private fun MainActivity.stateColor(status: String, conclusion: String?): Int =
    when (conclusion ?: status) {
        "success" -> p.success
        "failure", "timed_out", "startup_failure", "action_required" -> p.danger
        "in_progress", "queued", "waiting", "pending", "requested" -> p.accent
        else -> p.textDim
    }

private fun stateText(status: String, conclusion: String?): String =
    if (conclusion.isNullOrBlank() || conclusion == status) status
    else "$status / $conclusion"

/** ISO8601 → "2026-12-19 12:34"；解析不了原样返回。 */
private fun fmtRunTime(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)

private fun fmtSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
}

/** 产物名 → 安全的 zip 建议文件名（只留字母数字与 ._-，其余换下划线）。 */
private fun safeZipName(name: String): String {
    val cleaned = name.map { c ->
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '.' || c == '_' || c == '-') c
        else '_'
    }.joinToString("").trim('.', '_').ifEmpty { "artifact" }
    return if (cleaned.endsWith(".zip", ignoreCase = true)) cleaned else "$cleaned.zip"
}
