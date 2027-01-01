package com.prism.githubclient.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.api.Repo

/**
 * 目标仓库多选器（DSH Go 分组卡行形态）：彩色首字母片 + 名称/描述 +
 * 选中胶囊，带搜索过滤、已选计数与全选当前/清空已选。
 *
 * 状态外置在 [RepoPickerState]：调用方 async 双遍渲染会多次重建本视图
 * （缓存遍/网络遍），已选集合与搜索词放状态对象里，重建后原样恢复，
 * 不丢勾选。扁平样式：分组卡显式去 elevation，全件无阴影。
 * 纯逻辑在 [RepoPickerLogic]，可单测（搜索过滤/计数/全选清空/顺序）。
 */

/** 多选状态：已选 fullName 集合（插入序）+ 搜索词 + 仓库列表顺序。 */
class RepoPickerState(
    val selected: MutableSet<String> = linkedSetOf(),
    var query: String = "",
) {
    /** 最近一次仓库列表的顺序（去重），推送目标按此序而非点选序。 */
    var orderedNames: List<String> = emptyList()
        private set

    fun rememberOrder(repos: List<Repo>) {
        orderedNames = repos.map { it.fullName }.distinct()
    }

    /** 切换单个仓库，返回切换后是否已选。 */
    fun toggle(fullName: String): Boolean =
        RepoPickerLogic.toggle(selected, fullName)

    /** 全选当前可见（过滤后）仓库，返回新增个数。 */
    fun selectAllVisible(visible: List<Repo>): Int =
        RepoPickerLogic.selectAllVisible(selected, visible)

    /** 清空全部已选（含被搜索过滤隐藏的），返回清除个数。 */
    fun clearAll(): Int = RepoPickerLogic.clearAll(selected)

    /** 已选目标按仓库列表顺序排列，列表外残留项按点选序附后。 */
    fun selectedInOrder(): List<String> =
        RepoPickerLogic.orderedSelected(selected, orderedNames)
}

/** 仓库多选纯逻辑：无 Android 依赖，单测直接覆盖。 */
object RepoPickerLogic {

    /**
     * 搜索匹配：空白分词、逐词 AND、大小写不敏感；词可命中
     * fullName/owner/name/描述/语言/topics/私有-公开。空查询全命中。
     */
    fun matches(repo: Repo, query: String): Boolean {
        val tokens = query.trim().lowercase()
            .split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return true
        val haystack = buildString {
            append(repo.fullName).append(' ')
            append(repo.owner).append(' ')
            append(repo.name).append(' ')
            repo.description?.let { append(it).append(' ') }
            repo.language?.let { append(it).append(' ') }
            repo.topics.forEach { append(it).append(' ') }
            append(if (repo.private) "私有 private" else "公开 public")
        }.lowercase()
        return tokens.all { it in haystack }
    }

    fun filter(repos: List<Repo>, query: String): List<Repo> =
        if (query.isBlank()) repos else repos.filter { matches(it, query) }

    /** 头像片首字母：仓库名首个字母/数字大写，次取 owner，兜底 R。 */
    fun initial(repo: Repo): String {
        val ch = repo.name.firstOrNull { it.isLetterOrDigit() }
            ?: repo.owner.firstOrNull { it.isLetterOrDigit() }
            ?: return "R"
        return ch.uppercase()
    }

    /** 头像片配色种子：同一仓库恒同色（chipColors 取模分档）。 */
    fun seed(repo: Repo): Int = repo.fullName.hashCode()

    fun toggle(selected: MutableSet<String>, fullName: String): Boolean =
        if (selected.remove(fullName)) false else {
            selected.add(fullName)
            true
        }

    /** 全选可见项，返回新增个数（已选的不重复计）。 */
    fun selectAllVisible(selected: MutableSet<String>, visible: List<Repo>): Int {
        var added = 0
        for (repo in visible) if (selected.add(repo.fullName)) added++
        return added
    }

    fun clearAll(selected: MutableSet<String>): Int {
        val removed = selected.size
        selected.clear()
        return removed
    }

    fun allVisibleSelected(selected: Set<String>, visible: List<Repo>): Boolean =
        visible.isNotEmpty() && visible.all { it.fullName in selected }

    /** 已选按仓库列表顺序，列表外项按原插入序附后；结果去重。 */
    fun orderedSelected(selected: Set<String>, orderedNames: List<String>): List<String> {
        val inOrder = orderedNames.distinct().filter { it in selected }
        val rest = selected.filter { it !in inOrder }
        return inOrder + rest
    }

    /** 计数表头：无过滤「已选 X / 共 Y 个仓库」，过滤中带显示数。 */
    fun headerText(selectedCount: Int, total: Int, visible: Int, query: String): String =
        if (query.isBlank()) {
            "已选 $selectedCount / 共 $total 个仓库"
        } else {
            "已选 $selectedCount 个 · 显示 $visible / $total 个仓库"
        }
}

/** 行背景：按压/聚焦雾灰，选中 accentSoft 实底，常态透明（扁平无阴影）。 */
private fun Context.repoPickerRowBg(p: Palette): StateListDrawable =
    StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), rounded(p.pressed, Palette.R_CARD))
        addState(intArrayOf(android.R.attr.state_focused), rounded(p.pressed, Palette.R_CARD))
        addState(intArrayOf(android.R.attr.state_selected), rounded(p.accentSoft, Palette.R_CARD))
        addState(intArrayOf(), rounded(Color.TRANSPARENT, Palette.R_CARD))
    }

/** 表头小胶囊动作（全选当前/清空已选/清除搜索）。 */
private fun Context.repoPickerActionPill(
    p: Palette, label: String, fg: Int, bg: Int, onClick: () -> Unit,
): TextView = textView(
    label, Palette.T_LABEL, fg, bold = true, gravity = Gravity.CENTER, maxLines = 1,
).apply {
    background = rounded(bg, Palette.R_PILL)
    minimumHeight = dp(36)
    setPadding(dp(12), dp(7), dp(12), dp(7))
    isClickable = true
    isFocusable = true
    contentDescription = label
    layoutParams = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT,
    ).apply { leftMargin = dp(Palette.SPACE_S) }
    setOnClickListener { onClick() }
}

private fun setActionEnabled(action: TextView, enabled: Boolean) {
    action.isEnabled = enabled
    action.isClickable = enabled
    action.alpha = if (enabled) 1f else 0.45f
}

/**
 * 仓库多选分组卡：搜索框 + 计数表头（全选当前/清空已选）+ 分组卡行。
 * 行整行可点切换；[state] 持有已选与搜索词，视图重建不丢状态。
 * [onSelectionChanged] 在每次选择变化后回调（默认无操作）。
 */
fun Context.repoPickerView(
    p: Palette,
    repos: List<Repo>,
    state: RepoPickerState,
    onSelectionChanged: () -> Unit = {},
): View {
    state.rememberOrder(repos)
    val total = repos.map { it.fullName }.distinct().size

    val root = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
        )
    }

    var render: () -> Unit = {}

    // 搜索行：输入框 + 有词时出现的清除胶囊
    val searchInput = input(p, "搜索仓库：名称 / 描述 / 语言")
    searchInput.contentDescription = "搜索目标仓库"
    searchInput.setText(state.query)
    if (state.query.isNotEmpty()) searchInput.setSelection(state.query.length)
    searchInput.layoutParams = LinearLayout.LayoutParams(
        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
    )
    val clearSearch = repoPickerActionPill(p, "清除搜索", p.textDim, p.surfaceMuted) {
        searchInput.setText("")
    }
    clearSearch.visibility = if (state.query.isBlank()) View.GONE else View.VISIBLE
    root.addView(LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(searchInput)
        addView(clearSearch)
    })

    // 计数表头：已选数 + 全选当前（过滤后可见）/ 清空已选（全部）
    val header = textView("", Palette.T_LABEL, p.text, bold = true, maxLines = 1).apply {
        layoutParams = LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
        )
    }
    val selectAll = repoPickerActionPill(p, "全选当前", p.accent, p.accentSoft) {
        if (state.selectAllVisible(RepoPickerLogic.filter(repos, state.query)) > 0) {
            onSelectionChanged()
        }
        render()
    }
    val clearAll = repoPickerActionPill(p, "清空已选", p.textDim, p.surfaceMuted) {
        if (state.clearAll() > 0) onSelectionChanged()
        render()
    }
    root.addView(LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(6), dp(10), dp(2), dp(8))
        addView(header)
        addView(selectAll)
        addView(clearAll)
    })

    val rowsHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    root.addView(rowsHolder)

    fun repoRow(repo: Repo): View {
        val checked = repo.fullName in state.selected
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(Palette.ROW_MIN_H)
            setPadding(dp(16), dp(12), dp(14), dp(12))
            background = repoPickerRowBg(p)
            isClickable = true
            isFocusable = true
            isSelected = checked
            // 分隔线缩进对齐文字起始（16 内边距 + 40 头像片 + 12 间距）
            tag = Palette.PAD_CARD_H + 40 + Palette.ICON_GAP
            contentDescription = repo.fullName +
                (if (checked) "，已选" else "，未选") +
                (if (repo.private) "，私有仓库" else "") +
                (if (checked) "，点击取消选择" else "，点击选择")
            setOnClickListener {
                state.toggle(repo.fullName)
                onSelectionChanged()
                render()
            }
        }
        // 彩色首字母片：chipColors(fullName 种子) 粉彩底 + 饱和前景
        val (chipBg, chipFg) = p.chipColors(RepoPickerLogic.seed(repo))
        row.addView(textView(
            RepoPickerLogic.initial(repo), Palette.T_HEADLINE, chipFg,
            bold = true, gravity = Gravity.CENTER, maxLines = 1,
        ).apply {
            background = rounded(chipBg, Palette.R_CHIP)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                .apply { rightMargin = dp(Palette.ICON_GAP) }
        })
        // 名称/描述/元信息列
        row.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
            )
            addView(LinearLayout(this@repoPickerView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(textView(repo.owner + "/", Palette.T_BODY, p.textFaint, maxLines = 1))
                addView(textView(repo.name, Palette.T_BODY, p.text, bold = true, maxLines = 1)
                    .apply {
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                    })
                addView(badge(
                    p, if (repo.private) "私有" else "公开",
                    if (repo.private) p.amberSoft else p.surfaceMuted,
                    if (repo.private) p.amber else p.textDim,
                ).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                    ).apply { leftMargin = dp(6) }
                })
            })
            if (!repo.description.isNullOrBlank()) {
                addView(textView(repo.description, Palette.T_CAPTION, p.textDim, maxLines = 2)
                    .apply { setPadding(0, dp(3), 0, 0) })
            }
            val meta = mutableListOf<String>()
            if (!repo.language.isNullOrBlank()) meta.add(repo.language)
            meta.add("★ ${repo.stars}")
            meta.add("⑂ ${repo.forks}")
            relativeTime(repo.updatedAt).takeIf { it.isNotEmpty() }?.let { meta.add(it) }
            addView(textView(
                meta.joinToString("  ·  "), Palette.T_CAPTION, p.textFaint, maxLines = 1,
            ).apply { setPadding(0, dp(5), 0, 0) })
        })
        // 选中胶囊：已选 accentSoft+对勾，未选弱色「选择」
        row.addView(badge(
            p, if (checked) "✓ 已选" else "选择",
            if (checked) p.accentSoft else p.surfaceMuted,
            if (checked) p.accent else p.textDim,
        ).apply {
            setPadding(dp(10), dp(5), dp(10), dp(5))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { leftMargin = dp(10) }
        })
        return row
    }

    render = {
        val visible = RepoPickerLogic.filter(repos, state.query)
        header.text = RepoPickerLogic.headerText(
            state.selected.size, total, visible.size, state.query,
        )
        setActionEnabled(
            selectAll, !RepoPickerLogic.allVisibleSelected(state.selected, visible),
        )
        setActionEnabled(clearAll, state.selected.isNotEmpty())
        clearSearch.visibility = if (state.query.isBlank()) View.GONE else View.VISIBLE
        rowsHolder.removeAllViews()
        val rows: List<View> = if (visible.isEmpty()) {
            listOf(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(16), dp(16), dp(16))
                tag = Palette.PAD_CARD_H
                addView(textView(
                    "没有匹配「${state.query.trim()}」的仓库",
                    Palette.T_BODY, p.textDim, maxLines = 2,
                ))
                addView(textView(
                    "换个关键词，或清除搜索查看全部仓库。",
                    Palette.T_CAPTION, p.textFaint,
                ).apply { setPadding(0, dp(3), 0, 0) })
            })
        } else {
            visible.map { repoRow(it) }
        }
        rowsHolder.addView(groupCard(p, rows).apply {
            elevation = 0f // 扁平：去分组卡默认阴影
            (layoutParams as? LinearLayout.LayoutParams)?.bottomMargin = 0
        })
    }

    // 先回填搜索词再挂监听，避免初值触发一轮无谓重绘
    searchInput.addTextChangedListener(object : TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
        override fun afterTextChanged(s: Editable?) {
            state.query = s?.toString() ?: ""
            render()
        }
    })
    render()
    return root
}
