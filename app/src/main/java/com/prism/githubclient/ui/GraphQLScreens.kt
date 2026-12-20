package com.prism.githubclient.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.ContributionCalendar
import com.prism.githubclient.api.ContributionParse
import com.prism.githubclient.api.contributionCalendar
import com.prism.githubclient.api.pinnedRepos
import com.prism.githubclient.api.discussions
import com.prism.githubclient.api.discussionDetail
import com.prism.githubclient.api.discussionCategories
import com.prism.githubclient.api.createDiscussion
import com.prism.githubclient.api.addDiscussionComment
import com.prism.githubclient.api.setDiscussionClosed
import com.prism.githubclient.api.setUpvote
import com.prism.githubclient.api.setDiscussionAnswer
import com.prism.githubclient.api.myProjects
import com.prism.githubclient.api.repoProjects
import com.prism.githubclient.api.projectBoard
import com.prism.githubclient.api.updateProjectItemStatus
import com.prism.githubclient.api.addProjectDraft
import com.prism.githubclient.api.blame
import com.prism.githubclient.api.issueHierarchy
import com.prism.githubclient.api.issueNodeId
import com.prism.githubclient.api.setSubIssue
import com.prism.githubclient.api.myStatus
import com.prism.githubclient.api.changeMyStatus
import com.prism.githubclient.api.clearMyStatus

/**
 * GraphQL 面 UI：贡献日历热力图 / 置顶 / Discussions / ProjectsV2 / Blame。
 * 沿用 Codex 配色 + Claude 布局令牌，时间走统一规则，数据走 SWR 缓存。
 */

/** 贡献热力图：周为列、星期为行，原生 Canvas 绘制，可横向滚动。 */
class ContributionHeatmapView(
    context: Context,
    private val calendar: ContributionCalendar,
    private val palette: Palette,
) : View(context) {
    private val cell = context.dp(11)
    private val gap = context.dp(3)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun levelColor(level: Int): Int = when {
        level == 0 -> palette.surfaceMuted
        palette.dark -> when (level) {
            1 -> Color.rgb(14, 68, 41); 2 -> Color.rgb(0, 109, 50)
            3 -> Color.rgb(38, 166, 65); else -> Color.rgb(57, 211, 83)
        }
        else -> when (level) {
            1 -> Color.rgb(155, 233, 168); 2 -> Color.rgb(64, 196, 99)
            3 -> Color.rgb(48, 161, 78); else -> Color.rgb(33, 110, 57)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = calendar.weeks.size * (cell + gap)
        val h = 7 * (cell + gap)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val rect = RectF()
        calendar.weeks.forEachIndexed { wi, week ->
            week.forEachIndexed { di, day ->
                val x = wi * (cell + gap)
                val y = di * (cell + gap)
                rect.set(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat())
                paint.color = levelColor(ContributionParse.level(day.count))
                canvas.drawRoundRect(rect, context.dp(2).toFloat(), context.dp(2).toFloat(), paint)
            }
        }
    }
}

/** 贡献日历卡（资料页/我的页共用）：独立 SWR，失败静默不阻断页面。 */
fun MainActivity.contributionCard(login: String): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    async(holder) {
        val cal = runCatching { api.contributionCalendar(login) }.getOrNull()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (cal != null && cal.weeks.isNotEmpty()) {
            inner.addView(card(p).apply {
                addView(textView("贡献日历", 16f, p.text, bold = true))
                addView(textView("过去一年共 ${cal.total} 次贡献", 13f, p.textDim))
                addView(spacer(8))
                val heat = ContributionHeatmapView(this@contributionCard, cal, p)
                val hScroll = HorizontalScrollView(this@contributionCard).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(heat)
                }
                addView(hScroll)
                hScroll.post { hScroll.scrollTo(heat.measuredWidth, 0) }
                addView(spacer(6))
                addView(textView("少 → 多 · 颜色越深贡献越多", 11.5f, p.textFaint))
            })
        }
        inner
    }
    return holder
}

/** 置顶仓库卡（只读）：无置顶时不显示；写入无公开接口，页脚如实标注。 */
fun MainActivity.pinnedCard(login: String): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    async(holder) {
        val repos = runCatching { api.pinnedRepos(login) }.getOrDefault(emptyList())
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isNotEmpty()) {
            inner.addView(groupLabel(p, "置顶仓库"))
            repos.forEach { inner.addView(repoCard(it)) }
            inner.addView(textView(
                "置顶增删无公开接口，请到 github.com 个人主页编辑",
                11.5f, p.textFaint,
            ))
        }
        inner
    }
    return holder
}

// ---- Discussions ----

fun MainActivity.discussionsView(repo: com.prism.githubclient.api.Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(primaryButton("新建 Discussion") {
        push("新建 Discussion") { newDiscussionView(repo) }
    })
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.discussions(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            inner.addView(emptyState(p, "暂无 Discussion（仓库未开启时同样为空）"))
        }
        for (d in items) {
            inner.addView(card(p).apply {
                addView(textView("#${d.number}  ${d.title}", 15f, p.text, bold = true))
                addView(textView(
                    listOfNotNull(
                        d.category.takeIf { it.isNotBlank() },
                        "@${d.author}",
                        "评论 ${d.comments}",
                        "赞 ${d.upvotes}",
                        if (d.closed) "已关闭" else null,
                        if (d.answerChosen) "已采纳" else null,
                        relativeTime(d.createdAt).takeIf { it.isNotBlank() },
                    ).joinToString("  ·  "),
                    13f, p.textDim,
                ))
                setOnClickListener {
                    push("#${d.number}") { discussionDetailView(repo, d.number) }
                }
            })
        }
        inner
    }
    return scroll
}

fun MainActivity.discussionDetailView(
    repo: com.prism.githubclient.api.Repo, number: Long,
): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val (d, comments) = api.discussionDetail(repo.owner, repo.name, number)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(textView(d.title, 20f, p.text, bold = true))
            inner.addView(textView(
                listOfNotNull(
                    d.category.takeIf { it.isNotBlank() }, "@${d.author}",
                    if (d.closed) "已关闭" else "开放中",
                    "赞 ${d.upvotes}",
                    relativeTime(d.createdAt, withTime = true).takeIf { it.isNotBlank() },
                ).joinToString("  ·  "),
                13f, p.textDim,
            ))
            if (!d.body.isNullOrBlank()) {
                inner.addView(spacer(8))
                inner.addView(markdownView(d.body, repo.mdCtx()))
            }
            val status = textView("", 14f, p.textDim)
            inner.addView(spacer(8))
            inner.addView(ghostButton(if (d.viewerHasUpvoted) "取消点赞" else "点赞") {
                runBg(status, "处理中…", {
                    api.setUpvote(d.id, !d.viewerHasUpvoted); "已更新"
                }) { load() }
            })
            inner.addView(ghostButton(if (d.closed) "重新打开" else "关闭此 Discussion") {
                runBg(status, "处理中…", {
                    api.setDiscussionClosed(d.id, !d.closed); "已更新"
                }) { load() }
            })
            inner.addView(status)
            inner.addView(groupLabel(p, "评论 ${comments.size}"))
            for (c in comments) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "@${c.author}  ·  ${relativeTime(c.createdAt)}" +
                            (if (c.isAnswer) "  ·  已采纳答案" else "") +
                            "  ·  赞 ${c.upvotes}",
                        14f, p.text, bold = true,
                    ))
                    if (!c.body.isNullOrBlank()) addView(markdownView(c.body, repo.mdCtx()))
                    addView(ghostButton(if (c.isAnswer) "取消采纳" else "采纳为答案") {
                        runBg(status, "处理中…", {
                            api.setDiscussionAnswer(c.id, !c.isAnswer); "已更新"
                        }) { load() }
                    })
                })
            }
            val input = input(p, "写评论…", minLines = 2)
            inner.addView(spacer(8))
            inner.addView(input)
            inner.addView(spacer(8))
            inner.addView(primaryButton("发表评论") {
                val body = input.text.toString().trim()
                if (body.isEmpty()) return@primaryButton
                runBg(status, "发表中…", {
                    api.addDiscussionComment(d.id, body); "已发表"
                }) { load() }
            })
            inner
        }
    }
    load()
    return scroll
}

fun MainActivity.newDiscussionView(repo: com.prism.githubclient.api.Repo): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val (repoId, categories) = api.discussionCategories(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (categories.isEmpty()) {
            inner.addView(emptyState(p, "此仓库未开启 Discussions 或无分类"))
            return@async inner
        }
        var selected = categories[0]
        val catStatus = textView("分类：${selected.name}", 14f, p.textDim)
        inner.addView(fieldLabel(p, "分类"))
        val chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        categories.take(4).forEach { cat ->
            chips.addView(ghostButton(cat.name) {
                selected = cat
                catStatus.text = "分类：${cat.name}" +
                    if (cat.isAnswerable) "（问答型，可采纳答案）" else ""
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                ).apply { rightMargin = dp(6) }
            })
        }
        inner.addView(chips)
        inner.addView(catStatus)
        val titleInput = input(p, "标题")
        val bodyInput = input(p, "正文（Markdown）", minLines = 5)
        val status = textView("", 14f, p.textDim)
        inner.addView(fieldLabel(p, "标题")); inner.addView(titleInput)
        inner.addView(fieldLabel(p, "正文")); inner.addView(bodyInput)
        inner.addView(spacer(12))
        inner.addView(primaryButton("创建") {
            val title = titleInput.text.toString().trim()
            val body = bodyInput.text.toString().trim()
            if (title.isEmpty() || body.isEmpty()) {
                status.text = "标题与正文不能为空"
                return@primaryButton
            }
            runBg(status, "创建中…", {
                val n = api.createDiscussion(repoId, selected.id, title, body)
                "已创建 #$n，返回列表刷新可见"
            })
        })
        inner.addView(status)
        inner
    }
    return scroll
}

// ---- ProjectsV2 ----

private fun MainActivity.projectCard(pj: com.prism.githubclient.api.ProjectInfo): View =
    card(p).apply {
        addView(textView(pj.title, 15f, p.text, bold = true))
        addView(textView(
            listOfNotNull(
                "#${pj.number}",
                "${pj.itemCount} 项",
                if (pj.closed) "已关闭" else null,
                pj.description?.takeIf { it.isNotBlank() },
                relativeTime(pj.updatedAt).takeIf { it.isNotBlank() },
            ).joinToString("  ·  "),
            13f, p.textDim,
        ))
        setOnClickListener { push(pj.title) { projectBoardView(pj.id) } }
    }

fun MainActivity.myProjectsView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.myProjects()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(emptyState(p, "暂无 Projects"))
        items.forEach { inner.addView(projectCard(it)) }
        inner
    }
    return scroll
}

fun MainActivity.repoProjectsView(repo: com.prism.githubclient.api.Repo): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.repoProjects(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(emptyState(p, "此仓库暂无 Projects"))
        items.forEach { inner.addView(projectCard(it)) }
        inner
    }
    return scroll
}

fun MainActivity.projectBoardView(projectId: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val board = api.projectBoard(projectId)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (board == null) {
                inner.addView(emptyState(p, "看板不存在或无权限"))
                return@async inner
            }
            val status = textView("", 14f, p.textDim)
            for ((groupName, groupItems) in
                com.prism.githubclient.api.ProjectParse.groupByStatus(board)) {
                inner.addView(groupLabel(p, "$groupName（${groupItems.size}）"))
                if (groupItems.isEmpty()) {
                    inner.addView(textView("空", 13f, p.textFaint))
                }
                for (item in groupItems) {
                    inner.addView(card(p).apply {
                        addView(textView(item.title, 15f, p.text))
                        if (board.statusFieldId != null && board.statusOptions.isNotEmpty()) {
                            addView(spacer(6))
                            val chips = LinearLayout(this@projectBoardView).apply {
                                orientation = LinearLayout.HORIZONTAL
                            }
                            board.statusOptions.take(4).forEach { opt ->
                                chips.addView(ghostButton(
                                    if (opt.name == item.status) "✓ ${opt.name}" else opt.name,
                                ) {
                                    if (opt.name != item.status) {
                                        runBg(status, "移动中…", {
                                            api.updateProjectItemStatus(
                                                projectId, item.id,
                                                board.statusFieldId, opt.id,
                                            )
                                            "已移动到 ${opt.name}"
                                        }) { load() }
                                    }
                                }.apply {
                                    layoutParams = LinearLayout.LayoutParams(
                                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                                    ).apply { rightMargin = dp(6) }
                                })
                            }
                            addView(chips)
                        }
                    })
                }
            }
            inner.addView(status)
            inner.addView(groupLabel(p, "添加草稿条目"))
            val titleInput = input(p, "标题")
            val bodyInput = input(p, "正文（可选）", minLines = 3)
            inner.addView(titleInput)
            inner.addView(spacer(6))
            inner.addView(bodyInput)
            inner.addView(spacer(8))
            inner.addView(primaryButton("添加草稿") {
                val title = titleInput.text.toString().trim()
                if (title.isEmpty()) {
                    status.text = "标题不能为空"
                    return@primaryButton
                }
                runBg(status, "添加中…", {
                    api.addProjectDraft(
                        projectId, title, bodyInput.text.toString().trim())
                    "已添加"
                }) { load() }
            })
            inner
        }
    }
    load()
    return scroll
}

// ---- Blame ----

fun MainActivity.blameView(repo: com.prism.githubclient.api.Repo, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(path, 14f, p.textDim, mono = true))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val ranges = api.blame(repo.owner, repo.name, repo.defaultBranch, path)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (ranges.isEmpty()) inner.addView(emptyState(p, "无 Blame 数据"))
        for (r in ranges) {
            inner.addView(card(p).apply {
                addView(textView(
                    "${com.prism.githubclient.api.BlameParse.lineLabel(r)}  ${r.headline}",
                    14f, p.text, bold = true,
                ))
                addView(textView(
                    listOfNotNull(
                        "@${r.author}".takeIf { r.author.isNotBlank() },
                        r.oid.take(7).takeIf { it.isNotBlank() },
                        relativeTime(r.committedAt).takeIf { it.isNotBlank() },
                    ).joinToString("  ·  "),
                    12.5f, p.textDim, mono = true,
                ))
            })
        }
        inner
    }
    return scroll
}

// ---- Issue 层级 ----

/** Issue 父/子层级卡：独立 SWR，失败静默（旧仓/无权限不阻断详情页）。 */
fun MainActivity.issueHierarchyCard(
    repo: com.prism.githubclient.api.Repo, number: Long,
): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val hier = runCatching {
                api.issueHierarchy(repo.owner, repo.name, number)
            }.getOrNull()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (hier != null) {
                val status = textView("", 14f, p.textDim)
                inner.addView(sectionTitle(p, "层级"))
                hier.parent?.let { parent ->
                    inner.addView(textView(
                        "父 Issue：#${parent.number} ${parent.title}（${parent.state}）",
                        14f, p.textDim,
                    ))
                }
                if (hier.subIssues.isEmpty()) {
                    inner.addView(textView("暂无子 Issue", 14f, p.textDim))
                }
                for (sub in hier.subIssues) {
                    inner.addView(card(p).apply {
                        addView(textView(
                            "#${sub.number} ${sub.title}（${sub.state}）",
                            14f, p.text,
                        ))
                        addView(ghostButton("移除子 Issue") {
                            runBg(status, "处理中…", {
                                api.setSubIssue(hier.issueId, sub.id, add = false)
                                "已移除"
                            }) { load() }
                        })
                    })
                }
                val numInput = input(p, "子 Issue 编号，如 12")
                inner.addView(spacer(6))
                inner.addView(numInput)
                inner.addView(spacer(6))
                inner.addView(ghostButton("添加子 Issue") {
                    val n = numInput.text.toString().trim().toLongOrNull()
                    if (n == null || n <= 0) {
                        status.text = "请输入有效的 Issue 编号"
                        return@ghostButton
                    }
                    runBg(status, "处理中…", {
                        val subId = api.issueNodeId(repo.owner, repo.name, n)
                        api.setSubIssue(hier.issueId, subId, add = true)
                        "已添加子 Issue #$n"
                    }) { load() }
                })
                inner.addView(status)
            }
            inner
        }
    }
    load()
    return holder
}

// ---- 用户状态 ----

/** 我的状态卡：展示/设置/清除（changeUserStatus）。 */
fun MainActivity.myStatusCard(): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val status = runCatching { api.myStatus() }.getOrNull()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView("我的状态", 16f, p.text, bold = true))
                addView(textView(
                    com.prism.githubclient.api.UserStatusParse.label(status),
                    14f, p.textDim,
                ))
                val emojiInput = input(p, "表情符号代码，如 :rocket:", status?.emoji ?: "")
                val msgInput = input(p, "状态文案", status?.message ?: "")
                val (busyRow, busySwitch) = switchRow(
                    p, "忙碌中", "标记为有限可用", status?.busy ?: false)
                val opStatus = textView("", 14f, p.textDim)
                addView(fieldLabel(p, "表情")); addView(emojiInput)
                addView(fieldLabel(p, "文案")); addView(msgInput)
                addView(busyRow)
                addView(primaryButton("保存状态") {
                    runBg(opStatus, "保存中…", {
                        api.changeMyStatus(
                            emojiInput.text.toString().trim(),
                            msgInput.text.toString().trim(),
                            busySwitch.isChecked,
                        )
                        "已保存"
                    }) { load() }
                })
                addView(ghostButton("清除状态") {
                    runBg(opStatus, "清除中…", {
                        api.clearMyStatus(); "已清除"
                    }) { load() }
                })
                addView(opStatus)
            })
            inner
        }
    }
    load()
    return holder
}
