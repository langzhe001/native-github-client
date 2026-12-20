package com.prism.githubclient.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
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

private fun MainActivity.chip(text: String): TextView = textView(text, 13f, p.accent).apply {
    background = rounded(p.surfaceMuted, 10, p.border)
    setPadding(dp(10), dp(5), dp(10), dp(5))
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { rightMargin = dp(8) }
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

    val tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this@issuesHomeView).apply { orientation = LinearLayout.VERTICAL }
            if (tab == 0) {
                val items = api.issues(repo.owner, repo.name, state).filter { !it.isPullRequest }
                if (items.isEmpty()) inner.addView(textView("暂无 $state Issue", 15f, p.textDim))
                for (issue in items) {
                    inner.addView(card(p).apply {
                        addView(textView("#${issue.number}  ${issue.title}", 15f, p.text, bold = true))
                        addView(textView(
                            "@${issue.author} · ${issue.state} · 评论 ${issue.comments} · ${relativeTime(issue.createdAt)}" +
                                if (issue.labels.isEmpty()) "" else " · " + issue.labels.joinToString(" "),
                            13f, p.textDim,
                        ))
                        setOnClickListener {
                            push("#${issue.number}") { issueDetailPlusView(repo, issue) }
                        }
                    })
                }
            } else {
                val items = api.pulls(repo.owner, repo.name, state)
                if (items.isEmpty()) inner.addView(textView("暂无 $state PR", 15f, p.textDim))
                for (pr in items) {
                    inner.addView(card(p).apply {
                        addView(textView("#${pr.number}  ${pr.title}", 15f, p.text, bold = true))
                        addView(textView(
                            "@${pr.author} · ${pr.state}${if (pr.draft) " · 草稿" else ""} · ${pr.headRef} → ${pr.baseRef} · ${relativeTime(pr.createdAt)}",
                            13f, p.textDim,
                        ))
                        setOnClickListener { push("#${pr.number}") { pullDetailView(repo, pr) } }
                    })
                }
            }
            inner
        }
    }

    fun renderTabs() {
        tabRow.removeAllViews()
        val issueBtn = if (tab == 0) primaryButton("Issue") {} else ghostButton("Issue") {
            tab = 0; renderTabs(); load()
        }
        val prBtn = if (tab == 1) primaryButton("PR") {} else ghostButton("PR") {
            tab = 1; renderTabs(); load()
        }
        for (b in listOf(issueBtn, prBtn)) {
            b.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                .apply { rightMargin = dp(8); bottomMargin = dp(10) }
            tabRow.addView(b)
        }
    }
    renderTabs()
    col.addView(tabRow)

    val stateBtn = ghostButton("状态：open（点按切换）") {}
    stateBtn.setOnClickListener {
        state = when (state) { "open" -> "closed"; "closed" -> "all"; else -> "open" }
        stateBtn.text = "状态：$state（点按切换）"
        load()
    }
    col.addView(stateBtn)
    col.addView(primaryButton("新建 Issue") { push("新建 Issue") { createIssueView(repo) } })
    col.addView(primaryButton("新建 PR") { push("新建 PR") { createPullView(repo) } })
    col.addView(ghostButton("标签管理") { push("标签") { labelsView(repo) } })
    col.addView(ghostButton("里程碑") { push("里程碑") { milestonesView(repo) } })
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
            inner.addView(textView(fresh.title, 20f, p.text, bold = true))
            inner.addView(textView(
                "@${fresh.author} · ${fresh.state} · #${fresh.number} · ${relativeTime(fresh.createdAt, withTime = true)}" +
                    if (meta.locked) " · 已锁定" else "",
                14f, p.textDim,
            ))
            inner.addView(spacer(8))
            if (!fresh.body.isNullOrBlank()) inner.addView(markdownView(fresh.body, repo.mdCtx()))

            inner.addView(issueHierarchyCard(repo, fresh.number))

            inner.addView(sectionTitle(p, "标签"))
            inner.addView(chipsRow(fresh.labels, "无标签（点按添加）") {
                push("选择标签") { labelSelectView(repo, fresh.number, fresh.labels) }
            })
            inner.addView(spacer(6))
            inner.addView(ghostButton("管理标签") {
                push("选择标签") { labelSelectView(repo, fresh.number, fresh.labels) }
            })

            inner.addView(sectionTitle(p, "指派人"))
            inner.addView(chipsRow(meta.assignees.map { "@$it" }, "未指派（点按指派）") {
                push("选择指派人") { assigneeSelectView(repo, fresh.number, meta.assignees) }
            })
            inner.addView(spacer(6))
            inner.addView(ghostButton("管理指派人") {
                push("选择指派人") { assigneeSelectView(repo, fresh.number, meta.assignees) }
            })

            inner.addView(sectionTitle(p, "里程碑"))
            inner.addView(textView(
                meta.milestoneTitle?.let { "$it（#${meta.milestoneNumber}）" } ?: "未设置",
                15f, p.text,
            ))
            inner.addView(spacer(6))
            inner.addView(ghostButton("设置里程碑") {
                push("选择里程碑") { milestoneSelectView(repo, fresh.number, meta.milestoneNumber) }
            })

            inner.addView(sectionTitle(p, "反应"))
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
                inner.addView(row)
            }

            inner.addView(sectionTitle(p, "评论 ${comments.size}"))
            for (c in comments) {
                inner.addView(issueCommentCard(repo, c, meLogin, status) { load() })
            }

            inner.addView(sectionTitle(p, "操作"))
            inner.addView(ghostButton("高级操作（转移/置顶/类型/关联分支/依赖/删除）") {
                push("Issue 高级操作") { issueAdvancedView(repo, fresh) }
            })
            inner.addView(ghostButton("时间线 / 事件") {
                push("时间线") { issueTimelineView(repo, fresh.number) }
            })
            inner.addView(ghostButton("撤销我的反应") {
                push("撤销反应") { issueReactionUndoView(repo, fresh.number, meLogin) }
            })
            inner.addView(ghostButton("编辑标题与正文") {
                push("编辑 Issue") { editIssueView(repo, fresh) }
            })
            inner.addView(ghostButton(if (fresh.state == "open") "关闭 Issue" else "重新打开 Issue") {
                runBg(status, "处理中…", {
                    val target = if (fresh.state == "open") "closed" else "open"
                    api.updateIssue(repo.owner, repo.name, fresh.number, state = target)
                    "已${if (target == "closed") "关闭" else "重新打开"}"
                }) { load() }
            })
            if (meta.locked) {
                inner.addView(ghostButton("解锁对话") {
                    runBg(status, "处理中…", {
                        api.unlockIssue(repo.owner, repo.name, fresh.number)
                        "已解锁"
                    }) { load() }
                })
            } else {
                inner.addView(ghostButton("锁定对话") {
                    push("锁定对话") { lockIssueView(repo, fresh.number) }
                })
            }
            inner
        }
    }
    load()

    val commentInput = input(p, "写评论…", minLines = 2)
    col.addView(spacer(8))
    col.addView(commentInput)
    col.addView(spacer(8))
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
    col.addView(fieldLabel(p, "标题"))
    val titleInput = input(p, "标题", issue.title)
    col.addView(titleInput)
    col.addView(fieldLabel(p, "正文（Markdown）"))
    val bodyInput = input(p, "正文", issue.body ?: "", minLines = 6)
    col.addView(bodyInput)
    col.addView(spacer(12))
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
    col.addView(textView("锁定后只有有写权限的人能评论。选择锁定原因：", 15f, p.text))
    col.addView(spacer(10))
    val reasons = listOf(
        "无原因" to null,
        "偏离主题（off-topic）" to "off-topic",
        "讨论过热（too heated）" to "too heated",
        "已解决（resolved）" to "resolved",
        "垃圾信息（spam）" to "spam",
    )
    for ((label, reason) in reasons) {
        col.addView(ghostButton(label) {
            runBg(status, "锁定中…", {
                api.lockIssue(repo.owner, repo.name, number, reason)
                "已锁定"
            }) { onBackPressed() }
        })
    }
    col.addView(status)
    return scroll
}

// ---------- 标签 / 指派 / 里程碑选择 ----------

private fun MainActivity.labelSelectView(repo: Repo, number: Long, current: List<String>): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    async(holder) {
        val all = api.labels(repo.owner, repo.name)
        val inner = LinearLayout(this@labelSelectView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) inner.addView(textView("仓库暂无标签，先到标签管理新建", 15f, p.textDim))
        for (label in all) {
            val row = LinearLayout(this@labelSelectView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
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
            inner.addView(row)
        }
        inner
    }
    col.addView(spacer(12))
    col.addView(primaryButton("保存标签") {
        val selected = boxes.filter { it.second.isChecked }.map { it.first }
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
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    val boxes = mutableListOf<Pair<String, CheckBox>>()
    async(holder) {
        val all = api.assignees(repo.owner, repo.name)
        val inner = LinearLayout(this@assigneeSelectView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) inner.addView(textView("无可指派用户", 15f, p.textDim))
        for (login in all) {
            val box = CheckBox(this@assigneeSelectView).apply {
                text = "@$login"
                setTextColor(p.text)
                isChecked = login in current
                setPadding(0, dp(4), 0, dp(4))
            }
            boxes.add(login to box)
            inner.addView(box)
        }
        inner
    }
    col.addView(spacer(12))
    col.addView(primaryButton("保存指派人") {
        val selected = boxes.filter { it.second.isChecked }.map { it.first }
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
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val all = api.milestones(repo.owner, repo.name, "open")
        val inner = LinearLayout(this@milestoneSelectView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(ghostButton(if (current == null) "无里程碑（当前）" else "清除里程碑") {
            runBg(status, "保存中…", {
                api.updateIssue(repo.owner, repo.name, number, clearMilestone = true)
                "已清除里程碑"
            }) { onBackPressed() }
        })
        if (all.isEmpty()) inner.addView(textView("暂无开放里程碑", 15f, p.textDim))
        for (m in all) {
            inner.addView(card(p).apply {
                addView(textView(
                    "${m.title}${if (m.number == current) "（当前）" else ""}",
                    15f, p.text, bold = true,
                ))
                addView(textView(
                    "#${m.number} · 开放 ${m.openIssues} · 已关闭 ${m.closedIssues}" +
                        (m.dueOn?.let { " · 截止 ${relativeTime(it)}" } ?: ""),
                    13f, p.textDim,
                ))
                setOnClickListener {
                    runBg(status, "保存中…", {
                        api.updateIssue(repo.owner, repo.name, number, milestone = m.number)
                        "已设置里程碑 ${m.title}"
                    }) { onBackPressed() }
                }
            })
        }
        inner
    }
    col.addView(status)
    return scroll
}

// ---------- 新建 Issue / PR ----------

fun MainActivity.createIssueView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(fieldLabel(p, "标题"))
    val titleInput = input(p, "Issue 标题")
    col.addView(titleInput)
    col.addView(fieldLabel(p, "正文（Markdown）"))
    val bodyInput = input(p, "描述问题…", minLines = 6)
    col.addView(bodyInput)
    col.addView(fieldLabel(p, "标签（逗号分隔，可空）"))
    val labelsInput = input(p, "如 bug, help wanted")
    col.addView(labelsInput)
    col.addView(fieldLabel(p, "指派人（逗号分隔，可空）"))
    val assigneesInput = input(p, "如 octocat, hubot")
    col.addView(assigneesInput)
    col.addView(fieldLabel(p, "里程碑编号（可空）"))
    val milestoneInput = input(p, "如 3")
    col.addView(milestoneInput)
    col.addView(spacer(12))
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
    col.addView(fieldLabel(p, "标题"))
    val titleInput = input(p, "PR 标题")
    col.addView(titleInput)
    col.addView(fieldLabel(p, "正文（Markdown）"))
    val bodyInput = input(p, "描述改动…", minLines = 6)
    col.addView(bodyInput)
    col.addView(fieldLabel(p, "Head 分支（来源）"))
    val headInput = input(p, "如 feature-x 或 user:feature-x")
    col.addView(headInput)
    col.addView(fieldLabel(p, "Base 分支（目标）"))
    val baseInput = input(p, "目标分支", repo.defaultBranch)
    col.addView(baseInput)
    val (draftRow, draftSwitch) = switchRow(p, "草稿 PR", "创建为草稿，暂不请求评审", false)
    col.addView(draftRow)
    col.addView(spacer(12))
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

            inner.addView(textView(fresh.title, 20f, p.text, bold = true))
            inner.addView(textView(
                "@${fresh.author} · ${fresh.state} · #${fresh.number} · ${relativeTime(fresh.createdAt, withTime = true)}" +
                    (if (fresh.draft) " · 草稿" else "") +
                    (if (fresh.merged) " · 已合并" else ""),
                14f, p.textDim,
            ))
            inner.addView(spacer(8))
            inner.addView(card(p).apply {
                addView(textView("${fresh.headRef} → ${fresh.baseRef}", 15f, p.text, bold = true))
                addView(textView("head ${fresh.headSha.take(7)}", 13f, p.textDim, mono = true))
                addView(textView(
                    "+${fresh.additions} −${fresh.deletions} · ${fresh.changedFiles} 个文件 · " +
                        "${fresh.commits} 个提交 · 评论 ${fresh.comments}",
                    14f, p.textDim,
                ))
                addView(textView(
                    "可合并：" + when (fresh.mergeable) {
                        true -> "是"
                        false -> "否（存在冲突或被保护规则阻止）"
                        null -> "计算中/未知"
                    },
                    14f, if (fresh.mergeable == false) p.danger else p.textDim,
                ))
            })
            if (!fresh.body.isNullOrBlank()) inner.addView(markdownView(fresh.body, repo.mdCtx()))

            inner.addView(sectionTitle(p, "文件变更 ${files.size}"))
            if (files.isEmpty()) inner.addView(textView("暂无文件变更", 15f, p.textDim))
            for (file in files) {
                inner.addView(card(p).apply {
                    addView(textView(file.filename, 14f, p.text, bold = true, mono = true))
                    addView(textView(
                        "${file.status} · +${file.additions} −${file.deletions}" +
                            if (file.patch == null) " · 无 patch（二进制或过大）" else " · 点按看 patch",
                        13f, p.textDim,
                    ))
                    if (file.patch != null) {
                        val patchText = file.patch.let {
                            if (it.length > 4000) it.take(4000) + "\n…（已截断）" else it
                        }
                        val patchView = textView(patchText, 12f, p.text, mono = true).apply {
                            visibility = View.GONE
                        }
                        addView(spacer(6))
                        addView(patchView)
                        setOnClickListener {
                            patchView.visibility =
                                if (patchView.visibility == View.GONE) View.VISIBLE else View.GONE
                        }
                    }
                })
            }

            inner.addView(sectionTitle(p, "提交 ${commits.size}"))
            if (commits.isEmpty()) inner.addView(textView("暂无提交", 15f, p.textDim))
            for (commit in commits) {
                inner.addView(card(p).apply {
                    addView(textView(
                        commit.message.lineSequence().firstOrNull() ?: "",
                        15f, p.text, bold = true,
                    ))
                    addView(textView(
                        "${commit.sha.take(7)} · @${commit.author}" +
                            (commit.date?.let { " · ${relativeTime(it)}" } ?: ""),
                        13f, p.textDim, mono = true,
                    ))
                })
            }

            inner.addView(sectionTitle(p, "评审 ${reviews.size}"))
            if (reviews.isEmpty()) inner.addView(textView("暂无评审", 15f, p.textDim))
            for (review in reviews) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "@${review.author} · ${review.state}",
                        14f, when (review.state) {
                            "APPROVED" -> p.success
                            "CHANGES_REQUESTED" -> p.danger
                            else -> p.text
                        }, bold = true,
                    ))
                    if (!review.body.isNullOrBlank()) addView(markdownView(review.body, repo.mdCtx()))
                    if (review.state == "APPROVED" || review.state == "CHANGES_REQUESTED") {
                        addView(spacer(6))
                        addView(dangerButton(p, "驳回此评审") {
                            push("驳回评审") { dismissReviewView(repo, fresh.number, review) }
                        })
                    }
                })
            }
            inner.addView(sectionTitle(p, "行内评审评论 ${reviewComments.size}"))
            if (reviewComments.isEmpty()) {
                inner.addView(textView("暂无行内评论", 15f, p.textDim))
            }
            for (rc in reviewComments) {
                inner.addView(
                    pullReviewCommentCard(repo, fresh.number, rc, meLogin, status) { load() }
                )
            }
            inner.addView(ghostButton("新建行内评论") {
                push("新建行内评论") {
                    newInlineCommentView(repo, fresh.number, fresh.headSha)
                }
            })

            inner.addView(sectionTitle(p, "发表评审"))
            val reviewInput = input(p, "评审意见（通过时可空，请求修改时必填）", minLines = 3)
            inner.addView(reviewInput)
            inner.addView(spacer(8))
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
            inner.addView(reviewRow)

            inner.addView(fieldLabel(p, "请求评审人（逗号分隔）"))
            val reviewersInput = input(p, "如 octocat, hubot")
            inner.addView(reviewersInput)
            inner.addView(spacer(8))
            inner.addView(ghostButton("请求评审") {
                val reviewers = splitCsv(reviewersInput.text.toString())
                if (reviewers.isEmpty()) {
                    status.text = "请填写评审人"
                    return@ghostButton
                }
                runBg(status, "请求中…", {
                    api.requestReviewers(repo.owner, repo.name, fresh.number, reviewers)
                    "已请求 ${reviewers.size} 位评审人"
                }) { reviewersInput.setText("") }
            })
            inner.addView(ghostButton("撤销评审请求（用上方输入框名单）") {
                val reviewers = splitCsv(reviewersInput.text.toString())
                if (reviewers.isEmpty()) {
                    status.text = "请先在上方填写要撤销的评审人"
                    return@ghostButton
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
            })

            if (!fresh.merged && fresh.state == "open") {
                inner.addView(sectionTitle(p, "合并"))
                if (fresh.mergeable == false) {
                    inner.addView(textView(
                        "当前不可合并（冲突或保护规则），合并请求会被服务端拒绝并如实报错。",
                        14f, p.danger,
                    ))
                    inner.addView(spacer(6))
                }
                val mergeActions = listOf(
                    "合并（merge commit）" to "merge",
                    "压缩合并（squash）" to "squash",
                    "变基合并（rebase）" to "rebase",
                )
                for ((label, method) in mergeActions) {
                    inner.addView(primaryButton(label) {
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
                inner.addView(ghostButton("用 ${fresh.baseRef} 更新分支") {
                    runBg(status, "更新分支中…", {
                        api.updatePullBranch(repo.owner, repo.name, fresh.number)
                    }) { load() }
                })
            }

            inner.addView(sectionTitle(p, "操作"))
            inner.addView(ghostButton("高级操作（评审线程/草稿/自动合并/文件已看/合并队列）") {
                push("PR 高级操作") { pullAdvancedView(repo, fresh) }
            })
            if (!fresh.merged) {
                inner.addView(ghostButton(if (fresh.state == "open") "关闭 PR" else "重新打开 PR") {
                    runBg(status, "处理中…", {
                        val target = if (fresh.state == "open") "closed" else "open"
                        api.updatePull(repo.owner, repo.name, fresh.number, state = target)
                        "已${if (target == "closed") "关闭" else "重新打开"}"
                    }) { load() }
                })
            }

            inner.addView(ghostButton("时间线 / 事件") {
                push("时间线") { issueTimelineView(repo, fresh.number) }
            })
            inner.addView(sectionTitle(p, "评论 ${comments.size}"))
            for (c in comments) {
                inner.addView(issueCommentCard(repo, c, meLogin, status) { load() })
            }
            inner
        }
    }
    load()

    val commentInput = input(p, "写评论…", minLines = 2)
    col.addView(spacer(8))
    col.addView(commentInput)
    col.addView(spacer(8))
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
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(primaryButton("新建标签") { push("新建标签") { labelFormView(repo, null) } })
    val searchInput = input(p, "搜索标签名（官方 search/labels）")
    col.addView(searchInput)
    col.addView(spacer(8))
    col.addView(ghostButton("搜索标签") {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return@ghostButton
        holder.removeAllViews()
        async(holder) {
            val repoId = if (repo.id > 0) repo.id
            else api.repo(repo.owner, repo.name).id
            val found = api.searchLabels(repoId, q)
            val inner = LinearLayout(this@labelsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (found.isEmpty()) inner.addView(textView("无匹配标签", 15f, p.textDim))
            for (label in found) {
                inner.addView(card(p).apply {
                    addView(textView(label.name, 15f, p.text, bold = true))
                    addView(textView(
                        "#${label.color}" +
                            (label.description?.takeIf { it.isNotBlank() }
                                ?.let { "  ·  $it" } ?: ""),
                        13f, p.textDim,
                    ))
                    setOnClickListener { push("编辑标签") { labelFormView(repo, label) } }
                })
            }
            inner
        }
    })
    col.addView(holder)
    async(holder) {
        val all = api.labels(repo.owner, repo.name)
        val inner = LinearLayout(this@labelsView).apply { orientation = LinearLayout.VERTICAL }
        if (all.isEmpty()) inner.addView(textView("暂无标签", 15f, p.textDim))
        for (label in all) {
            inner.addView(card(p).apply {
                val row = LinearLayout(this@labelsView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(View(this@labelsView).apply {
                    background = rounded(labelColor(label.color, p.accent), 6)
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply {
                        rightMargin = dp(10)
                    }
                })
                row.addView(textView(label.name, 15f, p.text, bold = true).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                    )
                })
                row.addView(textView("#${label.color}", 13f, p.textDim, mono = true))
                addView(row)
                if (!label.description.isNullOrBlank()) {
                    addView(textView(label.description, 14f, p.textDim))
                }
                setOnClickListener { push("编辑标签") { labelFormView(repo, label) } }
            })
        }
        inner
    }
    return scroll
}

private fun MainActivity.labelFormView(repo: Repo, existing: Label?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(fieldLabel(p, "名称"))
    val nameInput = input(p, "标签名", existing?.name ?: "")
    col.addView(nameInput)
    col.addView(fieldLabel(p, "颜色（6 位十六进制，不带 #）"))
    val colorInput = input(p, "如 d73a4a", existing?.color ?: "", mono = true)
    col.addView(colorInput)
    col.addView(fieldLabel(p, "描述（可空）"))
    val descInput = input(p, "标签描述", existing?.description ?: "")
    col.addView(descInput)
    col.addView(spacer(12))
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
        col.addView(dangerButton(p, "删除标签") {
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
        })
    }
    col.addView(status)
    return scroll
}

// ---------- 里程碑管理 ----------

fun MainActivity.milestonesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(primaryButton("新建里程碑") { push("新建里程碑") { milestoneFormView(repo, null) } })
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val all = api.milestones(repo.owner, repo.name, "all")
            val inner = LinearLayout(this@milestonesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (all.isEmpty()) inner.addView(textView("暂无里程碑", 15f, p.textDim))
            for (m in all) {
                inner.addView(card(p).apply {
                    addView(textView(m.title, 16f, p.text, bold = true))
                    addView(textView(
                        "#${m.number} · ${m.state} · 开放 ${m.openIssues} · 已关闭 ${m.closedIssues}" +
                            (m.dueOn?.let { " · 截止 ${relativeTime(it)}" } ?: ""),
                        13f, p.textDim,
                    ))
                    if (!m.description.isNullOrBlank()) {
                        addView(textView(m.description, 14f, p.textDim))
                    }
                    addView(spacer(8))
                    addView(ghostButton("编辑") {
                        push("编辑里程碑") { milestoneFormView(repo, m) }
                    })
                    addView(ghostButton(if (m.state == "open") "关闭里程碑" else "重新打开里程碑") {
                        runBg(status, "处理中…", {
                            val target = if (m.state == "open") "closed" else "open"
                            api.updateMilestone(repo.owner, repo.name, m.number, state = target)
                            "已${if (target == "closed") "关闭" else "重新打开"}里程碑 ${m.title}"
                        }) { load() }
                    })
                    addView(dangerButton(p, "删除里程碑") {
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
                })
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
    col.addView(fieldLabel(p, "标题"))
    val titleInput = input(p, "里程碑标题", existing?.title ?: "")
    col.addView(titleInput)
    col.addView(fieldLabel(p, "描述（可空）"))
    val descInput = input(p, "里程碑描述", existing?.description ?: "", minLines = 3)
    col.addView(descInput)
    col.addView(fieldLabel(p, "截止时间 ISO8601（可空，如 2026-12-31T00:00:00Z）"))
    val dueInput = input(p, "2026-12-31T00:00:00Z", existing?.dueOn ?: "", mono = true)
    col.addView(dueInput)
    var state = existing?.state ?: "open"
    if (existing != null) {
        val stateBtn = ghostButton("状态：$state（点按切换）") {}
        stateBtn.setOnClickListener {
            state = if (state == "open") "closed" else "open"
            stateBtn.text = "状态：$state（点按切换）"
        }
        col.addView(spacer(8))
        col.addView(stateBtn)
    }
    col.addView(spacer(12))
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
