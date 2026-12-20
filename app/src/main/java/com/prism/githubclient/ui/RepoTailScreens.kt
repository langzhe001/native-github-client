package com.prism.githubclient.ui

import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.Webhook
import com.prism.githubclient.api.autolinks
import com.prism.githubclient.api.branchRules
import com.prism.githubclient.api.checkRunAnnotations
import com.prism.githubclient.api.checkSuiteRuns
import com.prism.githubclient.api.commitCheckRuns
import com.prism.githubclient.api.commitCombinedStatus
import com.prism.githubclient.api.createAutolink
import com.prism.githubclient.api.createRuleset
import com.prism.githubclient.api.deleteAutolink
import com.prism.githubclient.api.dependabotConfig
import com.prism.githubclient.api.deploymentStatuses
import com.prism.githubclient.api.deployments
import com.prism.githubclient.api.environmentDetail
import com.prism.githubclient.api.gitBlob
import com.prism.githubclient.api.matchingRefs
import com.prism.githubclient.api.mergeBranches
import com.prism.githubclient.api.mergeUpstream
import com.prism.githubclient.api.privateVulnerabilityReporting
import com.prism.githubclient.api.redeliverWebhook
import com.prism.githubclient.api.repoTeams
import com.prism.githubclient.api.ruleset
import com.prism.githubclient.api.saveDependabotConfig
import com.prism.githubclient.api.requestAdvisoryCve
import com.prism.githubclient.api.securityAdvisories
import com.prism.githubclient.api.updateAdvisoryState
import com.prism.githubclient.api.securityAdvisory
import com.prism.githubclient.api.setPrivateVulnerabilityReporting
import com.prism.githubclient.api.statsCodeFrequency
import com.prism.githubclient.api.statsCommitActivity
import com.prism.githubclient.api.statsContributors
import com.prism.githubclient.api.statsPunchCard
import com.prism.githubclient.api.trafficClones
import com.prism.githubclient.api.trafficPopularPaths
import com.prism.githubclient.api.trafficPopularReferrers
import com.prism.githubclient.api.trafficViews
import com.prism.githubclient.api.updateCodeScanningAlert
import com.prism.githubclient.api.updateDependabotAlert
import com.prism.githubclient.api.updateEnvironmentProtection
import com.prism.githubclient.api.updateRuleset
import com.prism.githubclient.api.updateSecretScanningAlert
import com.prism.githubclient.api.webhookDeliveries
import com.prism.githubclient.core.Json
import com.prism.githubclient.core.RepoTailLogic

/**
 * 仓库长尾屏（v0.17.0）：流量/统计、Check/部署、安全公告、Dependabot 配置、
 * 告警处置、规则集新建/编辑/分支生效规则、Autolinks、私密漏洞报告、
 * 仓库团队、Fork 同步/服务端合并、blob/matching-refs、Webhook 投递、
 * 环境评审人/部署分支策略。入口挂在仓库详情/安全/洞察/高级设置现有页。
 *
 * 纪律：无权限/未开启如实显示服务端失败原因；危险/削弱保护操作红色确认；
 * 密钥扫描不显示 secret 原值；Webhook 投递不显示 payload/headers。
 */

// ---- 通用小件 ----

/** 标签 + 循环选择按钮，返回视图与当前值读取器。options 为 值 to 显示名。 */
private fun MainActivity.tailCyclePicker(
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

private fun MainActivity.tailSmallButton(
    label: String, danger: Boolean = false, onClick: () -> Unit,
): Button = Button(this).apply {
    text = label
    setTextColor(if (danger) p.danger else p.accent)
    background = rounded(if (danger) p.dangerSoft else p.surfaceMuted, 10, p.border)
    setPadding(dp(14), dp(8), dp(14), dp(8))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { bottomMargin = dp(8) }
    setOnClickListener { onClick() }
}

private fun fmtTailTime(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)

// ---- 长尾总入口 ----

fun MainActivity.repoTailHubView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "${repo.fullName} · 以下功能多需仓库管理员或 push 权限；无权限/未开启时各页会如实显示失败原因。",
        14f, p.textDim,
    ))
    col.addView(spacer(10))
    val entries = listOf(
        Triple("流量与仓库统计", "views/clones/热门路径/来源、提交活动/代码频率/打卡图", {
            push("流量与统计") { trafficStatsView(repo) }
        }),
        Triple("Check Runs 与部署", "提交检查/注解/合并状态、部署记录与状态", {
            push("Check 与部署") { checksDeploymentsView(repo) }
        }),
        Triple("安全公告", "仓库 security advisories 列表与详情", {
            push("安全公告") { securityAdvisoriesView(repo) }
        }),
        Triple("Dependabot 配置", ".github/dependabot.yml 读取、模板生成与保存", {
            push("Dependabot 配置") { dependabotConfigView(repo) }
        }),
        Triple("新建规则集", "分支/标签保护规则集（编辑在安全页规则集列表）", {
            push("新建规则集") { rulesetEditView(repo, null) }
        }),
        Triple("分支生效规则", "查询某分支实际生效的全部规则", {
            push("分支生效规则") { branchRulesView(repo) }
        }),
        Triple("Autolinks", "把 TICKET-123 之类文本自动链到外部系统", {
            push("Autolinks") { autolinksView(repo) }
        }),
        Triple("私密漏洞报告", "允许安全研究者私密报告漏洞的开关", {
            push("私密漏洞报告") { privateVulnView(repo) }
        }),
        Triple("仓库团队", "有权访问本仓库的组织团队与权限", {
            push("仓库团队") { repoTeamsView(repo) }
        }),
        Triple("Fork 同步与服务端合并", "同步上游分支、服务端合并分支", {
            push("同步与合并") { mergeToolsView(repo) }
        }),
        Triple("Git 对象工具", "blob 按 sha 直读、matching-refs 前缀查询", {
            push("Git 对象工具") { gitToolsView(repo) }
        }),
        Triple("仓库活动 / CODEOWNERS", "活动记录、CODEOWNERS 错误、协作者权限查询", {
            push("仓库活动") { repoActivityView(repo) }
        }),
        Triple("本仓可用组织 Secrets/Variables", "组织级只读（改到组织页）", {
            push("组织 Secrets 只读") { repoOrgSecretsReadView(repo) }
        }),
        Triple("环境 Variable 详情 / 发行说明 GET", "单个环境变量查询、generate-notes 预览", {
            push("环境变量详情") { envVariableDetailView(repo) }
        }),
        Triple("通用 Ref 工具", "PATCH/DELETE git/refs（危险，二次确认）", {
            push("Ref 工具") { gitRefToolsView(repo) }
        }),
        Triple("新建安全公告", "草稿公告表单（发布到网页）", {
            push("新建安全公告") { createAdvisoryView(repo) }
        }),
    )
    for ((title, desc, action) in entries) {
        col.addView(card(p).apply {
            addView(textView(title, 16f, p.text, bold = true))
            addView(textView(desc, 14f, p.textDim))
            setOnClickListener { action() }
        })
    }
    return scroll
}

// ---- 流量与仓库统计 ----

fun MainActivity.trafficStatsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "流量统计需 push 权限、只保留近 14 天；仓库统计首次计算可能回 202，应用内会自动重试。",
        14f, p.textDim,
    ))

    col.addView(sectionTitle(p, "流量（近 14 天）"))
    val trafficHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(trafficHolder)
    fun loadTraffic() {
        trafficHolder.removeAllViews()
        async(trafficHolder) {
            val views = RepoTailLogic.trafficSummary(api.trafficViews(repo.owner, repo.name), "views")
            val clones = RepoTailLogic.trafficSummary(api.trafficClones(repo.owner, repo.name), "clones")
            val paths = RepoTailLogic.popularSummary(
                api.trafficPopularPaths(repo.owner, repo.name), "path")
            val referrers = RepoTailLogic.popularSummary(
                api.trafficPopularReferrers(repo.owner, repo.name), "referrer")
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView("访问 views：${views.count} 次 · 独立访客 ${views.uniques}", 15f, p.text, bold = true))
                addView(textView("克隆 clones：${clones.count} 次 · 独立访客 ${clones.uniques}", 15f, p.text, bold = true))
                val recent = views.days.takeLast(7)
                if (recent.isNotEmpty()) {
                    addView(spacer(6))
                    addView(textView("最近 7 天访问：", 13f, p.textDim))
                    for ((day, count, uniques) in recent) {
                        addView(textView("$day · $count 次 · $uniques 人", 13f, p.textDim, mono = true))
                    }
                }
            })
            if (paths.isNotEmpty()) {
                inner.addView(textView("热门路径", 15f, p.text, bold = true))
                for ((path, count, uniques) in paths.take(10)) {
                    inner.addView(card(p).apply {
                        addView(textView(path, 13f, p.text, mono = true))
                        addView(textView("$count 次 · $uniques 人", 13f, p.textDim))
                    })
                }
            }
            if (referrers.isNotEmpty()) {
                inner.addView(textView("热门来源", 15f, p.text, bold = true))
                for ((ref, count, uniques) in referrers.take(10)) {
                    inner.addView(card(p).apply {
                        addView(textView(ref, 14f, p.text, bold = true))
                        addView(textView("$count 次 · $uniques 人", 13f, p.textDim))
                    })
                }
            }
            inner
        }
    }
    loadTraffic()
    col.addView(ghostButton("刷新流量") { loadTraffic() })

    col.addView(sectionTitle(p, "仓库统计"))
    val statsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(statsHolder)
    fun loadStats() {
        statsHolder.removeAllViews()
        async(statsHolder) {
            val activity = api.statsCommitActivity(repo.owner, repo.name)
            val frequency = api.statsCodeFrequency(repo.owner, repo.name)
            val punch = api.statsPunchCard(repo.owner, repo.name)
            val contributors = api.statsContributors(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (activity == null && frequency == null && punch == null && contributors == null) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "统计仍在服务端计算中（202），已自动重试 3 次。请稍后再点刷新。",
                        15f, p.amber,
                    ))
                })
                return@async inner
            }
            activity?.let {
                val s = RepoTailLogic.commitActivitySummary(it)
                inner.addView(card(p).apply {
                    addView(textView("提交活动（近一年）", 15f, p.text, bold = true))
                    addView(textView(
                        "共 ${s.totalYear} 次提交 · ${s.weeks} 周 · 最近一周 ${s.lastWeekTotal} 次 · " +
                            "最忙一周 ${s.busiestWeekTotal} 次",
                        14f, p.textDim,
                    ))
                })
            } ?: inner.addView(textView("提交活动计算中（202），稍后刷新", 14f, p.amber))
            frequency?.let {
                val (add, del, weeks) = RepoTailLogic.codeFrequencySummary(it)
                inner.addView(card(p).apply {
                    addView(textView("代码频率", 15f, p.text, bold = true))
                    addView(textView("近 $weeks 周：新增 $add 行 · 删除 $del 行", 14f, p.textDim))
                })
            } ?: inner.addView(textView("代码频率计算中（202），稍后刷新", 14f, p.amber))
            punch?.let {
                val s = RepoTailLogic.punchCardSummary(it)
                inner.addView(card(p).apply {
                    addView(textView("打卡图 punch card", 15f, p.text, bold = true))
                    addView(textView(
                        if (s.total == 0L) "暂无提交分布数据"
                        else "共 ${s.total} 次 · 最忙时段 ${RepoTailLogic.weekdayLabel(s.busiestDay)} " +
                            "${s.busiestHour}:00（${s.busiestCount} 次）",
                        14f, p.textDim,
                    ))
                })
            } ?: inner.addView(textView("打卡图计算中（202），稍后刷新", 14f, p.amber))
            contributors?.let {
                val top = RepoTailLogic.contributorStatsSummary(it)
                inner.addView(card(p).apply {
                    addView(textView("贡献者统计（按提交数）", 15f, p.text, bold = true))
                    if (top.isEmpty()) addView(textView("暂无数据", 14f, p.textDim))
                    for ((login, total) in top.take(20)) {
                        addView(textView("@$login · $total 次提交", 14f, p.textDim))
                    }
                })
            } ?: inner.addView(textView("贡献者统计计算中（202），稍后刷新", 14f, p.amber))
            inner
        }
    }
    loadStats()
    col.addView(ghostButton("刷新统计") { loadStats() })
    return scroll
}

// ---- Check Runs / 注解 / 提交状态 / 部署 ----

fun MainActivity.checksDeploymentsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView("按分支名、标签或提交 sha 查询检查结果与合并状态。", 14f, p.textDim))
    val refInput = input(p, "分支/标签/sha", repo.defaultBranch, mono = true)
    col.addView(fieldLabel(p, "引用 ref"))
    col.addView(refInput)
    col.addView(spacer(8))
    val checkHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun loadChecks() {
        val ref = refInput.text.toString().trim()
        if (ref.isEmpty()) {
            status.text = "请填写引用"
            return
        }
        checkHolder.removeAllViews()
        async(checkHolder) {
            val combined = api.commitCombinedStatus(repo.owner, repo.name, ref)
            val (total, runs) = api.commitCheckRuns(repo.owner, repo.name, ref)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val state = combined.str("state")
            inner.addView(card(p).apply {
                addView(textView(
                    "合并状态：${RepoTailLogic.combinedStatusLabel(state)}",
                    15f, when (state) {
                        "success" -> p.success
                        "failure", "error" -> p.danger
                        else -> p.amber
                    }, bold = true,
                ))
                val statuses = combined.arr("statuses").mapNotNull { it as? Json.Obj }
                if (statuses.isEmpty()) {
                    addView(textView("无外部状态检查（statuses 为空）", 13f, p.textDim))
                }
                for (s in statuses) {
                    addView(textView(
                        "${s.str("context") ?: ""} · ${s.str("state") ?: ""}" +
                            (s.str("description")?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        13f, p.textDim,
                    ))
                }
            })
            inner.addView(sectionTitle(p, "Check Runs（$total）"))
            if (runs.isEmpty()) inner.addView(textView("该引用暂无 Check Run", 15f, p.textDim))
            for (run in runs) inner.addView(checkRunCard(repo, run))
            inner
        }
    }
    col.addView(primaryButton("查询检查") { loadChecks() })
    col.addView(checkHolder)
    loadChecks()

    // 按 check suite 查询
    col.addView(sectionTitle(p, "按 Check Suite 查询"))
    val suiteInput = input(p, "check suite ID（数字）", mono = true)
    col.addView(suiteInput)
    col.addView(spacer(8))
    val suiteHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(ghostButton("查询该 Suite 的 Check Runs") {
        val id = suiteInput.text.toString().trim().toLongOrNull()
        if (id == null || id <= 0) {
            status.text = "请填写正整数 suite ID"
            return@ghostButton
        }
        suiteHolder.removeAllViews()
        async(suiteHolder) {
            val (total, runs) = api.checkSuiteRuns(repo.owner, repo.name, id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(textView("共 $total 个 Check Run", 14f, p.textDim))
            for (run in runs) inner.addView(checkRunCard(repo, run))
            inner
        }
    })
    col.addView(suiteHolder)

    // 部署
    col.addView(sectionTitle(p, "部署记录"))
    val envInput = input(p, "按环境过滤（可空），如 production", mono = true)
    col.addView(envInput)
    col.addView(spacer(8))
    val deployHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun loadDeployments() {
        val env = envInput.text.toString().trim().ifEmpty { null }
        deployHolder.removeAllViews()
        async(deployHolder) {
            val items = api.deployments(repo.owner, repo.name, env)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(textView("暂无部署记录", 15f, p.textDim))
            for (d in items) {
                val id = d.long("id") ?: 0
                inner.addView(card(p).apply {
                    addView(textView(
                        "${d.str("environment") ?: "部署"} · ${d.str("ref") ?: ""}",
                        15f, p.text, bold = true,
                    ))
                    addView(textView(
                        "#$id · ${(d.str("sha") ?: "").take(12)} · ${fmtTailTime(d.str("created_at"))}" +
                            (d.str("description")?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        13f, p.textDim,
                    ))
                    val statusHolder = LinearLayout(this@checksDeploymentsView).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    addView(tailSmallButton("查看部署状态") {
                        statusHolder.removeAllViews()
                        async(statusHolder) {
                            val statuses = api.deploymentStatuses(repo.owner, repo.name, id)
                            val box = LinearLayout(this@checksDeploymentsView).apply {
                                orientation = LinearLayout.VERTICAL
                            }
                            if (statuses.isEmpty()) {
                                box.addView(textView("暂无状态记录", 14f, p.textDim))
                            }
                            for (s in statuses) {
                                val st = s.str("state") ?: ""
                                box.addView(textView(
                                    "$st · ${fmtTailTime(s.str("created_at"))}" +
                                        (s.str("description")?.takeIf { it.isNotBlank() }
                                            ?.let { " · $it" } ?: ""),
                                    14f, when (st) {
                                        "success" -> p.success
                                        "failure", "error" -> p.danger
                                        else -> p.textDim
                                    },
                                ))
                                s.str("environment_url")?.takeIf { it.isNotBlank() }?.let {
                                    box.addView(textView(it, 12f, p.textDim, mono = true))
                                }
                            }
                            box
                        }
                    })
                    addView(statusHolder)
                })
            }
            inner
        }
    }
    col.addView(ghostButton("刷新部署记录") { loadDeployments() })
    col.addView(deployHolder)
    loadDeployments()
    col.addView(status)
    return scroll
}

private fun MainActivity.checkRunCard(repo: Repo, run: Json.Obj): View = card(p).apply {
    val name = run.str("name") ?: "Check Run"
    val st = run.str("status")
    val conclusion = run.str("conclusion")
    addView(textView(name, 15f, p.text, bold = true))
    addView(textView(
        "${RepoTailLogic.checkStateLabel(st, conclusion)} · " +
            "${run.obj("app")?.str("name") ?: ""} · ${fmtTailTime(run.str("started_at"))}",
        13f, if (RepoTailLogic.isCheckFailure(st, conclusion)) p.danger else p.textDim,
    ))
    val summary = run.obj("output")?.str("summary")?.takeIf { it.isNotBlank() }
    if (summary != null) {
        addView(textView(
            if (summary.length > 500) summary.take(500) + "…" else summary,
            13f, p.textDim,
        ))
    }
    val id = run.long("id") ?: 0
    val annHolder = LinearLayout(this@checkRunCard).apply { orientation = LinearLayout.VERTICAL }
    addView(tailSmallButton("查看注解 annotations") {
        annHolder.removeAllViews()
        async(annHolder) {
            val items = api.checkRunAnnotations(repo.owner, repo.name, id)
            val box = LinearLayout(this@checkRunCard).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) box.addView(textView("无注解", 14f, p.textDim))
            for (a in items.take(50)) {
                box.addView(textView(
                    RepoTailLogic.annotationSummary(a), 13f,
                    if (a.str("annotation_level") == "failure") p.danger else p.textDim,
                    mono = true,
                ))
            }
            if (items.size > 50) box.addView(textView("…共 ${items.size} 条，只显示前 50", 13f, p.textDim))
            box
        }
    })
    addView(annHolder)
}

// ---- 安全公告 ----

fun MainActivity.securityAdvisoriesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "仓库安全公告（security advisories）。新建在「仓库长尾」；发布/关闭/申请 CVE 在详情页操作（需管理员权限）。",
        14f, p.textDim,
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.securityAdvisories(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(textView("暂无安全公告", 15f, p.textDim))
        for (a in items) {
            val (title, sub) = RepoTailLogic.advisorySummary(a)
            val ghsa = a.str("ghsa_id") ?: ""
            inner.addView(card(p).apply {
                addView(textView(title, 15f, p.text, bold = true))
                addView(textView(sub, 13f, p.textDim))
                if (ghsa.isNotBlank()) {
                    setOnClickListener {
                        push(ghsa) { securityAdvisoryDetailView(repo, ghsa) }
                    }
                }
            })
        }
        inner
    }
    return scroll
}

private fun MainActivity.securityAdvisoryDetailView(repo: Repo, ghsaId: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val a = api.securityAdvisory(repo.owner, repo.name, ghsaId)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(card(p).apply {
            addView(textView(a.str("summary") ?: ghsaId, 16f, p.text, bold = true))
            addView(textView(
                listOfNotNull(
                    a.str("ghsa_id"), a.str("cve_id")?.takeIf { it.isNotBlank() },
                    a.str("state"), a.str("severity")?.let { "严重度 $it" },
                    a.obj("cvss")?.let { "CVSS ${it["score"]?.let { s -> (s as? Json.Num)?.raw } ?: ""}" },
                ).joinToString(" · "),
                13f, p.textDim,
            ))
            addView(textView(
                "发布 ${fmtTailTime(a.str("published_at"))} · 更新 ${fmtTailTime(a.str("updated_at"))}",
                13f, p.textDim,
            ))
        })
        val desc = a.str("description")?.takeIf { it.isNotBlank() }
        if (desc != null) {
            inner.addView(sectionTitle(p, "描述"))
            inner.addView(markdownView(desc, repo.mdCtx()))
        }
        val state = a.str("state") ?: ""
        val status = textView("", 13.5f, p.textDim)
        inner.addView(status)
        if (state != "published") {
            inner.addView(primaryButton("发布公告") {
                confirm(
                    "发布安全公告",
                    "发布后公告将公开可见（含受影响版本信息），不可撤回为私有。确认发布？",
                    "发布",
                ) {
                    runBg(status, "正在发布…", {
                        api.updateAdvisoryState(repo.owner, repo.name, ghsaId, "published")
                        "已发布，返回列表查看"
                    })
                }
            })
        }
        if (state == "triage" || state == "draft") {
            inner.addView(ghostButton("关闭公告（不处理）") {
                confirm("关闭公告", "关闭后报告者将看到已关闭状态。确认？", "关闭") {
                    runBg(status, "正在关闭…", {
                        api.updateAdvisoryState(repo.owner, repo.name, ghsaId, "closed")
                        "已关闭"
                    })
                }
            })
            inner.addView(ghostButton("转为草稿") {
                runBg(status, "正在转换…", {
                    api.updateAdvisoryState(repo.owner, repo.name, ghsaId, "draft")
                    "已转为草稿"
                })
            })
        }
        if (a.str("cve_id").isNullOrBlank() && state != "closed") {
            inner.addView(ghostButton("申请 CVE 编号") {
                confirm(
                    "申请 CVE",
                    "向 GitHub 申请 CVE 编号（GitHub 为 CVE 编号机构），审核需数小时到数天。",
                    "申请",
                ) {
                    runBg(status, "正在申请…", {
                        api.requestAdvisoryCve(repo.owner, repo.name, ghsaId)
                        "已提交 CVE 申请"
                    })
                }
            })
        }
        val vulns = a.arr("vulnerabilities").mapNotNull { it as? Json.Obj }
        if (vulns.isNotEmpty()) {
            inner.addView(sectionTitle(p, "受影响包"))
            for (v in vulns) {
                inner.addView(card(p).apply {
                    val pkg = v.obj("package")
                    addView(textView(
                        "${pkg?.str("ecosystem") ?: ""} / ${pkg?.str("name") ?: ""}",
                        14f, p.text, bold = true, mono = true,
                    ))
                    addView(textView(
                        "受影响范围 ${v.str("vulnerable_version_range") ?: "未知"} · " +
                            "修复版本 ${v.str("patched_versions") ?: "暂无"}",
                        13f, p.textDim,
                    ))
                })
            }
        }
        inner
    }
    return scroll
}

// ---- Dependabot 配置 ----

fun MainActivity.dependabotConfigView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "编辑默认分支的 .github/dependabot.yml。保存即产生一次提交；" +
            "文件已被他人修改时服务端会拒绝（sha 冲突），请重新打开本页再改。",
        14f, p.textDim,
    ))
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val cfg = api.dependabotConfig(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView(
                    if (cfg.text == null) "尚无 .github/dependabot.yml，可用下方模板生成后保存新建。"
                    else "已读取现有配置（sha ${(cfg.sha ?: "").take(12)}）。",
                    14f, p.text,
                ))
            })
            val (ecoView, ecoValue) = tailCyclePicker(
                "模板生态 package-ecosystem（点击切换）",
                RepoTailLogic.dependabotEcosystems.map { it to it },
                "github-actions",
            )
            val (intervalView, intervalValue) = tailCyclePicker(
                "模板间隔 interval（点击切换）",
                RepoTailLogic.dependabotIntervals.map { it to it },
                "weekly",
            )
            val dirInput = input(p, "模板目录，如 / 或 /app", "/", mono = true)
            val editor = input(
                p, "dependabot.yml 内容", cfg.text ?: "", mono = true, minLines = 10,
            )
            val messageInput = input(
                p, "提交信息", "chore: update dependabot config", mono = true,
            )
            inner.addView(ecoView)
            inner.addView(intervalView)
            inner.addView(fieldLabel(p, "模板目录 directory"))
            inner.addView(dirInput)
            inner.addView(ghostButton("用模板填充编辑器（覆盖当前内容）") {
                try {
                    editor.setText(RepoTailLogic.dependabotTemplate(
                        ecoValue(), dirInput.text.toString(), intervalValue()))
                    status.text = "已生成模板，可继续编辑后保存"
                } catch (e: Exception) {
                    status.text = "模板生成失败：${e.message}"
                }
            })
            inner.addView(fieldLabel(p, "配置内容（YAML，空格缩进，不能用 Tab）"))
            inner.addView(editor)
            inner.addView(fieldLabel(p, "提交信息"))
            inner.addView(messageInput)
            inner.addView(spacer(8))
            inner.addView(primaryButton(if (cfg.text == null) "保存并新建配置" else "保存配置") {
                val text = editor.text.toString()
                RepoTailLogic.validateDependabotYaml(text)?.let {
                    status.text = "配置校验未通过：$it"
                    return@primaryButton
                }
                val message = messageInput.text.toString().trim()
                    .ifEmpty { "chore: update dependabot config" }
                confirm(
                    "保存 Dependabot 配置",
                    "将向 ${repo.fullName} 默认分支提交 .github/dependabot.yml（$message）。确认保存？",
                    "保存",
                ) {
                    runBg(status, "正在保存配置…", {
                        api.saveDependabotConfig(repo.owner, repo.name, text, cfg.sha, message)
                        "已保存 .github/dependabot.yml"
                    }) { load() }
                }
            })
            inner
        }
    }
    load()
    return scroll
}

// ---- 安全告警处置 ----

/**
 * 告警处置屏：[kindIndex] 0=Dependabot 1=代码扫描 2=密钥扫描。
 * 关闭必须选原因；密钥扫描只处置状态，不显示 secret 原值。
 */
fun MainActivity.alertDisposeView(
    repo: Repo, kindIndex: Int, alert: Json.Obj, onDone: () -> Unit,
): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val kind = when (kindIndex) {
        0 -> RepoTailLogic.AlertKind.DEPENDABOT
        1 -> RepoTailLogic.AlertKind.CODE_SCANNING
        else -> RepoTailLogic.AlertKind.SECRET_SCANNING
    }
    val number = alert.long("number") ?: 0
    val state = alert.str("state") ?: ""
    col.addView(card(p).apply {
        addView(textView(
            "${RepoTailLogic.alertKindLabel(kind)}告警 #$number",
            16f, p.text, bold = true,
        ))
        addView(textView(
            "当前状态：${RepoTailLogic.alertStateLabel(state)} · " +
                "创建 ${fmtTailTime(alert.str("created_at"))}",
            13f, p.textDim,
        ))
        when (kind) {
            RepoTailLogic.AlertKind.DEPENDABOT -> {
                val advisory = alert.obj("security_advisory")
                advisory?.str("summary")?.let { addView(textView(it, 14f, p.text)) }
                addView(textView(
                    "包 ${alert.obj("dependency")?.obj("package")?.str("name") ?: ""} · " +
                        "严重度 ${advisory?.str("severity") ?: ""}",
                    13f, p.textDim,
                ))
            }
            RepoTailLogic.AlertKind.CODE_SCANNING -> {
                val rule = alert.obj("rule")
                addView(textView(
                    rule?.str("description") ?: rule?.str("name") ?: "", 14f, p.text))
                addView(textView(
                    alert.obj("most_recent_instance")?.obj("location")?.str("path") ?: "",
                    13f, p.textDim, mono = true,
                ))
            }
            RepoTailLogic.AlertKind.SECRET_SCANNING -> {
                addView(textView(
                    alert.str("secret_type_display_name") ?: "密钥扫描告警", 14f, p.text))
                addView(textView(
                    "本页不显示密钥原值。关闭前请确认该密钥已吊销或确为误报。",
                    13f, p.danger,
                ))
            }
        }
    })

    val (reasonView, reasonValue) = tailCyclePicker(
        "关闭原因（点击切换，关闭时必填）",
        RepoTailLogic.dismissReasons(kind),
    )
    val commentInput = input(p, "处置备注（可空，团队可见）", minLines = 2)
    col.addView(reasonView)
    col.addView(fieldLabel(p, "备注"))
    col.addView(commentInput)
    col.addView(spacer(8))

    fun dispose(dismiss: Boolean) {
        val reason = reasonValue()
        val comment = commentInput.text.toString().trim().ifEmpty { null }
        val actionLabel = if (dismiss) "关闭" else "重开"
        confirm(
            "$actionLabel${RepoTailLogic.alertKindLabel(kind)}告警",
            if (dismiss) {
                "以原因「$reason」关闭告警 #$number？" +
                    if (kind == RepoTailLogic.AlertKind.SECRET_SCANNING) {
                        "\n关闭不等于密钥已失效；若密钥真实泄漏，必须先在签发方吊销。"
                    } else ""
            } else "重开告警 #$number？",
            actionLabel,
        ) {
            runBg(status, "正在$actionLabel…", {
                when (kind) {
                    RepoTailLogic.AlertKind.DEPENDABOT ->
                        api.updateDependabotAlert(repo.owner, repo.name, number, dismiss, reason, comment)
                    RepoTailLogic.AlertKind.CODE_SCANNING ->
                        api.updateCodeScanningAlert(repo.owner, repo.name, number, dismiss, reason, comment)
                    RepoTailLogic.AlertKind.SECRET_SCANNING ->
                        api.updateSecretScanningAlert(repo.owner, repo.name, number, dismiss, reason, comment)
                }
                "告警 #$number 已$actionLabel"
            }) { onDone() }
        }
    }
    if (state == "open") {
        col.addView(dangerButton(p, "关闭此告警") { dispose(true) })
    } else {
        col.addView(primaryButton("重开此告警") { dispose(false) })
        col.addView(textView("告警当前不是 open 状态；如需改关闭原因，先重开再关闭。", 13f, p.textDim))
    }
    col.addView(status)
    return scroll
}

// ---- 规则集新建/编辑 ----

fun MainActivity.rulesetEditView(repo: Repo, existingId: Long?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        if (existingId == null) "新建分支/标签/push 规则集。push 目标只支持文件类规则且无包含模式；模式类规则官方限企业内仓库。保存后按执行模式生效。"
        else "编辑规则集 #$existingId，保存为整体覆盖。本表单不支持的规则类型会在下方明示，保存将丢弃它们。",
        14f, p.textDim,
    ))
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun buildForm(initial: RepoTailLogic.RulesetForm, unsupported: List<String>): View {
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (unsupported.isNotEmpty()) {
            inner.addView(card(p).apply {
                background = rounded(p.dangerSoft, Palette.R_CARD)
                addView(textView(
                    "注意：此规则集含本表单不支持的规则类型 ${unsupported.joinToString(", ")}，" +
                        "在本页保存会丢弃它们。如需保留请到网页端编辑。",
                    14f, p.danger,
                ))
            })
        }
        val nameInput = input(p, "规则集名称", initial.name)
        val (targetView, targetValue) = tailCyclePicker(
            "目标 target（点击切换）",
            listOf("branch" to "分支 branch", "tag" to "标签 tag", "push" to "推送 push（文件类规则）"),
            initial.target,
        )
        val (enforcementView, enforcementValue) = tailCyclePicker(
            "执行模式 enforcement（点击切换）",
            listOf(
                "active" to RepoTailLogic.enforcementLabel("active"),
                "evaluate" to RepoTailLogic.enforcementLabel("evaluate"),
                "disabled" to RepoTailLogic.enforcementLabel("disabled"),
            ),
            initial.enforcement,
        )
        val includeInput = input(
            p, "包含模式，逗号分隔", initial.includePatterns.joinToString(", "), mono = true,
        )
        val excludeInput = input(
            p, "排除模式（可空），逗号分隔", initial.excludePatterns.joinToString(", "), mono = true,
        )
        inner.addView(fieldLabel(p, "名称"))
        inner.addView(nameInput)
        inner.addView(targetView)
        inner.addView(enforcementView)
        inner.addView(fieldLabel(p, "包含模式（~DEFAULT_BRANCH 默认分支 / ~ALL 全部 / refs/heads/main）"))
        inner.addView(includeInput)
        inner.addView(fieldLabel(p, "排除模式"))
        inner.addView(excludeInput)

        inner.addView(sectionTitle(p, "规则（勾选生效）"))
        val ruleSwitches = mutableMapOf<String, android.widget.Switch>()
        val ruleCard = card(p)
        for ((type, label) in RepoTailLogic.rulesetRuleTypes) {
            val (row, sw) = switchRow(p, label, null, type in initial.rules)
            ruleSwitches[type] = sw
            ruleCard.addView(row)
        }
        inner.addView(ruleCard)

        inner.addView(sectionTitle(p, "PR 评审参数（勾选 pull_request 时生效）"))
        val approvalsInput = input(
            p, "所需批准数 0-10", initial.requiredApprovals.toString(), mono = true,
        )
        inner.addView(fieldLabel(p, "所需批准数"))
        inner.addView(approvalsInput)
        val prCard = card(p)
        val (dismissRow, dismissSw) = switchRow(
            p, "新推送后撤销旧批准", "dismiss_stale_reviews_on_push", initial.dismissStaleReviews)
        val (ownerRow, ownerSw) = switchRow(
            p, "要求代码所有者评审", "require_code_owner_review", initial.requireCodeOwnerReview)
        val (lastPushRow, lastPushSw) = switchRow(
            p, "要求最后推送者之外的批准", "require_last_push_approval", initial.requireLastPushApproval)
        val (threadRow, threadSw) = switchRow(
            p, "要求解决全部评审线程", "required_review_thread_resolution", initial.requireThreadResolution)
        prCard.addView(dismissRow); prCard.addView(ownerRow)
        prCard.addView(lastPushRow); prCard.addView(threadRow)
        inner.addView(prCard)

        inner.addView(sectionTitle(p, "状态检查参数（勾选 required_status_checks 时生效）"))
        val contextsInput = input(
            p, "检查上下文名，逗号分隔（与 CI job 名一致）",
            initial.statusCheckContexts.joinToString(", "), mono = true,
        )
        inner.addView(fieldLabel(p, "检查上下文 contexts"))
        inner.addView(contextsInput)
        val (strictRow, strictSw) = switchRow(
            p, "严格模式（分支须与目标分支同步）",
            "strict_required_status_checks_policy", initial.strictStatusChecks,
        )
        inner.addView(card(p).apply { addView(strictRow) })

        inner.addView(sectionTitle(p, "模式类规则参数（勾选 *_pattern 时生效，多条共用）"))
        inner.addView(textView(
            "branch/tag/commit/邮箱模式规则官方仅限企业内仓库，个人与普通组织仓库保存会被服务端拒绝。",
            13f, p.textDim,
        ))
        val (patternOpView, patternOpValue) = tailCyclePicker(
            "运算符 operator（点击切换）",
            listOf(
                "starts_with" to "以…开头 starts_with",
                "ends_with" to "以…结尾 ends_with",
                "contains" to "包含 contains",
                "regex" to "正则 regex",
            ),
            initial.patternOperator,
        )
        inner.addView(patternOpView)
        val patternInput = input(p, "模式文本 pattern", initial.patternText, mono = true)
        inner.addView(fieldLabel(p, "模式文本"))
        inner.addView(patternInput)
        val (negateRow, negateSw) = switchRow(
            p, "取反 negate", "命中模式时判失败", initial.patternNegate)
        inner.addView(card(p).apply { addView(negateRow) })

        inner.addView(sectionTitle(p, "push 文件类规则参数（目标 push 时生效）"))
        val restrictedPathsInput = input(
            p, "受限路径，逗号分隔，如 .github/workflows/*",
            initial.restrictedPathsText, mono = true,
        )
        inner.addView(fieldLabel(p, "受限文件路径 restricted_file_paths"))
        inner.addView(restrictedPathsInput)
        val maxPathLenInput = input(
            p, "路径最大长度 1-1000", initial.maxFilePathLength.toString(), mono = true,
        )
        inner.addView(fieldLabel(p, "文件路径最大长度 max_file_path_length"))
        inner.addView(maxPathLenInput)
        val restrictedExtInput = input(
            p, "受限扩展名，逗号分隔，如 exe, dll",
            initial.restrictedExtensionsText, mono = true,
        )
        inner.addView(fieldLabel(p, "受限扩展名 restricted_file_extensions"))
        inner.addView(restrictedExtInput)
        val maxSizeInput = input(
            p, "文件最大体积 MB（1-100）", initial.maxFileSizeMb.toString(), mono = true,
        )
        inner.addView(fieldLabel(p, "文件最大体积 max_file_size（MB）"))
        inner.addView(maxSizeInput)

        inner.addView(sectionTitle(p, "绕过名单 bypass actors"))
        inner.addView(textView(
            "每行 actorId:actorType:bypassMode，如 5:RepositoryRole:always。" +
                "actorType 可为 Integration/OrganizationAdmin/RepositoryRole/Team/DeployKey；" +
                "bypassMode 为 always 或 pull_request。留空表示无人可绕过。",
            13f, p.textDim,
        ))
        val bypassInput = input(
            p, "每行一条（可空）", initial.bypassActorsText, mono = true, minLines = 2,
        )
        inner.addView(bypassInput)
        inner.addView(spacer(10))
        inner.addView(primaryButton(if (existingId == null) "新建规则集" else "保存规则集") {
            val form = RepoTailLogic.RulesetForm(
                name = nameInput.text.toString(),
                target = targetValue(),
                enforcement = enforcementValue(),
                includePatterns = RepoTailLogic.parsePatterns(includeInput.text.toString()),
                excludePatterns = RepoTailLogic.parsePatterns(excludeInput.text.toString()),
                rules = ruleSwitches.filterValues { it.isChecked }.keys,
                requiredApprovals = approvalsInput.text.toString().trim().toIntOrNull() ?: -1,
                dismissStaleReviews = dismissSw.isChecked,
                requireCodeOwnerReview = ownerSw.isChecked,
                requireLastPushApproval = lastPushSw.isChecked,
                requireThreadResolution = threadSw.isChecked,
                strictStatusChecks = strictSw.isChecked,
                statusCheckContexts = RepoTailLogic.parsePatterns(contextsInput.text.toString()),
                bypassActorsText = bypassInput.text.toString(),
                patternOperator = patternOpValue(),
                patternText = patternInput.text.toString(),
                patternNegate = negateSw.isChecked,
                restrictedPathsText = restrictedPathsInput.text.toString(),
                maxFilePathLength = maxPathLenInput.text.toString().trim().toIntOrNull() ?: -1,
                restrictedExtensionsText = restrictedExtInput.text.toString(),
                maxFileSizeMb = maxSizeInput.text.toString().trim().toIntOrNull() ?: -1,
            )
            try {
                RepoTailLogic.rulesetPayload(form)
            } catch (e: Exception) {
                status.text = "校验未通过：${e.message}"
                return@primaryButton
            }
            confirm(
                if (existingId == null) "新建规则集" else "保存规则集",
                "规则集「${form.name.trim()}」目标 ${form.target}、" +
                    "模式 ${RepoTailLogic.enforcementLabel(form.enforcement)}、" +
                    "规则 ${form.rules.joinToString(", ")}。" +
                    if (form.enforcement == "active") "\n保存后立即拦截不合规推送/合并。" else "",
                "保存",
            ) {
                runBg(status, "正在保存规则集…", {
                    if (existingId == null) {
                        val created = api.createRuleset(repo.owner, repo.name, form)
                        "已新建规则集「${created.str("name") ?: form.name}」#${created.long("id") ?: ""}"
                    } else {
                        api.updateRuleset(repo.owner, repo.name, existingId, form)
                        "已保存规则集 #$existingId"
                    }
                })
            }
        })
        return inner
    }

    if (existingId == null) {
        holder.addView(buildForm(RepoTailLogic.RulesetForm(), emptyList()))
    } else {
        async(holder) {
            val detail = api.ruleset(repo.owner, repo.name, existingId)
            buildForm(
                RepoTailLogic.rulesetFormFrom(detail),
                RepoTailLogic.unsupportedRuleTypes(detail),
            )
        }
    }
    return scroll
}

// ---- 分支生效规则 ----

fun MainActivity.branchRulesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView("查询某分支当前实际生效的全部规则（含组织级规则集）。", 14f, p.textDim))
    val branchInput = input(p, "分支名", repo.defaultBranch, mono = true)
    col.addView(fieldLabel(p, "分支"))
    col.addView(branchInput)
    col.addView(spacer(8))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        val branch = branchInput.text.toString().trim()
        if (branch.isEmpty()) {
            status.text = "请填写分支名"
            return
        }
        holder.removeAllViews()
        async(holder) {
            val rules = api.branchRules(repo.owner, repo.name, branch)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (rules.isEmpty()) {
                inner.addView(textView("分支 $branch 当前无生效规则", 15f, p.textDim))
            }
            for (r in rules) {
                inner.addView(card(p).apply {
                    addView(textView(r.str("type") ?: "规则", 15f, p.text, bold = true, mono = true))
                    addView(textView(
                        "来源规则集 #${r.long("ruleset_id") ?: "?"} · " +
                            (r.str("ruleset_source_type") ?: "") + " " + (r.str("ruleset_source") ?: ""),
                        13f, p.textDim,
                    ))
                    val params = r.obj("parameters")
                    if (params != null && params.map.isNotEmpty()) {
                        val raw = params.render()
                        addView(textView(
                            if (raw.length > 600) raw.take(600) + "…" else raw,
                            12f, p.textDim, mono = true,
                        ))
                    }
                })
            }
            inner
        }
    }
    col.addView(primaryButton("查询生效规则") { load() })
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- Autolinks ----

fun MainActivity.autolinksView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "Autolink 把 Issue/PR/提交文本里的「前缀+编号」自动变成外链，如 TICKET-123。",
        14f, p.textDim,
    ))
    col.addView(status)
    col.addView(sectionTitle(p, "已有 Autolinks"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.autolinks(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(textView("暂无 Autolink", 15f, p.textDim))
            for (a in items) {
                val id = a.long("id") ?: 0
                inner.addView(card(p).apply {
                    addView(textView(a.str("key_prefix") ?: "", 15f, p.text, bold = true, mono = true))
                    addView(textView(a.str("url_template") ?: "", 13f, p.textDim, mono = true))
                    addView(textView(
                        if (a.bool("is_alphanumeric") == true) "编号可含字母数字" else "编号仅数字",
                        13f, p.textDim,
                    ))
                    addView(tailSmallButton("删除", danger = true) {
                        confirm(
                            "删除 Autolink",
                            "删除前缀「${a.str("key_prefix") ?: id}」的 Autolink？已有文本中的链接将不再自动生成。",
                            "删除",
                        ) {
                            runBg(status, "正在删除…", {
                                api.deleteAutolink(repo.owner, repo.name, id)
                                "已删除 Autolink"
                            }) { load() }
                        }
                    })
                })
            }
            inner
        }
    }
    load()

    col.addView(sectionTitle(p, "新建 Autolink"))
    val prefixInput = input(p, "键前缀，如 TICKET-", mono = true)
    val templateInput = input(p, "URL 模板，含 <num>，如 https://example.com/t/<num>", mono = true)
    val (alphaRow, alphaSw) = switchRow(
        p, "编号可含字母数字", "is_alphanumeric；关闭则编号只匹配数字", true)
    col.addView(card(p).apply {
        addView(fieldLabel(p, "键前缀 key_prefix"))
        addView(prefixInput)
        addView(fieldLabel(p, "URL 模板 url_template（必须含 <num>）"))
        addView(templateInput)
        addView(alphaRow)
        addView(spacer(8))
        addView(primaryButton("新建 Autolink") {
            val prefix = prefixInput.text.toString()
            val template = templateInput.text.toString()
            RepoTailLogic.validateAutolink(prefix, template)?.let {
                status.text = it
                return@primaryButton
            }
            val alpha = alphaSw.isChecked
            runBg(status, "正在新建…", {
                api.createAutolink(repo.owner, repo.name, prefix, template, alpha)
                "已新建 Autolink「${prefix.trim()}」"
            }) {
                prefixInput.setText("")
                templateInput.setText("")
                load()
            }
        })
    })
    return scroll
}

// ---- 私密漏洞报告开关 ----

fun MainActivity.privateVulnView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "开启后，安全研究者可在仓库 Security 页私密提交漏洞报告（不公开开 Issue）。" +
            "该功能主要面向公开仓库；私有仓库或无权限时下方会如实显示状态。",
        14f, p.textDim,
    ))
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val enabled = api.privateVulnerabilityReporting(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView(
                    when (enabled) {
                        true -> "当前已开启私密漏洞报告"
                        false -> "当前未开启私密漏洞报告"
                        null -> "无法确认状态：未开启、私有仓库不支持或令牌无权限（404）"
                    },
                    15f, if (enabled == true) p.success else p.text, bold = true,
                ))
                val (row, sw) = switchRow(
                    p, "私密漏洞报告", "private vulnerability reporting", enabled == true)
                sw.setOnCheckedChangeListener { _, checked ->
                    if (!checked) {
                        confirm(
                            "关闭私密漏洞报告",
                            "关闭后研究者无法再私密提交报告，可能改为公开披露。确认关闭？",
                            "关闭",
                        ) {
                            runBg(status, "正在关闭…", {
                                api.setPrivateVulnerabilityReporting(repo.owner, repo.name, false)
                                "已关闭私密漏洞报告"
                            }) { load() }
                        }
                        sw.isChecked = true
                    } else {
                        runBg(status, "正在开启…", {
                            api.setPrivateVulnerabilityReporting(repo.owner, repo.name, true)
                            "已开启私密漏洞报告"
                        }) { load() }
                    }
                }
                addView(row)
            })
            inner
        }
    }
    load()
    return scroll
}

// ---- 仓库团队 ----

fun MainActivity.repoTeamsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "有权访问本仓库的组织团队。个人仓库无团队时列表为空；团队成员与权限调整在组织页。",
        14f, p.textDim,
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val teams = api.repoTeams(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (teams.isEmpty()) inner.addView(textView("暂无团队（个人仓库或未授予团队）", 15f, p.textDim))
        for (t in teams) {
            inner.addView(card(p).apply {
                addView(textView(t.str("name") ?: t.str("slug") ?: "团队", 15f, p.text, bold = true))
                addView(textView(
                    "@${t.str("slug") ?: ""} · 权限 ${RepoTailLogic.repoTeamPermissionLabel(t)}" +
                        (t.str("description")?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    13f, p.textDim,
                ))
            })
        }
        inner
    }
    return scroll
}

// ---- Fork 同步上游 / 服务端合并 ----

fun MainActivity.mergeToolsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    col.addView(sectionTitle(p, "Fork 同步上游"))
    col.addView(card(p).apply {
        addView(textView(
            if (repo.fork) "本仓库是 Fork，可把上游同名分支同步进来。冲突时服务端拒绝，不会强推覆盖本地提交。"
            else "本仓库不是 Fork（或列表数据未标 fork），同步上游大概率被服务端拒绝；仍可尝试。",
            14f, p.textDim,
        ))
        val branchInput = input(p, "分支名", repo.defaultBranch, mono = true)
        addView(fieldLabel(p, "要同步的分支"))
        addView(branchInput)
        addView(spacer(8))
        addView(primaryButton("同步上游分支") {
            val branch = branchInput.text.toString().trim()
            RepoTailLogic.validateRefName(branch, "分支")?.let {
                status.text = it
                return@primaryButton
            }
            confirm(
                "同步上游",
                "把上游仓库的 $branch 分支合并进 ${repo.fullName} 的 $branch？冲突时将失败并保留现状。",
                "同步",
            ) {
                runBg(status, "正在同步上游 $branch…", {
                    api.mergeUpstream(repo.owner, repo.name, branch)
                })
            }
        })
    })

    col.addView(sectionTitle(p, "服务端合并分支"))
    col.addView(card(p).apply {
        addView(textView(
            "在服务端把 head 合并进 base（等价网页端 merge，不走 PR）。" +
                "受分支保护/规则集约束；冲突时失败，不产生合并提交。",
            14f, p.textDim,
        ))
        val baseInput = input(p, "base 目标分支", repo.defaultBranch, mono = true)
        val headInput = input(p, "head 来源分支或提交 sha", mono = true)
        val messageInput = input(p, "合并提交信息（可空）", mono = true)
        addView(fieldLabel(p, "base（目标）"))
        addView(baseInput)
        addView(fieldLabel(p, "head（来源）"))
        addView(headInput)
        addView(fieldLabel(p, "提交信息"))
        addView(messageInput)
        addView(spacer(8))
        addView(dangerButton(p, "合并 head 到 base") {
            val base = baseInput.text.toString()
            val head = headInput.text.toString()
            RepoTailLogic.validateMerge(base, head)?.let {
                status.text = it
                return@dangerButton
            }
            val message = messageInput.text.toString()
            confirm(
                "服务端合并",
                "把 ${head.trim()} 合并进 ${repo.fullName} 的 ${base.trim()}？" +
                    "此操作直接改动目标分支，不走 PR 评审。",
                "合并",
            ) {
                runBg(status, "正在合并…", {
                    val result = api.mergeBranches(repo.owner, repo.name, base, head, message)
                    if (result == null) "已是最新，无需合并"
                    else "合并完成，新提交 ${(result.str("sha") ?: "").take(12)}"
                })
            }
        })
    })
    return scroll
}

// ---- Git 对象工具：blob / matching-refs ----

fun MainActivity.gitToolsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    col.addView(sectionTitle(p, "Blob 直读"))
    col.addView(textView("按 blob sha 读取文件内容（上限 512KB 文本预览，二进制不预览）。", 14f, p.textDim))
    val shaInput = input(p, "blob sha（40 位）", mono = true)
    col.addView(shaInput)
    col.addView(spacer(8))
    val blobHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(primaryButton("读取 Blob") {
        val sha = shaInput.text.toString().trim()
        if (sha.isEmpty() || sha.any { it.isWhitespace() }) {
            status.text = "请填写 blob sha"
            return@primaryButton
        }
        blobHolder.removeAllViews()
        async(blobHolder) {
            val blob = RepoTailLogic.decodeBlob(api.gitBlob(repo.owner, repo.name, sha))
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView("大小 ${blob.size} B", 13f, p.textDim))
                if (blob.text != null) {
                    addView(textView(blob.text, 13f, p.text, mono = true))
                } else {
                    addView(textView(blob.truncatedNote ?: "无法预览", 14f, p.amber))
                }
            })
            inner
        }
    })
    col.addView(blobHolder)

    col.addView(sectionTitle(p, "Matching Refs"))
    col.addView(textView(
        "按前缀列引用，如 heads/feature、tags/v、heads（全部分支）。",
        14f, p.textDim,
    ))
    val refInput = input(p, "ref 前缀", "heads", mono = true)
    col.addView(refInput)
    col.addView(spacer(8))
    val refsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun loadRefs() {
        val prefix = refInput.text.toString().trim()
        if (prefix.isEmpty()) {
            status.text = "请填写 ref 前缀"
            return
        }
        refsHolder.removeAllViews()
        async(refsHolder) {
            val refs = api.matchingRefs(repo.owner, repo.name, prefix)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (refs.isEmpty()) inner.addView(textView("无匹配引用", 15f, p.textDim))
            for ((ref, sha) in refs.take(100)) {
                inner.addView(card(p).apply {
                    addView(textView(ref, 14f, p.text, mono = true))
                    addView(textView(sha.take(12), 12f, p.textDim, mono = true))
                })
            }
            if (refs.size > 100) {
                inner.addView(textView("…共 ${refs.size} 条，只显示前 100", 13f, p.textDim))
            }
            inner
        }
    }
    col.addView(primaryButton("查询引用") { loadRefs() })
    col.addView(refsHolder)
    return scroll
}

// ---- Webhook 投递 / 重投 ----

fun MainActivity.webhookDeliveriesView(repo: Repo, hook: Webhook): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "Webhook #${hook.id} · ${hook.url}\n只显示投递摘要，不显示 payload/headers（可能含签名材料）。",
        14f, p.textDim,
    ))
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.webhookDeliveries(repo.owner, repo.name, hook.id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(textView("暂无投递记录", 15f, p.textDim))
            for (d in items) {
                val id = d.long("id") ?: 0
                val (title, sub) = RepoTailLogic.deliverySummary(d)
                val code = d.long("status_code") ?: 0
                inner.addView(card(p).apply {
                    addView(textView(title, 15f, p.text, bold = true))
                    addView(textView(
                        "#$id · $sub", 13f,
                        if (code in 200..299) p.success else p.danger,
                    ))
                    addView(tailSmallButton("重投此事件") {
                        confirm(
                            "重投 Webhook 事件",
                            "向 ${hook.url} 重新投递事件「$title」（#$id）？" +
                                "接收端会再次收到同一 payload，请确认其幂等处理。",
                            "重投",
                        ) {
                            runBg(status, "正在重投 #$id…", {
                                api.redeliverWebhook(repo.owner, repo.name, hook.id, id)
                                "已请求重投 #$id，稍后刷新看新记录"
                            }) { load() }
                        }
                    })
                })
            }
            inner
        }
    }
    load()
    col.addView(ghostButton("刷新投递记录") { load() })
    return scroll
}

// ---- 环境评审人 / 部署分支策略 ----

fun MainActivity.environmentProtectionView(repo: Repo, envName: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "环境 $envName 的部署保护：等待时间、防自审、评审人名单、部署分支策略。" +
            "评审人用数字 ID（User:ID / Team:ID），最多 6 个；保存为整体提交本页四项。",
        14f, p.textDim,
    ))
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val detail = api.environmentDetail(repo.owner, repo.name, envName)
        val summary = RepoTailLogic.environmentDetailSummary(detail)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(card(p).apply {
            addView(textView("当前保护", 15f, p.text, bold = true))
            addView(textView(
                "等待 ${summary.waitTimer?.let { "$it 分钟" } ?: "未设置"} · " +
                    "防自审 ${when (summary.preventSelfReview) {
                        true -> "开"; false -> "关"; null -> "未设置"
                    }}",
                14f, p.textDim,
            ))
            addView(textView(
                if (summary.reviewerLines.isEmpty()) "评审人：无（部署无需批准）"
                else "评审人：${summary.reviewerLines.joinToString("、")}",
                14f, p.textDim,
            ))
            addView(textView(
                "部署分支策略：${RepoTailLogic.branchPolicyLabel(summary.branchPolicy)}",
                14f, p.textDim,
            ))
        })

        val waitInput = input(
            p, "等待分钟 0-43200", summary.waitTimer?.toString() ?: "0", mono = true)
        val (preventRow, preventSw) = switchRow(
            p, "防自审", "触发部署的人不能批准自己的部署",
            summary.preventSelfReview ?: false)
        val reviewersInput = input(
            p, "每行 User:ID 或 Team:ID（留空清空评审人）",
            summary.reviewersText, mono = true, minLines = 3)
        val (policyView, policyValue) = tailCyclePicker(
            "部署分支策略（点击切换）",
            listOf(
                "none" to RepoTailLogic.branchPolicyLabel("none"),
                "protected" to RepoTailLogic.branchPolicyLabel("protected"),
                "custom" to RepoTailLogic.branchPolicyLabel("custom") + "（模式在网页端维护）",
            ),
            summary.branchPolicy.takeIf { it in setOf("none", "protected", "custom") } ?: "none",
        )
        inner.addView(fieldLabel(p, "部署等待时间（分钟）"))
        inner.addView(waitInput)
        inner.addView(card(p).apply { addView(preventRow) })
        inner.addView(fieldLabel(p, "评审人（数字 ID，最多 6 个；清空即部署无需批准）"))
        inner.addView(reviewersInput)
        inner.addView(policyView)
        inner.addView(spacer(8))
        inner.addView(primaryButton("保存环境保护") {
            val waitText = waitInput.text.toString().trim()
            val waitTimer = waitText.toIntOrNull()
            if (waitTimer == null || waitTimer !in 0..43200) {
                status.text = "等待分钟须为 0-43200 的整数"
                return@primaryButton
            }
            val reviewers = try {
                RepoTailLogic.parseReviewers(reviewersInput.text.toString())
            } catch (e: Exception) {
                status.text = "评审人校验未通过：${e.message}"
                return@primaryButton
            }
            val policy = policyValue()
            val prevent = preventSw.isChecked
            val weakening = (summary.reviewerLines.isNotEmpty() && reviewers.isEmpty()) ||
                (summary.branchPolicy != "none" && policy == "none")
            confirm(
                "保存环境保护",
                "环境 $envName：等待 $waitTimer 分钟、防自审${if (prevent) "开" else "关"}、" +
                    "评审人 ${reviewers.size} 个、分支策略 ${RepoTailLogic.branchPolicyLabel(policy)}。" +
                    if (weakening) "\n注意：本次保存会削弱现有部署保护（清空评审人或关闭分支策略）。" else "",
                "保存",
            ) {
                runBg(status, "正在保存环境保护…", {
                    api.updateEnvironmentProtection(
                        repo.owner, repo.name, envName, waitTimer, prevent, reviewers, policy)
                    "已保存环境 $envName 的部署保护"
                })
            }
        })
        inner
    }
    return scroll
}
