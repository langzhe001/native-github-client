package com.prism.githubclient.ui

import android.app.AlertDialog
import android.view.Gravity
import android.view.View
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

// ---- DSH 分组骨架小件（本文件私有） ----

/** 分组卡内的表单行：一行装一组字段，内边距对齐 navRow。 */
private fun MainActivity.browseFormRow(build: LinearLayout.() -> Unit): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        tag = Palette.PAD_CARD_H
        build()
    }

/** 彩色图标片（36dp / r12，身份色与 navRow 同源）。 */
private fun MainActivity.browseChip(iconRes: Int): View = LinearLayout(this).apply {
    gravity = Gravity.CENTER
    background = rounded(p.chipColors(iconRes).first, Palette.R_CHIP)
    layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON_CHIP), dp(Palette.ICON_CHIP))
        .apply { rightMargin = dp(Palette.ICON_GAP) }
    addView(ImageView(this@browseChip).apply {
        setImageResource(iconRes)
        setColorFilter(p.chipColors(iconRes).second)
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(dp(Palette.ICON), dp(Palette.ICON))
    })
}

/** 不可点的分组行：彩色图标片 + 标题/副标题 + 右侧值（无假箭头）。 */
private fun MainActivity.browseChipRow(
    iconRes: Int, title: String, subtitle: String? = null,
    trailing: String? = null, titleColor: Int? = null, monoTitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    minimumHeight = dp(Palette.ROW_MIN_H)
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H + Palette.ICON_CHIP + Palette.ICON_GAP
    addView(browseChip(iconRes))
    addView(LinearLayout(this@browseChipRow).apply {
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

/** 横排分段按钮，选中项高亮，点击回调下标。 */
private fun MainActivity.segmentRow(
    labels: List<String>, initial: Int, onPick: (Int) -> Unit,
): View = segmentedControl(p, labels, initial, onPick)

private fun MainActivity.commitCard(repo: Repo, c: CommitDetail): View = navRow(
    p, R.drawable.ic_code,
    c.message.lineSequence().firstOrNull() ?: "",
    "${shortSha(c.sha)} · @${c.authorName} · ${fmtBrowseDate(c.authorDate)}",
    trailing = shortSha(c.sha),
) { push(shortSha(c.sha)) { commitDetailView(repo, c.sha) } }

/** 分组卡内的一行文件变更：图标片 + 文件名/状态 + patch。 */
private fun MainActivity.commitFileCard(f: CommitFile): View = browseFormRow {
    addView(LinearLayout(this@commitFileCard).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(browseChip(R.drawable.ic_file))
        addView(LinearLayout(this@commitFileCard).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(textView(f.filename, Palette.T_BODY, p.text, bold = true, mono = true))
            addView(textView(
                "${f.status} · +${f.additions} -${f.deletions}",
                Palette.T_CAPTION, p.textFaint,
            ))
        })
    })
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
    col.addView(pageHeader(
        p, "分支",
        "默认分支 ${repo.defaultBranch}。点分支可只读浏览该分支文件；" +
            "上传/新建/编辑仍走默认分支的文件页。",
    ))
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
            val nameInput = input(p, "新分支名，如 feature/login", mono = true)
            val srcOptions = list.map { it.sha to "${it.name}（${shortSha(it.sha)}）" }
            val defaultIdx = list.indexOfFirst { it.name == repo.defaultBranch }.coerceAtLeast(0)
            val (srcView, srcSha) = cyclePicker("源分支（点击切换）", srcOptions, defaultIdx)
            inner.addView(groupedSection(p, "新建分支", R.drawable.ic_code, listOf(
                browseFormRow {
                    addView(fieldLabel(p, "新分支名"))
                    addView(nameInput)
                    addView(srcView)
                    addView(primaryButton("创建分支") {
                        val newName = nameInput.text.toString().trim()
                        if (newName.isEmpty()) { status.text = "请先填新分支名"; return@primaryButton }
                        if (srcSha().isEmpty()) { status.text = "无源分支（空仓库？）"; return@primaryButton }
                        runBg(status, "正在创建分支 $newName…", {
                            api.createBranch(repo.owner, repo.name, newName, srcSha())
                            "已创建分支 $newName"
                        }) { load() }
                    })
                },
            )))

            if (list.isEmpty()) {
                inner.addView(emptyState(p, "暂无分支（空仓库？）"))
            } else {
                inner.addView(groupLabel(p, "分支（${list.size}）", R.drawable.ic_code))
                for (b in list) inner.addView(branchCard(repo, b, status) { load() })
            }
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.branchCard(
    repo: Repo, b: BranchInfo, status: TextView, reload: () -> Unit,
): View {
    val isDefault = b.name == repo.defaultBranch
    val rows = mutableListOf<View>()
    rows.add(keyValueRow(
        p, "提交",
        shortSha(b.sha) +
            (if (isDefault) " · 默认分支" else "") +
            (if (b.protected) " · 受保护" else ""),
        monoValue = true,
    ))
    rows.add(navRow(p, R.drawable.ic_folder, "浏览此分支文件", "只读浏览 ${b.name} 的文件树") {
        push(b.name) { branchFileTreeView(repo, b.name, "") }
    })
    rows.add(navRow(p, R.drawable.ic_text, "重命名", "把分支 ${b.name} 改名") {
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
        rows.add(keyValueRow(p, "删除", "默认分支不可删除；如需删除请先在仓库设置改默认分支"))
    } else {
        rows.add(navRow(
            p, R.drawable.ic_note, "删除分支",
            "该分支独有的提交将不可达，不可撤销", danger = true,
        ) {
            confirm("删除分支", "删除分支 ${b.name}？该分支独有的提交将不可达，此操作不可撤销。", "删除") {
                runBg(status, "正在删除 ${b.name}…", {
                    api.deleteBranch(repo.owner, repo.name, b.name)
                    "已删除分支 ${b.name}"
                }) { reload() }
            }
        })
    }
    return groupedSection(p, b.name, R.drawable.ic_code, rows)
}

/** 只读文件树（指定分支）：复用 api.contents 传 ref，目录下钻、文件只读查看。 */
fun MainActivity.branchFileTreeView(repo: Repo, branch: String, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, if (path.isEmpty()) repo.name else path.substringAfterLast('/'),
        "分支 $branch" + (if (path.isEmpty()) "" else " · $path") + "（只读）",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.contents(repo.owner, repo.name, path, branch)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (items.isEmpty()) {
            inner.addView(emptyState(p, "空目录"))
        } else {
            inner.addView(groupedSection(
                p, "文件（${items.size}）", R.drawable.ic_folder,
                items.map { item ->
                    navRow(
                        p,
                        if (item.type == "dir") R.drawable.ic_folder else R.drawable.ic_file,
                        item.name,
                        if (item.type == "dir") "目录" else fmtBrowseSize(item.size),
                        trailing = if (item.type == "file") fmtBrowseSize(item.size) else null,
                    ) {
                        if (item.type == "dir") push(item.name) { branchFileTreeView(repo, branch, item.path) }
                        else push(item.name) { branchFileView(repo, branch, item.path) }
                    }
                },
            ))
        }
        inner
    }
    return scroll
}

/** 只读文件查看（指定分支）：.md 走 markdownView，其余等宽文本。 */
fun MainActivity.branchFileView(repo: Repo, branch: String, path: String): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, path.substringAfterLast('/'),
        "分支 $branch · $path（只读，编辑请走默认分支文件页）",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val text = api.fileText(repo.owner, repo.name, path, branch)
        if (path.endsWith(".md", true)) markdownView(text, repo.mdCtx(ref = branch, baseDir = mdBaseDir(path)))
        else groupedSection(p, "文件内容", R.drawable.ic_file, listOf(
            browseFormRow { addView(textView(text, 13f, p.text, mono = true)) },
        ))
    }
    return scroll
}

// ---- 提交 ----

fun MainActivity.commitsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "提交", "${repo.fullName} 的提交历史，可按分支与路径过滤。"))
    val branchInput = input(p, "分支名或 sha", repo.defaultBranch, mono = true)
    val pathInput = input(p, "路径过滤（可空），如 app/src/Main.kt", mono = true)
    col.addView(groupedSection(p, "过滤", R.drawable.ic_search, listOf(
        browseFormRow {
            addView(fieldLabel(p, "分支")); addView(branchInput)
            addView(fieldLabel(p, "路径过滤")); addView(pathInput)
        },
    )))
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
                inner.addView(emptyState(p, if (cur == 1) "暂无提交" else "没有更多了"))
            } else {
                inner.addView(groupedSection(
                    p, "提交（第 $cur 页 · ${items.size}）", R.drawable.ic_code,
                    items.map { c -> commitCard(repo, c) },
                ))
            }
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
        inner.addView(heroCard(p).apply {
            addView(LinearLayout(this@commitDetailView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(browseChip(R.drawable.ic_code))
                addView(LinearLayout(this@commitDetailView).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView(
                        c.message.lineSequence().firstOrNull() ?: shortSha(c.sha),
                        Palette.T_TITLE, p.text, bold = true,
                    ))
                    addView(textView(
                        "@${c.authorName} · ${fmtBrowseDate(c.authorDate)}",
                        Palette.T_CAPTION, p.textDim,
                    ))
                })
                addView(badge(p, shortSha(c.sha), p.accentSoft, p.accent))
            })
        })
        inner.addView(groupedSection(p, "提交概况", R.drawable.ic_code, listOf(
            keyValueRow(p, "SHA", c.sha, monoValue = true),
            keyValueRow(p, "完整信息", c.message),
            keyValueRow(
                p, "变更",
                "文件 ${c.files.size} · +${c.additions} -${c.deletions}",
            ),
        )))
        if (c.files.isEmpty()) {
            inner.addView(emptyState(p, "无文件变更信息"))
        } else {
            inner.addView(groupedSection(
                p, "文件变更（${c.files.size}）", R.drawable.ic_file,
                c.files.map { f -> commitFileCard(f) },
            ))
        }
        inner
    }

    // 评论
    val status = textView("", 14f, p.textDim)
    col.addView(groupLabel(p, "评论", R.drawable.ic_text))
    val commentsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(commentsHolder)
    fun loadComments() {
        commentsHolder.removeAllViews()
        async(commentsHolder) {
            val comments = api.commitComments(repo.owner, repo.name, sha)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (comments.isEmpty()) inner.addView(emptyState(p, "暂无评论"))
            for (cm in comments) {
                val rows = mutableListOf<View>()
                if (!cm.body.isNullOrBlank()) {
                    rows.add(LinearLayout(this@commitDetailView).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(16), dp(10), dp(16), dp(10))
                        tag = Palette.PAD_CARD_H
                        addView(markdownView(cm.body, repo.mdCtx()))
                    })
                }
                rows.add(navRow(p, R.drawable.ic_text, "编辑评论", "只能编辑自己的评论") {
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
                rows.add(navRow(
                    p, R.drawable.ic_note, "删除评论",
                    "不可撤销（只能删自己的，服务端校验）", danger = true,
                ) {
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
                inner.addView(groupedSection(
                    p, "@${cm.author} · ${fmtBrowseDate(cm.createdAt)}",
                    R.drawable.ic_person, rows,
                ))
            }
            inner
        }
    }
    loadComments()
    val input = input(p, "写评论…", minLines = 2)
    col.addView(groupedSection(p, "发表评论", R.drawable.ic_text, listOf(
        browseFormRow { addView(input) },
    )))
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
    col.addView(pageHeader(
        p, "比较", "比较两个分支/标签/sha：head 相对 base 的提交与文件变更。",
    ))
    val baseInput = input(p, "base（基准）", repo.defaultBranch, mono = true)
    val headInput = input(p, "head（对比）", repo.defaultBranch, mono = true)
    col.addView(groupedSection(p, "比较范围", R.drawable.ic_code, listOf(
        browseFormRow {
            addView(fieldLabel(p, "base")); addView(baseInput)
            addView(fieldLabel(p, "head")); addView(headInput)
        },
    )))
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
            inner.addView(heroCard(p).apply {
                addView(textView("$base ... $head", 16f, p.text, bold = true, mono = true))
                addView(textView(
                    "$statusText · 领先 ${r.aheadBy} · 落后 ${r.behindBy} · 共 ${r.totalCommits} 个提交",
                    14f, p.textDim,
                ))
            })
            if (r.commits.isEmpty()) {
                inner.addView(emptyState(p, "无差异提交"))
            } else {
                inner.addView(groupedSection(
                    p, "提交（${r.commits.size}）", R.drawable.ic_code,
                    r.commits.map { c -> commitCard(repo, c) },
                ))
            }
            if (r.files.isEmpty()) {
                inner.addView(emptyState(p, "无文件变更"))
            } else {
                inner.addView(groupedSection(
                    p, "文件变更（${r.files.size}）", R.drawable.ic_file,
                    r.files.map { f -> commitFileCard(f) },
                ))
            }
            inner
        }
    })
    col.addView(holder)
    return scroll
}

// ---- 贡献者 / 社交 ----

fun MainActivity.repoSocialView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(
        p, "贡献者与社交",
        "${repo.fullName} 的贡献者、Star 者、关注者与 Fork，每类只显示第一页。",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun load(kind: Int) {
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            when (kind) {
                0 -> {
                    val items = api.contributors(repo.owner, repo.name)
                    if (items.isEmpty()) {
                        inner.addView(emptyState(p, "暂无贡献者数据"))
                    } else {
                        inner.addView(groupedSection(
                            p, "贡献者（${items.size}）", R.drawable.ic_person,
                            items.map { c ->
                                browseChipRow(
                                    R.drawable.ic_person, "@${c.login}", "贡献者",
                                    trailing = "${c.contributions} 次",
                                )
                            },
                        ))
                    }
                }
                1 -> {
                    val items = api.stargazers(repo.owner, repo.name)
                    if (items.isEmpty()) {
                        inner.addView(emptyState(p, "暂无 Star 者"))
                    } else {
                        inner.addView(groupedSection(
                            p, "Star 者（${items.size}）", R.drawable.ic_person,
                            items.map { u ->
                                browseChipRow(R.drawable.ic_person, "@${u.login}", "Star 者")
                            },
                        ))
                    }
                }
                2 -> {
                    val items = api.watchers(repo.owner, repo.name)
                    if (items.isEmpty()) {
                        inner.addView(emptyState(p, "暂无关注者"))
                    } else {
                        inner.addView(groupedSection(
                            p, "关注者（${items.size}）", R.drawable.ic_person,
                            items.map { u ->
                                browseChipRow(
                                    R.drawable.ic_bell, "@${u.login}", "关注者",
                                    trailing = "关注中",
                                )
                            },
                        ))
                    }
                }
                else -> {
                    val items = api.forks(repo.owner, repo.name)
                    if (items.isEmpty()) inner.addView(emptyState(p, "暂无 Fork"))
                    else inner.addView(groupLabel(p, "Fork（${items.size}）", R.drawable.ic_repo))
                    for (r in items) inner.addView(repoCard(r))
                }
            }
            inner
        }
    }
    col.addView(segmentRow(listOf("贡献者", "Star 者", "关注者", "Fork"), 0) { load(it) })
    col.addView(textView(
        "每类只显示第一页（贡献者/Star/关注 100 条，Fork 50 条）。", 13f, p.textDim,
    ).apply { setPadding(dp(6), dp(8), dp(6), dp(8)) })
    col.addView(holder)
    load(0)
    return scroll
}

// ---- 洞察：语言 / 社区 / License / 下载源码 / 代码搜索 ----

fun MainActivity.repoInsightsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(
        p, "洞察", "${repo.fullName} 的流量、语言、社区健康与仓内代码搜索。",
    ))
    col.addView(groupedSection(p, "流量与仓库统计", R.drawable.ic_bar, listOf(
        navRow(
            p, R.drawable.ic_bar, "流量与统计",
            "views / clones / 热门 / 提交活动 / 代码频率 / 打卡图",
        ) { push("流量与统计") { trafficStatsView(repo) } },
        navRow(p, R.drawable.ic_check, "Check Runs 与部署记录", "查看检查运行与部署历史") {
            push("Check 与部署") { checksDeploymentsView(repo) }
        },
    )))

    // 语言占比（内层 groupedSection 自带小标题）
    val langHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(langHolder)
    async(langHolder) {
        val langs = api.languages(repo.owner, repo.name)
        val total = langs.values.sum().coerceAtLeast(1)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (langs.isEmpty()) inner.addView(emptyState(p, "暂无语言数据（空仓库？）"))
        val langRows = mutableListOf<View>()
        for ((lang, bytes) in langs) {
            val pct = bytes * 100.0 / total
            langRows.add(LinearLayout(this@repoInsightsView).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(10), dp(16), dp(10))
                tag = Palette.PAD_CARD_H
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
                    background = rounded(languageColor(lang), 4)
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
        if (langRows.isNotEmpty()) {
            inner.addView(groupedSection(p, "语言构成", R.drawable.ic_code, langRows))
        }
        inner
    }

    // 社区健康 + License
    val communityHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(communityHolder)
    async(communityHolder) {
        val profile = api.communityProfile(repo.owner, repo.name)
        val license = api.licenseInfo(repo.owner, repo.name)
        val files = profile.obj("files")
        fun has(key: String) = if (files?.obj(key) != null) "有" else "缺"
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val lic = license?.obj("license")
        inner.addView(heroCard(p).apply {
            addView(LinearLayout(this@repoInsightsView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(browseChip(R.drawable.ic_health))
                addView(LinearLayout(this@repoInsightsView).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView("社区健康度", Palette.T_CAPTION, p.textDim))
                    addView(textView(
                        "${profile.long("health_percentage") ?: 0}%",
                        Palette.T_DISPLAY, p.text, bold = true,
                    ))
                })
            })
        })
        inner.addView(groupedSection(p, "社区文件", R.drawable.ic_health, listOf(
            keyValueRow(p, "描述", if (profile.str("description").isNullOrBlank()) "缺" else "有"),
            keyValueRow(p, "README", has("readme")),
            keyValueRow(p, "License 文件", has("license")),
            keyValueRow(p, "贡献指南", has("contributing")),
            keyValueRow(p, "行为准则", has("code_of_conduct")),
            keyValueRow(p, "Issue 模板", has("issue_template")),
            keyValueRow(p, "PR 模板", has("pull_request_template")),
            keyValueRow(
                p, "License",
                if (lic == null) "无（仓库根目录无 License 文件）"
                else "${lic.str("name") ?: ""}（${lic.str("spdx_id") ?: "?"}）",
            ),
        )))
        inner
    }

    // 下载源码
    val refInput = input(p, "分支/标签/sha", repo.defaultBranch, mono = true)
    fun download(format: String) {
        val ref = refInput.text.toString().trim().ifEmpty { repo.defaultBranch }
        val ext = if (format == "zip") "zip" else "tar.gz"
        enqueueDownload(DownloadRecord(
            id = "", kind = DownloadKind.ARCHIVE,
            owner = repo.owner, repo = repo.name, aux1 = format, aux2 = ref,
            fileName = "${repo.name}-${ref.replace('/', '-')}.${ext}",
        ))
    }
    col.addView(groupedSection(p, "下载源码", R.drawable.ic_download, listOf(
        browseFormRow {
            addView(fieldLabel(p, "版本（ref）"))
            addView(refInput)
        },
        navRow(p, R.drawable.ic_download, "下载 ZIP", downloadEntrySubtitle()) {
            download("zip")
        },
        navRow(p, R.drawable.ic_download, "下载 TAR.GZ", downloadEntrySubtitle()) {
            download("tar")
        },
    )))

    // 仓内代码搜索
    val searchInput = input(p, "关键词，如 fun main", mono = true)
    val searchHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val searchBtn = primaryButton("搜索代码") {
        val q = searchInput.text.toString().trim()
        if (q.isEmpty()) return@primaryButton
        searchHolder.removeAllViews()
        async(searchHolder) {
            val paths = api.searchCodeInRepo(repo.owner, repo.name, q)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (paths.isEmpty()) {
                inner.addView(emptyState(p, "无命中（代码索引有延迟，新提交可能搜不到）"))
            } else {
                inner.addView(groupedSection(
                    p, "命中文件（${paths.size}）", R.drawable.ic_search,
                    paths.map { path ->
                        navRow(p, R.drawable.ic_file, path, "点按只读查看") {
                            push(path.substringAfterLast('/')) {
                                branchFileView(repo, repo.defaultBranch, path)
                            }
                        }
                    },
                ))
            }
            inner
        }
    }
    col.addView(groupedSection(p, "仓内代码搜索", R.drawable.ic_search, listOf(
        browseFormRow {
            addView(fieldLabel(p, "关键词"))
            addView(searchInput)
            addView(spacer(8))
            addView(searchBtn)
        },
    )))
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
    col.addView(pageHeader(
        p, "安全",
        "${repo.fullName} 的安全告警、开关、规则集与互动限制。" +
            "告警接口需仓库开启对应功能且令牌有权限；未开启/无权限时下方会显示失败原因。",
    ))

    // 三类告警
    col.addView(groupLabel(p, "安全告警", R.drawable.ic_health))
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
            if (alerts.isEmpty()) {
                inner.addView(emptyState(p, "无告警"))
            } else {
                inner.addView(groupedSection(
                    p, "告警（${alerts.size}）", R.drawable.ic_health,
                    alerts.map { a ->
                        val (title, sub) = alertTitleSub(kind, a)
                        navRow(
                            p, R.drawable.ic_health, title, sub,
                            trailing = "处置",
                        ) {
                            push("告警处置") { alertDisposeView(repo, kind, a) { loadAlerts() } }
                        }
                    },
                ))
            }
            inner
        }
    }
    col.addView(segmentRow(listOf("Dependabot", "代码扫描", "密钥扫描"), 0) {
        alertKind = it; loadAlerts()
    })
    col.addView(groupedSection(p, "状态过滤", R.drawable.ic_search, listOf(
        browseFormRow { addView(stateView) },
    )))
    col.addView(groupedSection(p, "告警操作", R.drawable.ic_health, listOf(
        navRow(p, R.drawable.ic_health, "按当前状态刷新告警", "按上方类型与状态过滤重新读取") {
            loadAlerts()
        },
    )))
    col.addView(alertHolder)
    loadAlerts()

    // 漏洞告警 / 自动安全修复开关（内层 groupedSection 自带小标题）
    val switchHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(switchHolder)
    async(switchHolder) {
        val vulnOn = api.vulnerabilityAlertsEnabled(repo.owner, repo.name)
        val fixes = api.automatedSecurityFixes(repo.owner, repo.name)
        val fixesOn = fixes?.bool("enabled") ?: false
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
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
        inner.addView(groupedSection(
            p, "Dependabot", R.drawable.ic_key, listOf(vulnRow, fixRow),
        ))
        inner
    }

    // 私密漏洞报告 / 安全公告 / Dependabot 配置
    col.addView(groupedSection(p, "更多安全设置", R.drawable.ic_key, listOf(
        navRow(p, R.drawable.ic_key, "私密漏洞报告开关", "开关私密漏洞报告入口") {
            push("私密漏洞报告") { privateVulnView(repo) }
        },
        navRow(p, R.drawable.ic_note, "安全公告列表", "查看仓库安全公告") {
            push("安全公告") { securityAdvisoriesView(repo) }
        },
        navRow(
            p, R.drawable.ic_file, "Dependabot 配置",
            ".github/dependabot.yml",
        ) { push("Dependabot 配置") { dependabotConfigView(repo) } },
    )))

    // 规则集（列表 + 详情 + 新建/编辑 + 删除）
    col.addView(groupedSection(p, "规则集", R.drawable.ic_check, listOf(
        navRow(p, R.drawable.ic_check, "新建规则集", "新建分支/标签保护规则集") {
            push("新建规则集") { rulesetEditView(repo, null) }
        },
        navRow(p, R.drawable.ic_search, "查询分支生效规则", "按分支查询当前生效的规则") {
            push("分支生效规则") { branchRulesView(repo) }
        },
    )))
    val rulesHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(rulesHolder)
    fun loadRules() {
        rulesHolder.removeAllViews()
        async(rulesHolder) {
            val rules = api.rulesets(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (rules.isEmpty()) inner.addView(emptyState(p, "暂无规则集"))
            for (r in rules) {
                val id = r.long("id") ?: 0
                inner.addView(groupedSection(
                    p, r.str("name") ?: "规则集 #$id", R.drawable.ic_check,
                    listOf(
                        keyValueRow(
                            p, "目标 / 执行",
                            "#$id · ${r.str("target") ?: ""} · ${r.str("enforcement") ?: ""}",
                        ),
                        navRow(p, R.drawable.ic_note, "查看详情", "查看规则集完整配置") {
                            push(r.str("name") ?: "规则集") { rulesetDetailView(repo, id) }
                        },
                        navRow(p, R.drawable.ic_text, "编辑规则集", "修改此规则集") {
                            push("编辑规则集") { rulesetEditView(repo, id) }
                        },
                        navRow(
                            p, R.drawable.ic_note, "删除规则集",
                            "保护规则将立即失效，不可撤销", danger = true,
                        ) {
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
                        },
                    ),
                ))
            }
            inner
        }
    }
    loadRules()

    // 互动限制
    col.addView(groupLabel(p, "互动限制", R.drawable.ic_person))
    val limitHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(limitHolder)
    fun loadLimit() {
        limitHolder.removeAllViews()
        async(limitHolder) {
            val cur = api.interactionLimit(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(groupedSection(p, "当前状态", R.drawable.ic_person, listOf(
                keyValueRow(
                    p, "互动限制",
                    if (cur == null) "当前无互动限制"
                    else "${cur.str("limit") ?: ""}，到期 ${fmtBrowseDate(cur.str("expires_at"))}",
                ),
            )))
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
    col.addView(groupedSection(p, "设置互动限制", R.drawable.ic_person, listOf(
        browseFormRow {
            addView(limitView)
            addView(expiryView)
        },
    )))
    col.addView(primaryButton("设置互动限制") {
        runBg(status, "正在设置互动限制…", {
            api.setInteractionLimit(repo.owner, repo.name, limitValue(), expiryValue())
            "互动限制已设置"
        }) { loadLimit() }
    })
    col.addView(groupedSection(p, "解除", R.drawable.ic_person, listOf(
        navRow(
            p, R.drawable.ic_person, "解除互动限制",
            "解除后所有人可正常评论与开 Issue/PR", danger = true,
        ) {
            confirm("解除互动限制", "解除后所有人可正常评论与开 Issue/PR。", "解除") {
                runBg(status, "正在解除…", {
                    api.removeInteractionLimit(repo.owner, repo.name)
                    "互动限制已解除"
                }) { loadLimit() }
            }
        },
    )))
    col.addView(status)
    return scroll
}

private fun MainActivity.rulesetDetailView(repo: Repo, rulesetId: Long): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "规则集详情", "${repo.fullName} · 规则集 #$rulesetId"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val detail = api.ruleset(repo.owner, repo.name, rulesetId)
        val raw = detail.render()
        val shown = if (raw.length > 6000) raw.take(6000) + "\n…（过长已截断）" else raw
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inner.addView(heroCard(p).apply {
            addView(LinearLayout(this@rulesetDetailView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(browseChip(R.drawable.ic_check))
                addView(LinearLayout(this@rulesetDetailView).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                    addView(textView(
                        detail.str("name") ?: "规则集 #$rulesetId",
                        Palette.T_TITLE, p.text, bold = true,
                    ))
                    addView(textView("规则集 #$rulesetId", Palette.T_CAPTION, p.textDim))
                })
            })
        })
        inner.addView(groupedSection(p, "完整配置", R.drawable.ic_code, listOf(
            browseFormRow { addView(textView(shown, 12f, p.textDim, mono = true)) },
        )))
        inner
    }
    return scroll
}
