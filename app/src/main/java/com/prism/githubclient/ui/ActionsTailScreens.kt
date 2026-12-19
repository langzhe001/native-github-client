package com.prism.githubclient.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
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

internal fun MainActivity.actCyclePicker(
    label: String, options: List<Pair<String, String>>, initialValue: String? = null,
): Pair<View, () -> String> {
    var idx = options.indexOfFirst { it.first == initialValue }.coerceAtLeast(0)
    val btn = ghostButton(if (options.isEmpty()) "无可选项" else options[idx].second) {}
    btn.setOnClickListener {
        if (options.isEmpty()) return@setOnClickListener
        idx = (idx + 1) % options.size
        btn.text = options[idx].second
    }
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(fieldLabel(p, label))
    col.addView(btn)
    return col to { if (options.isEmpty()) "" else options[idx].first }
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
internal fun MainActivity.actErrorCard(what: String, e: Exception): View = card(p).apply {
    addView(textView("$what 读取失败：${e.message}", 14f, p.danger))
    addView(textView(
        "此区多需仓库/组织管理权限；无权限或功能未开启时服务端会拒绝。",
        13f, p.textDim,
    ))
}

// ---- 长尾总入口（挂 Actions 主页）----

fun MainActivity.actionsTailHubView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "${repo.fullName} · 以下功能多需仓库管理或 Actions 写权限；无权限时各页如实显示失败原因。",
        14f, p.textDim,
    ))
    col.addView(spacer(10))
    val entries = listOf(
        Triple("权限细项", "allowed actions/access/选定清单/保留期/fork 审批", {
            push("Actions 权限细项") { repoActionsPermsView(repo) }
        }),
        Triple("缓存", "用量、缓存列表/删除、存储与保留上限", {
            push("Actions 缓存") { repoCacheView(repo) }
        }),
        Triple("自托管 Runner", "列表/删除、注册与移除 token、下载包信息", {
            push("自托管 Runner") { repoRunnersView(repo) }
        }),
        Triple("repository_dispatch 触发", "按 event_type 触发声明了该事件的工作流", {
            push("repository_dispatch") { repoDispatchView(repo) }
        }),
        Triple("新建工作流文件", "在 .github/workflows/ 下新建 .yml 并提交", {
            push("新建工作流文件") { workflowFileEditView(repo, null) }
        }),
    )
    for ((title, desc, action) in entries) {
        col.addView(card(p).apply {
            addView(textView(title, 16f, p.text, bold = true))
            addView(textView(desc, 14f, p.textDim))
            setOnClickListener { action() }
        })
    }
    col.addView(textView(
        "工作流启用/停用、按工作流看运行与用量：点 Actions 主页某个工作流的「详情」。" +
            "运行尝试/批准/待审部署：在运行详情点「运行长尾」。",
        13f, p.textDim,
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
            inner.addView(card(p).apply {
                addView(textView(wf.name.ifBlank { wf.path }, 17f, p.text, bold = true))
                addView(textView(wf.path, 13f, p.textDim, mono = true))
                addView(textView(
                    ActionsTailLogic.workflowStateLabel(wf.state), 14f,
                    if (wf.state == "active") p.success else p.danger, bold = true,
                ))
            })
            if (wf.state == "active") {
                inner.addView(dangerButton(p, "停用工作流") {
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
                inner.addView(primaryButton("启用工作流") {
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
            inner.addView(ghostButton("手动触发") {
                push("手动触发") { dispatchView(repo, wf) }
            })
            if (ActionsTailLogic.isWorkflowPath(wf.path)) {
                inner.addView(ghostButton("编辑工作流文件") {
                    push("编辑工作流文件") { workflowFileEditView(repo, wf.path) }
                })
            }
            inner
        }
    }
    fun loadRuns() {
        runsHolder.removeAllViews()
        async(runsHolder) {
            val items = api.workflowRunsOf(repo.owner, repo.name, workflow.id, runsPage)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(textView("暂无运行记录", 15f, p.textDim))
            for (run in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        run.name.ifBlank { "运行 #${run.id}" }, 15f, p.text, bold = true,
                    ))
                    addView(textView(
                        "${actStateText(run.status, run.conclusion)} · ${run.branch ?: ""} · " +
                            "${run.event ?: ""} · ${actFmtTime(run.createdAt)}",
                        13f, actStateColor(run.status, run.conclusion),
                    ))
                    setOnClickListener { push("运行详情") { runDetailView(repo, run) } }
                })
            }
            if (items.size >= 30) {
                inner.addView(ghostButton("下一页运行") { runsPage++; loadRuns() })
            }
            if (runsPage > 1) {
                inner.addView(ghostButton("回到第一页") { runsPage = 1; loadRuns() })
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
                inner.addView(card(p).apply {
                    ActionsTailLogic.timingLines(timing).forEach {
                        addView(textView(it, 14f, p.text))
                    }
                })
            } catch (e: Exception) {
                inner.addView(actErrorCard("工作流用量", e))
            }
            inner
        }
    }

    col.addView(headHolder)
    col.addView(status)
    col.addView(sectionTitle(p, "该工作流的运行"))
    col.addView(runsHolder)
    col.addView(sectionTitle(p, "用量（timing）"))
    col.addView(timingHolder)
    loadHead(); loadRuns(); loadTiming()
    return scroll
}

// ---- 工作流文件增删改（经 contents，红色确认）----

fun MainActivity.workflowFileEditView(repo: Repo, existingPath: String?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(card(p).apply {
        addView(textView(
            "工作流文件提交后可能立即触发 Actions 运行，并以仓库权限执行其中命令。" +
                "保存与删除都要输入文件名红色确认。需要 Workflows 写权限。",
            14f, p.danger,
        ))
    })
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
            inner.addView(card(p).apply {
                addView(textView(
                    when {
                        existingPath == null -> "新建工作流文件"
                        existingText == null -> "$existingPath 在分支 $branch0 上不存在，保存将新建。"
                        else -> "编辑 $existingPath（sha ${(existingSha ?: "").take(12)}）"
                    },
                    15f, p.text, bold = true,
                ))
            })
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
            inner.addView(fieldLabel(p, "路径（.github/workflows/ 直下 .yml/.yaml）"))
            inner.addView(pathInput)
            inner.addView(fieldLabel(p, "分支"))
            inner.addView(branchInput)
            inner.addView(fieldLabel(p, "内容（YAML，空格缩进，不能用 Tab）"))
            inner.addView(editor)
            inner.addView(ghostButton("用模板填充编辑器（覆盖当前内容）") {
                val name = pathInput.text.toString()
                    .substringAfterLast('/').substringBeforeLast('.')
                editor.setText(ActionsTailLogic.workflowTemplate(name))
                status.text = "已生成模板，可继续编辑后保存"
            })
            inner.addView(fieldLabel(p, "提交信息"))
            inner.addView(messageInput)
            inner.addView(spacer(8))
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
            inner.addView(card(p).apply {
                addView(textView(
                    "尝试 #$attempt · ${actStateText(detail.run.status, detail.run.conclusion)}",
                    15f, actStateColor(detail.run.status, detail.run.conclusion), bold = true,
                ))
                addView(textView(
                    "开始 ${actFmtTime(detail.runStartedAt)} · 更新 ${actFmtTime(detail.updatedAt)}",
                    13f, p.textDim,
                ))
            })
            if (jobs.isEmpty()) inner.addView(textView("该尝试暂无 job", 15f, p.textDim))
            for (job in jobs) inner.addView(actJobCard(repo, job))
            inner.addView(ghostButton("下载该尝试日志 zip") {
                enqueueDownload(DownloadRecord(
                    id = "", kind = DownloadKind.RUN_LOGS,
                    owner = repo.owner, repo = repo.name, refId = run.id,
                    aux1 = attempt.toString(),
                    fileName = "run-${run.id}-attempt-$attempt-logs.zip",
                ))
            })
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
                inner.addView(fieldLabel(p, "查看尝试（点击切换）"))
                val (picker, value) = actCyclePicker(
                    "尝试号",
                    attempts.map { it.toString() to "尝试 #$it" },
                    detail.runAttempt.toString(),
                )
                inner.addView(picker)
                inner.addView(ghostButton("查看所选尝试") {
                    loadAttempt(value().toLongOrNull() ?: detail.runAttempt)
                })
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
                inner.addView(card(p).apply {
                    ActionsTailLogic.timingLines(timing).forEach {
                        addView(textView(it, 14f, p.text))
                    }
                })
            } catch (e: Exception) {
                inner.addView(actErrorCard("运行用量", e))
            }
            inner
        }
    }

    col.addView(headHolder)
    col.addView(sectionTitle(p, "操作"))
    col.addView(ghostButton("刷新详情与用量") { loadHead(); loadTiming() })
    col.addView(ghostButton("批准等待中的运行（fork PR）") {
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
    col.addView(ghostButton("待审部署（环境审批）") {
        push("待审部署") { pendingDeploymentsView(repo, run.id) }
    })
    col.addView(dangerButton(p, "强制取消运行") {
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
    col.addView(dangerButton(p, "删除运行日志") {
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
    col.addView(status)
    col.addView(sectionTitle(p, "尝试详情与 Jobs"))
    col.addView(attemptHolder)
    col.addView(sectionTitle(p, "用量（timing）"))
    col.addView(timingHolder)
    loadHead(); loadTiming()
    return scroll
}

private fun MainActivity.actRunDetailCard(detail: RunDetail): View = card(p).apply {
    val run = detail.run
    addView(textView(run.name.ifBlank { "运行 #${run.id}" }, 17f, p.text, bold = true))
    addView(textView(
        actStateText(run.status, run.conclusion), 14f,
        actStateColor(run.status, run.conclusion), bold = true,
    ))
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

internal fun MainActivity.actJobCard(repo: Repo, job: Job): View = card(p).apply {
    addView(textView(job.name.ifBlank { "job #${job.id}" }, 15f, p.text, bold = true))
    addView(textView(
        actStateText(job.status, job.conclusion), 13f,
        actStateColor(job.status, job.conclusion),
    ))
    val meta = listOfNotNull(
        job.runnerName?.takeIf { it.isNotBlank() }?.let { "Runner $it" },
        job.labels.takeIf { it.isNotEmpty() }?.joinToString(", ", "标签 "),
        job.startedAt?.let { "开始 ${actFmtTime(it)}" },
        job.completedAt?.let { "结束 ${actFmtTime(it)}" },
    )
    meta.forEach { addView(textView(it, 13f, p.textDim)) }
    if (job.steps.isEmpty()) {
        addView(textView("暂无步骤记录", 13f, p.textDim))
    } else {
        for (step in job.steps) {
            addView(textView(
                "${step.number}. ${step.name} — ${actStateText(step.status, step.conclusion)}",
                13f, actStateColor(step.status, step.conclusion),
            ))
        }
    }
    addView(spacer(6))
    addView(ghostButton("Job 详情 / 重跑") {
        push("Job 详情") { jobDetailView(repo, job.id) }
    })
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
    col.addView(holder)
    col.addView(ghostButton("刷新 Job 详情") { load() })
    col.addView(ghostButton("重跑该 Job") {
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
    col.addView(status)
    col.addView(textView(
        "查看该 Job 日志：在运行详情的 Jobs 列表点「查看日志」。",
        13f, p.textDim,
    ))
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
                inner.addView(textView(
                    "暂无待审部署（运行未在等待环境审批，或已处理）。",
                    15f, p.textDim,
                ))
            }
            val commentInput = input(p, "审批备注（可空）")
            for (item in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "环境 ${item.environmentName.ifBlank { "#${item.environmentId}" }}",
                        16f, p.text, bold = true,
                    ))
                    val lines = listOfNotNull(
                        if (item.waitTimerMinutes > 0)
                            "等待计时 ${item.waitTimerMinutes} 分钟" else null,
                        item.reviewers.takeIf { it.isNotEmpty() }
                            ?.joinToString(", ", "评审人 "),
                        if (item.canApprove) "当前账号可审批"
                        else "当前账号不可审批（服务端标记）",
                    )
                    lines.forEach { addView(textView(it, 13f, p.textDim)) }
                    addView(spacer(6))
                    addView(primaryButton("批准部署到 ${item.environmentName}") {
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
                    })
                    addView(dangerButton(p, "拒绝部署到 ${item.environmentName}") {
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
                    })
                })
            }
            if (items.isNotEmpty()) {
                inner.addView(fieldLabel(p, "审批备注 comment"))
                inner.addView(commentInput)
            }
            inner
        }
    }
    col.addView(textView(
        "运行 #$runId 等待环境审批的部署。批准后部署继续，拒绝后该部署取消。",
        14f, p.textDim,
    ))
    col.addView(ghostButton("刷新待审部署") { load() })
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- repository_dispatch ----

fun MainActivity.repoDispatchView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(card(p).apply {
        addView(textView(
            "向 ${repo.fullName} 发送 repository_dispatch 事件。" +
                "只有声明了 on: repository_dispatch（可带 types 过滤）的工作流会被触发，" +
                "且只在默认分支上生效。",
            14f, p.textDim,
        ))
    })
    val eventInput = input(p, "event_type，如 deploy-prod", mono = true)
    val payloadInput = input(
        p, "client_payload JSON 对象（可空，顶层至多 10 属性）",
        mono = true, minLines = 5,
    )
    col.addView(card(p).apply {
        addView(fieldLabel(p, "event_type"))
        addView(eventInput)
        addView(fieldLabel(p, "client_payload（JSON 对象，可空）"))
        addView(payloadInput)
        addView(spacer(10))
        addView(primaryButton("发送 repository_dispatch") {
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
        addView(status)
    })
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
    return card(p).apply {
        addView(textView("选定 Actions 清单", 16f, p.text, bold = true))
        addView(textView(
            "仅当 allowed_actions = selected 时生效；清单外 Actions 将被拒绝运行。",
            13f, p.textDim,
        ))
        addView(ghRow)
        addView(verRow)
        addView(fieldLabel(p, "允许模式 patterns_allowed（每行一个）"))
        addView(patternsInput)
        addView(spacer(8))
        addView(primaryButton("保存选定清单") {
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
        })
    }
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
    return card(p).apply {
        addView(textView("产物与日志保留期", 16f, p.text, bold = true))
        addView(textView(
            "当前 ${obj.long("days") ?: "未知"} 天。调小后超期产物/日志将被清理。",
            13f, p.textDim,
        ))
        addView(fieldLabel(p, "保留天数 days"))
        addView(daysInput)
        addView(spacer(8))
        addView(primaryButton("保存保留期") {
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
        })
    }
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
    return card(p).apply {
        addView(textView("fork PR 贡献者审批", 16f, p.text, bold = true))
        addView(textView(
            "公开仓 fork PR 工作流运行前是否需维护者批准。" +
                "当前：${ActionsTailLogic.labelOf(ActionsTailLogic.forkApprovalOptions, obj.str("approval_policy"))}",
            13f, p.textDim,
        ))
        addView(picker)
        addView(primaryButton("保存审批策略") {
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
        })
    }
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
    return card(p).apply {
        addView(textView("私有仓 fork PR 工作流", 16f, p.text, bold = true))
        addView(textView(
            "控制私有/内部仓 fork PR 是否运行工作流及是否下发令牌与密钥。" +
                "后两项打开等于把写权限/密钥交给外部代码，请慎重。",
            13f, p.danger,
        ))
        addView(runRow)
        addView(tokenRow)
        addView(secretRow)
        approvalPair?.let { addView(it.first) }
        addView(spacer(8))
        addView(dangerButton(p, "保存 fork 工作流设置") {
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
        })
    }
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
    return card(p).apply {
        addView(textView("默认 workflow 权限", 16f, p.text, bold = true))
        addView(writeRow)
        addView(approveRow)
        addView(spacer(8))
        addView(primaryButton("保存 workflow 权限") {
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
        })
    }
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
                inner.addView(card(p).apply {
                    addView(textView("Actions 总开关与允许范围", 16f, p.text, bold = true))
                    addView(enabledRow)
                    addView(allowedPicker)
                    shaPair?.let { addView(it.first) }
                    addView(primaryButton("保存总开关与允许范围") {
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
                    })
                })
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
                inner.addView(card(p).apply {
                    addView(textView("仓库外工作流访问级别", 16f, p.text, bold = true))
                    addView(textView(
                        "其他仓库的可复用工作流访问本仓的范围。当前：" +
                            ActionsTailLogic.labelOf(
                                ActionsTailLogic.accessLevelOptions,
                                access.str("access_level"),
                            ),
                        13f, p.textDim,
                    ))
                    addView(picker)
                    addView(primaryButton("保存访问级别") {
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
                    })
                })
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
    col.addView(textView(
        "${repo.fullName} · 需要仓库管理（Administration）权限；保存后自动回读。",
        14f, p.textDim,
    ))
    col.addView(ghostButton("刷新权限细项") { load() })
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
    return card(p).apply {
        addView(textView("缓存上限", 16f, p.text, bold = true))
        addView(textView(
            "当前存储上限 ${storage.long("max_cache_size_gb") ?: "未知"} GB · " +
                "保留上限 ${retention.long("max_cache_retention_days") ?: "未知"} 天。" +
                "组织/企业策略可能限制可设范围，超限服务端会拒绝。",
            13f, p.textDim,
        ))
        addView(fieldLabel(p, "存储上限 max_cache_size_gb"))
        addView(gbInput)
        addView(fieldLabel(p, "保留上限 max_cache_retention_days"))
        addView(daysInput)
        addView(spacer(8))
        addView(primaryButton("保存缓存上限") {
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
        })
    }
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
                inner.addView(card(p).apply {
                    addView(textView("缓存用量", 16f, p.text, bold = true))
                    addView(textView(
                        "活跃缓存 ${usage.long("active_caches_count") ?: 0} 个 · " +
                            ActionsTailLogic.fmtBytes(
                                usage.long("active_caches_size_in_bytes") ?: 0,
                            ) + "（约 5 分钟刷新一次）",
                        14f, p.text,
                    ))
                })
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
            if (items.isEmpty()) inner.addView(textView("暂无缓存", 15f, p.textDim))
            for (entry in items) {
                inner.addView(card(p).apply {
                    addView(textView(entry.key, 14f, p.text, bold = true, mono = true))
                    addView(textView(
                        "${ActionsTailLogic.fmtBytes(entry.sizeBytes)} · ${entry.ref ?: ""}\n" +
                            "创建 ${actFmtTime(entry.createdAt)} · " +
                            "最近访问 ${actFmtTime(entry.lastAccessedAt)}",
                        13f, p.textDim,
                    ))
                    addView(spacer(6))
                    addView(dangerButton(p, "删除该缓存") {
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
                })
            }
            inner
        }
    }

    col.addView(usageHolder)
    col.addView(sectionTitle(p, "缓存列表"))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "key 过滤"))
        addView(keyInput)
        addView(fieldLabel(p, "ref 过滤"))
        addView(refInput)
        addView(spacer(8))
        addView(ghostButton("按条件查询") { loadList() })
        addView(dangerButton(p, "按 key 删除缓存") {
            val key = keyInput.text.toString().trim()
            if (key.isEmpty()) {
                status.text = "先填写要删除的缓存 key"
                return@dangerButton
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
        })
    })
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
                inner.addView(textView(
                    "暂无自托管 Runner（GitHub 托管 Runner 不在此列）。",
                    15f, p.textDim,
                ))
            }
            for (runner in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        runner.name.ifBlank { "Runner #${runner.id}" },
                        16f, p.text, bold = true,
                    ))
                    addView(textView(
                        "${runner.os} · ${runner.status}" +
                            if (runner.busy) " · 忙碌中" else " · 空闲",
                        14f, if (runner.status == "online") p.success else p.textDim,
                    ))
                    if (runner.labels.isNotEmpty()) {
                        addView(textView(
                            "标签 ${runner.labels.joinToString(", ")}",
                            13f, p.textDim, mono = true,
                        ))
                    }
                    addView(spacer(6))
                    addView(dangerButton(p, "删除该 Runner") {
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
                })
            }
            inner
        }
    }
    fun loadDownloads() {
        downloadsHolder.removeAllViews()
        async(downloadsHolder) {
            val items = downloads()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(textView("暂无下载包信息", 15f, p.textDim))
            for (d in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "${d.os} / ${d.architecture}", 15f, p.text, bold = true,
                    ))
                    addView(textView(d.filename, 13f, p.textDim, mono = true))
                    d.sha256?.let {
                        addView(textView("SHA256 $it", 12f, p.textDim, mono = true))
                    }
                })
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
                    tokenHolder.addView(card(p).apply {
                        addView(textView(kindLabel, 16f, p.danger, bold = true))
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

    col.addView(textView(
        "$title · 需要管理权限。注册 token 用于在自有机器上把 Runner 注册进来。",
        14f, p.textDim,
    ))
    col.addView(ghostButton("刷新 Runner 列表") { loadList() })
    col.addView(listHolder)
    col.addView(sectionTitle(p, "注册 / 移除 token"))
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
    col.addView(sectionTitle(p, "Runner 下载包信息"))
    col.addView(textView(
        "只展示官方包名与校验和，不在本应用内下载；请在 Runner 机器上从 GitHub 官方渠道获取并核对 SHA256。",
        13f, p.textDim,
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
