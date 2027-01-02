package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Job
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.RunDetail
import com.prism.githubclient.api.RunnerDownload
import com.prism.githubclient.api.SelfHostedRunner
import com.prism.githubclient.api.Workflow
import com.prism.githubclient.api.WorkflowRun
import com.prism.githubclient.api.approveRun
import com.prism.githubclient.api.createOrUpdateFile
import com.prism.githubclient.api.deleteFile
import com.prism.githubclient.api.deleteRepoCache
import com.prism.githubclient.api.deleteRepoCachesByKey
import com.prism.githubclient.api.deleteRunLogs
import com.prism.githubclient.api.fileSha
import com.prism.githubclient.api.forceCancelRun
import com.prism.githubclient.api.jobDetail
import com.prism.githubclient.api.pendingDeployments
import com.prism.githubclient.api.repoActionsAccess
import com.prism.githubclient.api.repoArtifactRetention
import com.prism.githubclient.api.repoCacheRetentionLimit
import com.prism.githubclient.api.repoCacheStorageLimit
import com.prism.githubclient.api.repoCacheUsage
import com.prism.githubclient.api.repoCaches
import com.prism.githubclient.api.repoForkApproval
import com.prism.githubclient.api.repoForkPrivate
import com.prism.githubclient.api.repoRunnerDownloads
import com.prism.githubclient.api.repoRunnerRegistrationToken
import com.prism.githubclient.api.repoRunnerRemoveToken
import com.prism.githubclient.api.repoRunners
import com.prism.githubclient.api.deleteRepoRunner
import com.prism.githubclient.api.repoSelectedActions
import com.prism.githubclient.api.repositoryDispatch
import com.prism.githubclient.api.rerunJob
import com.prism.githubclient.api.reviewPendingDeployments
import com.prism.githubclient.api.runAttemptDetail
import com.prism.githubclient.api.runAttemptJobs
import com.prism.githubclient.api.runDetail
import com.prism.githubclient.api.runTiming
import com.prism.githubclient.api.setRepoActionsAccess
import com.prism.githubclient.api.setRepoActionsPermissions
import com.prism.githubclient.api.setRepoArtifactRetention
import com.prism.githubclient.api.setRepoCacheRetentionLimit
import com.prism.githubclient.api.setRepoCacheStorageLimit
import com.prism.githubclient.api.setRepoForkApproval
import com.prism.githubclient.api.setRepoForkPrivate
import com.prism.githubclient.api.setRepoSelectedActions
import com.prism.githubclient.api.setWorkflowEnabled
import com.prism.githubclient.api.workflowById
import com.prism.githubclient.api.workflowRunsOf
import com.prism.githubclient.api.workflowTiming
import com.prism.githubclient.api.actionsPermissions
import com.prism.githubclient.core.ActionsTailLogic
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.Json

/**
 * Actions 长尾屏（v0.18.0，仓库面）：工作流详情/启停/按工作流运行/文件增删改、
 * 运行详情/尝试/批准等待/强制取消/删日志/待审部署、单 Job 详情/重跑、
 * 权限细项、缓存、Runner、repository_dispatch、timing 用量。
 * 入口挂 Actions 主页与运行详情现有页；组织面在 OrgActionsScreens.kt。
 *
 * 纪律：工作流文件保存/删除红色输入确认；危险操作红色按钮+确认；
 * runner token 只内存展示一次不落盘（走普通后台线程，不进页面缓存双遍）；
 * 无权限如实显示服务端失败原因。
 */

// ---- 通用小件（组织面共用）----

/** 分组卡内边距行（说明/表单块），分隔线缩进与 navRow 对齐。组织面共用。 */
internal fun MainActivity.actPadRow(init: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        init()
    }

/** 分组卡内说明行。 */
internal fun MainActivity.actDescRow(text: String, color: Int = p.textDim): View =
    actPadRow { addView(textView(text, Palette.T_BODY_SMALL, color)) }

/** 分组卡内按钮行：按钮全宽胶囊，边距由行内边距承担。 */
internal fun MainActivity.actButtonRow(button: View): View = actPadRow {
    (button.layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = 0
    addView(button)
}

/** 运行状态彩色胶囊（成功绿/失败红/进行中蓝/其余灰）。 */
internal fun MainActivity.actStateBadge(status: String, conclusion: String?): View {
    val (bg, fg) = when (conclusion ?: status) {
        "success" -> p.successSoft to p.success
        "failure", "timed_out", "startup_failure", "action_required" ->
            p.dangerSoft to p.danger
        "in_progress", "queued", "waiting", "pending", "requested" ->
            p.accentSoft to p.accent
        else -> p.surfaceMuted to p.textDim
    }
    return badge(p, actStateText(status, conclusion), bg, fg)
}

/**
 * 循环选择行（row56）：左标签 + 右当前值彩色胶囊 + 箭头，点按切下一项。
 * 返回行视图与当前值读取器；无可选项时点按无动作、值为空串。
 */
internal fun MainActivity.actCyclePicker(
    label: String, options: List<Pair<String, String>>, initialValue: String? = null,
): Pair<View, () -> String> {
    var idx = options.indexOfFirst { it.first == initialValue }.coerceAtLeast(0)
    val valueBadge = badge(
        p, if (options.isEmpty()) "无可选项" else options[idx].second,
        p.accentSoft, p.accent,
    )
    val row = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(Palette.ROW_MIN_H)
        setPadding(dp(16), dp(10), dp(14), dp(10))
        background = rowPressedBg(p)
        isClickable = true
        isFocusable = true
        contentDescription = label
        tag = Palette.PAD_CARD_H
        addView(textView(label, Palette.T_BODY, p.text, maxLines = 2).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
        })
        addView(valueBadge.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { leftMargin = dp(12) }
        })
        addView(textView("›", 20f, p.textFaint).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(6), 0, 0, 0)
        })
        setOnClickListener {
            if (options.isEmpty()) return@setOnClickListener
            idx = (idx + 1) % options.size
            valueBadge.text = options[idx].second
        }
    }
    return row to { if (options.isEmpty()) "" else options[idx].first }
}

internal fun actFmtTime(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)

internal fun MainActivity.actStateColor(status: String, conclusion: String?): Int =
    when (conclusion ?: status) {
        "success" -> p.success
        "failure", "timed_out", "startup_failure", "action_required" -> p.danger
        "in_progress", "queued", "waiting", "pending", "requested" -> p.accent
        else -> p.textDim
    }

internal fun actStateText(status: String, conclusion: String?): String =
    if (conclusion.isNullOrBlank() || conclusion == status) status
    else "$status / $conclusion"

/** 区块加载失败卡：无权限/未开启如实报，不吞错。 */
internal fun MainActivity.actErrorCard(what: String, e: Exception): View =
    groupedSection(p, what, R.drawable.ic_health, listOf(
        actPadRow {
            addView(badge(p, "读取失败", p.dangerSoft, p.danger))
            addView(spacer(6))
            addView(textView("$what 读取失败：${e.message}", 14f, p.danger))
            addView(textView(
                "此区多需仓库/组织管理权限；无权限或功能未开启时服务端会拒绝。",
                13f, p.textDim,
            ))
        },
    ))

// ---- 长尾总入口（挂 Actions 主页）----

fun MainActivity.actionsTailHubView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "Actions 长尾",
        "${repo.fullName} · 以下功能多需仓库管理或 Actions 写权限；无权限时各页如实显示失败原因。",
    ))
    col.addView(groupedSection(p, "功能", R.drawable.ic_play, listOf(
        navRow(
            p, R.drawable.ic_key, "权限细项",
            "allowed actions/access/选定清单/保留期/fork 审批",
        ) { push("Actions 权限细项") { repoActionsPermsView(repo) } },
        navRow(p, R.drawable.ic_circle, "缓存", "用量、缓存列表/删除、存储与保留上限") {
            push("Actions 缓存") { repoCacheView(repo) }
        },
        navRow(
            p, R.drawable.ic_play, "自托管 Runner",
            "列表/删除、注册与移除 token、下载包信息",
        ) { push("自托管 Runner") { repoRunnersView(repo) } },
        navRow(
            p, R.drawable.ic_code, "repository_dispatch 触发",
            "按 event_type 触发声明了该事件的工作流",
        ) { push("repository_dispatch") { repoDispatchView(repo) } },
        navRow(
            p, R.drawable.ic_file, "新建工作流文件",
            "在 .github/workflows/ 下新建 .yml 并提交",
        ) { push("新建工作流文件") { workflowFileEditView(repo, null) } },
    )))
    col.addView(banner(
        p,
        "工作流启用/停用、按工作流看运行与用量：点 Actions 主页某个工作流的「详情」。" +
            "运行尝试/批准/待审部署：在运行详情点「运行长尾」。",
    ))
    return scroll
}

// ---- 工作流详情 ----

fun MainActivity.workflowDetailView(repo: Repo, workflow: Workflow): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val headHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val runsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val timingHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var runsPage = 1

    fun loadHead() {
        headHolder.removeAllViews()
        async(headHolder) {
            val wf = api.workflowById(repo.owner, repo.name, workflow.id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(LinearLayout(this@workflowDetailView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(textView(
                        wf.name.ifBlank { wf.path }, 17f, p.text, bold = true,
                    ).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                    })
                    addView(badge(
                        p, ActionsTailLogic.workflowStateLabel(wf.state),
                        if (wf.state == "active") p.successSoft else p.dangerSoft,
                        if (wf.state == "active") p.success else p.danger,
                    ))
                })
                addView(spacer(6))
                addView(textView(wf.path, 13f, p.textDim, mono = true))
            })
            val opRows = mutableListOf<View>()
            if (wf.state == "active") {
                opRows.add(navRow(
                    p, R.drawable.ic_circle, "停用工作流",
                    "停用后触发不再运行，手动触发也会被拒", danger = true,
                ) {
                    confirm(
                        "停用工作流",
                        "停用「${wf.name.ifBlank { wf.path }}」后其触发将不再运行，手动触发也会被拒。确认停用？",
                        confirmLabel = "停用",
                    ) {
                        runBg(status, "正在停用…", {
                            api.setWorkflowEnabled(repo.owner, repo.name, wf.id, false)
                            "已停用工作流"
                        }) { loadHead() }
                    }
                })
            } else {
                opRows.add(navRow(
                    p, R.drawable.ic_play, "启用工作流", "启用后触发恢复运行",
                ) {
                    confirm(
                        "启用工作流",
                        "启用「${wf.name.ifBlank { wf.path }}」后其触发恢复运行。确认启用？",
                        confirmLabel = "启用",
                    ) {
                        runBg(status, "正在启用…", {
                            api.setWorkflowEnabled(repo.owner, repo.name, wf.id, true)
                            "已启用工作流"
                        }) { loadHead() }
                    }
                })
            }
            opRows.add(navRow(
                p, R.drawable.ic_play, "手动触发", "填写 ref 与 inputs 后触发运行",
            ) { push("手动触发") { dispatchView(repo, wf) } })
            if (ActionsTailLogic.isWorkflowPath(wf.path)) {
                opRows.add(navRow(
                    p, R.drawable.ic_file, "编辑工作流文件", "编辑 YAML 并提交（红色确认）",
                ) { push("编辑工作流文件") { workflowFileEditView(repo, wf.path) } })
            }
            inner.addView(groupedSection(p, "操作", R.drawable.ic_play, opRows))
            inner
        }
    }
    fun loadRuns() {
        runsHolder.removeAllViews()
        async(runsHolder) {
            val items = api.workflowRunsOf(repo.owner, repo.name, workflow.id, runsPage)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无运行记录"))
            } else {
                val runRows = mutableListOf<View>()
                for (run in items) {
                    runRows.add(navRow(
                        p, R.drawable.ic_play, run.name.ifBlank { "运行 #${run.id}" },
                        "${run.branch ?: ""} · ${run.event ?: ""} · ${actFmtTime(run.createdAt)}",
                        trailing = actStateText(run.status, run.conclusion),
                    ) { push("运行详情") { runDetailView(repo, run) } })
                }
                if (items.size >= 30) {
                    runRows.add(navRow(
                        p, R.drawable.ic_note, "下一页运行", "查看更早的运行记录",
                    ) { runsPage++; loadRuns() })
                }
                if (runsPage > 1) {
                    runRows.add(navRow(
                        p, R.drawable.ic_note, "回到第一页", "回到最近的运行记录",
                    ) { runsPage = 1; loadRuns() })
                }
                inner.addView(groupedSection(
                    p, "运行记录（${items.size}）", R.drawable.ic_note, runRows,
                ))
            }
            inner
        }
    }
    fun loadTiming() {
        timingHolder.removeAllViews()
        async(timingHolder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val timing = api.workflowTiming(repo.owner, repo.name, workflow.id)
                val lines = ActionsTailLogic.timingLines(timing)
                inner.addView(groupedSection(
                    p, "用量明细", R.drawable.ic_bar,
                    if (lines.isEmpty()) listOf(keyValueRow(p, "用量", "暂无数据"))
                    else lines.map { actDescRow(it, p.text) },
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("工作流用量", e))
            }
            inner
        }
    }

    col.addView(pageHeader(
        p, workflow.name.ifBlank { workflow.path }, "${repo.fullName} · ${workflow.path}",
    ))
    col.addView(headHolder)
    col.addView(status)
    col.addView(groupLabel(p, "该工作流的运行", R.drawable.ic_note))
    col.addView(runsHolder)
    col.addView(groupLabel(p, "用量（timing）", R.drawable.ic_bar))
    col.addView(timingHolder)
    loadHead(); loadRuns(); loadTiming()
    return scroll
}

// ---- 工作流文件增删改（经 contents，红色确认）----

fun MainActivity.workflowFileEditView(repo: Repo, existingPath: String?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(
        p, if (existingPath == null) "新建工作流文件" else "编辑工作流文件",
        "${repo.fullName} · .github/workflows/",
    ))
    col.addView(banner(
        p,
        "工作流文件提交后可能立即触发 Actions 运行，并以仓库权限执行其中命令。" +
            "保存与删除都要输入文件名红色确认。需要 Workflows 写权限。",
        BannerKind.DANGER,
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val branch0 = repo.defaultBranch
            val existingText: String?
            val existingSha: String?
            if (existingPath != null) {
                existingSha = api.fileSha(repo.owner, repo.name, existingPath, branch0)
                existingText = if (existingSha == null) null
                else api.fileText(repo.owner, repo.name, existingPath, branch0)
            } else {
                existingSha = null
                existingText = null
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(groupedSection(p, "文件", R.drawable.ic_file, listOf(
                keyValueRow(
                    p, "状态",
                    when {
                        existingPath == null -> "新建工作流文件"
                        existingText == null -> "$existingPath 在分支 $branch0 上不存在，保存将新建。"
                        else -> "编辑 $existingPath（sha ${(existingSha ?: "").take(12)}）"
                    },
                ),
            )))
            val pathInput = input(
                p, "文件名，如 build.yml", existingPath ?: "", mono = true,
            )
            if (existingPath != null) pathInput.isEnabled = false
            val branchInput = input(p, "分支", branch0, mono = true)
            val editor = input(
                p, "工作流 YAML 内容", existingText ?: "", mono = true, minLines = 14,
            )
            val messageInput = input(
                p, "提交信息",
                if (existingPath == null) "ci: add workflow" else "ci: update workflow",
                mono = true,
            )
            inner.addView(groupLabel(p, "路径与内容", R.drawable.ic_code))
            inner.addView(card(p).apply {
                addView(fieldLabel(p, "路径（.github/workflows/ 直下 .yml/.yaml）"))
                addView(pathInput)
                addView(fieldLabel(p, "分支"))
                addView(branchInput)
                addView(fieldLabel(p, "内容（YAML，空格缩进，不能用 Tab）"))
                addView(editor)
                addView(spacer(8))
                addView(ghostButton("用模板填充编辑器（覆盖当前内容）") {
                    val name = pathInput.text.toString()
                        .substringAfterLast('/').substringBeforeLast('.')
                    editor.setText(ActionsTailLogic.workflowTemplate(name))
                    status.text = "已生成模板，可继续编辑后保存"
                })
                addView(fieldLabel(p, "提交信息"))
                addView(messageInput)
            })
            inner.addView(dangerButton(p, "保存工作流文件") {
                val path = ActionsTailLogic.normalizeWorkflowPath(
                    pathInput.text.toString(),
                )
                if (path == null) {
                    status.text = "路径非法：只允许 .github/workflows/ 直下单个 .yml/.yaml 文件"
                    return@dangerButton
                }
                val text = editor.text.toString()
                ActionsTailLogic.validateWorkflowYaml(text)?.let {
                    status.text = "校验未通过：$it"
                    return@dangerButton
                }
                val branch = branchInput.text.toString().trim()
                if (branch.isEmpty()) {
                    status.text = "分支不能为空"
                    return@dangerButton
                }
                val message = messageInput.text.toString().trim()
                    .ifEmpty { "ci: update workflow" }
                val fileName = path.substringAfterLast('/')
                confirmTyped(
                    "保存工作流文件",
                    "将向 ${repo.fullName} 分支 $branch 提交 $path。\n" +
                        "提交后可能立即触发 Actions，并以仓库权限执行其中命令。",
                    fileName, "保存",
                ) {
                    runBg(status, "正在保存工作流文件…", {
                        // 保存前重取 sha 做乐观锁：他人已改则服务端拒绝，不覆盖
                        val sha = api.fileSha(repo.owner, repo.name, path, branch)
                        api.createOrUpdateFile(
                            repo.owner, repo.name, path,
                            text.toByteArray(Charsets.UTF_8), message, branch, sha,
                        )
                        "已保存 $path 到分支 $branch"
                    }) { load() }
                }
            })
            if (existingPath != null && existingText != null) {
                inner.addView(dangerButton(p, "删除工作流文件") {
                    val branch = branchInput.text.toString().trim()
                        .ifEmpty { branch0 }
                    val message = messageInput.text.toString().trim()
                        .ifEmpty { "ci: remove workflow" }
                    val fileName = existingPath.substringAfterLast('/')
                    confirmTyped(
                        "删除工作流文件",
                        "将从 ${repo.fullName} 分支 $branch 删除 $existingPath。\n" +
                            "删除后该工作流不再触发；历史运行记录保留。",
                        fileName, "删除",
                    ) {
                        runBg(status, "正在删除工作流文件…", {
                            val sha = api.fileSha(
                                repo.owner, repo.name, existingPath, branch,
                            ) ?: throw IllegalStateException("文件已不存在")
                            api.deleteFile(
                                repo.owner, repo.name, existingPath, sha, message, branch,
                            )
                            "已删除 $existingPath"
                        }) { load() }
                    }
                })
            }
            inner
        }
    }
    load()
    return scroll
}

// ---- 运行长尾（详情/尝试/批准/强制取消/删日志/用量）----

fun MainActivity.runTailView(repo: Repo, run: WorkflowRun): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val headHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val attemptHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val timingHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var selectedAttempt = 0L

    fun loadAttempt(attempt: Long) {
        selectedAttempt = attempt
        attemptHolder.removeAllViews()
        async(attemptHolder) {
            val detail = api.runAttemptDetail(repo.owner, repo.name, run.id, attempt)
            val jobs = api.runAttemptJobs(repo.owner, repo.name, run.id, attempt)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(groupedSection(p, "尝试 #$attempt", R.drawable.ic_play, listOf(
                keyValueRow(
                    p, "状态", actStateText(detail.run.status, detail.run.conclusion),
                    valueColor = actStateColor(detail.run.status, detail.run.conclusion),
                ),
                keyValueRow(p, "开始", actFmtTime(detail.runStartedAt)),
                keyValueRow(p, "更新", actFmtTime(detail.updatedAt)),
            )))
            if (jobs.isEmpty()) inner.addView(emptyState(p, "该尝试暂无 job"))
            for (job in jobs) inner.addView(actJobCard(repo, job))
            inner.addView(groupedSection(p, "日志", R.drawable.ic_download, listOf(
                navRow(p, R.drawable.ic_download, "下载该尝试日志 zip", downloadEntrySubtitle()) {
                enqueueDownload(DownloadRecord(
                    id = "", kind = DownloadKind.RUN_LOGS,
                    owner = repo.owner, repo = repo.name, refId = run.id,
                    aux1 = attempt.toString(),
                    fileName = "run-${run.id}-attempt-$attempt-logs.zip",
                ))
                },
            )))
            inner
        }
    }

    fun loadHead() {
        headHolder.removeAllViews()
        async(headHolder) {
            val detail = api.runDetail(repo.owner, repo.name, run.id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(actRunDetailCard(detail))
            val attempts = ActionsTailLogic.attemptNumbers(detail.runAttempt)
            if (attempts.size > 1 || detail.runAttempt > 1) {
                val (picker, value) = actCyclePicker(
                    "尝试号（点击切换）",
                    attempts.map { it.toString() to "尝试 #$it" },
                    detail.runAttempt.toString(),
                )
                inner.addView(groupedSection(p, "查看尝试", R.drawable.ic_note, listOf(
                    picker,
                    navRow(p, R.drawable.ic_note, "查看所选尝试", "加载所选尝试的详情与 Jobs") {
                        loadAttempt(value().toLongOrNull() ?: detail.runAttempt)
                    },
                )))
            }
            if (selectedAttempt == 0L) {
                // 首次进入默认展示当前尝试（post 到主线程再加载，避免嵌套 async）
                attemptHolder.post { loadAttempt(detail.runAttempt.coerceAtLeast(1)) }
            }
            inner
        }
    }
    fun loadTiming() {
        timingHolder.removeAllViews()
        async(timingHolder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val timing = api.runTiming(repo.owner, repo.name, run.id)
                val lines = ActionsTailLogic.timingLines(timing)
                inner.addView(groupedSection(
                    p, "用量明细", R.drawable.ic_bar,
                    if (lines.isEmpty()) listOf(keyValueRow(p, "用量", "暂无数据"))
                    else lines.map { actDescRow(it, p.text) },
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("运行用量", e))
            }
            inner
        }
    }

    col.addView(pageHeader(
        p, "运行长尾",
        "${run.name.ifBlank { "运行 #${run.id}" }} · ${repo.fullName}",
    ))
    col.addView(headHolder)
    val runOpRows = mutableListOf<View>()
    runOpRows.add(navRow(
        p, R.drawable.ic_play, "刷新详情与用量", "重新读取运行详情与 timing",
    ) { loadHead(); loadTiming() })
    runOpRows.add(navRow(
        p, R.drawable.ic_check, "批准等待中的运行（fork PR）",
        "批准后将执行外部贡献者代码",
    ) {
        confirm(
            "批准运行",
            "批准运行 #${run.id}？仅等待审批的 fork PR 运行可批准，批准后将执行外部贡献者代码。",
            confirmLabel = "批准",
        ) {
            runBg(status, "正在批准…", {
                api.approveRun(repo.owner, repo.name, run.id)
                "已批准运行 #${run.id}"
            }) { loadHead() }
        }
    })
    runOpRows.add(navRow(
        p, R.drawable.ic_check, "待审部署（环境审批）", "批准或拒绝等待中的环境部署",
    ) { push("待审部署") { pendingDeploymentsView(repo, run.id) } })
    runOpRows.add(navRow(
        p, R.drawable.ic_circle, "强制取消运行",
        "普通取消长时间无效时使用，运行将被终止", danger = true,
    ) {
        confirm(
            "强制取消运行",
            "强制取消运行 #${run.id}？普通取消长时间无效时使用，运行将被终止。",
            confirmLabel = "强制取消",
        ) {
            runBg(status, "正在强制取消…", {
                api.forceCancelRun(repo.owner, repo.name, run.id)
                "已请求强制取消运行 #${run.id}"
            }) { loadHead() }
        }
    })
    runOpRows.add(navRow(
        p, R.drawable.ic_note, "删除运行日志",
        "运行记录与产物保留，日志删除后不可恢复", danger = true,
    ) {
        confirm(
            "删除运行日志",
            "删除运行 #${run.id} 的全部日志？运行记录与产物保留，日志删除后不可恢复。",
            confirmLabel = "删除日志",
        ) {
            runBg(status, "正在删除日志…", {
                api.deleteRunLogs(repo.owner, repo.name, run.id)
                "已删除运行 #${run.id} 的日志"
            })
        }
    })
    col.addView(groupedSection(p, "操作", R.drawable.ic_play, runOpRows))
    col.addView(status)
    col.addView(groupLabel(p, "尝试详情与 Jobs", R.drawable.ic_note))
    col.addView(attemptHolder)
    col.addView(groupLabel(p, "用量（timing）", R.drawable.ic_bar))
    col.addView(timingHolder)
    loadHead(); loadTiming()
    return scroll
}

private fun MainActivity.actRunDetailCard(detail: RunDetail): View = heroCard(p).apply {
    val run = detail.run
    addView(LinearLayout(this@actRunDetailCard).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(textView(
            run.name.ifBlank { "运行 #${run.id}" }, 17f, p.text, bold = true,
        ).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
        })
        addView(actStateBadge(run.status, run.conclusion))
    })
    addView(spacer(6))
    val lines = listOfNotNull(
        "运行号 #${detail.runNumber} · 当前尝试 #${detail.runAttempt} · 运行 ID ${run.id}",
        "分支 ${run.branch ?: "未知"} · 事件 ${run.event ?: "未知"}",
        detail.headSha?.let { "提交 ${it.take(12)}" },
        detail.actor?.let { "触发者 $it" },
        detail.triggeringActor?.takeIf { it != detail.actor }?.let { "实际触发 $it" },
        "创建 ${actFmtTime(run.createdAt)} · 更新 ${actFmtTime(detail.updatedAt)}",
    )
    lines.forEach { addView(textView(it, 13f, p.textDim)) }
}

internal fun MainActivity.actJobCard(repo: Repo, job: Job): View {
    val rows = mutableListOf<View>()
    rows.add(keyValueRow(
        p, "状态", actStateText(job.status, job.conclusion),
        valueColor = actStateColor(job.status, job.conclusion),
    ))
    job.runnerName?.takeIf { it.isNotBlank() }?.let {
        rows.add(keyValueRow(p, "Runner", it))
    }
    if (job.labels.isNotEmpty()) {
        rows.add(keyValueRow(p, "标签", job.labels.joinToString(", ")))
    }
    job.startedAt?.let { rows.add(keyValueRow(p, "开始", actFmtTime(it))) }
    job.completedAt?.let { rows.add(keyValueRow(p, "结束", actFmtTime(it))) }
    if (job.steps.isEmpty()) {
        rows.add(keyValueRow(p, "步骤", "暂无步骤记录"))
    } else {
        for (step in job.steps) {
            rows.add(keyValueRow(
                p, "${step.number}. ${step.name}",
                actStateText(step.status, step.conclusion),
                valueColor = actStateColor(step.status, step.conclusion),
            ))
        }
    }
    rows.add(navRow(p, R.drawable.ic_play, "Job 详情 / 重跑", "查看 job 详情或单独重跑") {
        push("Job 详情") { jobDetailView(repo, job.id) }
    })
    return groupedSection(
        p, job.name.ifBlank { "job #${job.id}" }, R.drawable.ic_play, rows,
    )
}

// ---- 单 Job 详情/重跑 ----

fun MainActivity.jobDetailView(repo: Repo, jobId: Long): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val job = api.jobDetail(repo.owner, repo.name, jobId)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(actJobCard(repo, job))
            inner
        }
    }
    col.addView(pageHeader(p, "Job 详情", "job #$jobId · ${repo.fullName}"))
    col.addView(holder)
    val jobOpRows = mutableListOf<View>()
    jobOpRows.add(navRow(p, R.drawable.ic_play, "刷新 Job 详情", "重新读取 job 状态与步骤") {
        load()
    })
    jobOpRows.add(navRow(
        p, R.drawable.ic_play, "重跑该 Job", "仅已完成运行中的 job 可单独重跑",
    ) {
        confirm(
            "重跑 Job",
            "重跑 job #$jobId？仅已完成运行中的 job 可单独重跑。",
            confirmLabel = "重跑",
        ) {
            runBg(status, "正在请求重跑…", {
                api.rerunJob(repo.owner, repo.name, jobId)
                "已请求重跑 job #$jobId（稍后刷新查看）"
            }) { load() }
        }
    })
    col.addView(groupedSection(p, "操作", R.drawable.ic_play, jobOpRows))
    col.addView(status)
    col.addView(banner(p, "查看该 Job 日志：在运行详情的 Jobs 列表点「查看日志」。"))
    load()
    return scroll
}

// ---- 待审部署 ----

fun MainActivity.pendingDeploymentsView(repo: Repo, runId: Long): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.pendingDeployments(repo.owner, repo.name, runId)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(
                    p, "暂无待审部署（运行未在等待环境审批，或已处理）。",
                ))
            }
            val commentInput = input(p, "审批备注（可空）")
            for (item in items) {
                val deployRows = mutableListOf<View>()
                if (item.waitTimerMinutes > 0) {
                    deployRows.add(keyValueRow(
                        p, "等待计时", "${item.waitTimerMinutes} 分钟",
                    ))
                }
                if (item.reviewers.isNotEmpty()) {
                    deployRows.add(keyValueRow(
                        p, "评审人", item.reviewers.joinToString(", "),
                    ))
                }
                deployRows.add(keyValueRow(
                    p, "审批权限",
                    if (item.canApprove) "当前账号可审批"
                    else "当前账号不可审批（服务端标记）",
                    valueColor = if (item.canApprove) p.success else p.danger,
                ))
                deployRows.add(actButtonRow(
                    primaryButton("批准部署到 ${item.environmentName}") {
                        confirm(
                            "批准部署",
                            "批准运行 #$runId 部署到环境「${item.environmentName}」？批准后部署将继续执行。",
                            confirmLabel = "批准",
                        ) {
                            runBg(status, "正在批准…", {
                                api.reviewPendingDeployments(
                                    repo.owner, repo.name, runId,
                                    listOf(item.environmentId), "approved",
                                    commentInput.text.toString(),
                                )
                                "已批准部署到 ${item.environmentName}"
                            }) { load() }
                        }
                    },
                ))
                deployRows.add(actButtonRow(
                    dangerButton(p, "拒绝部署到 ${item.environmentName}") {
                        confirm(
                            "拒绝部署",
                            "拒绝运行 #$runId 部署到环境「${item.environmentName}」？该部署将被取消。",
                            confirmLabel = "拒绝",
                        ) {
                            runBg(status, "正在拒绝…", {
                                api.reviewPendingDeployments(
                                    repo.owner, repo.name, runId,
                                    listOf(item.environmentId), "rejected",
                                    commentInput.text.toString(),
                                )
                                "已拒绝部署到 ${item.environmentName}"
                            }) { load() }
                        }
                    },
                ))
                inner.addView(groupedSection(
                    p,
                    "环境 ${item.environmentName.ifBlank { "#${item.environmentId}" }}",
                    R.drawable.ic_check, deployRows,
                ))
            }
            if (items.isNotEmpty()) {
                inner.addView(groupLabel(p, "审批备注", R.drawable.ic_text))
                inner.addView(card(p).apply {
                    addView(fieldLabel(p, "审批备注 comment"))
                    addView(commentInput)
                })
            }
            inner
        }
    }
    col.addView(pageHeader(
        p, "待审部署",
        "运行 #$runId 等待环境审批的部署。批准后部署继续，拒绝后该部署取消。",
    ))
    col.addView(groupedSection(p, "操作", R.drawable.ic_check, listOf(
        navRow(p, R.drawable.ic_check, "刷新待审部署", "重新读取待审环境部署") { load() },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- repository_dispatch ----

fun MainActivity.repoDispatchView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "repository_dispatch", repo.fullName))
    col.addView(banner(
        p,
        "向 ${repo.fullName} 发送 repository_dispatch 事件。" +
            "只有声明了 on: repository_dispatch（可带 types 过滤）的工作流会被触发，" +
            "且只在默认分支上生效。",
    ))
    val eventInput = input(p, "event_type，如 deploy-prod", mono = true)
    val payloadInput = input(
        p, "client_payload JSON 对象（可空，顶层至多 10 属性）",
        mono = true, minLines = 5,
    )
    col.addView(groupLabel(p, "事件", R.drawable.ic_code))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "event_type"))
        addView(eventInput)
        addView(fieldLabel(p, "client_payload（JSON 对象，可空）"))
        addView(payloadInput)
    })
    col.addView(primaryButton("发送 repository_dispatch") {
            val eventType = eventInput.text.toString().trim()
            ActionsTailLogic.validateEventType(eventType)?.let {
                status.text = it
                return@primaryButton
            }
            val payload = try {
                ActionsTailLogic.parseClientPayload(payloadInput.text.toString())
            } catch (e: Exception) {
                status.text = e.message
                return@primaryButton
            }
            // 确认框只列 payload 键，不回显值（值可能敏感）
            confirm(
                "发送 repository_dispatch",
                "仓库：${repo.fullName}\nevent_type：$eventType\n" +
                    if (payload == null) "client_payload：无"
                    else "client_payload 键：${payload.map.keys.joinToString(", ")}",
                confirmLabel = "发送",
            ) {
                runBg(status, "正在发送…", {
                    api.repositoryDispatch(repo.owner, repo.name, eventType, payload)
                    "已发送 $eventType，匹配的工作流稍后出现在最近运行中"
                })
            }
    })
    col.addView(status)
    return scroll
}

// ---- 权限细项共享卡（仓库/组织）----

internal fun MainActivity.actSelectedActionsCard(
    status: TextView,
    get: () -> Json.Obj,
    set: (Boolean, Boolean, List<String>) -> Unit,
    reload: () -> Unit,
): View {
    val obj = try {
        get()
    } catch (e: Exception) {
        return actErrorCard("选定 Actions 清单", e)
    }
    val (ghRow, ghSwitch) = switchRow(
        p, "允许 GitHub 官方 Actions", "github_owned_allowed（actions/*、github/*）",
        obj.bool("github_owned_allowed") ?: false,
    )
    val (verRow, verSwitch) = switchRow(
        p, "允许已验证创作者 Actions", "verified_allowed",
        obj.bool("verified_allowed") ?: false,
    )
    val patterns = obj.arr("patterns_allowed")
        .mapNotNull { (it as? Json.Str)?.value }
    val patternsInput = input(
        p, "每行一个模式，如 actions/* 或 owner/repo@*",
        patterns.joinToString("\n"), mono = true, minLines = 4,
    )
    return groupedSection(p, "选定 Actions 清单", R.drawable.ic_key, listOf(
        actDescRow("仅当 allowed_actions = selected 时生效；清单外 Actions 将被拒绝运行。"),
        ghRow,
        verRow,
        actPadRow {
            addView(fieldLabel(p, "允许模式 patterns_allowed（每行一个）"))
            addView(patternsInput)
        },
        actButtonRow(primaryButton("保存选定清单") {
            val parsed = ActionsTailLogic.parsePatterns(patternsInput.text.toString())
            if (parsed == null) {
                status.text = "模式清单格式不对：每行一个模式，不能含空格"
                return@primaryButton
            }
            confirm(
                "保存选定清单",
                "官方 Actions：${if (ghSwitch.isChecked) "允许" else "不允许"}\n" +
                    "已验证创作者：${if (verSwitch.isChecked) "允许" else "不允许"}\n" +
                    "模式 ${parsed.size} 条",
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存选定清单…", {
                    set(ghSwitch.isChecked, verSwitch.isChecked, parsed)
                    "已保存选定 Actions 清单"
                }) { reload() }
            }
        }),
    ))
}

internal fun MainActivity.actRetentionCard(
    status: TextView,
    get: () -> Json.Obj,
    set: (Long) -> Unit,
    reload: () -> Unit,
): View {
    val obj = try {
        get()
    } catch (e: Exception) {
        return actErrorCard("产物与日志保留期", e)
    }
    val daysInput = input(
        p, "保留天数", (obj.long("days") ?: 90).toString(), mono = true,
    )
    return groupedSection(p, "产物与日志保留期", R.drawable.ic_note, listOf(
        keyValueRow(p, "当前保留期", "${obj.long("days") ?: "未知"} 天"),
        actDescRow("调小后超期产物/日志将被清理。"),
        actPadRow {
            addView(fieldLabel(p, "保留天数 days"))
            addView(daysInput)
        },
        actButtonRow(primaryButton("保存保留期") {
            val days = daysInput.text.toString().trim().toLongOrNull()
            if (days == null) {
                status.text = "保留天数必须是整数"
                return@primaryButton
            }
            ActionsTailLogic.validateRetentionDays(days)?.let {
                status.text = it
                return@primaryButton
            }
            confirm(
                "保存保留期",
                "产物与日志保留 $days 天。调小可能立即清理超期内容，确认保存？",
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存保留期…", {
                    set(days)
                    "已保存保留期 $days 天"
                }) { reload() }
            }
        }),
    ))
}

internal fun MainActivity.actForkApprovalCard(
    status: TextView,
    get: () -> Json.Obj,
    set: (String) -> Unit,
    reload: () -> Unit,
): View {
    val obj = try {
        get()
    } catch (e: Exception) {
        return actErrorCard("fork PR 审批策略", e)
    }
    val (picker, value) = actCyclePicker(
        "审批策略 approval_policy（点击切换）",
        ActionsTailLogic.forkApprovalOptions, obj.str("approval_policy"),
    )
    return groupedSection(p, "fork PR 贡献者审批", R.drawable.ic_person, listOf(
        actDescRow(
            "公开仓 fork PR 工作流运行前是否需维护者批准。" +
                "当前：${ActionsTailLogic.labelOf(ActionsTailLogic.forkApprovalOptions, obj.str("approval_policy"))}",
        ),
        picker,
        actButtonRow(primaryButton("保存审批策略") {
            confirm(
                "保存审批策略",
                "fork PR 审批策略改为：\n${ActionsTailLogic.labelOf(ActionsTailLogic.forkApprovalOptions, value())}",
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存审批策略…", {
                    set(value())
                    "已保存 fork PR 审批策略"
                }) { reload() }
            }
        }),
    ))
}

internal fun MainActivity.actForkPrivateCard(
    status: TextView,
    get: () -> Json.Obj,
    set: (Boolean, Boolean, Boolean, Boolean?) -> Unit,
    reload: () -> Unit,
): View {
    val obj = try {
        get()
    } catch (e: Exception) {
        return actErrorCard("私有仓 fork 工作流设置", e)
    }
    val (runRow, runSwitch) = switchRow(
        p, "运行 fork PR 工作流",
        "run_workflows_from_fork_pull_requests",
        obj.bool("run_workflows_from_fork_pull_requests") ?: false,
    )
    val (tokenRow, tokenSwitch) = switchRow(
        p, "向 fork 工作流发送写令牌",
        "send_write_tokens_to_workflows（高风险：外部代码拿到写权限令牌）",
        obj.bool("send_write_tokens_to_workflows") ?: false,
    )
    val (secretRow, secretSwitch) = switchRow(
        p, "向 fork 工作流发送 Secrets/Variables",
        "send_secrets_and_variables（高风险：密钥暴露给外部代码）",
        obj.bool("send_secrets_and_variables") ?: false,
    )
    val requireApproval = obj.bool("require_approval_for_fork_pr_workflows")
    val approvalPair = if (requireApproval != null) {
        switchRow(
            p, "fork PR 工作流需审批",
            "require_approval_for_fork_pr_workflows", requireApproval,
        )
    } else null
    val forkRows = mutableListOf<View>()
    forkRows.add(actDescRow(
        "控制私有/内部仓 fork PR 是否运行工作流及是否下发令牌与密钥。" +
            "后两项打开等于把写权限/密钥交给外部代码，请慎重。",
        p.danger,
    ))
    forkRows.add(runRow)
    forkRows.add(tokenRow)
    forkRows.add(secretRow)
    approvalPair?.let { forkRows.add(it.first) }
    forkRows.add(actButtonRow(dangerButton(p, "保存 fork 工作流设置") {
            confirm(
                "保存 fork 工作流设置",
                "运行 fork 工作流：${if (runSwitch.isChecked) "是" else "否"}\n" +
                    "发送写令牌：${if (tokenSwitch.isChecked) "是" else "否"}\n" +
                    "发送 Secrets/Variables：${if (secretSwitch.isChecked) "是" else "否"}" +
                    (approvalPair?.let {
                        "\n需审批：${if (it.second.isChecked) "是" else "否"}"
                    } ?: ""),
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存…", {
                    set(
                        runSwitch.isChecked, tokenSwitch.isChecked,
                        secretSwitch.isChecked, approvalPair?.second?.isChecked,
                    )
                    "已保存私有仓 fork 工作流设置"
                }) { reload() }
            }
    }))
    return groupedSection(p, "私有仓 fork PR 工作流", R.drawable.ic_key, forkRows)
}

internal fun MainActivity.actWorkflowPermCard(
    status: TextView,
    get: () -> Json.Obj,
    set: (String, Boolean) -> Unit,
    reload: () -> Unit,
): View {
    val obj = try {
        get()
    } catch (e: Exception) {
        return actErrorCard("默认 workflow 权限", e)
    }
    val (writeRow, writeSwitch) = switchRow(
        p, "默认 workflow 权限为写",
        "关 = read（只读），开 = write（GITHUB_TOKEN 可写）",
        obj.str("default_workflow_permissions") == "write",
    )
    val (approveRow, approveSwitch) = switchRow(
        p, "允许 Actions 创建并批准 PR",
        "can_approve_pull_request_reviews",
        obj.bool("can_approve_pull_request_reviews") ?: false,
    )
    return groupedSection(p, "默认 workflow 权限", R.drawable.ic_check, listOf(
        writeRow,
        approveRow,
        actButtonRow(primaryButton("保存 workflow 权限") {
            confirm(
                "保存 workflow 权限",
                "默认权限：${if (writeSwitch.isChecked) "write" else "read"}\n" +
                    "允许 Actions 创建并批准 PR：${if (approveSwitch.isChecked) "是" else "否"}",
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存…", {
                    set(
                        if (writeSwitch.isChecked) "write" else "read",
                        approveSwitch.isChecked,
                    )
                    "已保存默认 workflow 权限"
                }) { reload() }
            }
        }),
    ))
}

// ---- 仓库权限细项页 ----

fun MainActivity.repoActionsPermsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            // 总开关 + allowed_actions + SHA 钉版
            try {
                val perms = api.actionsPermissions(repo.owner, repo.name)
                val (enabledRow, enabledSwitch) = switchRow(
                    p, "启用 Actions", "关闭后本仓库工作流不再运行",
                    perms.bool("enabled") ?: false,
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
                        "sha_pinning_required（只允许完整提交 SHA 引用的 Actions）",
                        shaPinning,
                    )
                } else null
                val totalRows = mutableListOf<View>()
                totalRows.add(enabledRow)
                totalRows.add(allowedPicker)
                shaPair?.let { totalRows.add(it.first) }
                totalRows.add(actButtonRow(primaryButton("保存总开关与允许范围") {
                        confirm(
                            "保存 Actions 权限",
                            "Actions：${if (enabledSwitch.isChecked) "启用" else "禁用"}\n" +
                                "allowed_actions：${allowedValue()}" +
                                (shaPair?.let {
                                    "\n要求钉 SHA：${if (it.second.isChecked) "是" else "否"}"
                                } ?: ""),
                            confirmLabel = "保存",
                        ) {
                            runBg(status, "正在保存…", {
                                api.setRepoActionsPermissions(
                                    repo.owner, repo.name, enabledSwitch.isChecked,
                                    allowedValue(), shaPair?.second?.isChecked,
                                )
                                "已保存 Actions 总开关与允许范围"
                            }) { load() }
                        }
                }))
                inner.addView(groupedSection(
                    p, "Actions 总开关与允许范围", R.drawable.ic_play, totalRows,
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("Actions 总开关", e))
            }
            // access（仅仓库面）
            try {
                val access = api.repoActionsAccess(repo.owner, repo.name)
                val (picker, value) = actCyclePicker(
                    "访问级别 access_level（点击切换）",
                    ActionsTailLogic.accessLevelOptions, access.str("access_level"),
                )
                inner.addView(groupedSection(
                    p, "仓库外工作流访问级别", R.drawable.ic_repo, listOf(
                        actDescRow(
                            "其他仓库的可复用工作流访问本仓的范围。当前：" +
                                ActionsTailLogic.labelOf(
                                    ActionsTailLogic.accessLevelOptions,
                                    access.str("access_level"),
                                ),
                        ),
                        picker,
                        actButtonRow(primaryButton("保存访问级别") {
                        confirm(
                            "保存访问级别",
                            "access_level 改为 ${value()}，确认保存？",
                            confirmLabel = "保存",
                        ) {
                            runBg(status, "正在保存…", {
                                api.setRepoActionsAccess(repo.owner, repo.name, value())
                                "已保存访问级别"
                            }) { load() }
                        }
                        }),
                    ),
                ))
            } catch (e: Exception) {
                inner.addView(actErrorCard("访问级别", e))
            }
            inner.addView(actSelectedActionsCard(
                status,
                get = { api.repoSelectedActions(repo.owner, repo.name) },
                set = { gh, ver, patterns ->
                    api.setRepoSelectedActions(repo.owner, repo.name, gh, ver, patterns)
                },
                reload = { load() },
            ))
            inner.addView(actRetentionCard(
                status,
                get = { api.repoArtifactRetention(repo.owner, repo.name) },
                set = { days -> api.setRepoArtifactRetention(repo.owner, repo.name, days) },
                reload = { load() },
            ))
            inner.addView(actForkApprovalCard(
                status,
                get = { api.repoForkApproval(repo.owner, repo.name) },
                set = { policy -> api.setRepoForkApproval(repo.owner, repo.name, policy) },
                reload = { load() },
            ))
            inner.addView(actForkPrivateCard(
                status,
                get = { api.repoForkPrivate(repo.owner, repo.name) },
                set = { run, token, secret, approval ->
                    api.setRepoForkPrivate(
                        repo.owner, repo.name, run, token, secret, approval,
                    )
                },
                reload = { load() },
            ))
            inner
        }
    }
    col.addView(pageHeader(
        p, "Actions 权限细项",
        "${repo.fullName} · 需要仓库管理（Administration）权限；保存后自动回读。",
    ))
    col.addView(groupedSection(p, "操作", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_key, "刷新权限细项", "重新读取全部权限细项") { load() },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- 缓存共享卡 ----

internal fun MainActivity.actCacheLimitsCard(
    status: TextView,
    getStorage: () -> Json.Obj,
    setStorage: (Long) -> Unit,
    getRetention: () -> Json.Obj,
    setRetention: (Long) -> Unit,
    reload: () -> Unit,
): View {
    val storage = try {
        getStorage()
    } catch (e: Exception) {
        return actErrorCard("缓存上限", e)
    }
    val retention = try {
        getRetention()
    } catch (e: Exception) {
        return actErrorCard("缓存上限", e)
    }
    val gbInput = input(
        p, "存储上限 GB", (storage.long("max_cache_size_gb") ?: 10).toString(),
        mono = true,
    )
    val daysInput = input(
        p, "保留上限天数",
        (retention.long("max_cache_retention_days") ?: 7).toString(), mono = true,
    )
    return groupedSection(p, "缓存上限", R.drawable.ic_circle, listOf(
        keyValueRow(
            p, "当前上限",
            "存储 ${storage.long("max_cache_size_gb") ?: "未知"} GB · " +
                "保留 ${retention.long("max_cache_retention_days") ?: "未知"} 天",
        ),
        actDescRow("组织/企业策略可能限制可设范围，超限服务端会拒绝。"),
        actPadRow {
            addView(fieldLabel(p, "存储上限 max_cache_size_gb"))
            addView(gbInput)
            addView(fieldLabel(p, "保留上限 max_cache_retention_days"))
            addView(daysInput)
        },
        actButtonRow(primaryButton("保存缓存上限") {
            val gb = gbInput.text.toString().trim().toLongOrNull()
            val days = daysInput.text.toString().trim().toLongOrNull()
            if (gb == null || days == null) {
                status.text = "上限必须是整数"
                return@primaryButton
            }
            ActionsTailLogic.validateCacheSizeGb(gb)?.let {
                status.text = it
                return@primaryButton
            }
            ActionsTailLogic.validateCacheRetentionDays(days)?.let {
                status.text = it
                return@primaryButton
            }
            confirm(
                "保存缓存上限",
                "存储上限 $gb GB · 保留上限 $days 天。调小可能触发缓存淘汰，确认保存？",
                confirmLabel = "保存",
            ) {
                runBg(status, "正在保存缓存上限…", {
                    setStorage(gb)
                    setRetention(days)
                    "已保存缓存上限"
                }) { reload() }
            }
        }),
    ))
}

// ---- 仓库缓存页 ----

fun MainActivity.repoCacheView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val usageHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val listHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val keyInput = input(p, "按 key 过滤（可空）", mono = true)
    val refInput = input(p, "按 ref 过滤，如 refs/heads/main（可空）", mono = true)

    fun loadUsage() {
        usageHolder.removeAllViews()
        async(usageHolder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            try {
                val usage = api.repoCacheUsage(repo.owner, repo.name)
                inner.addView(groupedSection(p, "缓存用量", R.drawable.ic_circle, listOf(
                    keyValueRow(
                        p, "活跃缓存",
                        "${usage.long("active_caches_count") ?: 0} 个 · " +
                            ActionsTailLogic.fmtBytes(
                                usage.long("active_caches_size_in_bytes") ?: 0,
                            ),
                    ),
                    actDescRow("用量约 5 分钟刷新一次。"),
                )))
            } catch (e: Exception) {
                inner.addView(actErrorCard("缓存用量", e))
            }
            inner.addView(actCacheLimitsCard(
                status,
                getStorage = { api.repoCacheStorageLimit(repo.owner, repo.name) },
                setStorage = { gb -> api.setRepoCacheStorageLimit(repo.owner, repo.name, gb) },
                getRetention = { api.repoCacheRetentionLimit(repo.owner, repo.name) },
                setRetention = { days ->
                    api.setRepoCacheRetentionLimit(repo.owner, repo.name, days)
                },
                reload = { loadUsage() },
            ))
            inner
        }
    }
    fun loadList() {
        listHolder.removeAllViews()
        val key = keyInput.text.toString()
        val ref = refInput.text.toString()
        async(listHolder) {
            val items = api.repoCaches(repo.owner, repo.name, key, ref)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无缓存"))
            } else {
                val cacheRows = mutableListOf<View>()
                for (entry in items) {
                    cacheRows.add(actPadRow {
                        addView(textView(entry.key, 14f, p.text, bold = true, mono = true))
                        addView(textView(
                            "${ActionsTailLogic.fmtBytes(entry.sizeBytes)} · ${entry.ref ?: ""}\n" +
                                "创建 ${actFmtTime(entry.createdAt)} · " +
                                "最近访问 ${actFmtTime(entry.lastAccessedAt)}",
                            13f, p.textDim,
                        ))
                    })
                    cacheRows.add(navRow(
                        p, R.drawable.ic_circle, "删除该缓存",
                        entry.key, trailing = "删除", danger = true,
                    ) {
                        confirm(
                            "删除缓存",
                            "删除缓存「${entry.key}」？删除后下次运行需重新生成。",
                            confirmLabel = "删除",
                        ) {
                            runBg(status, "正在删除缓存…", {
                                api.deleteRepoCache(repo.owner, repo.name, entry.id)
                                "已删除缓存 ${entry.key}"
                            }) { loadList(); loadUsage() }
                        }
                    })
                }
                inner.addView(groupedSection(
                    p, "缓存（${items.size}）", R.drawable.ic_circle, cacheRows,
                ))
            }
            inner
        }
    }

    col.addView(pageHeader(p, "Actions 缓存", repo.fullName))
    col.addView(usageHolder)
    col.addView(groupLabel(p, "缓存列表", R.drawable.ic_circle))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "key 过滤"))
        addView(keyInput)
        addView(fieldLabel(p, "ref 过滤"))
        addView(refInput)
    })
    col.addView(groupedSection(p, "查询与删除", R.drawable.ic_search, listOf(
        navRow(p, R.drawable.ic_search, "按条件查询", "按上方 key / ref 过滤缓存列表") {
            loadList()
        },
        navRow(
            p, R.drawable.ic_circle, "按 key 删除缓存",
            "删除上方 key 的全部缓存", danger = true,
        ) {
            val key = keyInput.text.toString().trim()
            if (key.isEmpty()) {
                status.text = "先填写要删除的缓存 key"
                return@navRow
            }
            confirm(
                "按 key 删除缓存",
                "删除 key 为「$key」的全部缓存" +
                    (refInput.text.toString().trim().takeIf { it.isNotEmpty() }
                        ?.let { "（ref $it）" } ?: "") + "？",
                confirmLabel = "删除",
            ) {
                runBg(status, "正在按 key 删除…", {
                    val count = api.deleteRepoCachesByKey(
                        repo.owner, repo.name, key, refInput.text.toString(),
                    )
                    if (count >= 0) "已删除 $count 个缓存" else "已请求按 key 删除缓存"
                }) { loadList(); loadUsage() }
            }
        },
    )))
    col.addView(listHolder)
    col.addView(status)
    loadUsage(); loadList()
    return scroll
}

// ---- Runner 共享屏 ----

/**
 * Runner 管理屏（仓库/组织共用）：列表/删除、注册/移除 token 一次性展示、
 * 下载包信息。token 生成走普通后台线程只执行一次，不进页面缓存。
 */
internal fun MainActivity.actRunnersView(
    title: String,
    list: () -> List<SelfHostedRunner>,
    delete: (Long) -> Unit,
    registrationToken: () -> Pair<String, String?>,
    removeToken: () -> Pair<String, String?>,
    downloads: () -> List<RunnerDownload>,
): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val listHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val tokenHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val downloadsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun loadList() {
        listHolder.removeAllViews()
        async(listHolder) {
            val items = list()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(
                    p, "暂无自托管 Runner（GitHub 托管 Runner 不在此列）。",
                ))
            } else {
                val runnerRows = mutableListOf<View>()
                for (runner in items) {
                    runnerRows.add(actPadRow {
                        addView(LinearLayout(this@actRunnersView).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            addView(textView(
                                runner.name.ifBlank { "Runner #${runner.id}" },
                                16f, p.text, bold = true,
                            ).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                )
                            })
                            addView(badge(
                                p, runner.status,
                                if (runner.status == "online") p.successSoft
                                else p.surfaceMuted,
                                if (runner.status == "online") p.success else p.textDim,
                            ))
                        })
                        addView(textView(
                            "${runner.os} · " + if (runner.busy) "忙碌中" else "空闲",
                            14f, p.textDim,
                        ))
                        if (runner.labels.isNotEmpty()) {
                            addView(textView(
                                "标签 ${runner.labels.joinToString(", ")}",
                                13f, p.textDim, mono = true,
                            ))
                        }
                    })
                    runnerRows.add(navRow(
                        p, R.drawable.ic_play, "删除该 Runner",
                        runner.name, trailing = "删除", danger = true,
                    ) {
                        confirm(
                            "删除 Runner",
                            "删除 Runner「${runner.name}」？其上正在运行的 job 将被终止，" +
                                "需在机器上重新注册才能恢复。",
                            confirmLabel = "删除",
                        ) {
                            runBg(status, "正在删除 Runner…", {
                                delete(runner.id)
                                "已删除 Runner ${runner.name}"
                            }) { loadList() }
                        }
                    })
                }
                inner.addView(groupedSection(
                    p, "Runner（${items.size}）", R.drawable.ic_play, runnerRows,
                ))
            }
            inner
        }
    }
    fun loadDownloads() {
        downloadsHolder.removeAllViews()
        async(downloadsHolder) {
            val items = downloads()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无下载包信息"))
            } else {
                inner.addView(groupedSection(
                    p, "下载包（${items.size}）", R.drawable.ic_download,
                    items.map { d ->
                        actPadRow {
                            addView(textView(
                                "${d.os} / ${d.architecture}", 15f, p.text, bold = true,
                            ))
                            addView(textView(d.filename, 13f, p.textDim, mono = true))
                            d.sha256?.let {
                                addView(textView("SHA256 $it", 12f, p.textDim, mono = true))
                            }
                        }
                    },
                ))
            }
            inner
        }
    }
    fun showToken(kindLabel: String, fetch: () -> Pair<String, String?>) {
        tokenHolder.removeAllViews()
        status.text = "正在生成$kindLabel…"
        Thread {
            try {
                val (token, expiresAt) = fetch()
                runOnUiThread {
                    status.text = ""
                    tokenHolder.removeAllViews()
                    tokenHolder.addView(heroCard(p).apply {
                        addView(LinearLayout(this@actRunnersView).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            addView(textView(kindLabel, 16f, p.danger, bold = true).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                )
                            })
                            addView(badge(p, "只展示一次", p.dangerSoft, p.danger))
                        })
                        addView(textView(
                            "只展示这一次，不保存。过期时间 ${actFmtTime(expiresAt)}。" +
                                "请立即在 Runner 机器上使用，离开本页后无法再查看。",
                            13f, p.danger,
                        ))
                        addView(textView(token, 14f, p.text, mono = true).apply {
                            setTextIsSelectable(true)
                        })
                        addView(spacer(6))
                        addView(ghostButton("清除展示") { tokenHolder.removeAllViews() })
                    })
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "生成失败：${e.message}" }
            }
        }.start()
    }

    col.addView(pageHeader(
        p, title,
        "需要管理权限。注册 token 用于在自有机器上把 Runner 注册进来。",
    ))
    col.addView(groupedSection(p, "操作", R.drawable.ic_play, listOf(
        navRow(p, R.drawable.ic_play, "刷新 Runner 列表", "重新读取自托管 Runner 列表") {
            loadList()
        },
    )))
    col.addView(listHolder)
    col.addView(groupLabel(p, "注册 / 移除 token", R.drawable.ic_key))
    col.addView(card(p).apply {
        addView(textView(
            "token 有效期约 1 小时，只展示一次且不保存；生成新 token 不影响已注册 Runner。",
            13f, p.textDim,
        ))
        addView(spacer(8))
        addView(primaryButton("生成注册 token") {
            confirm(
                "生成注册 token",
                "生成新的 Runner 注册 token？只展示一次，请准备好立即使用。",
                confirmLabel = "生成",
            ) { showToken("注册 token", registrationToken) }
        })
        addView(ghostButton("生成移除 token") {
            confirm(
                "生成移除 token",
                "生成 Runner 移除 token（在 Runner 机器上执行 config remove 时使用）？" +
                    "只展示一次。",
                confirmLabel = "生成",
            ) { showToken("移除 token", removeToken) }
        })
    })
    col.addView(tokenHolder)
    col.addView(status)
    col.addView(groupLabel(p, "Runner 下载包信息", R.drawable.ic_download))
    col.addView(banner(
        p,
        "只展示官方包名与校验和，不在本应用内下载；请在 Runner 机器上从 GitHub 官方渠道获取并核对 SHA256。",
    ))
    col.addView(downloadsHolder)
    loadList(); loadDownloads()
    return scroll
}

fun MainActivity.repoRunnersView(repo: Repo): View = actRunnersView(
    title = "${repo.fullName} 自托管 Runner",
    list = { api.repoRunners(repo.owner, repo.name) },
    delete = { id -> api.deleteRepoRunner(repo.owner, repo.name, id) },
    registrationToken = { api.repoRunnerRegistrationToken(repo.owner, repo.name) },
    removeToken = { api.repoRunnerRemoveToken(repo.owner, repo.name) },
    downloads = { api.repoRunnerDownloads(repo.owner, repo.name) },
)
