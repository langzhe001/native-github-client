package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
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

// ---- DSH 分组骨架小件（本文件私有） ----

/** 分组卡内的表单行：一行装一组字段，内边距对齐 navRow。 */
private fun MainActivity.tailFormRow(build: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        build()
    }

/** 分组卡内列表项之间的发丝分隔线（左缩进对齐文字，与 groupCard 一致）。 */
private fun MainActivity.tailDivider(): View = View(this).apply {
    setBackgroundColor(p.divider)
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx(),
    ).apply { leftMargin = dp(Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP) }
}

/** 分组卡内的说明/空状态行。 */
private fun MainActivity.tailTextRow(text: String, color: Int): View =
    textView(text, Palette.T_BODY, color).apply {
        setPadding(dp(16), dp(14), dp(16), dp(14))
        tag = Palette.PAD_CARD_H
    }

/** 彩色图标片（36dp / r12，身份色与 navRow 同源）。 */
private fun MainActivity.tailChip(iconRes: Int): View = LinearLayout(this).apply {
    gravity = Gravity.CENTER
    background = rounded(p.chipColors(iconRes).first, Palette.R_CHIP)
    layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
        .apply { rightMargin = dp(Palette.ICON_GAP) }
    addView(ImageView(this@tailChip).apply {
        setImageResource(iconRes)
        setColorFilter(p.chipColors(iconRes).second)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
    })
}

/** 不可点的分组行：彩色图标片 + 标题/副标题 + 右侧值（无假箭头）。 */
private fun MainActivity.tailChipRow(
    iconRes: Int, title: String, subtitle: String? = null,
    trailing: String? = null, titleColor: Int? = null, monoTitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(Palette.ROW_MIN_H)
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
    addView(tailChip(iconRes))
    addView(LinearLayout(this@tailChipRow).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        addView(textView(title, Palette.T_BODY, titleColor ?: p.text, mono = monoTitle, maxLines = 2))
        if (!subtitle.isNullOrBlank()) {
            addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, maxLines = 2))
        }
    })
    if (!trailing.isNullOrBlank()) {
        addView(textView(trailing, Palette.T_BODY, p.textFaint, maxLines = 1).apply {
            setPadding(dp(8), 0, dp(4), 0)
        })
    }
}

/** 标签 + 循环选择按钮，返回视图与当前值读取器。options 为 值 to 显示名。 */
private fun MainActivity.tailCyclePicker(
    label: String, options: List<Pair<String, String>>, initialValue: String? = null,
): Pair<View, () -> String> {
    var idx = options.indexOfFirst { it.first == initialValue }.coerceAtLeast(0)
    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(fieldLabel(p, label))
    if (options.size in 2..5 && options.all { it.second.length <= 8 }) {
        col.addView(segmentedControl(p, options.map { it.second }, idx) { idx = it })
    } else {
        val btn = ghostButton(if (options.isEmpty()) "无可选项" else options[idx].second) {}
        btn.setOnClickListener {
            if (options.isEmpty()) return@setOnClickListener
            idx = (idx + 1) % options.size
            btn.text = options[idx].second
        }
        col.addView(btn)
    }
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
    col.addView(pageHeader(
        p, "仓库长尾",
        "${repo.fullName} · 以下功能多需仓库管理员或 push 权限；无权限/未开启时各页会如实显示失败原因。",
    ))
    col.addView(groupedSection(p, "统计与检查", R.drawable.ic_bar, listOf(
        navRow(p, R.drawable.ic_bar, "流量与仓库统计", "views/clones/热门路径/来源、提交活动/代码频率/打卡图") {
            push("流量与统计") { trafficStatsView(repo) }
        },
        navRow(p, R.drawable.ic_check, "Check Runs 与部署", "提交检查/注解/合并状态、部署记录与状态") {
            push("Check 与部署") { checksDeploymentsView(repo) }
        },
        navRow(p, R.drawable.ic_health, "仓库活动 / CODEOWNERS", "活动记录、CODEOWNERS 错误、协作者权限查询") {
            push("仓库活动") { repoActivityView(repo) }
        },
    )))
    col.addView(groupedSection(p, "安全", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_note, "安全公告", "仓库 security advisories 列表与详情") {
            push("安全公告") { securityAdvisoriesView(repo) }
        },
        navRow(p, R.drawable.ic_note, "新建安全公告", "草稿公告表单（发布到网页）") {
            push("新建安全公告") { createAdvisoryView(repo) }
        },
        navRow(p, R.drawable.ic_file, "Dependabot 配置", ".github/dependabot.yml 读取、模板生成与保存") {
            push("Dependabot 配置") { dependabotConfigView(repo) }
        },
        navRow(p, R.drawable.ic_key, "私密漏洞报告", "允许安全研究者私密报告漏洞的开关") {
            push("私密漏洞报告") { privateVulnView(repo) }
        },
        navRow(p, R.drawable.ic_key, "本仓可用组织 Secrets/Variables", "组织级只读（改到组织页）") {
            push("组织 Secrets 只读") { repoOrgSecretsReadView(repo) }
        },
    )))
    col.addView(groupedSection(p, "规则与协作", R.drawable.ic_check, listOf(
        navRow(p, R.drawable.ic_check, "新建规则集", "分支/标签保护规则集（编辑在安全页规则集列表）") {
            push("新建规则集") { rulesetEditView(repo, null) }
        },
        navRow(p, R.drawable.ic_search, "分支生效规则", "查询某分支实际生效的全部规则") {
            push("分支生效规则") { branchRulesView(repo) }
        },
        navRow(p, R.drawable.ic_search, "Autolinks", "把 TICKET-123 之类文本自动链到外部系统") {
            push("Autolinks") { autolinksView(repo) }
        },
        navRow(p, R.drawable.ic_person, "仓库团队", "有权访问本仓库的组织团队与权限") {
            push("仓库团队") { repoTeamsView(repo) }
        },
        navRow(p, R.drawable.ic_folder, "环境 Variable 详情 / 发行说明 GET", "单个环境变量查询、generate-notes 预览") {
            push("环境变量详情") { envVariableDetailView(repo) }
        },
    )))
    col.addView(groupedSection(p, "Git 工具", R.drawable.ic_code, listOf(
        navRow(p, R.drawable.ic_repo, "Fork 同步与服务端合并", "同步上游分支、服务端合并分支") {
            push("同步与合并") { mergeToolsView(repo) }
        },
        navRow(p, R.drawable.ic_code, "Git 对象工具", "blob 按 sha 直读、matching-refs 前缀查询") {
            push("Git 对象工具") { gitToolsView(repo) }
        },
        navRow(p, R.drawable.ic_code, "通用 Ref 工具", "PATCH/DELETE git/refs（危险，二次确认）", danger = true) {
            push("Ref 工具") { gitRefToolsView(repo) }
        },
    )))
    return scroll
}

// ---- 流量与仓库统计 ----

fun MainActivity.trafficStatsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "流量与统计",
        "流量统计需 push 权限、只保留近 14 天；仓库统计首次计算可能回 202，应用内会自动重试。",
    ))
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
            inner.addView(heroCard(p).apply {
                addView(LinearLayout(this@trafficStatsView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tailChip(R.drawable.ic_bar))
                    addView(LinearLayout(this@trafficStatsView).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                        addView(textView("流量（近 14 天）", Palette.T_CAPTION, p.textDim))
                        addView(textView(
                            "访问 ${views.count} 次 · 独立访客 ${views.uniques}",
                            Palette.T_TITLE, p.text, bold = true,
                        ))
                        addView(textView(
                            "克隆 ${clones.count} 次 · 独立访客 ${clones.uniques}",
                            Palette.T_BODY_SMALL, p.textDim,
                        ))
                    })
                })
            })
            val recent = views.days.takeLast(7)
            if (recent.isNotEmpty()) {
                inner.addView(groupedSection(
                    p, "最近 7 天访问", R.drawable.ic_bar,
                    recent.map { (day, count, uniques) ->
                        keyValueRow(p, day, "$count 次 · $uniques 人", monoValue = true)
                    },
                ))
            }
            if (paths.isNotEmpty()) {
                inner.addView(groupedSection(
                    p, "热门路径", R.drawable.ic_folder,
                    paths.take(10).map { (path, count, uniques) ->
                        tailChipRow(
                            R.drawable.ic_file, path, "$count 次 · $uniques 人",
                            monoTitle = true,
                        )
                    },
                ))
            }
            if (referrers.isNotEmpty()) {
                inner.addView(groupedSection(
                    p, "热门来源", R.drawable.ic_search,
                    referrers.take(10).map { (ref, count, uniques) ->
                        tailChipRow(R.drawable.ic_search, ref, "$count 次 · $uniques 人")
                    },
                ))
            }
            inner
        }
    }
    loadTraffic()
    col.addView(ghostButton("刷新流量") { loadTraffic() })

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
                inner.addView(banner(
                    p,
                    "统计仍在服务端计算中（202），已自动重试 3 次。请稍后再点刷新。",
                    BannerKind.WARNING,
                ))
                return@async inner
            }
            val statRows = mutableListOf<View>()
            activity?.let {
                val s = RepoTailLogic.commitActivitySummary(it)
                statRows.add(tailChipRow(
                    R.drawable.ic_bar, "提交活动（近一年）",
                    "共 ${s.totalYear} 次提交 · ${s.weeks} 周 · 最近一周 ${s.lastWeekTotal} 次 · " +
                        "最忙一周 ${s.busiestWeekTotal} 次",
                ))
            } ?: statRows.add(tailTextRow("提交活动计算中（202），稍后刷新", p.amber))
            frequency?.let {
                val (add, del, weeks) = RepoTailLogic.codeFrequencySummary(it)
                statRows.add(tailChipRow(
                    R.drawable.ic_code, "代码频率",
                    "近 $weeks 周：新增 $add 行 · 删除 $del 行",
                ))
            } ?: statRows.add(tailTextRow("代码频率计算中（202），稍后刷新", p.amber))
            punch?.let {
                val s = RepoTailLogic.punchCardSummary(it)
                statRows.add(tailChipRow(
                    R.drawable.ic_radar, "打卡图 punch card",
                    if (s.total == 0L) "暂无提交分布数据"
                    else "共 ${s.total} 次 · 最忙时段 ${RepoTailLogic.weekdayLabel(s.busiestDay)} " +
                        "${s.busiestHour}:00（${s.busiestCount} 次）",
                ))
            } ?: statRows.add(tailTextRow("打卡图计算中（202），稍后刷新", p.amber))
            inner.addView(groupedSection(p, "仓库统计", R.drawable.ic_bar, statRows))
            contributors?.let {
                val top = RepoTailLogic.contributorStatsSummary(it)
                inner.addView(groupedSection(
                    p, "贡献者统计（按提交数）", R.drawable.ic_person,
                    if (top.isEmpty()) listOf(tailTextRow("暂无数据", p.textDim))
                    else top.take(20).map { (login, total) ->
                        tailChipRow(
                            R.drawable.ic_person, "@$login", "贡献者",
                            trailing = "$total 次",
                        )
                    },
                ))
            } ?: inner.addView(banner(p, "贡献者统计计算中（202），稍后刷新", BannerKind.WARNING))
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
    col.addView(pageHeader(
        p, "Check 与部署", "按分支名、标签或提交 sha 查询检查结果与合并状态。",
    ))
    val status = textView("", 14f, p.textDim)
    val refInput = input(p, "分支/标签/sha", repo.defaultBranch, mono = true)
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
            inner.addView(heroCard(p).apply {
                addView(LinearLayout(this@checksDeploymentsView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tailChip(R.drawable.ic_check))
                    addView(LinearLayout(this@checksDeploymentsView).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                        addView(textView("合并状态", Palette.T_CAPTION, p.textDim))
                        addView(textView(
                            RepoTailLogic.combinedStatusLabel(state),
                            Palette.T_TITLE, when (state) {
                                "success" -> p.success
                                "failure", "error" -> p.danger
                                else -> p.amber
                            }, bold = true,
                        ))
                    })
                })
            })
            val statuses = combined.arr("statuses").mapNotNull { it as? Json.Obj }
            inner.addView(groupedSection(
                p, "外部状态检查", R.drawable.ic_check,
                if (statuses.isEmpty()) {
                    listOf(tailTextRow("无外部状态检查（statuses 为空）", p.textDim))
                } else {
                    statuses.map { s ->
                        tailChipRow(
                            R.drawable.ic_check,
                            s.str("context") ?: "",
                            s.str("description")?.takeIf { it.isNotBlank() },
                            trailing = s.str("state") ?: "",
                        )
                    }
                },
            ))
            if (runs.isEmpty()) {
                inner.addView(emptyState(p, "该引用暂无 Check Run"))
            } else {
                inner.addView(groupedSection(
                    p, "Check Runs（$total）", R.drawable.ic_check,
                    runs.map { run -> checkRunCard(repo, run) },
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "按引用查询", R.drawable.ic_check, listOf(
        tailFormRow {
            addView(fieldLabel(p, "引用 ref"))
            addView(refInput)
            addView(spacer(8))
            addView(primaryButton("查询检查") { loadChecks() })
        },
    )))
    col.addView(checkHolder)
    loadChecks()

    // 按 check suite 查询
    val suiteInput = input(p, "check suite ID（数字）", mono = true)
    val suiteHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val suiteBtn = ghostButton("查询该 Suite 的 Check Runs") {
        val id = suiteInput.text.toString().trim().toLongOrNull()
        if (id == null || id <= 0) {
            status.text = "请填写正整数 suite ID"
            return@ghostButton
        }
        suiteHolder.removeAllViews()
        async(suiteHolder) {
            val (total, runs) = api.checkSuiteRuns(repo.owner, repo.name, id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (runs.isEmpty()) {
                inner.addView(tailTextRow("该 Suite 暂无 Check Run", p.textDim))
            } else {
                inner.addView(groupedSection(
                    p, "Check Runs（$total）", R.drawable.ic_check,
                    runs.map { run -> checkRunCard(repo, run) },
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "按 Check Suite 查询", R.drawable.ic_check, listOf(
        tailFormRow {
            addView(fieldLabel(p, "Check Suite ID"))
            addView(suiteInput)
            addView(spacer(8))
            addView(suiteBtn)
        },
    )))
    col.addView(suiteHolder)

    // 部署
    val envInput = input(p, "按环境过滤（可空），如 production", mono = true)
    val deployHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun loadDeployments() {
        val env = envInput.text.toString().trim().ifEmpty { null }
        deployHolder.removeAllViews()
        async(deployHolder) {
            val items = api.deployments(repo.owner, repo.name, env)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无部署记录"))
            } else {
                inner.addView(groupedSection(
                    p, "部署记录（${items.size}）", R.drawable.ic_play,
                    items.map { d ->
                        val id = d.long("id") ?: 0
                        tailFormRow {
                            addView(LinearLayout(this@checksDeploymentsView).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                addView(tailChip(R.drawable.ic_play))
                                addView(LinearLayout(this@checksDeploymentsView).apply {
                                    orientation = LinearLayout.VERTICAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                    )
                                    addView(textView(
                                        "${d.str("environment") ?: "部署"} · ${d.str("ref") ?: ""}",
                                        Palette.T_BODY, p.text, bold = true,
                                    ))
                                    addView(textView(
                                        "#$id · ${(d.str("sha") ?: "").take(12)} · " +
                                            fmtTailTime(d.str("created_at")) +
                                            (d.str("description")?.takeIf { it.isNotBlank() }
                                                ?.let { " · $it" } ?: ""),
                                        Palette.T_CAPTION, p.textFaint,
                                    ))
                                })
                            })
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
                        }
                    },
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "部署记录", R.drawable.ic_play, listOf(
        tailFormRow {
            addView(fieldLabel(p, "环境过滤"))
            addView(envInput)
            addView(spacer(8))
            addView(ghostButton("刷新部署记录") { loadDeployments() })
        },
    )))
    col.addView(deployHolder)
    loadDeployments()
    col.addView(status)
    return scroll
}

private fun MainActivity.checkRunCard(repo: Repo, run: Json.Obj): View = tailFormRow {
    val name = run.str("name") ?: "Check Run"
    val st = run.str("status")
    val conclusion = run.str("conclusion")
    addView(LinearLayout(this@checkRunCard).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(tailChip(R.drawable.ic_check))
        addView(LinearLayout(this@checkRunCard).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(textView(name, Palette.T_BODY, p.text, bold = true))
            addView(textView(
                "${RepoTailLogic.checkStateLabel(st, conclusion)} · " +
                    "${run.obj("app")?.str("name") ?: ""} · ${fmtTailTime(run.str("started_at"))}",
                Palette.T_CAPTION,
                if (RepoTailLogic.isCheckFailure(st, conclusion)) p.danger else p.textFaint,
            ))
        })
    })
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
    col.addView(pageHeader(
        p, "安全公告",
        "仓库 security advisories。新建在「仓库长尾」；发布/关闭/申请 CVE 在详情页操作（需管理员权限）。",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.securityAdvisories(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            inner.addView(emptyState(p, "暂无安全公告"))
        } else {
            inner.addView(groupedSection(
                p, "安全公告（${items.size}）", R.drawable.ic_note,
                items.map { a ->
                    val (title, sub) = RepoTailLogic.advisorySummary(a)
                    val ghsa = a.str("ghsa_id") ?: ""
                    if (ghsa.isNotBlank()) {
                        navRow(p, R.drawable.ic_note, title, sub) {
                            push(ghsa) { securityAdvisoryDetailView(repo, ghsa) }
                        }
                    } else {
                        tailChipRow(R.drawable.ic_note, title, sub)
                    }
                },
            ))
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
        inner.addView(heroCard(p).apply {
            addView(LinearLayout(this@securityAdvisoryDetailView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(tailChip(R.drawable.ic_note))
                addView(LinearLayout(this@securityAdvisoryDetailView).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView(
                        a.str("summary") ?: ghsaId, Palette.T_TITLE, p.text, bold = true,
                    ))
                    addView(textView(
                        listOfNotNull(
                            a.str("ghsa_id"), a.str("cve_id")?.takeIf { it.isNotBlank() },
                            a.str("state"), a.str("severity")?.let { "严重度 $it" },
                            a.obj("cvss")?.let { "CVSS ${it["score"]?.let { s -> (s as? Json.Num)?.raw } ?: ""}" },
                        ).joinToString(" · "),
                        Palette.T_CAPTION, p.textDim,
                    ))
                    addView(textView(
                        "发布 ${fmtTailTime(a.str("published_at"))} · 更新 ${fmtTailTime(a.str("updated_at"))}",
                        Palette.T_CAPTION, p.textDim,
                    ))
                })
            })
        })
        val desc = a.str("description")?.takeIf { it.isNotBlank() }
        if (desc != null) {
            inner.addView(groupLabel(p, "描述", R.drawable.ic_text))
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
            inner.addView(groupedSection(
                p, "受影响包", R.drawable.ic_folder,
                vulns.map { v ->
                    val pkg = v.obj("package")
                    tailChipRow(
                        R.drawable.ic_folder,
                        "${pkg?.str("ecosystem") ?: ""} / ${pkg?.str("name") ?: ""}",
                        "受影响范围 ${v.str("vulnerable_version_range") ?: "未知"} · " +
                            "修复版本 ${v.str("patched_versions") ?: "暂无"}",
                        monoTitle = true,
                    )
                },
            ))
        }
        inner
    }
    return scroll
}

// ---- Dependabot 配置 ----

fun MainActivity.dependabotConfigView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "Dependabot 配置",
        "编辑默认分支的 .github/dependabot.yml。保存即产生一次提交；" +
            "文件已被他人修改时服务端会拒绝（sha 冲突），请重新打开本页再改。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val cfg = api.dependabotConfig(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(banner(
                p,
                if (cfg.text == null) "尚无 .github/dependabot.yml，可用下方模板生成后保存新建。"
                else "已读取现有配置（sha ${(cfg.sha ?: "").take(12)}）。",
            ))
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
            val templateBtn = ghostButton("用模板填充编辑器（覆盖当前内容）") {
                try {
                    editor.setText(RepoTailLogic.dependabotTemplate(
                        ecoValue(), dirInput.text.toString(), intervalValue()))
                    status.text = "已生成模板，可继续编辑后保存"
                } catch (e: Exception) {
                    status.text = "模板生成失败：${e.message}"
                }
            }
            val saveBtn = primaryButton(if (cfg.text == null) "保存并新建配置" else "保存配置") {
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
            }
            inner.addView(groupedSection(p, "模板生成", R.drawable.ic_file, listOf(
                tailFormRow {
                    addView(ecoView)
                    addView(intervalView)
                    addView(fieldLabel(p, "模板目录 directory"))
                    addView(dirInput)
                    addView(spacer(8))
                    addView(templateBtn)
                },
            )))
            inner.addView(groupedSection(p, "配置内容", R.drawable.ic_code, listOf(
                tailFormRow {
                    addView(fieldLabel(p, "配置内容（YAML，空格缩进，不能用 Tab）"))
                    addView(editor)
                    addView(fieldLabel(p, "提交信息"))
                    addView(messageInput)
                    addView(spacer(8))
                    addView(saveBtn)
                },
            )))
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
    col.addView(pageHeader(p, "告警处置", repo.fullName))
    col.addView(heroCard(p).apply {
        addView(LinearLayout(this@alertDisposeView).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(tailChip(R.drawable.ic_health))
            addView(LinearLayout(this@alertDisposeView).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
                addView(textView(
                    "${RepoTailLogic.alertKindLabel(kind)}告警 #$number",
                    Palette.T_TITLE, p.text, bold = true,
                ))
                addView(textView(
                    "当前状态：${RepoTailLogic.alertStateLabel(state)} · " +
                        "创建 ${fmtTailTime(alert.str("created_at"))}",
                    Palette.T_CAPTION, p.textDim,
                ))
            })
            addView(badge(
                p, RepoTailLogic.alertStateLabel(state),
                if (state == "open") p.dangerSoft else p.surfaceMuted,
                if (state == "open") p.danger else p.textDim,
            ))
        })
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
    col.addView(groupedSection(p, "处置", R.drawable.ic_health, listOf(
        tailFormRow {
            addView(reasonView)
            addView(fieldLabel(p, "备注"))
            addView(commentInput)
        },
    )))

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
    col.addView(pageHeader(
        p, if (existingId == null) "新建规则集" else "编辑规则集",
        if (existingId == null) "新建分支/标签/push 规则集。push 目标只支持文件类规则且无包含模式；模式类规则官方限企业内仓库。保存后按执行模式生效。"
        else "编辑规则集 #$existingId，保存为整体覆盖。本表单不支持的规则类型会在下方明示，保存将丢弃它们。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun buildForm(initial: RepoTailLogic.RulesetForm, unsupported: List<String>): View {
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (unsupported.isNotEmpty()) {
            inner.addView(banner(
                p,
                "注意：此规则集含本表单不支持的规则类型 ${unsupported.joinToString(", ")}，" +
                    "在本页保存会丢弃它们。如需保留请到网页端编辑。",
                BannerKind.DANGER,
            ))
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
        inner.addView(groupedSection(p, "基本", R.drawable.ic_check, listOf(
            tailFormRow {
                addView(fieldLabel(p, "名称"))
                addView(nameInput)
                addView(targetView)
                addView(enforcementView)
                addView(fieldLabel(p, "包含模式（~DEFAULT_BRANCH 默认分支 / ~ALL 全部 / refs/heads/main）"))
                addView(includeInput)
                addView(fieldLabel(p, "排除模式"))
                addView(excludeInput)
            },
        )))

        val ruleSwitches = mutableMapOf<String, android.widget.Switch>()
        val ruleRows = mutableListOf<View>()
        for ((type, label) in RepoTailLogic.rulesetRuleTypes) {
            val (row, sw) = switchRow(p, label, null, type in initial.rules)
            ruleSwitches[type] = sw
            ruleRows.add(row)
        }
        inner.addView(groupedSection(p, "规则（勾选生效）", R.drawable.ic_check, ruleRows))

        val approvalsInput = input(
            p, "所需批准数 0-10", initial.requiredApprovals.toString(), mono = true,
        )
        val (dismissRow, dismissSw) = switchRow(
            p, "新推送后撤销旧批准", "dismiss_stale_reviews_on_push", initial.dismissStaleReviews)
        val (ownerRow, ownerSw) = switchRow(
            p, "要求代码所有者评审", "require_code_owner_review", initial.requireCodeOwnerReview)
        val (lastPushRow, lastPushSw) = switchRow(
            p, "要求最后推送者之外的批准", "require_last_push_approval", initial.requireLastPushApproval)
        val (threadRow, threadSw) = switchRow(
            p, "要求解决全部评审线程", "required_review_thread_resolution", initial.requireThreadResolution)
        inner.addView(groupedSection(
            p, "PR 评审参数（勾选 pull_request 时生效）", R.drawable.ic_person,
            listOf(
                tailFormRow {
                    addView(fieldLabel(p, "所需批准数"))
                    addView(approvalsInput)
                },
                dismissRow, ownerRow, lastPushRow, threadRow,
            ),
        ))

        val contextsInput = input(
            p, "检查上下文名，逗号分隔（与 CI job 名一致）",
            initial.statusCheckContexts.joinToString(", "), mono = true,
        )
        val (strictRow, strictSw) = switchRow(
            p, "严格模式（分支须与目标分支同步）",
            "strict_required_status_checks_policy", initial.strictStatusChecks,
        )
        inner.addView(groupedSection(
            p, "状态检查参数（勾选 required_status_checks 时生效）", R.drawable.ic_check,
            listOf(
                tailFormRow {
                    addView(fieldLabel(p, "检查上下文 contexts"))
                    addView(contextsInput)
                },
                strictRow,
            ),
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
        val patternInput = input(p, "模式文本 pattern", initial.patternText, mono = true)
        val (negateRow, negateSw) = switchRow(
            p, "取反 negate", "命中模式时判失败", initial.patternNegate)
        inner.addView(groupedSection(
            p, "模式类规则参数（勾选 *_pattern 时生效，多条共用）", R.drawable.ic_text,
            listOf(
                tailTextRow(
                    "branch/tag/commit/邮箱模式规则官方仅限企业内仓库，个人与普通组织仓库保存会被服务端拒绝。",
                    p.textDim,
                ),
                tailFormRow {
                    addView(patternOpView)
                    addView(fieldLabel(p, "模式文本"))
                    addView(patternInput)
                },
                negateRow,
            ),
        ))

        val restrictedPathsInput = input(
            p, "受限路径，逗号分隔，如 .github/workflows/*",
            initial.restrictedPathsText, mono = true,
        )
        // （字段在下方分组段统一装配）
        val maxPathLenInput = input(
            p, "路径最大长度 1-1000", initial.maxFilePathLength.toString(), mono = true,
        )

        val restrictedExtInput = input(
            p, "受限扩展名，逗号分隔，如 exe, dll",
            initial.restrictedExtensionsText, mono = true,
        )

        val maxSizeInput = input(
            p, "文件最大体积 MB（1-100）", initial.maxFileSizeMb.toString(), mono = true,
        )
        inner.addView(groupedSection(
            p, "push 文件类规则参数（目标 push 时生效）", R.drawable.ic_folder,
            listOf(tailFormRow {
                addView(fieldLabel(p, "受限文件路径 restricted_file_paths"))
                addView(restrictedPathsInput)
                addView(fieldLabel(p, "文件路径最大长度 max_file_path_length"))
                addView(maxPathLenInput)
                addView(fieldLabel(p, "受限扩展名 restricted_file_extensions"))
                addView(restrictedExtInput)
                addView(fieldLabel(p, "文件最大体积 max_file_size（MB）"))
                addView(maxSizeInput)
            }),
        ))

        val bypassInput = input(
            p, "每行一条（可空）", initial.bypassActorsText, mono = true, minLines = 2,
        )
        inner.addView(groupedSection(p, "绕过名单 bypass actors", R.drawable.ic_person, listOf(
            tailFormRow {
                addView(textView(
                    "每行 actorId:actorType:bypassMode，如 5:RepositoryRole:always。" +
                        "actorType 可为 Integration/OrganizationAdmin/RepositoryRole/Team/DeployKey；" +
                        "bypassMode 为 always 或 pull_request。留空表示无人可绕过。",
                    13f, p.textDim,
                ))
                addView(spacer(8))
                addView(bypassInput)
            },
        )))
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
    col.addView(pageHeader(
        p, "分支生效规则", "查询某分支当前实际生效的全部规则（含组织级规则集）。",
    ))
    val status = textView("", 14f, p.textDim)
    val branchInput = input(p, "分支名", repo.defaultBranch, mono = true)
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
                inner.addView(emptyState(p, "分支 $branch 当前无生效规则"))
            } else {
                inner.addView(groupedSection(
                    p, "生效规则（${rules.size}）", R.drawable.ic_check,
                    rules.map { r ->
                        tailFormRow {
                            addView(LinearLayout(this@branchRulesView).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                addView(tailChip(R.drawable.ic_check))
                                addView(LinearLayout(this@branchRulesView).apply {
                                    orientation = LinearLayout.VERTICAL
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                    )
                                    addView(textView(
                                        r.str("type") ?: "规则",
                                        Palette.T_BODY, p.text, bold = true, mono = true,
                                    ))
                                    addView(textView(
                                        "来源规则集 #${r.long("ruleset_id") ?: "?"} · " +
                                            (r.str("ruleset_source_type") ?: "") + " " +
                                            (r.str("ruleset_source") ?: ""),
                                        Palette.T_CAPTION, p.textFaint,
                                    ))
                                })
                            })
                            val params = r.obj("parameters")
                            if (params != null && params.map.isNotEmpty()) {
                                val raw = params.render()
                                addView(spacer(6))
                                addView(textView(
                                    if (raw.length > 600) raw.take(600) + "…" else raw,
                                    12f, p.textDim, mono = true,
                                ))
                            }
                        }
                    },
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "查询", R.drawable.ic_search, listOf(
        tailFormRow {
            addView(fieldLabel(p, "分支"))
            addView(branchInput)
            addView(spacer(8))
            addView(primaryButton("查询生效规则") { load() })
        },
    )))
    col.addView(holder)
    col.addView(status)
    load()
    return scroll
}

// ---- Autolinks ----

fun MainActivity.autolinksView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "Autolinks",
        "Autolink 把 Issue/PR/提交文本里的「前缀+编号」自动变成外链，如 TICKET-123。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "已有 Autolinks", R.drawable.ic_search, listOf(holder)))
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.autolinks(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(tailTextRow("暂无 Autolink", p.textDim))
            items.forEachIndexed { i, a ->
                if (i > 0) inner.addView(tailDivider())
                val id = a.long("id") ?: 0
                inner.addView(tailFormRow {
                    addView(LinearLayout(this@autolinksView).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(tailChip(R.drawable.ic_search))
                        addView(LinearLayout(this@autolinksView).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                            )
                            addView(textView(
                                a.str("key_prefix") ?: "",
                                Palette.T_BODY, p.text, bold = true, mono = true,
                            ))
                            addView(textView(
                                a.str("url_template") ?: "",
                                Palette.T_CAPTION, p.textFaint, mono = true,
                            ))
                            addView(textView(
                                if (a.bool("is_alphanumeric") == true) "编号可含字母数字"
                                else "编号仅数字",
                                Palette.T_CAPTION, p.textFaint,
                            ))
                        })
                    })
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

    val prefixInput = input(p, "键前缀，如 TICKET-", mono = true)
    val templateInput = input(p, "URL 模板，含 <num>，如 https://example.com/t/<num>", mono = true)
    val (alphaRow, alphaSw) = switchRow(
        p, "编号可含字母数字", "is_alphanumeric；关闭则编号只匹配数字", true)
    val createBtn = primaryButton("新建 Autolink") {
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
    }
    col.addView(groupedSection(p, "新建 Autolink", R.drawable.ic_search, listOf(
        tailFormRow {
            addView(fieldLabel(p, "键前缀 key_prefix"))
            addView(prefixInput)
            addView(fieldLabel(p, "URL 模板 url_template（必须含 <num>）"))
            addView(templateInput)
        },
        alphaRow,
        tailFormRow { addView(createBtn) },
    )))
    return scroll
}

// ---- 私密漏洞报告开关 ----

fun MainActivity.privateVulnView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "私密漏洞报告",
        "开启后，安全研究者可在仓库 Security 页私密提交漏洞报告（不公开开 Issue）。" +
            "该功能主要面向公开仓库；私有仓库或无权限时下方会如实显示状态。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val enabled = api.privateVulnerabilityReporting(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(LinearLayout(this@privateVulnView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(tailChip(R.drawable.ic_key))
                    addView(LinearLayout(this@privateVulnView).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                        addView(textView("私密漏洞报告", Palette.T_CAPTION, p.textDim))
                        addView(textView(
                            when (enabled) {
                                true -> "当前已开启"
                                false -> "当前未开启"
                                null -> "无法确认状态"
                            },
                            Palette.T_TITLE,
                            if (enabled == true) p.success else p.text, bold = true,
                        ))
                        if (enabled == null) {
                            addView(textView(
                                "未开启、私有仓库不支持或令牌无权限（404）",
                                Palette.T_CAPTION, p.textDim,
                            ))
                        }
                    })
                })
            })
            run {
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
                inner.addView(groupedSection(
                    p, "开关", R.drawable.ic_key, listOf(row),
                ))
            }
            inner
        }
    }
    load()
    return scroll
}

// ---- 仓库团队 ----

fun MainActivity.repoTeamsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "仓库团队",
        "有权访问本仓库的组织团队。个人仓库无团队时列表为空；团队成员与权限调整在组织页。",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val teams = api.repoTeams(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (teams.isEmpty()) {
            inner.addView(emptyState(p, "暂无团队（个人仓库或未授予团队）"))
        } else {
            inner.addView(groupedSection(
                p, "团队（${teams.size}）", R.drawable.ic_person,
                teams.map { t ->
                    tailChipRow(
                        R.drawable.ic_person,
                        t.str("name") ?: t.str("slug") ?: "团队",
                        "@${t.str("slug") ?: ""}" +
                            (t.str("description")?.takeIf { it.isNotBlank() }
                                ?.let { " · $it" } ?: ""),
                        trailing = RepoTailLogic.repoTeamPermissionLabel(t),
                    )
                },
            ))
        }
        inner
    }
    return scroll
}

// ---- Fork 同步上游 / 服务端合并 ----

fun MainActivity.mergeToolsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "同步与合并", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    val syncForm = tailFormRow {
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
    }
    col.addView(groupedSection(p, "Fork 同步上游", R.drawable.ic_repo, listOf(syncForm)))

    val mergeForm = tailFormRow {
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
    }
    col.addView(groupedSection(p, "服务端合并分支", R.drawable.ic_code, listOf(mergeForm)))
    return scroll
}

// ---- Git 对象工具：blob / matching-refs ----

fun MainActivity.gitToolsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Git 对象工具", repo.fullName))
    val status = textView("", 14f, p.textDim)
    col.addView(status)

    val shaInput = input(p, "blob sha（40 位）", mono = true)
    val blobHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val blobBtn = primaryButton("读取 Blob") {
        val sha = shaInput.text.toString().trim()
        if (sha.isEmpty() || sha.any { it.isWhitespace() }) {
            status.text = "请填写 blob sha"
            return@primaryButton
        }
        blobHolder.removeAllViews()
        async(blobHolder) {
            val blob = RepoTailLogic.decodeBlob(api.gitBlob(repo.owner, repo.name, sha))
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(groupedSection(p, "Blob 内容", R.drawable.ic_file, listOf(
                tailFormRow {
                    addView(textView("大小 ${blob.size} B", Palette.T_CAPTION, p.textFaint))
                    if (blob.text != null) {
                        addView(textView(blob.text, 13f, p.text, mono = true))
                    } else {
                        addView(textView(blob.truncatedNote ?: "无法预览", 14f, p.amber))
                    }
                },
            )))
            inner
        }
    }
    col.addView(groupedSection(p, "Blob 直读", R.drawable.ic_file, listOf(
        tailFormRow {
            addView(textView(
                "按 blob sha 读取文件内容（上限 512KB 文本预览，二进制不预览）。",
                Palette.T_BODY_SMALL, p.textDim,
            ))
            addView(fieldLabel(p, "Blob SHA"))
            addView(shaInput)
            addView(spacer(8))
            addView(blobBtn)
        },
    )))
    col.addView(blobHolder)

    val refInput = input(p, "ref 前缀", "heads", mono = true)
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
            if (refs.isEmpty()) {
                inner.addView(emptyState(p, "无匹配引用"))
            } else {
                val rows = refs.take(100).map { (ref, sha) ->
                    tailChipRow(
                        R.drawable.ic_code, ref, sha.take(12), monoTitle = true,
                    ) as View
                }.toMutableList()
                if (refs.size > 100) {
                    rows.add(tailTextRow("…共 ${refs.size} 条，只显示前 100", p.textDim))
                }
                inner.addView(groupedSection(
                    p, "匹配引用（${refs.size}）", R.drawable.ic_code, rows,
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "Matching Refs", R.drawable.ic_code, listOf(
        tailFormRow {
            addView(textView(
                "按前缀列引用，如 heads/feature、tags/v、heads（全部分支）。",
                Palette.T_BODY_SMALL, p.textDim,
            ))
            addView(fieldLabel(p, "Ref 前缀"))
            addView(refInput)
            addView(spacer(8))
            addView(primaryButton("查询引用") { loadRefs() })
        },
    )))
    col.addView(refsHolder)
    return scroll
}

// ---- Webhook 投递 / 重投 ----

fun MainActivity.webhookDeliveriesView(repo: Repo, hook: Webhook): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "投递记录",
        "Webhook #${hook.id} · ${hook.url}\n只显示投递摘要，不显示 payload/headers（可能含签名材料）。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "投递记录", R.drawable.ic_bell, listOf(holder)))
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.webhookDeliveries(repo.owner, repo.name, hook.id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(tailTextRow("暂无投递记录", p.textDim))
            items.forEachIndexed { i, d ->
                if (i > 0) inner.addView(tailDivider())
                val id = d.long("id") ?: 0
                val (title, sub) = RepoTailLogic.deliverySummary(d)
                val code = d.long("status_code") ?: 0
                inner.addView(tailFormRow {
                    addView(LinearLayout(this@webhookDeliveriesView).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        addView(tailChip(R.drawable.ic_bell))
                        addView(LinearLayout(this@webhookDeliveriesView).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(
                                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                            )
                            addView(textView(title, Palette.T_BODY, p.text, bold = true))
                            addView(textView(
                                "#$id · $sub", Palette.T_CAPTION,
                                if (code in 200..299) p.success else p.danger,
                            ))
                        })
                    })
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
    col.addView(pageHeader(
        p, "环境保护 $envName",
        "部署保护：等待时间、防自审、评审人名单、部署分支策略。" +
            "评审人用数字 ID（User:ID / Team:ID），最多 6 个；保存为整体提交本页四项。",
    ))
    val status = textView("", 14f, p.textDim)
    col.addView(status)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val detail = api.environmentDetail(repo.owner, repo.name, envName)
        val summary = RepoTailLogic.environmentDetailSummary(detail)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(heroCard(p).apply {
            addView(LinearLayout(this@environmentProtectionView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(tailChip(R.drawable.ic_folder))
                addView(LinearLayout(this@environmentProtectionView).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView(envName, Palette.T_TITLE, p.text, bold = true))
                    addView(textView("当前部署保护", Palette.T_CAPTION, p.textDim))
                })
            })
        })
        inner.addView(groupedSection(p, "当前保护", R.drawable.ic_check, listOf(
            keyValueRow(
                p, "等待时间",
                summary.waitTimer?.let { "$it 分钟" } ?: "未设置",
            ),
            keyValueRow(
                p, "防自审",
                when (summary.preventSelfReview) {
                    true -> "开"; false -> "关"; null -> "未设置"
                },
            ),
            tailTextRow(
                "评审人：" + if (summary.reviewerLines.isEmpty()) "无（部署无需批准）"
                else summary.reviewerLines.joinToString("、"),
                p.text,
            ),
            keyValueRow(
                p, "部署分支策略",
                RepoTailLogic.branchPolicyLabel(summary.branchPolicy),
            ),
        )))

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
        val saveBtn = primaryButton("保存环境保护") {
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
        }
        inner.addView(groupedSection(p, "编辑保护", R.drawable.ic_folder, listOf(
            tailFormRow {
                addView(fieldLabel(p, "部署等待时间（分钟）"))
                addView(waitInput)
            },
            preventRow,
            tailFormRow {
                addView(fieldLabel(p, "评审人（数字 ID，最多 6 个；清空即部署无需批准）"))
                addView(reviewersInput)
                addView(policyView)
                addView(spacer(8))
                addView(saveBtn)
            },
        )))
        inner
    }
    return scroll
}
