package com.prism.githubclient.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Issue
import com.prism.githubclient.api.Label
import com.prism.githubclient.api.Milestone
import com.prism.githubclient.api.PullRequest
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.addReaction
import com.prism.githubclient.api.assignees
import com.prism.githubclient.api.createIssue
import com.prism.githubclient.api.createLabel
import com.prism.githubclient.api.createMilestone
import com.prism.githubclient.api.createPull
import com.prism.githubclient.api.createReview
import com.prism.githubclient.api.deleteLabel
import com.prism.githubclient.api.deleteMilestone
import com.prism.githubclient.api.issueMeta
import com.prism.githubclient.api.issueReactions
import com.prism.githubclient.api.labels
import com.prism.githubclient.api.lockIssue
import com.prism.githubclient.api.mergePull
import com.prism.githubclient.api.milestones
import com.prism.githubclient.api.pull
import com.prism.githubclient.api.pullCommits
import com.prism.githubclient.api.pullFiles
import com.prism.githubclient.api.pullReviewComments
import com.prism.githubclient.api.pullReviews
import com.prism.githubclient.api.pulls
import com.prism.githubclient.api.requestReviewers
import com.prism.githubclient.api.setIssueLabels
import com.prism.githubclient.api.unlockIssue
import com.prism.githubclient.api.updateIssue
import com.prism.githubclient.api.updateLabel
import com.prism.githubclient.api.updateMilestone
import com.prism.githubclient.api.updatePull
import com.prism.githubclient.api.updatePullBranch
import com.prism.githubclient.api.removeRequestedReviewers
import com.prism.githubclient.api.searchLabels

/**
 * Issue/PR 加深 UI（第三批）：Issue/PR 分段列表、Issue 详情增强（标签/指派/里程碑/反应/锁定）、
 * 新建 Issue/PR、PR 详情（文件/提交/评审/合并/更新分支）、标签与里程碑管理。
 * 全部为 MainActivity 扩展函数，接入时在调用处 import 本包对应函数即可。
 * 不用 emoji：反应按钮用文本名（+1/-1/laugh/…）呈现。
 */

private val REACTIONS = listOf("+1", "-1", "laugh", "confused", "heart", "hooray", "rocket", "eyes")

private fun splitCsv(s: String): List<String> =
    s.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.distinct()

private fun labelColor(hex: String, fallback: Int): Int =
    runCatching { Color.parseColor("#" + hex.removePrefix("#")) }.getOrDefault(fallback)

/** 彩色胶囊 chip：按文本确定性取身份色（标签/指派人同名恒同色）。 */
private fun MainActivity.chip(text: String): TextView {
    val (chipBg, chipFg) = p.chipColors(text.hashCode())
    return textView(text, 13f, chipFg, bold = true, maxLines = 1).apply {
        background = rounded(chipBg, Palette.R_PILL)
        setPadding(dp(10), dp(5), dp(10), dp(5))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { rightMargin = dp(8) }
    }
}

/** 分组卡内边距行（正文/表单块），分隔线缩进与 navRow 对齐。 */
private fun MainActivity.issuePrPadRow(init: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        init()
    }

/** 详情 hero 头：标题 + 状态彩色胶囊 + 元信息 + 正文（Markdown）。 */
private fun MainActivity.issuePrHero(
    title: String, state: String, meta: String, body: String?, repo: Repo,
    extraBadge: String? = null,
): View = heroCard(p).apply {
    addView(LinearLayout(this@issuePrHero).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(textView(title, 19f, p.text, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
        })
        if (extraBadge != null) {
            addView(badge(p, extraBadge, p.amberSoft, p.amber).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = dp(6) }
            })
        }
        addView(badge(
            p, state,
            if (state == "open") p.successSoft else p.surfaceMuted,
            if (state == "open") p.success else p.textDim,
        ))
    })
    addView(spacer(6))
    addView(textView(meta, 13f, p.textDim))
    if (!body.isNullOrBlank()) {
        addView(spacer(10))
        addView(markdownView(body, repo.mdCtx()))
    }
}

/** 横向滚动的 chips 行；空列表时显示占位文本。 */
private fun MainActivity.chipsRow(items: List<String>, emptyText: String, onClick: () -> Unit): View {
    if (items.isEmpty()) return textView(emptyText, 14f, p.textDim).apply {
        setOnClickListener { onClick() }
    }
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    items.forEach { row.addView(chip(it).apply { setOnClickListener { onClick() } }) }
    return HorizontalScrollView(this).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    }
}

// ---------- Issue/PR 首页 ----------

fun MainActivity.issuesHomeView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    var tab = 0 // 0=Issue 1=PR
    var state = "open"

    col.addView(pageHeader(
        p, "Issue 与 PR", "${repo.fullName} 的 Issue、PR、标签与里程碑。",
    ))
    val tabRow = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this@issuesHomeView).apply { orientation = LinearLayout.VERTICAL }
            if (tab == 0) {
                val items = api.issues(repo.owner, repo.name, state).filter { !it.isPullRequest }
                if (items.isEmpty()) {
                    inner.addView(emptyState(p, "暂无 $state Issue"))
                } else {
                    inner.addView(groupedSection(
                        p, "Issue（${items.size}）", R.drawable.ic_issue,
                        items.map { issue ->
                            navRow(
                                p, R.drawable.ic_issue,
                                "#${issue.number}  ${issue.title}",
                                "@${issue.author} · ${issue.state} · 评论 ${issue.comments} · ${relativeTime(issue.createdAt)}" +
                                    if (issue.labels.isEmpty()) "" else " · " + issue.labels.joinToString(" "),
                                trailing = issue.state,
                            ) {
                                push("#${issue.number}") { issueDetailPlusView(repo, issue) }
                            }
                        },
                    ))
                }
            } else {
                val items = api.pulls(repo.owner, repo.name, state)
                if (items.isEmpty()) {
                    inner.addView(emptyState(p, "暂无 $state PR"))
                } else {
                    inner.addView(groupedSection(
                        p, "PR（${items.size}）", R.drawable.ic_code,
                        items.map { pr ->
                            navRow(
                                p, R.drawable.ic_code,
                                "#${pr.number}  ${pr.title}",
                                "@${pr.author} · ${pr.state}${if (pr.draft) " · 草稿" else ""} · ${pr.headRef} → ${pr.baseRef} · ${relativeTime(pr.createdAt)}",
                                trailing = pr.state,
                            ) { push("#${pr.number}") { pullDetailView(repo, pr) } }
                        },
                    ))
                }
            }
            inner
        }
    }

    // 分段控件每次 renderTabs 新建（tabRow 先 removeAllViews），不复用持久子视图
    fun renderTabs() {
        tabRow.removeAllViews()
        tabRow.addView(segmentedControl(p, listOf("Issue", "PR"), tab) { idx ->
            if (idx != tab) { tab = idx; renderTabs(); load() }
        })
        tabRow.addView(spacer(8))
        tabRow.addView(segmentedControl(
            p, listOf("open", "closed", "all"),
            when (state) { "open" -> 0; "closed" -> 1; else -> 2 },
        ) { idx ->
            val next = when (idx) { 0 -> "open"; 1 -> "closed"; else -> "all" }
            if (next != state) { state = next; renderTabs(); load() }
        })
    }
    renderTabs()
    col.addView(tabRow)
    col.addView(spacer(10))
    col.addView(groupedSection(p, "新建与管理", R.drawable.ic_issue, listOf(
        navRow(p, R.drawable.ic_issue, "新建 Issue", "填写标题、正文、标签与指派人") {
            push("新建 Issue") { createIssueView(repo) }
        },
        navRow(p, R.drawable.ic_code, "新建 PR", "填写标题、正文与 head/base 分支") {
            push("新建 PR") { createPullView(repo) }
        },
        navRow(p, R.drawable.ic_tag, "标签管理", "新建、搜索、编辑与删除标签") {
            push("标签") { labelsView(repo) }
        },
        navRow(p, R.drawable.ic_note, "里程碑", "新建、编辑、关闭与删除里程碑") {
            push("里程碑") { milestonesView(repo) }
        },
    )))
    col.addView(holder)
    load()
    return scroll
}

// ---------- Issue 详情（增强） ----------

fun MainActivity.issueDetailPlusView(repo: Repo, issue: Issue): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val fresh = api.issue(repo.owner, repo.name, issue.number)
            val meta = api.issueMeta(repo.owner, repo.name, issue.number)
            val reactions = runCatching {
                api.issueReactions(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyMap())
            val comments = api.issueComments(repo.owner, repo.name, issue.number)
            val meLogin = runCatching { api.me().login }.getOrNull()
            val inner = LinearLayout(this@issueDetailPlusView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(issuePrHero(
                fresh.title, fresh.state,
                "@${fresh.author} · #${fresh.number} · ${relativeTime(fresh.createdAt, withTime = true)}",
                fresh.body, repo,
                extraBadge = if (meta.locked) "已锁定" else null,
            ))

            inner.addView(issueHierarchyCard(repo, fresh.number))

            inner.addView(groupedSection(p, "标签", R.drawable.ic_tag, listOf(
                LinearLayout(this@issueDetailPlusView).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                    tag = Palette.PAD_CARD_H
                    addView(chipsRow(fresh.labels, "无标签（点按添加）") {
                        push("选择标签") { labelSelectView(repo, fresh.number, fresh.labels) }
                    })
                },
                navRow(p, R.drawable.ic_tag, "管理标签", "勾选此 Issue 的标签") {
                    push("选择标签") { labelSelectView(repo, fresh.number, fresh.labels) }
                },
            )))
            inner.addView(groupedSection(p, "指派人", R.drawable.ic_person, listOf(
                LinearLayout(this@issueDetailPlusView).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(16), dp(10), dp(16), dp(10))
                    tag = Palette.PAD_CARD_H
                    addView(chipsRow(meta.assignees.map { "@$it" }, "未指派（点按指派）") {
                        push("选择指派人") { assigneeSelectView(repo, fresh.number, meta.assignees) }
                    })
                },
                navRow(p, R.drawable.ic_person, "管理指派人", "勾选此 Issue 的指派人") {
                    push("选择指派人") { assigneeSelectView(repo, fresh.number, meta.assignees) }
                },
            )))
            inner.addView(groupedSection(p, "里程碑", R.drawable.ic_note, listOf(
                keyValueRow(
                    p, "当前里程碑",
                    meta.milestoneTitle?.let { "$it（#${meta.milestoneNumber}）" } ?: "未设置",
                ),
                navRow(p, R.drawable.ic_note, "设置里程碑", "选择或清除里程碑") {
                    push("选择里程碑") { milestoneSelectView(repo, fresh.number, meta.milestoneNumber) }
                },
            )))

            inner.addView(groupLabel(p, "反应", R.drawable.ic_check))
            val reactionCard = card(p)
            inner.addView(reactionCard)
            for (chunk in REACTIONS.chunked(4)) {
                val row = LinearLayout(this@issueDetailPlusView).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                for (content in chunk) {
                    val count = reactions[content] ?: 0
                    val btn = ghostButton(if (count > 0) "$content $count" else content) {
                        runBg(status, "发送反应中…", {
                            api.addReaction(repo.owner, repo.name, fresh.number, content)
                            "已添加反应 $content"
                        }) { load() }
                    }
                    btn.layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { rightMargin = dp(6); bottomMargin = dp(8) }
                    row.addView(btn)
                }
                reactionCard.addView(row)
            }

            inner.addView(groupLabel(p, "评论 ${comments.size}", R.drawable.ic_note))
            if (comments.isEmpty()) inner.addView(emptyState(p, "暂无评论"))
            for (c in comments) {
                inner.addView(issueCommentCard(repo, c, meLogin, status) { load() })
            }

            val opRows = mutableListOf<View>()
            opRows.add(navRow(
                p, R.drawable.ic_code, "高级操作",
                "转移 / 置顶 / 类型 / 关联分支 / 依赖 / 删除",
            ) { push("Issue 高级操作") { issueAdvancedView(repo, fresh) } })
            opRows.add(navRow(p, R.drawable.ic_note, "时间线 / 事件", "查看此 Issue 的事件记录") {
                push("时间线") { issueTimelineView(repo, fresh.number) }
            })
            opRows.add(navRow(p, R.drawable.ic_check, "撤销我的反应", "撤销你在此 Issue 的反应") {
                push("撤销反应") { issueReactionUndoView(repo, fresh.number, meLogin) }
            })
            opRows.add(navRow(p, R.drawable.ic_text, "编辑标题与正文", "修改 Issue 标题与 Markdown 正文") {
                push("编辑 Issue") { editIssueView(repo, fresh) }
            })
            opRows.add(navRow(
                p, R.drawable.ic_issue,
                if (fresh.state == "open") "关闭 Issue" else "重新打开 Issue",
                if (fresh.state == "open") "关闭后仍可重新打开" else "重新打开此 Issue",
            ) {
                runBg(status, "处理中…", {
                    val target = if (fresh.state == "open") "closed" else "open"
                    api.updateIssue(repo.owner, repo.name, fresh.number, state = target)
                    "已${if (target == "closed") "关闭" else "重新打开"}"
                }) { load() }
            })
            if (meta.locked) {
                opRows.add(navRow(p, R.drawable.ic_key, "解锁对话", "恢复所有人评论权限") {
                    runBg(status, "处理中…", {
                        api.unlockIssue(repo.owner, repo.name, fresh.number)
                        "已解锁"
                    }) { load() }
                })
            } else {
                opRows.add(navRow(p, R.drawable.ic_key, "锁定对话", "锁定后只有有写权限的人能评论") {
                    push("锁定对话") { lockIssueView(repo, fresh.number) }
                })
            }
            inner.addView(groupedSection(p, "操作", R.drawable.ic_issue, opRows))
            inner
        }
    }
    load()

    val commentInput = input(p, "写评论…", minLines = 2)
    col.addView(groupLabel(p, "发表评论", R.drawable.ic_text))
    col.addView(card(p).apply { addView(commentInput) })
    col.addView(primaryButton("发表评论") {
        val body = commentInput.text.toString().trim()
        if (body.isEmpty()) { status.text = "评论不能为空"; return@primaryButton }
        runBg(status, "发表中…", {
            api.addComment(repo.owner, repo.name, issue.number, body)
            "已发表"
        }) {
            commentInput.setText("")
            load()
        }
    })
    return scroll
}

private fun MainActivity.editIssueView(repo: Repo, issue: Issue): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "编辑 Issue", "#${issue.number} · ${repo.fullName}"))
    val titleInput = input(p, "标题", issue.title)
    val bodyInput = input(p, "正文", issue.body ?: "", minLines = 6)
    col.addView(groupLabel(p, "标题与正文", R.drawable.ic_text))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标题")); addView(titleInput)
        addView(fieldLabel(p, "正文（Markdown）")); addView(bodyInput)
    })
    col.addView(primaryButton("保存") {
        val title = titleInput.text.toString().trim()
        if (title.isEmpty()) { status.text = "标题不能为空"; return@primaryButton }
        runBg(status, "保存中…", {
            api.updateIssue(
                repo.owner, repo.name, issue.number,
                title = title, body = bodyInput.text.toString(),
            )
            "已保存"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

private fun MainActivity.lockIssueView(repo: Repo, number: Long): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(
        p, "锁定对话", "锁定后只有有写权限的人能评论。选择锁定原因：",
    ))
    val reasons = listOf(
        "无原因" to null,
        "偏离主题（off-topic）" to "off-topic",
        "讨论过热（too heated）" to "too heated",
        "已解决（resolved）" to "resolved",
        "垃圾信息（spam）" to "spam",
    )
    col.addView(groupedSection(
        p, "锁定原因", R.drawable.ic_key,
        reasons.map { (label, reason) ->
            navRow(p, R.drawable.ic_key, label, "点按即锁定对话") {
                runBg(status, "锁定中…", {
                    api.lockIssue(repo.owner, repo.name, number, reason)
                    "已锁定"
                }) { onBackPressed() }
            }
        },
    ))
    col.addView(status)
    return scroll
}

// ---------- 标签 / 指派 / 里程碑选择 ----------

private fun MainActivity.labelSelectView(repo: Repo, number: Long, current: List<String>): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "选择标签", "勾选后点保存标签，整组覆盖此 Issue 的标签。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    async(holder) {
        // async 会重执行 work（缓存/预热/主线程建视图）：先清旧勾选框，
        // 否则持久 boxes 累积已脱离视图的 CheckBox，保存时重复/带旧状态。
        boxes.clear()
        val all = api.labels(repo.owner, repo.name)
        val inner = LinearLayout(this@labelSelectView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) inner.addView(emptyState(p, "仓库暂无标签，先到标签管理新建"))
        val rows = mutableListOf<View>()
        for (label in all) {
            val row = LinearLayout(this@labelSelectView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Palette.ROW_MIN_H)
                background = rowPressedBg(p)
                isClickable = true
                isFocusable = true
            }
            row.addView(View(this@labelSelectView).apply {
                background = rounded(labelColor(label.color, p.accent), 6)
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18)).apply {
                    rightMargin = dp(10)
                }
            })
            val box = CheckBox(this@labelSelectView).apply {
                text = label.name
                setTextColor(p.text)
                isChecked = label.name in current
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                )
            }
            boxes.add(label.name to box)
            row.addView(box)
            // 整行可点切换（勾选框本体点击由其自身消费，不重复触发）
            row.setOnClickListener { box.isChecked = !box.isChecked }
            row.setPadding(dp(16), dp(4), dp(16), dp(4))
            row.tag = Palette.PAD_CARD_H
            rows.add(row)
        }
        if (rows.isNotEmpty()) {
            inner.addView(groupedSection(p, "全部标签（${rows.size}）", R.drawable.ic_tag, rows))
        }
        inner
    }
    col.addView(primaryButton("保存标签") {
        val selected = boxes.filter { it.second.isChecked }.map { it.first }.distinct()
        runBg(status, "保存中…", {
            api.setIssueLabels(repo.owner, repo.name, number, selected)
            "已保存 ${selected.size} 个标签"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

private fun MainActivity.assigneeSelectView(repo: Repo, number: Long, current: List<String>): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "选择指派人", "勾选后点保存指派人，整组覆盖此 Issue 的指派人。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    async(holder) {
        // 同标签选择：async 重执行 work 前清旧勾选框，防持久 boxes 累积
        boxes.clear()
        val all = api.assignees(repo.owner, repo.name)
        val inner = LinearLayout(this@assigneeSelectView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) inner.addView(emptyState(p, "无可指派用户"))
        val rows = mutableListOf<View>()
        for (login in all) {
            val box = CheckBox(this@assigneeSelectView).apply {
                text = "@$login"
                setTextColor(p.text)
                isChecked = login in current
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            }
            boxes.add(login to box)
            val row = LinearLayout(this@assigneeSelectView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(Palette.ROW_MIN_H)
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = rowPressedBg(p)
                isClickable = true
                isFocusable = true
                tag = Palette.PAD_CARD_H
                addView(box)
                val (chipBg, chipFg) = p.chipColors(login.hashCode())
                addView(badge(p, "@$login", chipBg, chipFg))
                // 整行可点切换（勾选框本体点击由其自身消费，不重复触发）
                setOnClickListener { box.isChecked = !box.isChecked }
            }
            rows.add(row)
        }
        if (rows.isNotEmpty()) {
            inner.addView(groupedSection(p, "可指派用户（${rows.size}）", R.drawable.ic_person, rows))
        }
        inner
    }
    col.addView(primaryButton("保存指派人") {
        val selected = boxes.filter { it.second.isChecked }.map { it.first }.distinct()
        runBg(status, "保存中…", {
            api.updateIssue(repo.owner, repo.name, number, assignees = selected)
            "已保存 ${selected.size} 位指派人"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

private fun MainActivity.milestoneSelectView(repo: Repo, number: Long, current: Long?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "选择里程碑", "点按里程碑即设置，点清除则不挂里程碑。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val all = api.milestones(repo.owner, repo.name, "open")
        val inner = LinearLayout(this@milestoneSelectView).apply {
            orientation = LinearLayout.VERTICAL
        }
        val rows = mutableListOf<View>()
        rows.add(navRow(
            p, R.drawable.ic_note,
            if (current == null) "无里程碑（当前）" else "清除里程碑",
            "此 Issue 不挂任何里程碑",
        ) {
            runBg(status, "保存中…", {
                api.updateIssue(repo.owner, repo.name, number, clearMilestone = true)
                "已清除里程碑"
            }) { onBackPressed() }
        })
        for (m in all) {
            rows.add(navRow(
                p, R.drawable.ic_note,
                "${m.title}${if (m.number == current) "（当前）" else ""}",
                "#${m.number} · 开放 ${m.openIssues} · 已关闭 ${m.closedIssues}" +
                    (m.dueOn?.let { " · 截止 ${relativeTime(it)}" } ?: ""),
                trailing = if (m.number == current) "当前" else null,
            ) {
                runBg(status, "保存中…", {
                    api.updateIssue(repo.owner, repo.name, number, milestone = m.number)
                    "已设置里程碑 ${m.title}"
                }) { onBackPressed() }
            })
        }
        if (all.isEmpty()) {
            inner.addView(emptyState(p, "暂无开放里程碑"))
        }
        inner.addView(groupedSection(p, "开放里程碑", R.drawable.ic_note, rows))
        inner
    }
    col.addView(status)
    return scroll
}

// ---------- 新建 Issue / PR ----------

fun MainActivity.createIssueView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "新建 Issue", "在 ${repo.fullName} 创建 Issue，标签/指派人/里程碑可空。"))
    val titleInput = input(p, "Issue 标题")
    val bodyInput = input(p, "描述问题…", minLines = 6)
    col.addView(groupLabel(p, "标题与正文", R.drawable.ic_issue))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标题")); addView(titleInput)
        addView(fieldLabel(p, "正文（Markdown）")); addView(bodyInput)
    })
    val labelsInput = input(p, "如 bug, help wanted")
    val assigneesInput = input(p, "如 octocat, hubot")
    val milestoneInput = input(p, "如 3")
    col.addView(groupLabel(p, "归类（可空）", R.drawable.ic_tag))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标签（逗号分隔，可空）")); addView(labelsInput)
        addView(fieldLabel(p, "指派人（逗号分隔，可空）")); addView(assigneesInput)
        addView(fieldLabel(p, "里程碑编号（可空）")); addView(milestoneInput)
    })
    col.addView(primaryButton("创建 Issue") {
        val title = titleInput.text.toString().trim()
        if (title.isEmpty()) { status.text = "标题不能为空"; return@primaryButton }
        val milestoneText = milestoneInput.text.toString().trim()
        val milestone = if (milestoneText.isEmpty()) null else milestoneText.toLongOrNull()
        if (milestoneText.isNotEmpty() && milestone == null) {
            status.text = "里程碑编号必须是数字"
            return@primaryButton
        }
        runBg(status, "创建中…", {
            val created = api.createIssue(
                repo.owner, repo.name, title, bodyInput.text.toString(),
                splitCsv(labelsInput.text.toString()),
                splitCsv(assigneesInput.text.toString()),
                milestone,
            )
            "已创建 #${created.number}"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

fun MainActivity.createPullView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "新建 PR", "在 ${repo.fullName} 把 head 分支合并请求到 base 分支。"))
    val titleInput = input(p, "PR 标题")
    val bodyInput = input(p, "描述改动…", minLines = 6)
    col.addView(groupLabel(p, "标题与正文", R.drawable.ic_code))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标题")); addView(titleInput)
        addView(fieldLabel(p, "正文（Markdown）")); addView(bodyInput)
    })
    val headInput = input(p, "如 feature-x 或 user:feature-x")
    val baseInput = input(p, "目标分支", repo.defaultBranch)
    col.addView(groupLabel(p, "分支", R.drawable.ic_code))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "Head 分支（来源）")); addView(headInput)
        addView(fieldLabel(p, "Base 分支（目标）")); addView(baseInput)
    })
    val (draftRow, draftSwitch) = switchRow(p, "草稿 PR", "创建为草稿，暂不请求评审", false)
    col.addView(groupedSection(p, "发布选项", R.drawable.ic_check, listOf(draftRow)))
    col.addView(primaryButton("创建 PR") {
        val title = titleInput.text.toString().trim()
        val head = headInput.text.toString().trim()
        val base = baseInput.text.toString().trim()
        if (title.isEmpty() || head.isEmpty() || base.isEmpty()) {
            status.text = "标题、Head、Base 不能为空"
            return@primaryButton
        }
        runBg(status, "创建中…", {
            val created = api.createPull(
                repo.owner, repo.name, title, bodyInput.text.toString(),
                head, base, draftSwitch.isChecked,
            )
            "已创建 #${created.number}"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

// ---------- PR 详情 ----------

fun MainActivity.pullDetailView(repo: Repo, pr: PullRequest): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val fresh = api.pull(repo.owner, repo.name, pr.number)
            val files = runCatching { api.pullFiles(repo.owner, repo.name, pr.number) }
                .getOrDefault(emptyList())
            val commits = runCatching { api.pullCommits(repo.owner, repo.name, pr.number) }
                .getOrDefault(emptyList())
            val reviews = runCatching { api.pullReviews(repo.owner, repo.name, pr.number) }
                .getOrDefault(emptyList())
            val reviewComments = runCatching {
                api.pullReviewComments(repo.owner, repo.name, pr.number)
            }.getOrDefault(emptyList())
            val comments = runCatching {
                api.issueComments(repo.owner, repo.name, pr.number)
            }.getOrDefault(emptyList())
            val meLogin = runCatching { api.me().login }.getOrNull()
            val inner = LinearLayout(this@pullDetailView).apply {
                orientation = LinearLayout.VERTICAL
            }

            inner.addView(issuePrHero(
                fresh.title, fresh.state,
                "@${fresh.author} · #${fresh.number} · ${relativeTime(fresh.createdAt, withTime = true)}" +
                    " · ${fresh.headRef} → ${fresh.baseRef}",
                fresh.body, repo,
                extraBadge = when {
                    fresh.merged -> "已合并"
                    fresh.draft -> "草稿"
                    else -> null
                },
            ))
            inner.addView(groupedSection(p, "合并概况", R.drawable.ic_code, listOf(
                keyValueRow(p, "分支", "${fresh.headRef} → ${fresh.baseRef}"),
                keyValueRow(p, "head", fresh.headSha.take(7), monoValue = true),
                keyValueRow(
                    p, "变更",
                    "+${fresh.additions} −${fresh.deletions} · ${fresh.changedFiles} 个文件 · " +
                        "${fresh.commits} 个提交 · 评论 ${fresh.comments}",
                ),
                keyValueRow(
                    p, "可合并",
                    when (fresh.mergeable) {
                        true -> "是"
                        false -> "否（存在冲突或被保护规则阻止）"
                        null -> "计算中/未知"
                    },
                    valueColor = if (fresh.mergeable == false) p.danger else p.textDim,
                ),
            )))
            if (files.isEmpty()) {
                inner.addView(groupLabel(p, "文件变更", R.drawable.ic_file))
                inner.addView(emptyState(p, "暂无文件变更"))
            } else {
                inner.addView(groupedSection(
                    p, "文件变更（${files.size}）", R.drawable.ic_file,
                    files.map { file ->
                        issuePrPadRow {
                            addView(LinearLayout(this@pullDetailView).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                addView(textView(
                                    file.filename, 14f, p.text, bold = true, mono = true,
                                ).apply {
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                    )
                                })
                                addView(badge(
                                    p, "+${file.additions} −${file.deletions}",
                                    p.accentSoft, p.accent,
                                ))
                            })
                            addView(textView(
                                file.status +
                                    if (file.patch == null) " · 无 patch（二进制或过大）"
                                    else " · 点按看 patch",
                                13f, p.textDim,
                            ))
                            if (file.patch != null) {
                                val patchText = file.patch.let {
                                    if (it.length > 4000) it.take(4000) + "\n…（已截断）" else it
                                }
                                val patchView = textView(
                                    patchText, 12f, p.text, mono = true,
                                ).apply { visibility = View.GONE }
                                addView(spacer(6))
                                addView(patchView)
                                isClickable = true
                                isFocusable = true
                                background = rowPressedBg(p)
                                setOnClickListener {
                                    patchView.visibility =
                                        if (patchView.visibility == View.GONE) {
                                            View.VISIBLE
                                        } else View.GONE
                                }
                            }
                        }
                    },
                ))
            }

            if (commits.isEmpty()) {
                inner.addView(groupedSection(p, "提交", R.drawable.ic_code, listOf(
                    keyValueRow(p, "提交", "暂无提交"),
                )))
            } else {
                inner.addView(groupedSection(
                    p, "提交（${commits.size}）", R.drawable.ic_code,
                    commits.map { commit ->
                        keyValueRow(
                            p,
                            commit.message.lineSequence().firstOrNull() ?: "",
                            "${commit.sha.take(7)} · @${commit.author}" +
                                (commit.date?.let { " · ${relativeTime(it)}" } ?: ""),
                            monoValue = true,
                        )
                    },
                ))
            }

            if (reviews.isEmpty()) {
                inner.addView(groupLabel(p, "评审", R.drawable.ic_check))
                inner.addView(emptyState(p, "暂无评审"))
            } else {
                val reviewRows = mutableListOf<View>()
                for (review in reviews) {
                    reviewRows.add(issuePrPadRow {
                        addView(LinearLayout(this@pullDetailView).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            val (chipBg, chipFg) = p.chipColors(review.author.hashCode())
                            addView(badge(p, "@${review.author}", chipBg, chipFg).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                ).apply { rightMargin = dp(6) }
                            })
                            addView(badge(
                                p, review.state,
                                when (review.state) {
                                    "APPROVED" -> p.successSoft
                                    "CHANGES_REQUESTED" -> p.dangerSoft
                                    else -> p.surfaceMuted
                                },
                                when (review.state) {
                                    "APPROVED" -> p.success
                                    "CHANGES_REQUESTED" -> p.danger
                                    else -> p.textDim
                                },
                            ))
                        })
                        if (!review.body.isNullOrBlank()) {
                            addView(spacer(6))
                            addView(markdownView(review.body, repo.mdCtx()))
                        }
                    })
                    if (review.state == "APPROVED" || review.state == "CHANGES_REQUESTED") {
                        reviewRows.add(navRow(
                            p, R.drawable.ic_check, "驳回此评审",
                            "@${review.author} · ${review.state}", danger = true,
                        ) {
                            push("驳回评审") { dismissReviewView(repo, fresh.number, review) }
                        })
                    }
                }
                inner.addView(groupedSection(
                    p, "评审（${reviews.size}）", R.drawable.ic_check, reviewRows,
                ))
            }
            inner.addView(groupLabel(p, "行内评审评论 ${reviewComments.size}", R.drawable.ic_text))
            if (reviewComments.isEmpty()) {
                inner.addView(emptyState(p, "暂无行内评论"))
            }
            for (rc in reviewComments) {
                inner.addView(
                    pullReviewCommentCard(repo, fresh.number, rc, meLogin, status) { load() }
                )
            }
            inner.addView(groupedSection(p, "行内评论", R.drawable.ic_text, listOf(
                navRow(p, R.drawable.ic_text, "新建行内评论", "对 head 提交的某一行发表评论") {
                    push("新建行内评论") {
                        newInlineCommentView(repo, fresh.number, fresh.headSha)
                    }
                },
            )))

            inner.addView(groupLabel(p, "发表评审", R.drawable.ic_check))
            val reviewInput = input(p, "评审意见（通过时可空，请求修改时必填）", minLines = 3)
            val reviewCard = card(p).apply { addView(reviewInput); addView(spacer(8)) }
            inner.addView(reviewCard)
            val reviewRow = LinearLayout(this@pullDetailView).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val reviewActions = listOf(
                "通过" to "APPROVE",
                "请求修改" to "REQUEST_CHANGES",
                "评论" to "COMMENT",
            )
            for ((label, event) in reviewActions) {
                val btn = ghostButton(label) {
                    val body = reviewInput.text.toString().trim()
                    if (event != "APPROVE" && body.isEmpty()) {
                        status.text = "该评审类型需要填写意见"
                        return@ghostButton
                    }
                    runBg(status, "发表评审中…", {
                        api.createReview(repo.owner, repo.name, fresh.number, body, event)
                        "已发表评审：$label"
                    }) { load() }
                }
                btn.layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                ).apply { rightMargin = dp(6); bottomMargin = dp(8) }
                reviewRow.addView(btn)
            }
            reviewCard.addView(reviewRow)

            val reviewersInput = input(p, "如 octocat, hubot")
            inner.addView(groupLabel(p, "请求评审人", R.drawable.ic_person))
            inner.addView(card(p).apply {
                addView(fieldLabel(p, "请求评审人（逗号分隔）"))
                addView(reviewersInput)
            })
            inner.addView(groupedSection(p, "评审请求", R.drawable.ic_person, listOf(
                navRow(p, R.drawable.ic_person, "请求评审", "按上方名单请求评审") {
                val reviewers = splitCsv(reviewersInput.text.toString())
                if (reviewers.isEmpty()) {
                    status.text = "请填写评审人"
                    return@navRow
                }
                runBg(status, "请求中…", {
                    api.requestReviewers(repo.owner, repo.name, fresh.number, reviewers)
                    "已请求 ${reviewers.size} 位评审人"
                }) { reviewersInput.setText("") }
                },
                navRow(p, R.drawable.ic_person, "撤销评审请求", "用上方输入框名单撤销") {
                val reviewers = splitCsv(reviewersInput.text.toString())
                if (reviewers.isEmpty()) {
                    status.text = "请先在上方填写要撤销的评审人"
                    return@navRow
                }
                confirm(
                    "撤销评审请求",
                    "撤销对 ${reviewers.joinToString("、")} 的评审请求？",
                    "撤销",
                ) {
                    runBg(status, "撤销中…", {
                        api.removeRequestedReviewers(
                            repo.owner, repo.name, fresh.number, reviewers,
                        )
                        "已撤销 ${reviewers.size} 位评审人的请求"
                    }) { reviewersInput.setText("") }
                }
                },
            )))

            if (!fresh.merged && fresh.state == "open") {
                if (fresh.mergeable == false) {
                    inner.addView(banner(
                        p,
                        "当前不可合并（冲突或保护规则），合并请求会被服务端拒绝并如实报错。",
                        BannerKind.DANGER,
                    ))
                }
                val mergeActions = listOf(
                    "合并（merge commit）" to "merge",
                    "压缩合并（squash）" to "squash",
                    "变基合并（rebase）" to "rebase",
                )
                val mergeRows = mutableListOf<View>()
                for ((label, method) in mergeActions) {
                    mergeRows.add(navRow(
                        p, R.drawable.ic_code, label,
                        "把 ${fresh.headRef} 合并到 ${fresh.baseRef}，不可撤销",
                    ) {
                        confirm(
                            "合并 PR #${fresh.number}",
                            "以「$label」方式把 ${fresh.headRef} 合并到 ${fresh.baseRef}？此操作不可撤销。",
                            "确认合并",
                        ) {
                            runBg(status, "合并中…", {
                                api.mergePull(repo.owner, repo.name, fresh.number, method)
                            }) { load() }
                        }
                    })
                }
                mergeRows.add(navRow(
                    p, R.drawable.ic_code, "用 ${fresh.baseRef} 更新分支",
                    "把 base 分支的最新提交合入 head 分支",
                ) {
                    runBg(status, "更新分支中…", {
                        api.updatePullBranch(repo.owner, repo.name, fresh.number)
                    }) { load() }
                })
                inner.addView(groupedSection(p, "合并", R.drawable.ic_code, mergeRows))
            }

            val prOpRows = mutableListOf<View>()
            prOpRows.add(navRow(
                p, R.drawable.ic_code, "高级操作",
                "评审线程 / 草稿 / 自动合并 / 文件已看 / 合并队列",
            ) { push("PR 高级操作") { pullAdvancedView(repo, fresh) } })
            if (!fresh.merged) {
                prOpRows.add(navRow(
                    p, R.drawable.ic_code,
                    if (fresh.state == "open") "关闭 PR" else "重新打开 PR",
                    if (fresh.state == "open") "关闭后仍可重新打开" else "重新打开此 PR",
                ) {
                    runBg(status, "处理中…", {
                        val target = if (fresh.state == "open") "closed" else "open"
                        api.updatePull(repo.owner, repo.name, fresh.number, state = target)
                        "已${if (target == "closed") "关闭" else "重新打开"}"
                    }) { load() }
                })
            }
            prOpRows.add(navRow(p, R.drawable.ic_note, "时间线 / 事件", "查看此 PR 的事件记录") {
                push("时间线") { issueTimelineView(repo, fresh.number) }
            })
            inner.addView(groupedSection(p, "操作", R.drawable.ic_code, prOpRows))
            inner.addView(groupLabel(p, "评论 ${comments.size}", R.drawable.ic_note))
            if (comments.isEmpty()) inner.addView(emptyState(p, "暂无评论"))
            for (c in comments) {
                inner.addView(issueCommentCard(repo, c, meLogin, status) { load() })
            }
            inner
        }
    }
    load()

    val commentInput = input(p, "写评论…", minLines = 2)
    col.addView(groupLabel(p, "发表评论", R.drawable.ic_text))
    col.addView(card(p).apply { addView(commentInput) })
    col.addView(primaryButton("发表评论") {
        val body = commentInput.text.toString().trim()
        if (body.isEmpty()) { status.text = "评论不能为空"; return@primaryButton }
        runBg(status, "发表中…", {
            api.addComment(repo.owner, repo.name, pr.number, body)
            "已发表"
        }) {
            commentInput.setText("")
            load()
        }
    })
    return scroll
}

// ---------- 标签管理 ----------

fun MainActivity.labelsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "标签", "${repo.fullName} 的 Issue/PR 标签，点标签编辑。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val searchInput = input(p, "搜索标签名（官方 search/labels）")
    col.addView(card(p).apply {
        addView(fieldLabel(p, "搜索标签"))
        addView(searchInput)
    })
    col.addView(groupedSection(p, "标签操作", R.drawable.ic_tag, listOf(
        navRow(p, R.drawable.ic_tag, "新建标签", "填写名称、颜色与描述") {
            push("新建标签") { labelFormView(repo, null) }
        },
        navRow(p, R.drawable.ic_search, "搜索标签", "按上方关键词搜索（官方 search/labels）") {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return@navRow
        holder.removeAllViews()
        async(holder) {
            val repoId = if (repo.id > 0) repo.id
            else api.repo(repo.owner, repo.name).id
            val found = api.searchLabels(repoId, q)
            val inner = LinearLayout(this@labelsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (found.isEmpty()) {
                inner.addView(emptyState(p, "无匹配标签"))
            } else {
                inner.addView(groupedSection(
                    p, "搜索结果（${found.size}）", R.drawable.ic_search,
                    found.map { label ->
                        navRow(
                            p, R.drawable.ic_tag, label.name,
                            "#${label.color}" +
                                (label.description?.takeIf { it.isNotBlank() }
                                    ?.let { "  ·  $it" } ?: ""),
                            trailing = "#${label.color}",
                        ) { push("编辑标签") { labelFormView(repo, label) } }
                    },
                ))
            }
            inner
        }
        },
    )))
    col.addView(holder)
    async(holder) {
        val all = api.labels(repo.owner, repo.name)
        val inner = LinearLayout(this@labelsView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) {
            inner.addView(emptyState(p, "暂无标签"))
        } else {
            inner.addView(groupedSection(
                p, "全部标签（${all.size}）", R.drawable.ic_tag,
                all.map { label ->
                    navRow(
                        p, R.drawable.ic_tag, label.name,
                        label.description?.takeIf { it.isNotBlank() },
                        trailing = "#${label.color}",
                    ) { push("编辑标签") { labelFormView(repo, label) } }
                },
            ))
        }
        inner
    }
    return scroll
}

private fun MainActivity.labelFormView(repo: Repo, existing: Label?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(
        p, if (existing == null) "新建标签" else "编辑标签",
        existing?.let { "当前标签 ${it.name} · #${it.color}" } ?: "为 ${repo.fullName} 新建标签。",
    ))
    val nameInput = input(p, "标签名", existing?.name ?: "")
    val colorInput = input(p, "如 d73a4a", existing?.color ?: "", mono = true)
    val descInput = input(p, "标签描述", existing?.description ?: "")
    col.addView(groupLabel(p, "标签信息", R.drawable.ic_tag))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "名称")); addView(nameInput)
        addView(fieldLabel(p, "颜色（6 位十六进制，不带 #）")); addView(colorInput)
        addView(fieldLabel(p, "描述（可空）")); addView(descInput)
    })
    col.addView(primaryButton(if (existing == null) "创建标签" else "保存标签") {
        val name = nameInput.text.toString().trim()
        val color = colorInput.text.toString().trim().removePrefix("#")
        if (name.isEmpty()) { status.text = "名称不能为空"; return@primaryButton }
        if (!color.matches(Regex("[0-9a-fA-F]{6}"))) {
            status.text = "颜色必须是 6 位十六进制"
            return@primaryButton
        }
        runBg(status, "保存中…", {
            if (existing == null) {
                api.createLabel(repo.owner, repo.name, name, color, descInput.text.toString())
            } else {
                api.updateLabel(
                    repo.owner, repo.name, existing.name,
                    name, color, descInput.text.toString(),
                )
            }
            "已保存标签 $name"
        }) { onBackPressed() }
    })
    if (existing != null) {
        col.addView(groupedSection(p, "危险区", R.drawable.ic_tag, listOf(
            navRow(
                p, R.drawable.ic_tag, "删除标签",
                "删除后该标签会从所有 Issue/PR 上移除，不可撤销", danger = true,
            ) {
            confirm(
                "删除标签",
                "删除「${existing.name}」后，该标签会从所有 Issue/PR 上移除。此操作不可撤销。",
                "确认删除",
            ) {
                runBg(status, "删除中…", {
                    api.deleteLabel(repo.owner, repo.name, existing.name)
                    "已删除标签 ${existing.name}"
                }) { onBackPressed() }
            }
            },
        )))
    }
    col.addView(status)
    return scroll
}

// ---------- 里程碑管理 ----------

fun MainActivity.milestonesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "里程碑", "${repo.fullName} 的里程碑与完成进度。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(groupedSection(p, "新建", R.drawable.ic_note, listOf(
        navRow(p, R.drawable.ic_note, "新建里程碑", "填写标题、描述与截止时间") {
            push("新建里程碑") { milestoneFormView(repo, null) }
        },
    )))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val all = api.milestones(repo.owner, repo.name, "all")
            val inner = LinearLayout(this@milestonesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (all.isEmpty()) inner.addView(emptyState(p, "暂无里程碑"))
            for (m in all) {
                val rows = mutableListOf<View>()
                rows.add(keyValueRow(
                    p, "进度",
                    "#${m.number} · ${m.state} · 开放 ${m.openIssues} · 已关闭 ${m.closedIssues}" +
                        (m.dueOn?.let { " · 截止 ${relativeTime(it)}" } ?: ""),
                ))
                if (!m.description.isNullOrBlank()) {
                    rows.add(keyValueRow(p, "描述", m.description))
                }
                rows.add(navRow(p, R.drawable.ic_text, "编辑", "修改标题、描述、截止时间与状态") {
                    push("编辑里程碑") { milestoneFormView(repo, m) }
                })
                rows.add(navRow(
                    p, R.drawable.ic_note,
                    if (m.state == "open") "关闭里程碑" else "重新打开里程碑",
                    if (m.state == "open") "关闭后关联 Issue/PR 仍保留" else "重新打开此里程碑",
                ) {
                        runBg(status, "处理中…", {
                            val target = if (m.state == "open") "closed" else "open"
                            api.updateMilestone(repo.owner, repo.name, m.number, state = target)
                            "已${if (target == "closed") "关闭" else "重新打开"}里程碑 ${m.title}"
                        }) { load() }
                })
                rows.add(navRow(
                    p, R.drawable.ic_note, "删除里程碑",
                    "关联 Issue/PR 将不再挂在此里程碑下，不可撤销", danger = true,
                ) {
                        confirm(
                            "删除里程碑",
                            "删除「${m.title}」后，关联 Issue/PR 将不再挂在此里程碑下。此操作不可撤销。",
                            "确认删除",
                        ) {
                            runBg(status, "删除中…", {
                                api.deleteMilestone(repo.owner, repo.name, m.number)
                                "已删除里程碑 ${m.title}"
                            }) { load() }
                        }
                })
                inner.addView(groupedSection(p, m.title, R.drawable.ic_note, rows))
            }
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.milestoneFormView(repo: Repo, existing: Milestone?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(
        p, if (existing == null) "新建里程碑" else "编辑里程碑",
        existing?.let { "#${it.number} · ${it.state}" } ?: "为 ${repo.fullName} 新建里程碑。",
    ))
    val titleInput = input(p, "里程碑标题", existing?.title ?: "")
    val descInput = input(p, "里程碑描述", existing?.description ?: "", minLines = 3)
    val dueInput = input(p, "2026-12-31T00:00:00Z", existing?.dueOn ?: "", mono = true)
    col.addView(groupLabel(p, "里程碑信息", R.drawable.ic_note))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "标题")); addView(titleInput)
        addView(fieldLabel(p, "描述（可空）")); addView(descInput)
        addView(fieldLabel(p, "截止时间 ISO8601（可空，如 2026-12-31T00:00:00Z）"))
        addView(dueInput)
    })
    var state = existing?.state ?: "open"
    if (existing != null) {
        col.addView(groupLabel(p, "状态", R.drawable.ic_check))
        col.addView(segmentedControl(
            p, listOf("open", "closed"), if (state == "open") 0 else 1,
        ) { idx -> state = if (idx == 0) "open" else "closed" })
        col.addView(spacer(10))
    }
    col.addView(primaryButton(if (existing == null) "创建里程碑" else "保存里程碑") {
        val title = titleInput.text.toString().trim()
        if (title.isEmpty()) { status.text = "标题不能为空"; return@primaryButton }
        val due = dueInput.text.toString().trim()
        runBg(status, "保存中…", {
            if (existing == null) {
                api.createMilestone(
                    repo.owner, repo.name, title,
                    descInput.text.toString(), due.ifEmpty { null },
                )
            } else {
                api.updateMilestone(
                    repo.owner, repo.name, existing.number,
                    title = title, state = state,
                    description = descInput.text.toString(),
                    dueOn = due.ifEmpty { null },
                )
            }
            "已保存里程碑 $title"
        }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}
