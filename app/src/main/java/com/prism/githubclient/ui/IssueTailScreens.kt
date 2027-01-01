package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Comment
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.Review
import com.prism.githubclient.api.ReviewComment
import com.prism.githubclient.api.addIssueCommentReaction
import com.prism.githubclient.api.addPullCommentReaction
import com.prism.githubclient.api.createPullReviewComment
import com.prism.githubclient.api.deleteIssueComment
import com.prism.githubclient.api.deleteIssueCommentReaction
import com.prism.githubclient.api.deleteIssueReaction
import com.prism.githubclient.api.deletePullComment
import com.prism.githubclient.api.deletePullCommentReaction
import com.prism.githubclient.api.dismissReview
import com.prism.githubclient.api.issueCommentReactions
import com.prism.githubclient.api.issueEvents
import com.prism.githubclient.api.issueReactionDetails
import com.prism.githubclient.api.issueTimeline
import com.prism.githubclient.api.pullCommentReactions
import com.prism.githubclient.api.replyPullReviewComment
import com.prism.githubclient.api.updateIssueComment
import com.prism.githubclient.api.updatePullComment
import com.prism.githubclient.core.UserSocialLogic

/**
 * Issue/PR 长尾 UI（v0.19.0）：评论改删、评论反应/撤销、行内评论新建/回复、
 * 驳回评审、时间线/事件。接入 Issue/PR 详情现有入口。
 * 改删只对自己的评论显示按钮；服务端仍是最终裁决（管理员删他人走网页）。
 */

/** 分组卡内边距行（正文/表单块）：与 navRow/keyValueRow 同缩进，分隔线对齐。 */
private fun MainActivity.issuePadRow(init: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        init()
    }

/** 评论头：作者彩色胶囊 + 时间/路径弱色文案。 */
private fun MainActivity.issueAuthorRow(author: String, meta: String, monoMeta: Boolean = false): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val (chipBg, chipFg) = p.chipColors(author.hashCode())
        addView(badge(p, "@$author", chipBg, chipFg))
        if (meta.isNotBlank()) {
            addView(textView(meta, 12.5f, p.textFaint, mono = monoMeta, maxLines = 1).apply {
                setPadding(dp(8), 0, 0, 0)
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            })
        }
    }

/** 通用编辑表单屏（评论/Gist 评论共用）：保存动作在后台执行。 */
internal fun MainActivity.editTextView(
    title: String,
    initial: String,
    hint: String,
    save: (String) -> String,
): View {
    val (scroll, col) = scrollColumn(p)
    val input = input(p, hint, initial, minLines = 5)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, title, "支持 Markdown，保存后返回上一页。"))
    col.addView(groupLabel(p, "内容", R.drawable.ic_text))
    col.addView(card(p).apply { addView(input) })
    col.addView(primaryButton("保存") {
        val body = input.text.toString().trim()
        if (body.isEmpty()) {
            status.text = "内容不能为空"
            return@primaryButton
        }
        runBg(status, "保存中…", { save(body) }) { onBackPressed() }
    })
    col.addView(status)
    return scroll
}

/** Issue/PR 普通评论卡：自己的可改删，反应入口对所有人开放。 */
internal fun MainActivity.issueCommentCard(
    repo: Repo,
    comment: Comment,
    meLogin: String?,
    status: TextView,
    reload: () -> Unit,
): View {
    val rows = mutableListOf<View>()
    rows.add(issuePadRow {
        addView(issueAuthorRow(comment.author, relativeTime(comment.createdAt)))
        if (!comment.body.isNullOrBlank()) {
            addView(spacer(6))
            addView(markdownView(comment.body, repo.mdCtx()))
        }
    })
    rows.add(navRow(p, R.drawable.ic_check, "反应", "查看、添加或撤销这条评论的反应") {
        push("评论反应") {
            commentReactionsView(repo, comment.id, isPullComment = false, meLogin)
        }
    })
    if (meLogin != null && comment.author.equals(meLogin, ignoreCase = true)) {
        rows.add(navRow(p, R.drawable.ic_text, "编辑评论", "修改这条评论的内容") {
            push("编辑评论") {
                editTextView("评论内容", comment.body ?: "", "写评论…") { body ->
                    api.updateIssueComment(repo.owner, repo.name, comment.id, body)
                    "已保存"
                }
            }
        })
        rows.add(navRow(
            p, R.drawable.ic_note, "删除评论", "删除后不可恢复", danger = true,
        ) {
            confirm("删除评论", "删除后不可恢复，确定删除这条评论？", "删除") {
                runBg(status, "删除中…", {
                    api.deleteIssueComment(repo.owner, repo.name, comment.id)
                    "已删除评论"
                }) { reload() }
            }
        })
    }
    return groupCard(p, rows)
}

/** PR 行内评审评论卡：回复对所有人，改删只限自己的。 */
internal fun MainActivity.pullReviewCommentCard(
    repo: Repo,
    prNumber: Long,
    comment: ReviewComment,
    meLogin: String?,
    status: TextView,
    reload: () -> Unit,
): View {
    val rows = mutableListOf<View>()
    rows.add(issuePadRow {
        addView(issueAuthorRow(
            comment.author,
            comment.path?.let { it + (comment.line?.let { l -> ":$l" } ?: "") } ?: "",
            monoMeta = true,
        ))
        if (!comment.body.isNullOrBlank()) {
            addView(spacer(6))
            addView(markdownView(comment.body, repo.mdCtx()))
        }
    })
    rows.add(navRow(p, R.drawable.ic_text, "回复", "回复这条行内评审评论") {
        push("回复行内评论") {
            editTextView("回复内容", "", "写回复…") { body ->
                api.replyPullReviewComment(repo.owner, repo.name, prNumber, comment.id, body)
                "已回复"
            }
        }
    })
    rows.add(navRow(p, R.drawable.ic_check, "反应", "查看、添加或撤销这条评论的反应") {
        push("评论反应") {
            commentReactionsView(repo, comment.id, isPullComment = true, meLogin)
        }
    })
    if (meLogin != null && comment.author.equals(meLogin, ignoreCase = true)) {
        rows.add(navRow(p, R.drawable.ic_text, "编辑评论", "修改这条行内评论的内容") {
            push("编辑行内评论") {
                editTextView("评论内容", comment.body ?: "", "写评论…") { body ->
                    api.updatePullComment(repo.owner, repo.name, comment.id, body)
                    "已保存"
                }
            }
        })
        rows.add(navRow(
            p, R.drawable.ic_note, "删除评论", "删除后不可恢复", danger = true,
        ) {
            confirm("删除评论", "删除后不可恢复，确定删除这条行内评论？", "删除") {
                runBg(status, "删除中…", {
                    api.deletePullComment(repo.owner, repo.name, comment.id)
                    "已删除评论"
                }) { reload() }
            }
        })
    }
    return groupCard(p, rows)
}

/** 评论反应页：计数 + 添加 + 撤销自己的。 */
fun MainActivity.commentReactionsView(
    repo: Repo,
    commentId: Long,
    isPullComment: Boolean,
    meLogin: String?,
): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, "评论反应",
        if (isPullComment) "行内评审评论的反应，撤销只能撤自己的。"
        else "Issue/PR 评论的反应，撤销只能撤自己的。",
    ))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val reactions = if (isPullComment) {
                api.pullCommentReactions(repo.owner, repo.name, commentId)
            } else {
                api.issueCommentReactions(repo.owner, repo.name, commentId)
            }
            val inner = LinearLayout(this@commentReactionsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(groupLabel(p, "添加反应", R.drawable.ic_check))
            val reactionCard = card(p)
            inner.addView(reactionCard)
            for (chunk in UserSocialLogic.REACTION_CONTENTS.chunked(4)) {
                val row = LinearLayout(this@commentReactionsView).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                for (content in chunk) {
                    val count = reactions.count { it.content == content }
                    val btn = ghostButton(if (count > 0) "$content $count" else content) {
                        runBg(status, "发送反应中…", {
                            if (isPullComment) {
                                api.addPullCommentReaction(repo.owner, repo.name, commentId, content)
                            } else {
                                api.addIssueCommentReaction(repo.owner, repo.name, commentId, content)
                            }
                            "已添加反应 $content"
                        }) { load() }
                    }
                    btn.layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    ).apply { rightMargin = dp(6); bottomMargin = dp(8) }
                    row.addView(btn)
                }
                reactionCard.addView(row)
            }
            val mine = reactions.filter {
                meLogin != null && it.user.equals(meLogin, ignoreCase = true)
            }
            if (mine.isEmpty()) {
                inner.addView(groupLabel(p, "我的反应", R.drawable.ic_check))
                inner.addView(emptyState(p, "暂无（撤销只能撤自己的）"))
            } else {
                inner.addView(groupedSection(
                    p, "我的反应（${mine.size}）", R.drawable.ic_check,
                    mine.map { r ->
                        navRow(
                            p, R.drawable.ic_check, r.content, "撤销此反应",
                            trailing = "撤销", danger = true,
                        ) {
                        confirm("撤销反应", "撤销你添加的「${r.content}」反应？", "撤销") {
                            runBg(status, "撤销中…", {
                                if (isPullComment) {
                                    api.deletePullCommentReaction(
                                        repo.owner, repo.name, commentId, r.id,
                                    )
                                } else {
                                    api.deleteIssueCommentReaction(
                                        repo.owner, repo.name, commentId, r.id,
                                    )
                                }
                                "已撤销反应"
                            }) { load() }
                        }
                        }
                    },
                ))
            }
            inner.addView(banner(p, "共 ${reactions.size} 个反应（只取前 100 条）。"))
            inner
        }
    }
    load()
    return scroll
}

/** Issue 本体反应撤销页（添加反应在详情页已有，此处只管撤销自己的）。 */
fun MainActivity.issueReactionUndoView(repo: Repo, number: Long, meLogin: String?): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, "撤销我的反应", "#$number · 只能撤销你自己添加的反应。",
    ))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val reactions = api.issueReactionDetails(repo.owner, repo.name, number)
            val mine = reactions.filter {
                meLogin != null && it.user.equals(meLogin, ignoreCase = true)
            }
            val inner = LinearLayout(this@issueReactionUndoView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (mine.isEmpty()) {
                inner.addView(emptyState(p, "你还没有给这个 Issue/PR 添加反应"))
            } else {
                inner.addView(groupedSection(
                    p, "我的反应（${mine.size}）", R.drawable.ic_check,
                    mine.map { r ->
                        navRow(
                            p, R.drawable.ic_check, r.content, "撤销此反应",
                            trailing = "撤销", danger = true,
                        ) {
                        confirm("撤销反应", "撤销你添加的「${r.content}」反应？", "撤销") {
                            runBg(status, "撤销中…", {
                                api.deleteIssueReaction(repo.owner, repo.name, number, r.id)
                                "已撤销反应"
                            }) { load() }
                        }
                        }
                    },
                ))
            }
            inner
        }
    }
    load()
    return scroll
}

/** 新建行内评审评论表单（commit_id 用 PR head sha）。 */
fun MainActivity.newInlineCommentView(repo: Repo, prNumber: Long, headSha: String): View {
    val (scroll, col) = scrollColumn(p)
    val pathInput = input(p, "文件路径，如 src/Main.kt", mono = true)
    val lineInput = input(p, "行号，如 42")
    var side = "RIGHT"
    val bodyInput = input(p, "评论内容", minLines = 4)
    val status = textView("", 14f, p.textDim)

    col.addView(pageHeader(
        p, "新建行内评论",
        "在 PR #$prNumber 的 head 提交（${headSha.take(7)}）上发表行内评论。",
    ))
    col.addView(groupLabel(p, "位置", R.drawable.ic_code))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "文件路径")); addView(pathInput)
        addView(fieldLabel(p, "行号")); addView(lineInput)
        addView(fieldLabel(p, "所在侧"))
        addView(segmentedControl(
            p, listOf("新版行（RIGHT）", "旧版行（LEFT）"), 0,
        ) { idx -> side = if (idx == 0) "RIGHT" else "LEFT" })
    })
    col.addView(groupLabel(p, "评论", R.drawable.ic_text))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "评论内容")); addView(bodyInput)
    })
    col.addView(primaryButton("发表行内评论") {
        val path = pathInput.text.toString().trim()
        val line = lineInput.text.toString().trim().toLongOrNull()
        val body = bodyInput.text.toString().trim()
        when {
            path.isEmpty() -> status.text = "文件路径不能为空"
            line == null || line <= 0 -> status.text = "行号须为正整数"
            body.isEmpty() -> status.text = "评论内容不能为空"
            else -> confirm(
                "发表行内评论",
                "在 $path:$line（$side）发表行内评论？",
                "发表",
            ) {
                runBg(status, "发表中…", {
                    api.createPullReviewComment(
                        repo.owner, repo.name, prNumber, body, headSha, path, line, side,
                    )
                    "已发表，返回上一页刷新可见"
                }) { onBackPressed() }
            }
        }
    })
    col.addView(status)
    return scroll
}

/** 驳回评审表单（理由必填，红色确认）。 */
fun MainActivity.dismissReviewView(repo: Repo, prNumber: Long, review: Review): View {
    val (scroll, col) = scrollColumn(p)
    val reasonInput = input(p, "驳回理由（必填，会记录在时间线）", minLines = 3)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "驳回评审", "PR #$prNumber · 驳回后其批准/请求修改状态将失效。"))
    col.addView(heroCard(p).apply {
        addView(issueAuthorRow(review.author, review.state))
        if (!review.body.isNullOrBlank()) {
            addView(spacer(8))
            addView(textView(review.body, 14f, p.textDim))
        }
    })
    col.addView(groupLabel(p, "驳回理由", R.drawable.ic_text))
    col.addView(card(p).apply {
        addView(fieldLabel(p, "驳回理由（会记录在时间线）"))
        addView(reasonInput)
    })
    col.addView(dangerButton(p, "驳回此评审") {
        val reason = reasonInput.text.toString().trim()
        if (reason.isEmpty()) {
            status.text = "驳回理由不能为空"
            return@dangerButton
        }
        confirm(
            "驳回评审",
            "驳回 @${review.author} 的评审？其批准/请求修改状态将失效，需仓库写权限。",
            "驳回",
        ) {
            runBg(status, "驳回中…", {
                api.dismissReview(repo.owner, repo.name, prNumber, review.id, reason)
                "已驳回，返回上一页刷新可见"
            }) { onBackPressed() }
        }
    })
    col.addView(status)
    return scroll
}

/** Issue 时间线 / 事件页（分段切换）。 */
fun MainActivity.issueTimelineView(repo: Repo, number: Long): View {
    val (scroll, col) = scrollColumn(p)
    var eventsOnly = false
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = if (eventsOnly) {
                api.issueEvents(repo.owner, repo.name, number)
            } else {
                api.issueTimeline(repo.owner, repo.name, number)
            }
            val inner = LinearLayout(this@issueTimelineView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, "暂无记录"))
            } else {
                inner.addView(groupedSection(
                    p,
                    if (eventsOnly) "事件（${items.size}）" else "时间线（${items.size}）",
                    R.drawable.ic_note,
                    items.map { item ->
                        issuePadRow {
                            addView(textView(
                                UserSocialLogic.timelineLabel(item.event, item.actor) +
                                    (item.labelName?.let { "：$it" } ?: ""),
                                15f, p.text,
                            ))
                            val meta = listOfNotNull(
                                item.createdAt?.let { relativeTime(it, withTime = true) }
                                    ?.takeIf { it.isNotBlank() },
                                item.commitId?.take(7),
                            ).joinToString("  ·  ")
                            if (meta.isNotBlank()) {
                                addView(textView(meta, 13f, p.textDim, mono = true))
                            }
                            if (item.event == "commented" && !item.body.isNullOrBlank()) {
                                addView(spacer(4))
                                addView(markdownView(item.body, repo.mdCtx()))
                            }
                        }
                    },
                ))
            }
            inner.addView(banner(p, "只取前 100 条。"))
            inner
        }
    }

    col.addView(pageHeader(p, "时间线 / 事件", "#$number · ${repo.fullName}"))
    col.addView(segmentedControl(
        p, listOf("时间线（含评论）", "事件"), 0,
    ) { idx ->
        eventsOnly = idx == 1
        load()
    })
    col.addView(holder)
    load()
    return scroll
}
