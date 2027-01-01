package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Issue
import com.prism.githubclient.api.PullRequest
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.addIssueBlockedBy
import com.prism.githubclient.api.addIssueRelatesTo
import com.prism.githubclient.api.convertPullToDraft
import com.prism.githubclient.api.createLinkedBranch
import com.prism.githubclient.api.deleteIssueGraphQL
import com.prism.githubclient.api.deleteLinkedBranch
import com.prism.githubclient.api.dequeuePull
import com.prism.githubclient.api.disablePullAutoMerge
import com.prism.githubclient.api.enablePullAutoMerge
import com.prism.githubclient.api.enqueuePull
import com.prism.githubclient.api.issueBlockedBy
import com.prism.githubclient.api.issueBlocking
import com.prism.githubclient.api.issueLinkedBranches
import com.prism.githubclient.api.issueNodeId
import com.prism.githubclient.api.issueRelatesTo
import com.prism.githubclient.api.issueTypeName
import com.prism.githubclient.api.issueTypes
import com.prism.githubclient.api.markPullReadyForReview
import com.prism.githubclient.api.mergeQueueEntries
import com.prism.githubclient.api.parentIssueRest
import com.prism.githubclient.api.pinnedIssues
import com.prism.githubclient.api.pullAutoMergeState
import com.prism.githubclient.api.pullFilesViewed
import com.prism.githubclient.api.pullNodeId
import com.prism.githubclient.api.pullReviewThreads
import com.prism.githubclient.api.removeIssueBlockedBy
import com.prism.githubclient.api.removeIssueRelatesTo
import com.prism.githubclient.api.repositoryNodeId
import com.prism.githubclient.api.setIssuePinned
import com.prism.githubclient.api.setPullFileViewed
import com.prism.githubclient.api.setReviewThreadResolved
import com.prism.githubclient.api.subIssuesRest
import com.prism.githubclient.api.transferIssue
import com.prism.githubclient.api.updateIssueType
import com.prism.githubclient.core.FinalTailLogic

/**
 * Issue/PR 高级操作 UI（v0.20.0，GraphQL + 依赖 REST）：
 * Issue 转移/置顶/类型/关联分支/依赖关联/删除；
 * PR 评审线程/草稿/自动合并/文件已看/合并队列。
 * 危险操作红色按钮 + 二次确认；删除 Issue 须输入编号确认。
 */

/** 分组卡内边距行（正文/表单块），分隔线缩进与 navRow 对齐。 */
private fun MainActivity.gqlPadRow(init: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        init()
    }

/** 详情 hero 头：标题 + 状态彩色胶囊 + 仓库/作者元信息行。 */
private fun MainActivity.gqlHero(
    title: String, badgeText: String, badgeBg: Int, badgeFg: Int, meta: String,
): View = heroCard(p).apply {
    addView(LinearLayout(this@gqlHero).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(textView(title, 17f, p.text, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
        })
        addView(badge(p, badgeText, badgeBg, badgeFg))
    })
    addView(spacer(6))
    addView(textView(meta, 13f, p.textDim))
}

// ---------------------------------------------------------------- Issue 高级操作

fun MainActivity.issueAdvancedView(repo: Repo, issue: Issue): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "Issue 高级操作", "转移 / 置顶 / 类型 / 关联分支 / 依赖 / 删除。"))
    col.addView(gqlHero(
        issue.title, "#${issue.number}", p.accentSoft, p.accent,
        "${repo.fullName} · @${issue.author} · ${issue.state}",
    ))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val pinned = runCatching { api.pinnedIssues(repo.owner, repo.name) }
                .getOrDefault(emptyList())
            val isPinned = pinned.any { it.number == issue.number }
            val types = runCatching { api.issueTypes(repo.owner, repo.name) }
                .getOrDefault(emptyList())
            val currentType = runCatching {
                api.issueTypeName(repo.owner, repo.name, issue.number)
            }.getOrNull()
            val linked = runCatching {
                api.issueLinkedBranches(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyList())
            val parent = runCatching {
                api.parentIssueRest(repo.owner, repo.name, issue.number)
            }.getOrNull()
            val subs = runCatching {
                api.subIssuesRest(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyList())
            val blockedBy = runCatching {
                api.issueBlockedBy(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyList())
            val blocking = runCatching {
                api.issueBlocking(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyList())
            val relates = runCatching {
                api.issueRelatesTo(repo.owner, repo.name, issue.number)
            }.getOrDefault(emptyList())

            val inner = LinearLayout(this@issueAdvancedView).apply {
                orientation = LinearLayout.VERTICAL
            }

            // 置顶
            inner.addView(groupedSection(p, "置顶", R.drawable.ic_note, listOf(
                keyValueRow(
                    p, "置顶状态",
                    if (isPinned) "已置顶（仓库共 ${pinned.size} 个）"
                    else "未置顶（仓库共 ${pinned.size} 个，最多 3 个）",
                ),
                navRow(
                    p, R.drawable.ic_note,
                    if (isPinned) "取消置顶" else "置顶此 Issue",
                    if (isPinned) "从仓库置顶区移除" else "置顶到仓库 Issue 列表顶部",
                    trailing = if (isPinned) "已置顶" else null,
                ) {
                runBg(status, "处理中…", {
                    val id = api.issueNodeId(repo.owner, repo.name, issue.number)
                    api.setIssuePinned(id, !isPinned)
                    if (isPinned) "已取消置顶" else "已置顶"
                }) { load() }
                },
            )))

            // 类型
            val typeRows = mutableListOf<View>()
            typeRows.add(keyValueRow(
                p, "当前类型",
                (currentType ?: "未设置") +
                    if (types.isEmpty()) "（仓库/组织未开启 Issue 类型）" else "",
            ))
            for (t in types) {
                typeRows.add(navRow(
                    p, R.drawable.ic_tag, "设为 ${t.name}",
                    t.description?.takeIf { it.isNotBlank() } ?: "把此 Issue 的类型设为 ${t.name}",
                    trailing = if (t.name == currentType) "当前" else null,
                ) {
                    runBg(status, "处理中…", {
                        val id = api.issueNodeId(repo.owner, repo.name, issue.number)
                        api.updateIssueType(id, t.id)
                        "已设为类型 ${t.name}"
                    }) { load() }
                })
            }
            if (currentType != null) {
                typeRows.add(navRow(p, R.drawable.ic_tag, "清除类型", "移除此 Issue 的类型") {
                    runBg(status, "处理中…", {
                        val id = api.issueNodeId(repo.owner, repo.name, issue.number)
                        api.updateIssueType(id, null)
                        "已清除类型"
                    }) { load() }
                })
            }
            inner.addView(groupedSection(p, "Issue 类型", R.drawable.ic_tag, typeRows))

            // 层级与依赖：关系概览 + 目标 id 表单 + 四个动作行同组
            val depRows = mutableListOf<View>()
            depRows.add(gqlPadRow {
                addView(textView(
                listOfNotNull(
                    parent?.let { "父 Issue #${it.number} ${it.title}" },
                    if (subs.isNotEmpty()) {
                        "子 Issue：" + subs.joinToString("、") { "#${it.number}" }
                    } else null,
                    if (blockedBy.isNotEmpty()) {
                        "被阻塞于：" + blockedBy.joinToString("、") { "#${it.number}" }
                    } else null,
                    if (blocking.isNotEmpty()) {
                        "阻塞：" + blocking.joinToString("、") { "#${it.number}" }
                    } else null,
                    if (relates.isNotEmpty()) {
                        "关联：" + relates.joinToString("、") { "#${it.number}" }
                    } else null,
                ).joinToString("\n").ifBlank { "暂无层级/依赖/关联关系。" },
                    14f, p.textDim,
                ))
            })
            val depInput = input(p, "对方 Issue 数字 id（非编号，逗号分隔）", mono = true)
            depRows.add(gqlPadRow {
                addView(fieldLabel(p, "依赖 / 关联目标 id"))
                addView(depInput)
                addView(textView(
                    "注意：依赖与关联接口要的是 Issue 数字 id（详情 API 的 id 字段），不是 #编号。",
                    12f, p.textFaint,
                ).apply { setPadding(0, dp(6), 0, 0) })
            })
            fun depIds(): List<Long>? =
                FinalTailLogic.parseIssueNumbers(depInput.text.toString())
                    ?.takeIf { it.isNotEmpty() }
            depRows.add(navRow(p, R.drawable.ic_issue, "添加阻塞（被对方阻塞）", "此 Issue 被对方阻塞") {
                val ids = depIds() ?: run {
                    status.text = "请填写对方 Issue 数字 id"
                    return@navRow
                }
                runBg(status, "处理中…", {
                    ids.forEach { api.addIssueBlockedBy(repo.owner, repo.name, issue.number, it) }
                    "已添加 ${ids.size} 条阻塞关系"
                }) { load() }
            })
            depRows.add(navRow(p, R.drawable.ic_issue, "移除阻塞", "移除与对方的阻塞关系") {
                val ids = depIds() ?: run {
                    status.text = "请填写对方 Issue 数字 id"
                    return@navRow
                }
                runBg(status, "处理中…", {
                    ids.forEach {
                        api.removeIssueBlockedBy(repo.owner, repo.name, issue.number, it)
                    }
                    "已移除 ${ids.size} 条阻塞关系"
                }) { load() }
            })
            depRows.add(navRow(p, R.drawable.ic_issue, "添加关联", "与对方建立关联") {
                val ids = depIds() ?: run {
                    status.text = "请填写对方 Issue 数字 id"
                    return@navRow
                }
                runBg(status, "处理中…", {
                    ids.forEach { api.addIssueRelatesTo(repo.owner, repo.name, issue.number, it) }
                    "已添加 ${ids.size} 条关联"
                }) { load() }
            })
            depRows.add(navRow(p, R.drawable.ic_issue, "移除关联", "移除与对方的关联") {
                val ids = depIds() ?: run {
                    status.text = "请填写对方 Issue 数字 id"
                    return@navRow
                }
                runBg(status, "处理中…", {
                    ids.forEach {
                        api.removeIssueRelatesTo(repo.owner, repo.name, issue.number, it)
                    }
                    "已移除 ${ids.size} 条关联"
                }) { load() }
            })
            inner.addView(groupedSection(
                p, "层级 / 依赖 / 关联", R.drawable.ic_issue, depRows,
            ))

            // 关联分支
            val branchRows = mutableListOf<View>()
            if (linked.isEmpty()) {
                branchRows.add(keyValueRow(p, "关联分支", "暂无"))
            }
            for (lb in linked) {
                branchRows.add(navRow(
                    p, R.drawable.ic_code, lb.refName ?: lb.id,
                    "删除关联分支（分支本身一并删除）",
                    trailing = "删除", danger = true,
                ) {
                        confirm(
                            "删除关联分支",
                            "删除分支 ${lb.refName ?: ""}？分支本身一并删除。",
                            "删除",
                        ) {
                            runBg(status, "删除中…", {
                                api.deleteLinkedBranch(lb.id); "已删除关联分支"
                            }) { load() }
                        }
                })
            }
            val oidInput = input(p, "起点提交 sha", mono = true)
            val branchInput = input(p, "分支名（可空，服务端生成）", mono = true)
            branchRows.add(gqlPadRow {
                addView(fieldLabel(p, "起点 SHA")); addView(oidInput)
                addView(fieldLabel(p, "分支名")); addView(branchInput)
            })
            inner.addView(groupedSection(
                p, "关联分支", R.drawable.ic_code, branchRows,
            ))
            inner.addView(primaryButton("创建关联分支") {
                val oid = oidInput.text.toString().trim()
                FinalTailLogic.validateSha(oid)?.let {
                    status.text = it
                    return@primaryButton
                }
                runBg(status, "创建中…", {
                    val id = api.issueNodeId(repo.owner, repo.name, issue.number)
                    val created = api.createLinkedBranch(
                        id, oid,
                        branchInput.text.toString().trim().ifBlank { null },
                    )
                    "已创建关联分支 ${created ?: ""}"
                }) { load() }
            })

            // 转移
            val targetInput = input(p, "目标仓库 owner/repo", mono = true)
            inner.addView(groupLabel(p, "转移 Issue", R.drawable.ic_repo))
            inner.addView(card(p).apply {
                addView(fieldLabel(p, "目标仓库")); addView(targetInput)
            })
            inner.addView(groupedSection(p, "转移", R.drawable.ic_repo, listOf(
                navRow(p, R.drawable.ic_repo, "转移到目标仓库", "转移后编号将变化") {
                val target = targetInput.text.toString().trim()
                val parts = target.split('/')
                if (parts.size != 2 || parts.any { it.isBlank() }) {
                    status.text = "目标仓库格式应为 owner/repo"
                    return@navRow
                }
                confirm(
                    "转移 Issue",
                    "把 #${issue.number} 从 ${repo.fullName} 转移到 $target？编号将变化。",
                    "转移",
                ) {
                    runBg(status, "转移中…", {
                        val issueId = api.issueNodeId(repo.owner, repo.name, issue.number)
                        val repoId = api.repositoryNodeId(parts[0], parts[1])
                        val newNumber = api.transferIssue(issueId, repoId)
                        "已转移到 $target，新编号 #$newNumber"
                    }) { onBackPressed() }
                }
                },
            )))

            // 删除
            inner.addView(groupedSection(p, "危险区", R.drawable.ic_issue, listOf(
                navRow(
                    p, R.drawable.ic_issue, "永久删除此 Issue",
                    "评论与历史一并消失，不可恢复", danger = true,
                ) {
                confirmTyped(
                    "删除 Issue",
                    "永久删除 #${issue.number}「${issue.title}」？评论与历史一并消失，不可恢复。需要仓库管理员权限。",
                    issue.number.toString(), "永久删除",
                ) {
                    runBg(status, "删除中…", {
                        val id = api.issueNodeId(repo.owner, repo.name, issue.number)
                        api.deleteIssueGraphQL(id)
                        "已删除 Issue #${issue.number}"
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

// ---------------------------------------------------------------- PR 高级操作

fun MainActivity.pullAdvancedView(repo: Repo, pr: PullRequest): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "PR 高级操作", "评审线程 / 草稿 / 自动合并 / 文件已看 / 合并队列。"))
    col.addView(gqlHero(
        pr.title, "#${pr.number}", p.accentSoft, p.accent,
        "${repo.fullName} · @${pr.author} · ${pr.state}" +
            (if (pr.draft) " · 草稿" else "") +
            " · ${pr.headRef} → ${pr.baseRef}",
    ))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val threads = runCatching {
                api.pullReviewThreads(repo.owner, repo.name, pr.number)
            }.getOrDefault(emptyList())
            val autoMerge = runCatching {
                api.pullAutoMergeState(repo.owner, repo.name, pr.number)
            }.getOrNull()
            val files = runCatching {
                api.pullFilesViewed(repo.owner, repo.name, pr.number)
            }.getOrDefault(emptyList())
            val queue = runCatching {
                api.mergeQueueEntries(repo.owner, repo.name, pr.baseRef)
            }.getOrDefault(emptyList())

            val inner = LinearLayout(this@pullAdvancedView).apply {
                orientation = LinearLayout.VERTICAL
            }

            // 草稿
            val draftRows = mutableListOf<View>()
            draftRows.add(keyValueRow(
                p, "草稿状态", if (pr.draft) "草稿 PR" else "就绪 PR",
                valueColor = if (pr.draft) p.amber else p.success,
            ))
            if (pr.draft) {
                draftRows.add(navRow(
                    p, R.drawable.ic_check, "标记为就绪（Ready for review）",
                    "通知评审人可以开始评审",
                ) {
                    runBg(status, "处理中…", {
                        val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                        api.markPullReadyForReview(id)
                        "已标记就绪"
                    }) { load() }
                })
            } else {
                draftRows.add(navRow(p, R.drawable.ic_code, "转为草稿", "暂不请求评审") {
                    confirm("转为草稿", "把 PR #${pr.number} 转为草稿？", "转草稿") {
                        runBg(status, "处理中…", {
                            val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                            api.convertPullToDraft(id)
                            "已转为草稿"
                        }) { load() }
                    }
                })
            }
            inner.addView(groupedSection(p, "草稿状态", R.drawable.ic_code, draftRows))

            // 评审线程
            if (threads.isEmpty()) {
                inner.addView(groupLabel(p, "评审线程", R.drawable.ic_text))
                inner.addView(emptyState(p, "暂无评审线程。"))
            } else {
                val threadRows = mutableListOf<View>()
                for (t in threads) {
                    threadRows.add(gqlPadRow {
                        addView(LinearLayout(this@pullAdvancedView).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            addView(textView(
                                t.path ?: "评审线程", 14f, p.text, bold = true, mono = true,
                            ).apply {
                                layoutParams = LinearLayout.LayoutParams(
                                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                )
                            })
                            addView(badge(
                                p, if (t.isResolved) "已解决" else "未解决",
                                if (t.isResolved) p.successSoft else p.amberSoft,
                                if (t.isResolved) p.success else p.amber,
                            ))
                        })
                        addView(textView(
                            listOfNotNull(
                                if (t.isOutdated) "已过期" else null,
                                "评论 ${t.commentCount}",
                            ).joinToString(" · "),
                            13f, p.textDim,
                        ))
                        if (!t.firstCommentBody.isNullOrBlank()) {
                            addView(textView(
                                "@${t.firstCommentAuthor ?: ""}：${t.firstCommentBody.take(200)}",
                                13f, p.textDim,
                            ))
                        }
                    })
                    threadRows.add(navRow(
                        p, R.drawable.ic_check,
                        if (t.isResolved) "重开线程" else "解决线程",
                        t.path ?: "评审线程",
                    ) {
                        runBg(status, "处理中…", {
                            api.setReviewThreadResolved(t.id, !t.isResolved)
                            if (t.isResolved) "已重开线程" else "已解决线程"
                        }) { load() }
                    })
                }
                inner.addView(groupedSection(
                    p, "评审线程（${threads.size}）", R.drawable.ic_text, threadRows,
                ))
            }

            // 自动合并
            val autoRows = mutableListOf<View>()
            autoRows.add(gqlPadRow {
                addView(textView(
                when {
                    autoMerge == null -> "自动合并状态未知（查询失败或无权限）。"
                    autoMerge.enabled ->
                        "已开启：方式 ${autoMerge.method ?: ""}" +
                            (autoMerge.enabledBy?.let { "，由 @$it 开启" } ?: "")
                    else -> "未开启。仓库须先在设置里允许自动合并。"
                    },
                    14f, p.textDim,
                ))
            })
            if (autoMerge?.enabled == true) {
                autoRows.add(navRow(p, R.drawable.ic_code, "关闭自动合并", "取消检查通过后自动合并") {
                    runBg(status, "处理中…", {
                        val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                        api.disablePullAutoMerge(id)
                        "已关闭自动合并"
                    }) { load() }
                })
            } else {
                for ((label, method) in listOf(
                    "开启自动合并（merge）" to "MERGE",
                    "开启自动合并（squash）" to "SQUASH",
                    "开启自动合并（rebase）" to "REBASE",
                )) {
                    autoRows.add(navRow(p, R.drawable.ic_code, label, "检查全部通过后自动合并") {
                        confirm(
                            "开启自动合并",
                            "检查全部通过后自动以 $method 合并 PR #${pr.number}？",
                            "开启",
                        ) {
                            runBg(status, "处理中…", {
                                val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                                api.enablePullAutoMerge(id, method)
                                "已开启自动合并（$method）"
                            }) { load() }
                        }
                    })
                }
            }
            inner.addView(groupedSection(p, "自动合并", R.drawable.ic_code, autoRows))

            // 文件已看
            if (files.isEmpty()) {
                inner.addView(groupLabel(p, "文件已看", R.drawable.ic_file))
                inner.addView(emptyState(p, "暂无文件变更。"))
            } else {
                inner.addView(groupedSection(
                    p, "文件已看（${files.size}）", R.drawable.ic_file,
                    files.map { f ->
                        val viewed = f.viewedState == "VIEWED"
                        navRow(
                            p, R.drawable.ic_file, f.path,
                            if (viewed) "标记未看" else "标记已看",
                            trailing = f.viewedState ?: "未看",
                        ) {
                        runBg(status, "处理中…", {
                            val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                            api.setPullFileViewed(id, f.path, !viewed)
                            if (viewed) "已标记未看" else "已标记已看"
                        }) { load() }
                        }
                    },
                ))
            }

            // 合并队列
            val queueRows = mutableListOf<View>()
            if (queue.isEmpty()) {
                queueRows.add(keyValueRow(p, "队列状态", "队列为空，或仓库未开启合并队列"))
            }
            for (e in queue) {
                queueRows.add(keyValueRow(
                    p,
                    listOfNotNull(
                        e.pullRequestNumber?.let { "#$it" },
                        e.pullRequestTitle,
                    ).joinToString(" · ").ifBlank { "队列条目" },
                    listOfNotNull(
                        e.position?.let { "位置 $it" },
                        e.state,
                    ).joinToString(" · "),
                ))
            }
            queueRows.add(navRow(
                p, R.drawable.ic_code, "加入合并队列", "加入 ${pr.baseRef} 合并队列",
            ) {
                confirm(
                    "加入合并队列",
                    "把 PR #${pr.number} 加入 ${pr.baseRef} 合并队列？",
                    "入队",
                ) {
                    runBg(status, "处理中…", {
                        val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                        api.enqueuePull(id)
                        "已加入合并队列"
                    }) { load() }
                }
            })
            queueRows.add(navRow(p, R.drawable.ic_code, "移出合并队列", "从合并队列中移除此 PR") {
                runBg(status, "处理中…", {
                    val id = api.pullNodeId(repo.owner, repo.name, pr.number)
                    api.dequeuePull(id)
                    "已移出合并队列"
                }) { load() }
            })
            inner.addView(groupedSection(
                p, "合并队列（${pr.baseRef}）", R.drawable.ic_code, queueRows,
            ))
            inner
        }
    }
    load()
    return scroll
}
