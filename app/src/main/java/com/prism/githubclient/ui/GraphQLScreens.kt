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
import com.prism.githubclient.R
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


/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.gqlFieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

/** 分组卡内的信息行：标题 + 副标题（不可点，与 navRow 同缩进）。 */
private fun MainActivity.gqlInfoRow(
    title: String, subtitle: String? = null, monoSubtitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    minimumHeight = dp(Palette.ROW_MIN_H)
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H
    addView(textView(title, Palette.T_BODY, p.text, maxLines = 2))
    if (!subtitle.isNullOrBlank()) {
        addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, mono = monoSubtitle))
    }
}

/** 分组卡内的任意内容行（Markdown / 分段控件等），统一内边距。 */
private fun MainActivity.gqlPadRow(content: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(content)
    }

private fun MainActivity.gqlStatusRow(status: android.widget.TextView): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(6), dp(2), dp(6), dp(10))
        addView(status)
    }

/** 贡献日历卡（资料页/我的页共用）：独立 SWR，失败静默不阻断页面。 */
fun MainActivity.contributionCard(login: String): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    async(holder) {
        val cal = runCatching { api.contributionCalendar(login) }.getOrNull()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (cal != null && cal.weeks.isNotEmpty()) {
            inner.addView(groupLabel(p, "贡献日历", R.drawable.ic_health))
            inner.addView(heroCard(p).apply {
                addView(textView("过去一年共 ${cal.total} 次贡献", Palette.T_HEADLINE, p.text, bold = true))
                addView(spacer(8))
                val heat = ContributionHeatmapView(this@contributionCard, cal, p)
                val hScroll = HorizontalScrollView(this@contributionCard).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(heat)
                }
                addView(hScroll)
                hScroll.post { hScroll.scrollTo(heat.measuredWidth, 0) }
                addView(spacer(6))
                addView(textView("少 → 多 · 颜色越深贡献越多", Palette.T_BADGE, p.textFaint))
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
            inner.addView(groupLabel(p, "置顶仓库", R.drawable.ic_repo))
            repos.forEach { inner.addView(repoCard(it)) }
            inner.addView(textView(
                "置顶增删无公开接口，请到 github.com 个人主页编辑",
                Palette.T_CAPTION, p.textFaint,
            ).apply { setPadding(dp(6), dp(2), dp(6), dp(10)) })
        }
        inner
    }
    return holder
}

// ---- Discussions ----

fun MainActivity.discussionsView(repo: com.prism.githubclient.api.Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Discussions", repo.fullName))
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
        } else {
            inner.addView(groupedSection(
                p, "讨论 ${items.size}", R.drawable.ic_issue,
                items.map { d ->
                    navRow(
                        p, R.drawable.ic_issue, "#${d.number}  ${d.title}",
                        listOfNotNull(
                            d.category.takeIf { it.isNotBlank() },
                            "@${d.author}",
                            "评论 ${d.comments}",
                            "赞 ${d.upvotes}",
                            if (d.closed) "已关闭" else null,
                            if (d.answerChosen) "已采纳" else null,
                            relativeTime(d.createdAt).takeIf { it.isNotBlank() },
                        ).joinToString("  ·  "),
                    ) {
                        push("#${d.number}") { discussionDetailView(repo, d.number) }
                    }
                },
            ))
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
            inner.addView(pageHeader(p, d.title, listOfNotNull(
                d.category.takeIf { it.isNotBlank() }, "@${d.author}",
                if (d.closed) "已关闭" else "开放中",
                "赞 ${d.upvotes}",
                relativeTime(d.createdAt, withTime = true).takeIf { it.isNotBlank() },
            ).joinToString("  ·  ")))
            if (!d.body.isNullOrBlank()) {
                inner.addView(heroCard(p).apply {
                    addView(markdownView(d.body, repo.mdCtx()))
                })
            }
            val status = textView("", 14f, p.textDim)
            inner.addView(groupedSection(p, "操作", R.drawable.ic_check, listOf(
                navRow(
                    p, R.drawable.ic_check,
                    if (d.viewerHasUpvoted) "取消点赞" else "点赞",
                    "当前赞 ${d.upvotes}",
                ) {
                    runBg(status, "处理中…", {
                        api.setUpvote(d.id, !d.viewerHasUpvoted); "已更新"
                    }) { load() }
                },
                navRow(
                    p, R.drawable.ic_issue,
                    if (d.closed) "重新打开" else "关闭此 Discussion",
                    if (d.closed) "当前已关闭" else "当前开放中",
                ) {
                    runBg(status, "处理中…", {
                        api.setDiscussionClosed(d.id, !d.closed); "已更新"
                    }) { load() }
                },
            )))
            inner.addView(gqlStatusRow(status))
            if (comments.isEmpty()) {
                inner.addView(groupLabel(p, "评论 0", R.drawable.ic_note))
                inner.addView(emptyState(p, "暂无评论"))
            } else {
                val commentRows = mutableListOf<View>()
                for (c in comments) {
                    commentRows.add(gqlInfoRow(
                        "@${c.author}" + (if (c.isAnswer) "  ·  已采纳答案" else ""),
                        "${relativeTime(c.createdAt)}  ·  赞 ${c.upvotes}",
                    ))
                    if (!c.body.isNullOrBlank()) {
                        commentRows.add(gqlPadRow(markdownView(c.body, repo.mdCtx())))
                    }
                    commentRows.add(navRow(
                        p, R.drawable.ic_check,
                        if (c.isAnswer) "取消采纳" else "采纳为答案",
                    ) {
                        runBg(status, "处理中…", {
                            api.setDiscussionAnswer(c.id, !c.isAnswer); "已更新"
                        }) { load() }
                    })
                }
                inner.addView(groupedSection(
                    p, "评论 ${comments.size}", R.drawable.ic_note, commentRows,
                ))
            }
            val input = input(p, "写评论…", minLines = 2)
            inner.addView(groupedSection(p, "发表评论", R.drawable.ic_note, listOf(
                gqlFieldRow("评论", input),
            )))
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
    col.addView(pageHeader(p, "新建 Discussion", repo.fullName))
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
        val shownCats = categories.take(4)
        inner.addView(groupedSection(p, "分类", R.drawable.ic_tag, listOf(
            gqlPadRow(segmentedControl(p, shownCats.map { it.name }, 0) { idx ->
                val cat = shownCats[idx]
                selected = cat
                catStatus.text = "分类：${cat.name}" +
                    if (cat.isAnswerable) "（问答型，可采纳答案）" else ""
            }),
        )))
        inner.addView(gqlStatusRow(catStatus))
        val titleInput = input(p, "标题")
        val bodyInput = input(p, "正文（Markdown）", minLines = 5)
        val status = textView("", 14f, p.textDim)
        inner.addView(groupedSection(p, "内容", R.drawable.ic_note, listOf(
            gqlFieldRow("标题", titleInput),
            gqlFieldRow("正文", bodyInput),
        )))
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
        inner.addView(gqlStatusRow(status))
        inner
    }
    return scroll
}

// ---- ProjectsV2 ----

private fun MainActivity.projectRow(pj: com.prism.githubclient.api.ProjectInfo): View =
    navRow(
        p, R.drawable.ic_book, pj.title,
        listOfNotNull(
            "#${pj.number}",
            "${pj.itemCount} 项",
            if (pj.closed) "已关闭" else null,
            pj.description?.takeIf { it.isNotBlank() },
            relativeTime(pj.updatedAt).takeIf { it.isNotBlank() },
        ).joinToString("  ·  "),
    ) { push(pj.title) { projectBoardView(pj.id) } }

fun MainActivity.myProjectsView(): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "我的 Projects", "Projects V2 看板"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.myProjects()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            inner.addView(emptyState(p, "暂无 Projects"))
        } else {
            inner.addView(groupedSection(
                p, "Projects ${items.size}", R.drawable.ic_book,
                items.map { projectRow(it) },
            ))
        }
        inner
    }
    return scroll
}

fun MainActivity.repoProjectsView(repo: com.prism.githubclient.api.Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "Projects", repo.fullName))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.repoProjects(repo.owner, repo.name)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            inner.addView(emptyState(p, "此仓库暂无 Projects"))
        } else {
            inner.addView(groupedSection(
                p, "Projects ${items.size}", R.drawable.ic_book,
                items.map { projectRow(it) },
            ))
        }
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
            inner.addView(pageHeader(p, "项目看板", "按状态分组，点分段移动条目"))
            for ((groupName, groupItems) in
                com.prism.githubclient.api.ProjectParse.groupByStatus(board)) {
                val rows = mutableListOf<View>()
                if (groupItems.isEmpty()) {
                    rows.add(gqlInfoRow("空"))
                }
                for (item in groupItems) {
                    rows.add(gqlInfoRow(item.title, item.status))
                    if (board.statusFieldId != null && board.statusOptions.isNotEmpty()) {
                        val shownOpts = board.statusOptions.take(4)
                        rows.add(gqlPadRow(segmentedControl(
                            p, shownOpts.map { it.name },
                            shownOpts.indexOfFirst { it.name == item.status },
                        ) { idx ->
                            val opt = shownOpts[idx]
                            if (opt.name != item.status) {
                                runBg(status, "移动中…", {
                                    api.updateProjectItemStatus(
                                        projectId, item.id,
                                        board.statusFieldId, opt.id,
                                    )
                                    "已移动到 ${opt.name}"
                                }) { load() }
                            }
                        }))
                    }
                }
                inner.addView(groupedSection(
                    p, "$groupName（${groupItems.size}）", R.drawable.ic_book, rows,
                ))
            }
            inner.addView(gqlStatusRow(status))
            val titleInput = input(p, "标题")
            val bodyInput = input(p, "正文（可选）", minLines = 3)
            inner.addView(groupedSection(p, "添加草稿条目", R.drawable.ic_note, listOf(
                gqlFieldRow("标题", titleInput),
                gqlFieldRow("正文", bodyInput),
            )))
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
    col.addView(pageHeader(p, "Blame", path))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val ranges = api.blame(repo.owner, repo.name, repo.defaultBranch, path)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (ranges.isEmpty()) {
            inner.addView(emptyState(p, "无 Blame 数据"))
        } else {
            inner.addView(groupedSection(
                p, "提交区间 ${ranges.size}", R.drawable.ic_code,
                ranges.map { r ->
                    gqlInfoRow(
                        "${com.prism.githubclient.api.BlameParse.lineLabel(r)}  ${r.headline}",
                        listOfNotNull(
                            "@${r.author}".takeIf { r.author.isNotBlank() },
                            r.oid.take(7).takeIf { it.isNotBlank() },
                            relativeTime(r.committedAt).takeIf { it.isNotBlank() },
                        ).joinToString("  ·  "),
                        monoSubtitle = true,
                    )
                },
            ))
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
                val rows = mutableListOf<View>()
                hier.parent?.let { parent ->
                    rows.add(gqlInfoRow(
                        "父 Issue：#${parent.number} ${parent.title}",
                        parent.state,
                    ))
                }
                if (hier.subIssues.isEmpty()) {
                    rows.add(gqlInfoRow("暂无子 Issue"))
                }
                for (sub in hier.subIssues) {
                    rows.add(gqlInfoRow("#${sub.number} ${sub.title}", sub.state))
                    rows.add(navRow(
                        p, R.drawable.ic_issue, "移除子 Issue #${sub.number}",
                        danger = true,
                    ) {
                        runBg(status, "处理中…", {
                            api.setSubIssue(hier.issueId, sub.id, add = false)
                            "已移除"
                        }) { load() }
                    })
                }
                inner.addView(groupedSection(p, "层级", R.drawable.ic_issue, rows))
                val numInput = input(p, "子 Issue 编号，如 12")
                inner.addView(groupedSection(p, "添加子 Issue", R.drawable.ic_issue, listOf(
                    gqlFieldRow("子 Issue 编号", numInput),
                )))
                inner.addView(outlineButton(p, "添加子 Issue") {
                    val n = numInput.text.toString().trim().toLongOrNull()
                    if (n == null || n <= 0) {
                        status.text = "请输入有效的 Issue 编号"
                        return@outlineButton
                    }
                    runBg(status, "处理中…", {
                        val subId = api.issueNodeId(repo.owner, repo.name, n)
                        api.setSubIssue(hier.issueId, subId, add = true)
                        "已添加子 Issue #$n"
                    }) { load() }
                })
                inner.addView(gqlStatusRow(status))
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
            val emojiInput = input(p, "表情符号代码，如 :rocket:", status?.emoji ?: "")
            val msgInput = input(p, "状态文案", status?.message ?: "")
            val (busyRow, busySwitch) = switchRow(
                p, "忙碌中", "标记为有限可用", status?.busy ?: false)
            val opStatus = textView("", 14f, p.textDim)
            inner.addView(groupedSection(p, "我的状态", R.drawable.ic_person, listOf(
                gqlInfoRow(
                    "当前状态",
                    com.prism.githubclient.api.UserStatusParse.label(status),
                ),
                gqlFieldRow("表情", emojiInput),
                gqlFieldRow("文案", msgInput),
                busyRow,
            )))
            inner.addView(primaryButton("保存状态") {
                runBg(opStatus, "保存中…", {
                    api.changeMyStatus(
                        emojiInput.text.toString().trim(),
                        msgInput.text.toString().trim(),
                        busySwitch.isChecked,
                    )
                    "已保存"
                }) { load() }
            })
            inner.addView(outlineButton(p, "清除状态") {
                runBg(opStatus, "清除中…", {
                    api.clearMyStatus(); "已清除"
                }) { load() }
            })
            inner.addView(gqlStatusRow(opStatus))
            inner
        }
    }
    load()
    return holder
}
