package com.prism.githubclient.ui

import android.app.AlertDialog
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.BranchInfo
import com.prism.githubclient.api.CommitDetail
import com.prism.githubclient.api.CommitFile
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.addCommitComment
import com.prism.githubclient.api.deleteCommitComment
import com.prism.githubclient.api.updateCommitComment
import com.prism.githubclient.api.automatedSecurityFixes
import com.prism.githubclient.api.branches
import com.prism.githubclient.api.codeScanningAlerts
import com.prism.githubclient.api.commit
import com.prism.githubclient.api.commitComments
import com.prism.githubclient.api.commits
import com.prism.githubclient.api.communityProfile
import com.prism.githubclient.api.compare
import com.prism.githubclient.api.contributors
import com.prism.githubclient.api.createBranch
import com.prism.githubclient.api.deleteBranch
import com.prism.githubclient.api.deleteRuleset
import com.prism.githubclient.api.dependabotAlerts
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.api.forks
import com.prism.githubclient.api.interactionLimit
import com.prism.githubclient.api.languages
import com.prism.githubclient.api.licenseInfo
import com.prism.githubclient.api.removeInteractionLimit
import com.prism.githubclient.api.renameBranch
import com.prism.githubclient.api.ruleset
import com.prism.githubclient.api.rulesets
import com.prism.githubclient.api.searchCodeInRepo
import com.prism.githubclient.api.secretScanningAlerts
import com.prism.githubclient.api.setAutomatedSecurityFixes
import com.prism.githubclient.api.setInteractionLimit
import com.prism.githubclient.api.setVulnerabilityAlerts
import com.prism.githubclient.api.stargazers
import com.prism.githubclient.api.vulnerabilityAlertsEnabled
import com.prism.githubclient.api.watchers
import com.prism.githubclient.core.Json

/**
 * 仓库浏览加深屏（第三批）：分支、提交、比较、贡献者/社交、洞察、安全。
 *
 * 取舍说明：MainActivity.fileTreeView / fileView 写死 defaultBranch 且不改
 * 现有文件，故本屏自写只读版 branchFileTreeView / branchFileView，
 * 复用 api.contents / api.fileText 传 ref；上传/新建/编辑仍走默认分支
 * 的既有文件页，非默认分支只读浏览。
 */

// ---- 通用小件 ----

private fun shortSha(sha: String): String = sha.take(7)

private fun fmtBrowseDate(iso: String?): String =
    if (iso.isNullOrBlank()) "未知" else relativeTime(iso, withTime = true)

private fun fmtBrowseSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> "%.1f MB".format(bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> "%.1f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

/** 标签 + 循环选择按钮，返回视图与当前值读取器。options 为 值 to 显示名。 */
private fun MainActivity.cyclePicker(
    label: String, options: List<Pair<String, String>>, initialIndex: Int = 0,
): Pair<View, () -> String> {
    var idx = if (options.isEmpty()) 0 else initialIndex.coerceIn(0, options.lastIndex)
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

/** 横排分段按钮，选中项高亮，点击回调下标。 */
private fun MainActivity.segmentRow(
    labels: List<String>, initial: Int, onPick: (Int) -> Unit,
): View {
    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    val buttons = mutableListOf<Button>()
    fun refresh(selected: Int) {
        buttons.forEachIndexed { i, b ->
            b.setTextColor(if (i == selected) p.onAccent else p.textDim)
            b.background = rounded(if (i == selected) p.accent else p.surface, Palette.R_PILL, if (i == selected) null else p.border)
        }
    }
    labels.forEachIndexed { i, label ->
        val b = Button(this).apply {
            text = label
            textSize = 14f * ThemeRuntime.settings.textScale
            setPadding(dp(6), dp(8), dp(6), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            ).apply { rightMargin = if (i < labels.lastIndex) dp(6) else 0 }
            setOnClickListener { refresh(i); onPick(i) }
        }
        buttons.add(b)
        row.addView(b)
    }
    refresh(initial)
    return row
}

private fun MainActivity.commitCard(repo: Repo, c: CommitDetail): View = card(p).apply {
    addView(textView(c.message.lineSequence().firstOrNull() ?: "", 15f, p.text, bold = true))
    addView(textView(
        "${shortSha(c.sha)} · @${c.authorName} · ${fmtBrowseDate(c.authorDate)}",
        13f, p.textDim, mono = true,
    ))
    setOnClickListener { push(shortSha(c.sha)) { commitDetailView(repo, c.sha) } }
}

private fun MainActivity.commitFileCard(f: CommitFile): View = card(p).apply {
    addView(textView(f.filename, 14f, p.text, bold = true, mono = true))
    addView(textView("${f.status} · +${f.additions} -${f.deletions}", 13f, p.textDim))
    val patch = f.patch
    if (!patch.isNullOrBlank()) {
        val shown = if (patch.length > 4000) patch.take(4000) + "\n…（patch 过长，已截断）" else patch
        addView(spacer(6))
        addView(textView(shown, 12f, p.textDim, mono = true))
    } else {
        addView(textView("无 patch（文件过大或二进制）", 12f, p.textDim))
    }
}

// ---- 分支 ----

fun MainActivity.branchesView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "默认分支 ${repo.defaultBranch}。点分支可只读浏览该分支文件；" +
            "上传/新建/编辑仍走默认分支的文件页。",
        14f, p.textDim,
    ))
    col.addView(spacer(8))
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    col.addView(status)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val list = api.branches(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

            // 新建分支
            val newCard = card(p)
            newCard.addView(textView("新建分支", 16f, p.text, bold = true))
            val nameInput = input(p, "新分支名，如 feature/login", mono = true)
            newCard.addView(fieldLabel(p, "新分支名"))
            newCard.addView(nameInput)
            val srcOptions = list.map { it.sha to "${it.name}（${shortSha(it.sha)}）" }
            val defaultIdx = list.indexOfFirst { it.name == repo.defaultBranch }.coerceAtLeast(0)
            val (srcView, srcSha) = cyclePicker("源分支（点击切换）", srcOptions, defaultIdx)
            newCard.addView(srcView)
            newCard.addView(primaryButton("创建分支") {
                val newName = nameInput.text.toString().trim()
                if (newName.isEmpty()) { status.text = "请先填新分支名"; return@primaryButton }
                if (srcSha().isEmpty()) { status.text = "无源分支（空仓库？）"; return@primaryButton }
                runBg(status, "正在创建分支 $newName…", {
                    api.createBranch(repo.owner, repo.name, newName, srcSha())
                    "已创建分支 $newName"
                }) { load() }
            })
            inner.addView(newCard)

            inner.addView(sectionTitle(p, "分支 ${list.size}"))
            if (list.isEmpty()) inner.addView(textView("暂无分支（空仓库？）", 15f, p.textDim))
            for (b in list) inner.addView(branchCard(repo, b, status) { load() })
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.branchCard(
    repo: Repo, b: BranchInfo, status: TextView, reload: () -> Unit,
): View = card(p).apply {
    val isDefault = b.name == repo.defaultBranch
    addView(textView(
        b.name + (if (isDefault) "（默认）" else "") + (if (b.protected) "（受保护）" else ""),
        16f, p.text, bold = true, mono = true,
    ))
    addView(textView(shortSha(b.sha), 13f, p.textDim, mono = true))
    addView(spacer(8))
    addView(ghostButton("浏览此分支文件") {
        push(b.name) { branchFileTreeView(repo, b.name, "") }
    })
    addView(ghostButton("重命名") {
        val edit = input(p, "新分支名", b.name, mono = true)
        AlertDialog.Builder(this@branchCard)
            .setTitle("重命名分支")
            .setMessage("把 ${b.name} 重命名为：")
            .setView(edit)
            .setNegativeButton("取消", null)
            .setPositiveButton("重命名") { _, _ ->
                val newName = edit.text.toString().trim()
                if (newName.isEmpty() || newName == b.name) return@setPositiveButton
                runBg(status, "正在重命名…", {
                    api.renameBranch(repo.owner, repo.name, b.name, newName)
                    "已重命名为 $newName"
                }) { reload() }
            }
            .show()
    })
    if (isDefault) {
        addView(textView("默认分支不可删除；如需删除请先在仓库设置改默认分支。", 13f, p.textDim))
    } else {
        addView(dangerButton(p, "删除分支") {
            confirm("删除分支", "删除分支 ${b.name}？该分支独有的提交将不可达，此操作不可撤销。", "删除") {
                runBg(status, "正在删除 ${b.name}…", {
                    api.deleteBranch(repo.owner, repo.name, b.name)
                    "已删除分支 ${b.name}"
                }) { reload() }
            }
        })
    }
}

/** 只读文件树（指定分支）：复用 api.contents 传 ref，目录下钻、文件只读查看。 */
fun MainActivity.branchFileTreeView(repo: Repo, branch: String, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView(
        "分支 $branch" + (if (path.isEmpty()) "" else " · $path") + "（只读）",
        14f, p.textDim, mono = true,
    ))
    col.addView(spacer(8))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.contents(repo.owner, repo.name, path, branch)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) inner.addView(textView("空目录", 15f, p.textDim))
        for (item in items) {
            inner.addView(card(p).apply {
                val row = LinearLayout(this@branchFileTreeView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(ImageView(this@branchFileTreeView).apply {
                    setImageResource(if (item.type == "dir") R.drawable.ic_folder else R.drawable.ic_file)
                    setColorFilter(if (item.type == "dir") p.accent else p.textDim)
                })
                row.addView(textView("  ${item.name}", 15f, p.text).apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                })
                if (item.type == "file") row.addView(textView(fmtBrowseSize(item.size), 12f, p.textDim))
                addView(row)
                setOnClickListener {
                    if (item.type == "dir") push(item.name) { branchFileTreeView(repo, branch, item.path) }
                    else push(item.name) { branchFileView(repo, branch, item.path) }
                }
            })
        }
        inner
    }
    return scroll
}

/** 只读文件查看（指定分支）：.md 走 markdownView，其余等宽文本。 */
fun MainActivity.branchFileView(repo: Repo, branch: String, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView("分支 $branch · $path（只读，编辑请走默认分支文件页）", 13f, p.textDim, mono = true))
    col.addView(spacer(8))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val text = api.fileText(repo.owner, repo.name, path, branch)
        if (path.endsWith(".md", true)) markdownView(text, repo.mdCtx(ref = branch, baseDir = mdBaseDir(path)))
        else card(p).apply { addView(textView(text, 13f, p.text, mono = true)) }
    }
    return scroll
}

// ---- 提交 ----

fun MainActivity.commitsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val branchInput = input(p, "分支名或 sha", repo.defaultBranch, mono = true)
    val pathInput = input(p, "路径过滤（可空），如 app/src/Main.kt", mono = true)
    col.addView(fieldLabel(p, "分支"))
    col.addView(branchInput)
    col.addView(fieldLabel(p, "路径过滤"))
    col.addView(pathInput)
    col.addView(spacer(8))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val listHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    var page = 1
    val moreBtn = ghostButton("加载更多") {}
    fun loadPage(reset: Boolean) {
        if (reset) { page = 1; listHolder.removeAllViews() }
        val cur = page
        val branch = branchInput.text.toString().trim().ifEmpty { null }
        val path = pathInput.text.toString().trim().ifEmpty { null }
        val pageHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        listHolder.addView(pageHolder)
        async(pageHolder) {
            val items = api.commits(repo.owner, repo.name, branch, path, cur)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(textView(if (cur == 1) "暂无提交" else "没有更多了", 15f, p.textDim))
            }
            for (c in items) inner.addView(commitCard(repo, c))
            runOnUiThread { moreBtn.visibility = if (items.size >= 50) View.VISIBLE else View.GONE }
            inner
        }
        page = cur + 1
    }
    moreBtn.setOnClickListener { loadPage(false) }
    col.addView(primaryButton("查询提交") { loadPage(true) })
    col.addView(holder)
    col.addView(listHolder)
    col.addView(moreBtn)
    loadPage(true)
    return scroll
}

fun MainActivity.commitDetailView(repo: Repo, sha: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val c = api.commit(repo.owner, repo.name, sha)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(card(p).apply {
            addView(textView(c.message, 16f, p.text, bold = true))
            addView(spacer(6))
            addView(textView(
                "${c.sha}\n@${c.authorName} · ${fmtBrowseDate(c.authorDate)}\n" +
                    "文件 ${c.files.size} · +${c.additions} -${c.deletions}",
                13f, p.textDim, mono = true,
            ))
        })
        inner.addView(sectionTitle(p, "文件变更 ${c.files.size}"))
        if (c.files.isEmpty()) inner.addView(textView("无文件变更信息", 15f, p.textDim))
        for (f in c.files) inner.addView(commitFileCard(f))
        inner
    }

    // 评论
    val status = textView("", 14f, p.textDim)
    col.addView(sectionTitle(p, "评论"))
    val commentsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(commentsHolder)
    fun loadComments() {
        commentsHolder.removeAllViews()
        async(commentsHolder) {
            val comments = api.commitComments(repo.owner, repo.name, sha)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (comments.isEmpty()) inner.addView(textView("暂无评论", 15f, p.textDim))
            for (cm in comments) {
                inner.addView(card(p).apply {
                    addView(textView("@${cm.author} · ${fmtBrowseDate(cm.createdAt)}", 14f, p.text, bold = true))
                    if (!cm.body.isNullOrBlank()) addView(markdownView(cm.body, repo.mdCtx()))
                    addView(spacer(6))
                    addView(ghostButton("编辑评论") {
                        val edit = input(p, "评论内容", cm.body ?: "", minLines = 3)
                        AlertDialog.Builder(this@commitDetailView)
                            .setTitle("编辑提交评论")
                            .setMessage("只能编辑自己的评论，服务端会校验作者。")
                            .setView(edit)
                            .setNegativeButton("取消", null)
                            .setPositiveButton("保存") { _, _ ->
                                val body = edit.text.toString().trim()
                                if (body.isEmpty()) return@setPositiveButton
                                runBg(status, "正在保存评论…", {
                                    api.updateCommitComment(repo.owner, repo.name, cm.id, body)
                                    "评论已更新"
                                }) { loadComments() }
                            }
                            .show()
                    })
                    addView(dangerButton(p, "删除评论") {
                        confirm(
                            "删除提交评论",
                            "删除 @${cm.author} 的这条提交评论？此操作不可撤销（只能删自己的，服务端校验）。",
                            "删除",
                        ) {
                            runBg(status, "正在删除评论…", {
                                api.deleteCommitComment(repo.owner, repo.name, cm.id)
                                "评论已删除"
                            }) { loadComments() }
                        }
                    })
                })
            }
            inner
        }
    }
    loadComments()
    val input = input(p, "写评论…", minLines = 2)
    col.addView(spacer(8))
    col.addView(input)
    col.addView(spacer(8))
    col.addView(primaryButton("发表评论") {
        val body = input.text.toString().trim()
        if (body.isEmpty()) return@primaryButton
        input.setText("")
        runBg(status, "正在发表…", {
            api.addCommitComment(repo.owner, repo.name, sha, body)
            "已发表"
        }) { loadComments() }
    })
    col.addView(status)
    return scroll
}

// ---- 比较 ----

fun MainActivity.compareView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(textView("比较两个分支/标签/sha：head 相对 base 的提交与文件变更。", 14f, p.textDim))
    val baseInput = input(p, "base（基准）", repo.defaultBranch, mono = true)
    val headInput = input(p, "head（对比）", repo.defaultBranch, mono = true)
    col.addView(fieldLabel(p, "base"))
    col.addView(baseInput)
    col.addView(fieldLabel(p, "head"))
    col.addView(headInput)
    col.addView(spacer(8))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(primaryButton("比较") {
        val base = baseInput.text.toString().trim()
        val head = headInput.text.toString().trim()
        if (base.isEmpty() || head.isEmpty()) return@primaryButton
        holder.removeAllViews()
        async(holder) {
            val r = api.compare(repo.owner, repo.name, base, head)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val statusText = when (r.status) {
                "identical" -> "完全一致"
                "ahead" -> "head 领先"
                "behind" -> "head 落后"
                "diverged" -> "已分叉"
                else -> r.status
            }
            inner.addView(card(p).apply {
                addView(textView("$base ... $head", 15f, p.text, bold = true, mono = true))
                addView(textView(
                    "$statusText · 领先 ${r.aheadBy} · 落后 ${r.behindBy} · 共 ${r.totalCommits} 个提交",
                    14f, p.textDim,
                ))
            })
            inner.addView(sectionTitle(p, "提交 ${r.commits.size}"))
            if (r.commits.isEmpty()) inner.addView(textView("无差异提交", 15f, p.textDim))
            for (c in r.commits) inner.addView(commitCard(repo, c))
            inner.addView(sectionTitle(p, "文件变更 ${r.files.size}"))
            if (r.files.isEmpty()) inner.addView(textView("无文件变更", 15f, p.textDim))
            for (f in r.files) inner.addView(commitFileCard(f))
            inner
        }
    })
    col.addView(holder)
    return scroll
}

// ---- 贡献者 / 社交 ----

fun MainActivity.repoSocialView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load(kind: Int) {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            when (kind) {
                0 -> {
                    val items = api.contributors(repo.owner, repo.name)
                    if (items.isEmpty()) inner.addView(textView("暂无贡献者数据", 15f, p.textDim))
                    for (c in items) inner.addView(card(p).apply {
                        addView(textView("@${c.login}", 15f, p.text, bold = true))
                        addView(textView("贡献 ${c.contributions} 次", 13f, p.textDim))
                    })
                }
                1 -> {
                    val items = api.stargazers(repo.owner, repo.name)
                    if (items.isEmpty()) inner.addView(textView("暂无 Star 者", 15f, p.textDim))
                    for (u in items) inner.addView(card(p).apply {
                        addView(textView("@${u.login}", 15f, p.text, bold = true))
                    })
                }
                2 -> {
                    val items = api.watchers(repo.owner, repo.name)
                    if (items.isEmpty()) inner.addView(textView("暂无关注者", 15f, p.textDim))
                    for (u in items) inner.addView(card(p).apply {
                        addView(textView("@${u.login}", 15f, p.text, bold = true))
                    })
                }
                else -> {
                    val items = api.forks(repo.owner, repo.name)
                    if (items.isEmpty()) inner.addView(textView("暂无 Fork", 15f, p.textDim))
                    for (r in items) inner.addView(repoCard(r))
                }
            }
            inner
        }
    }
    col.addView(segmentRow(listOf("贡献者", "Star 者", "关注者", "Fork"), 0) { load(it) })
    col.addView(spacer(10))
    col.addView(textView("每类只显示第一页（贡献者/Star/关注 100 条，Fork 50 条）。", 13f, p.textDim))
    col.addView(spacer(8))
    col.addView(holder)
    load(0)
    return scroll
}

// ---- 洞察：语言 / 社区 / License / 下载源码 / 代码搜索 ----

fun MainActivity.repoInsightsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)

    col.addView(sectionTitle(p, "流量与仓库统计"))
    col.addView(ghostButton("views/clones/热门/提交活动/代码频率/打卡图") {
        push("流量与统计") { trafficStatsView(repo) }
    })
    col.addView(ghostButton("Check Runs 与部署记录") {
        push("Check 与部署") { checksDeploymentsView(repo) }
    })

    // 语言占比
    col.addView(sectionTitle(p, "语言占比"))
    val langHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(langHolder)
    async(langHolder) {
        val langs = api.languages(repo.owner, repo.name)
        val total = langs.values.sum().coerceAtLeast(1)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (langs.isEmpty()) inner.addView(textView("暂无语言数据（空仓库？）", 15f, p.textDim))
        for ((lang, bytes) in langs) {
            val pct = bytes * 100.0 / total
            inner.addView(card(p).apply {
                addView(textView(
                    "$lang · ${"%.1f".format(pct)}% · ${fmtBrowseSize(bytes)}",
                    15f, p.text, bold = true,
                ))
                addView(spacer(6))
                val bar = LinearLayout(this@repoInsightsView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    background = rounded(p.surfaceMuted, 4)
                }
                bar.addView(View(this@repoInsightsView).apply {
                    background = rounded(p.accent, 4)
                    layoutParams = LinearLayout.LayoutParams(
                        0, dp(8), pct.toFloat().coerceAtLeast(0.5f),
                    )
                })
                bar.addView(View(this@repoInsightsView).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, dp(8), (100.0 - pct).toFloat().coerceAtLeast(0f),
                    )
                })
                addView(bar)
            })
        }
        inner
    }

    // 社区健康 + License
    col.addView(sectionTitle(p, "社区健康"))
    val communityHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(communityHolder)
    async(communityHolder) {
        val profile = api.communityProfile(repo.owner, repo.name)
        val license = api.licenseInfo(repo.owner, repo.name)
        val files = profile.obj("files")
        fun has(key: String) = if (files?.obj(key) != null) "有" else "缺"
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(card(p).apply {
            addView(textView(
                "健康度 ${profile.long("health_percentage") ?: 0}%",
                16f, p.text, bold = true,
            ))
            addView(textView(
                "描述 ${if (profile.str("description").isNullOrBlank()) "缺" else "有"} · " +
                    "README ${has("readme")} · License ${has("license")} · " +
                    "贡献指南 ${has("contributing")} · 行为准则 ${has("code_of_conduct")} · " +
                    "Issue 模板 ${has("issue_template")} · PR 模板 ${has("pull_request_template")}",
                14f, p.textDim,
            ))
            val lic = license?.obj("license")
            addView(spacer(6))
            addView(textView(
                if (lic == null) "License：无（仓库根目录无 License 文件）"
                else "License：${lic.str("name") ?: ""}（${lic.str("spdx_id") ?: "?"}）",
                14f, p.text,
            ))
        })
        inner
    }

    // 下载源码
    col.addView(sectionTitle(p, "下载源码"))
    val dlCard = card(p)
    val refInput = input(p, "分支/标签/sha", repo.defaultBranch, mono = true)
    dlCard.addView(fieldLabel(p, "版本（ref）"))
    dlCard.addView(refInput)
    dlCard.addView(spacer(8))
    fun download(format: String) {
        val ref = refInput.text.toString().trim().ifEmpty { repo.defaultBranch }
        val ext = if (format == "zip") "zip" else "tar.gz"
        enqueueDownload(DownloadRecord(
            id = "", kind = DownloadKind.ARCHIVE,
            owner = repo.owner, repo = repo.name, aux1 = format, aux2 = ref,
            fileName = "${repo.name}-${ref.replace('/', '-')}.${ext}",
        ))
    }
    dlCard.addView(primaryButton("下载 ZIP") { download("zip") })
    dlCard.addView(ghostButton("下载 TAR.GZ") { download("tar") })
    dlCard.addView(textView("进下载中心流式下载，支持暂停与断点续传。", 13f, p.textDim))
    col.addView(dlCard)

    // 仓内代码搜索
    col.addView(sectionTitle(p, "仓内代码搜索"))
    val searchInput = input(p, "关键词，如 fun main", mono = true)
    col.addView(searchInput)
    col.addView(spacer(8))
    val searchHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(primaryButton("搜索代码") {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return@primaryButton
        searchHolder.removeAllViews()
        async(searchHolder) {
            val paths = api.searchCodeInRepo(repo.owner, repo.name, q)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (paths.isEmpty()) {
                inner.addView(textView("无命中（代码索引有延迟，新提交可能搜不到）", 15f, p.textDim))
            }
            for (path in paths) {
                inner.addView(card(p).apply {
                    addView(textView(path, 14f, p.text, mono = true))
                    setOnClickListener {
                        push(path.substringAfterLast('/')) {
                            branchFileView(repo, repo.defaultBranch, path)
                        }
                    }
                })
            }
            inner
        }
    })
    col.addView(searchHolder)
    col.addView(status)
    return scroll
}

// ---- 安全：告警 / 开关 / 规则集 / 互动限制 ----

private fun alertTitleSub(kind: Int, o: Json.Obj): Pair<String, String> {
    val number = o.long("number") ?: 0
    val state = o.str("state") ?: ""
    return when (kind) {
        0 -> { // Dependabot
            val advisory = o.obj("security_advisory")
            val pkg = o.obj("dependency")?.obj("package")?.str("name") ?: ""
            val title = advisory?.str("summary") ?: "Dependabot 告警 #$number"
            val sev = advisory?.str("severity") ?: ""
            title to "#$number · $state · 严重度 $sev · 包 $pkg"
        }
        1 -> { // Code scanning
            val rule = o.obj("rule")
            val title = rule?.str("description") ?: rule?.str("name") ?: "代码扫描告警 #$number"
            val sev = rule?.str("security_severity_level") ?: rule?.str("severity") ?: ""
            val path = o.obj("most_recent_instance")?.obj("location")?.str("path") ?: ""
            title to "#$number · $state · 严重度 $sev · $path"
        }
        else -> { // Secret scanning
            val title = o.str("secret_type_display_name") ?: "密钥扫描告警 #$number"
            val resolution = o.str("resolution") ?: ""
            title to "#$number · $state" + (if (resolution.isNotBlank()) " · $resolution" else "")
        }
    }
}

fun MainActivity.repoSecurityView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(textView(
        "告警接口需仓库开启对应功能且令牌有权限；未开启/无权限时下方会显示失败原因。",
        14f, p.textDim,
    ))

    // 三类告警
    col.addView(sectionTitle(p, "安全告警"))
    var alertKind = 0
    val (stateView, stateValue) = cyclePicker(
        "状态过滤（点击切换）",
        listOf("open" to "仅 open", "" to "全部状态"),
    )
    val alertHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun loadAlerts() {
        alertHolder.removeAllViews()
        val kind = alertKind
        val state = stateValue().ifEmpty { null }
        async(alertHolder) {
            val alerts = when (kind) {
                0 -> api.dependabotAlerts(repo.owner, repo.name, state)
                1 -> api.codeScanningAlerts(repo.owner, repo.name, state)
                else -> api.secretScanningAlerts(repo.owner, repo.name, state)
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (alerts.isEmpty()) inner.addView(textView("无告警", 15f, p.success))
            for (a in alerts) {
                val (title, sub) = alertTitleSub(kind, a)
                inner.addView(card(p).apply {
                    addView(textView(title, 15f, p.text, bold = true))
                    addView(textView(sub, 13f, p.textDim))
                    addView(spacer(6))
                    addView(ghostButton("处置此告警（关闭/重开）") {
                        push("告警处置") { alertDisposeView(repo, kind, a) { loadAlerts() } }
                    })
                })
            }
            inner
        }
    }
    col.addView(segmentRow(listOf("Dependabot", "代码扫描", "密钥扫描"), 0) {
        alertKind = it; loadAlerts()
    })
    col.addView(spacer(6))
    col.addView(stateView)
    col.addView(ghostButton("按当前状态刷新告警") { loadAlerts() })
    col.addView(alertHolder)
    loadAlerts()

    // 漏洞告警 / 自动安全修复开关
    col.addView(sectionTitle(p, "安全开关"))
    val switchHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(switchHolder)
    async(switchHolder) {
        val vulnOn = api.vulnerabilityAlertsEnabled(repo.owner, repo.name)
        val fixes = api.automatedSecurityFixes(repo.owner, repo.name)
        val fixesOn = fixes?.bool("enabled") ?: false
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val cardView = card(p)
        val (vulnRow, vulnSw) = switchRow(p, "漏洞告警", "Dependabot alerts", vulnOn)
        vulnSw.setOnCheckedChangeListener { _, checked ->
            runBg(status, "正在${if (checked) "开启" else "关闭"}漏洞告警…", {
                api.setVulnerabilityAlerts(repo.owner, repo.name, checked)
                "漏洞告警已${if (checked) "开启" else "关闭"}"
            })
        }
        val (fixRow, fixSw) = switchRow(
            p, "自动安全修复",
            "Dependabot 自动开修复 PR" + (if (fixes?.bool("paused") == true) "（当前已暂停）" else ""),
            fixesOn,
        )
        fixSw.setOnCheckedChangeListener { _, checked ->
            runBg(status, "正在${if (checked) "开启" else "关闭"}自动安全修复…", {
                api.setAutomatedSecurityFixes(repo.owner, repo.name, checked)
                "自动安全修复已${if (checked) "开启" else "关闭"}"
            })
        }
        cardView.addView(vulnRow)
        cardView.addView(fixRow)
        inner.addView(cardView)
        inner
    }

    // 私密漏洞报告 / 安全公告 / Dependabot 配置
    col.addView(sectionTitle(p, "更多安全设置"))
    col.addView(ghostButton("私密漏洞报告开关") {
        push("私密漏洞报告") { privateVulnView(repo) }
    })
    col.addView(ghostButton("安全公告列表") {
        push("安全公告") { securityAdvisoriesView(repo) }
    })
    col.addView(ghostButton("Dependabot 配置（.github/dependabot.yml）") {
        push("Dependabot 配置") { dependabotConfigView(repo) }
    })

    // 规则集（列表 + 详情 + 新建/编辑 + 删除）
    col.addView(sectionTitle(p, "规则集"))
    col.addView(ghostButton("新建规则集") {
        push("新建规则集") { rulesetEditView(repo, null) }
    })
    col.addView(ghostButton("查询分支生效规则") {
        push("分支生效规则") { branchRulesView(repo) }
    })
    val rulesHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(rulesHolder)
    fun loadRules() {
        rulesHolder.removeAllViews()
        async(rulesHolder) {
            val rules = api.rulesets(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (rules.isEmpty()) inner.addView(textView("暂无规则集", 15f, p.textDim))
            for (r in rules) {
                val id = r.long("id") ?: 0
                inner.addView(card(p).apply {
                    addView(textView(r.str("name") ?: "规则集 #$id", 15f, p.text, bold = true))
                    addView(textView(
                        "#$id · 目标 ${r.str("target") ?: ""} · 执行 ${r.str("enforcement") ?: ""}",
                        13f, p.textDim,
                    ))
                    addView(spacer(6))
                    addView(ghostButton("查看详情") {
                        push(r.str("name") ?: "规则集") { rulesetDetailView(repo, id) }
                    })
                    addView(ghostButton("编辑规则集") {
                        push("编辑规则集") { rulesetEditView(repo, id) }
                    })
                    addView(dangerButton(p, "删除规则集") {
                        confirm(
                            "删除规则集",
                            "删除规则集「${r.str("name") ?: id}」？其保护规则将立即失效，此操作不可撤销。",
                            "删除",
                        ) {
                            runBg(status, "正在删除规则集…", {
                                api.deleteRuleset(repo.owner, repo.name, id)
                                "已删除规则集"
                            }) { loadRules() }
                        }
                    })
                })
            }
            inner
        }
    }
    loadRules()

    // 互动限制
    col.addView(sectionTitle(p, "互动限制"))
    val limitHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(limitHolder)
    fun loadLimit() {
        limitHolder.removeAllViews()
        async(limitHolder) {
            val cur = api.interactionLimit(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(card(p).apply {
                addView(textView(
                    if (cur == null) "当前无互动限制"
                    else "当前限制：${cur.str("limit") ?: ""}，到期 ${fmtBrowseDate(cur.str("expires_at"))}",
                    15f, p.text,
                ))
            })
            inner
        }
    }
    loadLimit()
    val (limitView, limitValue) = cyclePicker(
        "限制范围（点击切换）",
        listOf(
            "existing_users" to "仅已有用户（注册满 24 小时）",
            "contributors_only" to "仅贡献者",
            "collaborators_only" to "仅协作者",
        ),
    )
    val (expiryView, expiryValue) = cyclePicker(
        "持续时间（点击切换）",
        listOf(
            "one_day" to "1 天", "three_days" to "3 天", "one_week" to "1 周",
            "one_month" to "1 个月", "six_months" to "6 个月",
        ),
        initialIndex = 2,
    )
    col.addView(limitView)
    col.addView(expiryView)
    col.addView(primaryButton("设置互动限制") {
        runBg(status, "正在设置互动限制…", {
            api.setInteractionLimit(repo.owner, repo.name, limitValue(), expiryValue())
            "互动限制已设置"
        }) { loadLimit() }
    })
    col.addView(ghostButton("解除互动限制") {
        confirm("解除互动限制", "解除后所有人可正常评论与开 Issue/PR。", "解除") {
            runBg(status, "正在解除…", {
                api.removeInteractionLimit(repo.owner, repo.name)
                "互动限制已解除"
            }) { loadLimit() }
        }
    })
    col.addView(status)
    return scroll
}

private fun MainActivity.rulesetDetailView(repo: Repo, rulesetId: Long): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val detail = api.ruleset(repo.owner, repo.name, rulesetId)
        val raw = detail.render()
        val shown = if (raw.length > 6000) raw.take(6000) + "\n…（过长已截断）" else raw
        card(p).apply {
            addView(textView(detail.str("name") ?: "规则集 #$rulesetId", 16f, p.text, bold = true))
            addView(spacer(6))
            addView(textView(shown, 12f, p.textDim, mono = true))
        }
    }
    return scroll
}
