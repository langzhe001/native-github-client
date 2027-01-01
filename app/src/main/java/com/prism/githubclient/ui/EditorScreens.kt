package com.prism.githubclient.ui

import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.text.Editable
import android.text.InputType
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.createOrUpdateFile
import com.prism.githubclient.api.dispatchWorkflow
import com.prism.githubclient.api.fileSha
import com.prism.githubclient.api.workflows
import com.prism.githubclient.core.CloudRun
import com.prism.githubclient.core.CodeView
import com.prism.githubclient.core.EditorLogic
import com.prism.githubclient.core.SpanType
import java.io.File

/**
 * 原生编辑器 IDE-1（v0.26.0）：多标签、文件树（本地工作区 / 外部目录 /
 * 仓库同步）、语法高亮、补全、查找替换、工具栏符号键、自动保存与草稿恢复、
 * 液态玻璃 UI。语言运行时下载中心不在本期。
 * 会话跨页面保留（单例），脏文档与草稿落 noBackupFilesDir 防丢。
 */
private object EditorSessionStore {
    var session: EditorLogic.Session = EditorLogic.Session()
    var loaded: Boolean = false
    var scratchSeq: Int = 0
}

private class EditorColors(dark: Boolean) {
    val keyword = if (dark) Color.rgb(255, 123, 114) else Color.rgb(207, 34, 46)
    val string = if (dark) Color.rgb(165, 214, 255) else Color.rgb(10, 48, 105)
    val comment = if (dark) Color.rgb(139, 148, 158) else Color.rgb(110, 119, 129)
    val number = if (dark) Color.rgb(121, 192, 255) else Color.rgb(5, 80, 174)
    val type = if (dark) Color.rgb(255, 166, 87) else Color.rgb(150, 75, 0)
    val function = if (dark) Color.rgb(210, 168, 255) else Color.rgb(130, 80, 223)
    val annotation = if (dark) Color.rgb(126, 231, 135) else Color.rgb(17, 99, 41)
    val findBg = if (dark) Color.rgb(120, 96, 20) else Color.rgb(255, 235, 150)

    fun of(t: SpanType): Int = when (t) {
        SpanType.KEYWORD -> keyword
        SpanType.STRING -> string
        SpanType.COMMENT -> comment
        SpanType.NUMBER -> number
        SpanType.TYPE -> type
        SpanType.FUNCTION -> function
        SpanType.ANNOTATION -> annotation
        SpanType.PROPERTY -> number
    }
}

fun MainActivity.editorView(initial: EditorLogic.Doc? = null): View {
    val controller = EditorController(this)
    return controller.build(initial)
}

/** 从仓库文件页打开编辑器（内容与 sha 由编辑器异步拉取）。 */
fun MainActivity.openRepoFileInEditor(repo: Repo, path: String) {
    val doc = EditorLogic.Doc(
        key = EditorLogic.repoKey(repo.owner, repo.name, repo.defaultBranch, path),
        title = path.substringAfterLast('/'),
        kind = EditorLogic.DocKind.REPO_FILE,
        locator = path,
        repoOwner = repo.owner,
        repoName = repo.name,
        branch = repo.defaultBranch,
    )
    push("编辑器") { editorView(doc) }
}

private class EditorController(private val act: MainActivity) {
    private val p get() = act.p
    private val handler = Handler(Looper.getMainLooper())
    private val histories = mutableMapOf<String, EditorLogic.History>()
    private var programmatic = false
    private var lastEditMs = 0L
    private var saving = false
    private var lastDirtyKeys: Set<String> = emptySet()

    private lateinit var tabRow: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var edit: EditText
    private lateinit var gutter: TextView
    private lateinit var treePanel: LinearLayout
    private lateinit var treeList: LinearLayout
    private lateinit var treePathText: TextView
    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var replaceInput: EditText
    private lateinit var findCount: TextView
    private lateinit var completionRow: LinearLayout
    private lateinit var completionScroll: HorizontalScrollView

    private var findOpts = EditorLogic.FindOptions()
    private var hits: List<EditorLogic.Hit> = emptyList()
    private var hitIndex = -1

    private enum class TreeMode { LOCAL, SAF, REPO }
    private var treeMode = TreeMode.LOCAL
    private var localDir: File = workspaceDir()
    private var safTreeUri: Uri? = null
    private var safStack = mutableListOf<Pair<String, String>>() // docId to name
    private var repoPick: Repo? = null
    private var repoPath: String = ""

    private fun workspaceDir(): File =
        File(act.filesDir, "editor-workspace").apply { mkdirs() }

    private fun draftsFile(): File = File(act.noBackupFilesDir, "editor-drafts.json")

    private fun session() = EditorSessionStore.session
    private fun setSession(s: EditorLogic.Session) { EditorSessionStore.session = s }
    private fun activeDoc(): EditorLogic.Doc? = session().activeDoc

    fun build(initial: EditorLogic.Doc?): View {
        loadDraftsOnce()
        if (initial != null) setSession(EditorLogic.open(session(), initial))
        if (session().docs.isEmpty()) newScratch()

        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.bgGradient(p)
        }
        // 标签栏：悬浮玻璃胶囊条（DSH 悬浮层），雾底之上
        tabRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(8), act.dp(6), act.dp(8), act.dp(6))
        }
        root.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            background = act.floatingGlass(p, Palette.R_BAR)
            elevation = act.dp(p.barElevationDp).toFloat()
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                leftMargin = act.dp(Palette.PAD_PAGE)
                rightMargin = act.dp(Palette.PAD_PAGE)
                topMargin = act.dp(6)
            }
            addView(tabRow)
        })
        // 工具栏
        root.addView(toolbar())
        statusText = act.textView("", Palette.T_CAPTION, p.textFaint).apply {
            setPadding(act.dp(20), 0, act.dp(20), act.dp(4))
        }
        root.addView(statusText)
        // 查找替换栏
        findBar = buildFindBar()
        root.addView(findBar)
        // 主体：编辑区 + 文件树浮层
        val body = FrameLayout(act)
        body.addView(buildEditorArea(), FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        treePanel = buildTreePanel()
        body.addView(treePanel)
        root.addView(body, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
        ))
        // 补全候选
        completionRow = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(Palette.PAD_PAGE), act.dp(4), act.dp(Palette.PAD_PAGE), act.dp(2))
        }
        completionScroll = HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(completionRow)
        }
        root.addView(completionScroll)
        // 符号键栏
        root.addView(symbolBar())

        refreshTabs()
        showActiveDoc(loadIfNeeded = true)
        refreshTree()
        return root
    }

    // ---------- 构建小件 ----------

    private fun pill(
        label: String, selected: Boolean = false, accent: Boolean = false,
        onClick: () -> Unit,
    ): TextView =
        act.textView(
            label, Palette.T_LABEL,
            when {
                accent -> p.onAccent
                selected -> p.accent
                else -> p.text
            },
            bold = selected || accent, gravity = Gravity.CENTER, maxLines = 1,
        ).apply {
            background = when {
                accent -> act.rounded(p.accent, Palette.R_PILL)
                selected -> act.rounded(p.accentSoft, Palette.R_PILL)
                else -> act.rounded(p.surface, Palette.R_PILL, p.divider)
            }
            minimumHeight = act.dp(40)
            setPadding(act.dp(14), act.dp(8), act.dp(14), act.dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = act.dp(7); bottomMargin = act.dp(6) }
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { onClick() }
        }

    /** 底部弹层骨架（与 Widgets.confirm 同形态）：悬浮玻璃面 + 抓手 + 标题。 */
    private fun editorSheet(title: String, content: LinearLayout) {
        val sheet = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.floatingGlass(p, 28)
            elevation = act.dp(p.barElevationDp).toFloat()
            clipToOutline = true
            setPadding(act.dp(20), act.dp(10), act.dp(20), act.dp(20))
            addView(View(act).apply {
                background = act.rounded(p.textFaint, Palette.R_PILL)
                layoutParams = LinearLayout.LayoutParams(act.dp(40), act.dp(4)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    bottomMargin = act.dp(14)
                }
            })
            addView(act.textView(title, Palette.T_HEADLINE, p.text, bold = true))
            addView(act.spacer(Palette.SPACE_M))
            addView(content)
        }
        val dialog = Dialog(act)
        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT),
            )
            setLayout(
                android.view.WindowManager.LayoutParams.MATCH_PARENT,
                android.view.WindowManager.LayoutParams.WRAP_CONTENT,
            )
            setGravity(Gravity.BOTTOM)
        }
        (sheet.layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
            leftMargin = act.dp(12); rightMargin = act.dp(12); bottomMargin = act.dp(12)
        }
        // 内容里的按钮需要关弹层：统一挂 tag 供下方 helper 取用
        content.tag = dialog
        dialog.show()
    }

    /** 输入弹层：说明 + 输入框 + 主/次按钮（替代系统 AlertDialog）。 */
    private fun editorInputSheet(
        title: String, message: String?, input: EditText,
        confirmLabel: String, onConfirm: () -> Unit,
    ) {
        lateinit var dialog: Dialog
        val content = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            if (!message.isNullOrBlank()) {
                addView(act.textView(message, Palette.T_BODY_SMALL, p.textDim))
                addView(act.spacer(Palette.SPACE_M))
            }
            input.detachFromParent()
            addView(input)
            addView(act.spacer(Palette.SPACE_L))
            addView(act.accentButton(p, confirmLabel) {
                dialog.dismiss()
                onConfirm()
            })
            addView(act.outlineButton(p, "取消") { dialog.dismiss() })
        }
        editorSheet(title, content)
        dialog = content.tag as Dialog
    }

    /** 列表弹层：分组白卡行（彩色片 + 标题 + chevron）+ 取消。 */
    private fun editorListSheet(
        title: String, items: List<String>, onPick: (Int) -> Unit,
    ) {
        lateinit var dialog: Dialog
        val rows = items.mapIndexed { i, label ->
            act.navRow(p, R.drawable.ic_file, label) {
                dialog.dismiss()
                onPick(i)
            }
        }
        val content = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(ScrollView(act).apply {
                addView(act.groupCard(p, rows))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            })
            addView(act.outlineButton(p, "取消") { dialog.dismiss() })
        }
        editorSheet(title, content)
        dialog = content.tag as Dialog
    }

    private fun toolbar(): View {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(Palette.PAD_PAGE), act.dp(8), act.dp(Palette.PAD_PAGE), act.dp(2))
        }
        row.addView(pill("文件树") {
            treePanel.visibility =
                if (treePanel.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (treePanel.visibility == View.VISIBLE) refreshTree()
        })
        row.addView(pill("新建") { newScratch(); refreshTabs(); showActiveDoc(false) })
        row.addView(pill("保存", accent = true) { saveActive(manual = true) })
        row.addView(pill("查找") {
            findBar.visibility =
                if (findBar.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            if (findBar.visibility == View.VISIBLE) findInput.requestFocus()
        })
        row.addView(pill("撤销") { undoRedo(undo = true) })
        row.addView(pill("重做") { undoRedo(undo = false) })
        row.addView(pill("注释") { applyEdit { doc, text, cursor ->
            EditorLogic.toggleLineComment(text, cursor, doc.language) } })
        row.addView(pill("复制行") { applyEdit { _, text, cursor ->
            EditorLogic.duplicateLine(text, cursor) } })
        row.addView(pill("上移行") { applyEdit { _, text, cursor ->
            EditorLogic.moveLine(text, cursor, up = true) } })
        row.addView(pill("下移行") { applyEdit { _, text, cursor ->
            EditorLogic.moveLine(text, cursor, up = false) } })
        row.addView(pill("格式化") { formatActive() })
        row.addView(pill("检查") { checkActive() })
        row.addView(pill("云端运行") { cloudRunActive() })
        row.addView(pill("同步") { syncActive() })
        row.addView(pill("更多") { moreMenu() })
        return HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun buildEditorArea(): View {
        val wrap = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            background = act.contentCardBg(p, Palette.R_CARD)
            elevation = act.dp(p.cardElevationDp).toFloat()
            clipToOutline = true
            val m = act.dp(Palette.PAD_PAGE)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ).apply { setMargins(m, 0, m, act.dp(6)) }
            setPadding(act.dp(4), act.dp(10), act.dp(8), act.dp(10))
        }
        gutter = TextView(act).apply {
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTextColor(p.textFaint)
            gravity = Gravity.TOP or Gravity.END
            setPadding(act.dp(6), 0, act.dp(8), 0)
            setLineSpacing(0f, 1.25f)
        }
        edit = EditText(act).apply {
            textSize = 13.5f
            typeface = Typeface.MONOSPACE
            setTextColor(p.text)
            setHintTextColor(p.textFaint)
            hint = "在此编辑…"
            background = null
            gravity = Gravity.TOP or Gravity.START
            setLineSpacing(0f, 1.25f)
            setHorizontallyScrolling(true)
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f,
            )
        }
        edit.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            gutter.scrollTo(0, scrollY)
        }
        edit.addTextChangedListener(object : TextWatcher {
            private var beforeText = ""
            private var beforeCursor = 0
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                if (!programmatic) {
                    beforeText = s?.toString() ?: ""
                    beforeCursor = edit.selectionStart.coerceAtLeast(0)
                }
            }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (programmatic) return
                val doc = activeDoc() ?: return
                historyOf(doc.key).push(
                    EditorLogic.Snapshot(beforeText, beforeCursor),
                    System.currentTimeMillis(),
                )
                onDocEdited(doc.key, s?.toString() ?: "", edit.selectionStart)
            }
        })
        edit.setOnClickListener { updateStatus(); updateCompletions() }
        wrap.addView(gutter)
        wrap.addView(View(act).apply {
            setBackgroundColor(p.divider)
            layoutParams = LinearLayout.LayoutParams(
                act.hairlinePx(), LinearLayout.LayoutParams.MATCH_PARENT,
            ).apply { rightMargin = act.dp(8) }
        })
        wrap.addView(edit)
        return wrap
    }

    private fun symbolBar(): View {
        val row = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(act.dp(8), act.dp(6), act.dp(8), act.dp(0))
        }
        for (key in EditorLogic.symbolKeys) {
            row.addView(pill(key) {
                val doc = activeDoc() ?: return@pill
                historyOf(doc.key).pushDiscrete(
                    EditorLogic.Snapshot(edit.text.toString(), edit.selectionStart),
                    System.currentTimeMillis(),
                )
                val r = EditorLogic.insertSymbol(
                    edit.text.toString(),
                    edit.selectionStart.coerceAtLeast(0),
                    edit.selectionEnd.coerceAtLeast(0),
                    key,
                )
                setEditText(r.text, r.cursor)
                onDocEdited(doc.key, r.text, r.cursor)
            })
        }
        return HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            background = act.floatingGlass(p, Palette.R_BAR)
            elevation = act.dp(p.barElevationDp).toFloat()
            clipToOutline = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                leftMargin = act.dp(Palette.PAD_PAGE)
                rightMargin = act.dp(Palette.PAD_PAGE)
                bottomMargin = act.dp(12)
            }
            addView(row)
        }
    }

    private fun buildFindBar(): LinearLayout {
        val bar = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            background = act.contentCardBg(p, Palette.R_CARD)
            elevation = act.dp(p.cardElevationDp).toFloat()
            clipToOutline = true
            setPadding(act.dp(16), act.dp(12), act.dp(16), act.dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                leftMargin = act.dp(Palette.PAD_PAGE)
                rightMargin = act.dp(Palette.PAD_PAGE)
                bottomMargin = act.dp(Palette.GAP_CARD)
            }
        }
        findInput = act.input(p, "查找")
        replaceInput = act.input(p, "替换为")
        findCount = act.textView("", Palette.T_CAPTION, p.textDim)
        bar.addView(act.fieldLabel(p, "查找"))
        bar.addView(findInput)
        bar.addView(act.fieldLabel(p, "替换为"))
        bar.addView(replaceInput)
        bar.addView(act.spacer(Palette.SPACE_M))
        val actions = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        actions.addView(pill("下一个", accent = true) { gotoHit(forward = true) })
        actions.addView(pill("上一个") { gotoHit(forward = false) })
        actions.addView(pill("替换") { replaceCurrent() })
        actions.addView(pill("全部替换") { replaceAllHits() })
        bar.addView(HorizontalScrollView(act).apply {
            isHorizontalScrollBarEnabled = false
            addView(actions)
        })
        val opts = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        lateinit var casePill: TextView
        lateinit var wordPill: TextView
        lateinit var regexPill: TextView
        fun refreshOptPills() {
            fun style(view: TextView, label: String, on: Boolean) {
                view.text = label + if (on) " 开" else ""
                view.setTextColor(if (on) p.accent else p.text)
                view.background = if (on) act.rounded(p.accentSoft, Palette.R_PILL)
                    else act.rounded(p.surface, Palette.R_PILL, p.divider)
            }
            style(casePill, "大小写", findOpts.caseSensitive)
            style(wordPill, "全词", findOpts.wholeWord)
            style(regexPill, "正则", findOpts.regex)
        }
        casePill = pill("大小写") {
            findOpts = findOpts.copy(caseSensitive = !findOpts.caseSensitive)
            refreshOptPills(); runFind()
        }
        wordPill = pill("全词") {
            findOpts = findOpts.copy(wholeWord = !findOpts.wholeWord)
            refreshOptPills(); runFind()
        }
        regexPill = pill("正则") {
            findOpts = findOpts.copy(regex = !findOpts.regex)
            refreshOptPills(); runFind()
        }
        opts.addView(casePill); opts.addView(wordPill); opts.addView(regexPill)
        opts.addView(findCount)
        bar.addView(opts)
        findInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(s: Editable?) { runFind() }
        })
        return bar
    }

    private fun buildTreePanel(): LinearLayout {
        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = act.floatingGlass(p, Palette.R_CARD)
            elevation = act.dp(p.barElevationDp).toFloat()
            clipToOutline = true
            visibility = View.GONE
            setPadding(act.dp(14), act.dp(12), act.dp(14), act.dp(12))
            val m = act.dp(Palette.PAD_PAGE)
            layoutParams = FrameLayout.LayoutParams(
                act.dp(300), FrameLayout.LayoutParams.MATCH_PARENT, Gravity.START,
            ).apply { setMargins(m, 0, 0, act.dp(6)) }
        }
        panel.addView(act.textView("文件树", Palette.T_HEADLINE, p.text, bold = true))
        panel.addView(act.spacer(Palette.SPACE_M))
        panel.addView(act.segmentedControl(
            p, listOf("本地", "仓库", "外部"),
            when (treeMode) {
                TreeMode.LOCAL -> 0
                TreeMode.REPO -> 1
                TreeMode.SAF -> 2
            },
        ) { idx ->
            treeMode = when (idx) {
                0 -> TreeMode.LOCAL
                1 -> TreeMode.REPO
                else -> TreeMode.SAF
            }
            refreshTree()
        })
        treePathText = act.textView("", Palette.T_CAPTION, p.textDim, mono = true).apply {
            setPadding(act.dp(4), act.dp(2), act.dp(4), act.dp(8))
        }
        panel.addView(treePathText)
        treeList = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        panel.addView(ScrollView(act).apply {
            addView(treeList)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f,
            )
        })
        return panel
    }

    private fun treeRowView(label: String, isDir: Boolean, onClick: () -> Unit): View {
        val iconRes = if (isDir) R.drawable.ic_folder else R.drawable.ic_file
        val (chipBg, chipFg) = p.chipColors(iconRes)
        return LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = act.dp(48)
            setPadding(act.dp(8), act.dp(6), act.dp(6), act.dp(6))
            background = act.rowPressedBg(p, Palette.R_ROW)
            isClickable = true
            isFocusable = true
            contentDescription = label
            setOnClickListener { onClick() }
            addView(LinearLayout(act).apply {
                gravity = Gravity.CENTER
                background = act.rounded(chipBg, Palette.R_CHIP)
                layoutParams = LinearLayout.LayoutParams(
                    act.dp(Palette.ICON_CHIP), act.dp(Palette.ICON_CHIP),
                ).apply { rightMargin = act.dp(Palette.ICON_GAP) }
                addView(ImageView(act).apply {
                    setImageResource(iconRes)
                    setColorFilter(chipFg)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    layoutParams = LinearLayout.LayoutParams(
                        act.dp(Palette.ICON), act.dp(Palette.ICON),
                    )
                })
            })
            addView(act.textView(label, Palette.T_BODY, p.text, maxLines = 1).apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                )
            })
            if (isDir) {
                addView(act.textView("›", 20f, p.textFaint).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                })
            }
        }
    }

    private fun treeRow(label: String, isDir: Boolean, onClick: () -> Unit) {
        treeList.addView(treeRowView(label, isDir, onClick))
    }

    private fun refreshTree() {
        if (!::treeList.isInitialized) return
        treeList.removeAllViews()
        when (treeMode) {
            TreeMode.LOCAL -> refreshLocalTree()
            TreeMode.SAF -> refreshSafTree()
            TreeMode.REPO -> refreshRepoTree()
        }
    }

    private fun refreshLocalTree() {
        val root = workspaceDir()
        val rel = localDir.relativeToOrNull(root)?.path ?: ""
        treePathText.text = "本地工作区" + if (rel.isEmpty()) "" else " / $rel"
        if (localDir != root) {
            treeRow(".. 上级", true) {
                localDir = localDir.parentFile ?: root
                refreshTree()
            }
        }
        val entries = (localDir.listFiles() ?: emptyArray()).map {
            EditorLogic.TreeEntry(it.name, it.isDirectory, it.length())
        }
        for (e in EditorLogic.sortTree(entries, showHidden = true)) {
            treeRow(e.name, e.isDir) {
                val f = File(localDir, e.name)
                if (e.isDir) {
                    localDir = f
                    refreshTree()
                } else {
                    openLocalFile(f)
                }
            }
        }
        treeList.addView(act.spacer(8))
        treeList.addView(pill("新建文件") { promptName("新建文件", "文件名，如 Main.kt") { name ->
            val f = File(localDir, name)
            if (f.exists()) { act.toast("已存在：$name"); return@promptName }
            f.writeText("")
            refreshTree()
            openLocalFile(f)
        } })
        treeList.addView(pill("新建文件夹") { promptName("新建文件夹", "文件夹名") { name ->
            File(localDir, name).mkdirs()
            refreshTree()
        } })
        treeList.addView(act.textView(
            "长按文件行删除；自动保存开启（停笔 2 秒落盘）",
            12f, p.textFaint,
        ).apply { setPadding(act.dp(6), act.dp(8), act.dp(6), 0) })
        // 长按删除：给文件行挂长按（重建行时统一处理简化为删除模式按钮）
        treeList.addView(pill("删除文件…") {
            val files = (localDir.listFiles() ?: emptyArray()).filter { it.isFile }
            if (files.isEmpty()) { act.toast("当前目录无文件"); return@pill }
            editorListSheet("删除本地文件", files.map { it.name }) { i ->
                val f = files[i]
                act.confirm("删除文件", "删除 ${f.name}？此操作不可恢复。", "删除") {
                    f.delete()
                    refreshTree()
                }
            }
        })
    }

    private fun openLocalFile(f: File) {
        if (f.length() > EditorLogic.MAX_EDIT_BYTES) {
            act.toast("文件过大（${f.length() / 1024}KB），编辑器上限 2MB")
            return
        }
        val bytes = f.readBytes()
        if (EditorLogic.looksBinary(bytes)) {
            act.toast("二进制文件，不能在编辑器打开")
            return
        }
        val rel = f.relativeTo(workspaceDir()).path
        val text = bytes.toString(Charsets.UTF_8)
        setSession(EditorLogic.open(session(), EditorLogic.Doc(
            key = EditorLogic.localKey(rel), title = f.name,
            kind = EditorLogic.DocKind.LOCAL_FILE, locator = rel,
            text = text, savedText = text,
        )))
        treePanel.visibility = View.GONE
        refreshTabs()
        showActiveDoc(loadIfNeeded = false)
    }

    private fun refreshSafTree() {
        val treeUri = safTreeUri
        if (treeUri == null) {
            treePathText.text = "外部目录（系统文件选择器授权）"
            treeList.addView(pill("选择外部目录") {
                act.pickTree { uris ->
                    val uri = uris.firstOrNull() ?: return@pickTree
                    try {
                        act.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    } catch (_: Exception) { /* 部分提供方不支持持久授权 */ }
                    safTreeUri = uri
                    safStack = mutableListOf(
                        DocumentsContract.getTreeDocumentId(uri) to "外部目录",
                    )
                    refreshTree()
                }
            })
            return
        }
        treePathText.text = safStack.joinToString(" / ") { it.second }
        if (safStack.size > 1) {
            treeRow(".. 上级", true) {
                safStack.removeAt(safStack.lastIndex)
                refreshTree()
            }
        }
        val parentId = safStack.last().first
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
            treeUri, parentId,
        )
        val entries = mutableListOf<Triple<String, String, Boolean>>()
        try {
            act.contentResolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    entries.add(Triple(
                        c.getString(0) ?: continue,
                        c.getString(1) ?: "",
                        c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR,
                    ))
                }
            }
        } catch (e: Exception) {
            treeList.addView(act.textView("读取失败：${e.message}", 13f, p.danger))
            return
        }
        val sorted = entries.sortedWith(
            compareByDescending<Triple<String, String, Boolean>> { it.third }
                .thenBy { it.second.lowercase() },
        )
        for ((docId, name, isDir) in sorted) {
            treeRow(name, isDir) {
                if (isDir) {
                    safStack.add(docId to name)
                    refreshTree()
                } else {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(
                        treeUri, docId,
                    )
                    openSafFile(docUri, name)
                }
            }
        }
        treeList.addView(pill("换一个外部目录") {
            safTreeUri = null
            safStack.clear()
            refreshTree()
        })
    }

    private fun openSafFile(uri: Uri, name: String) {
        Thread {
            try {
                val bytes = act.contentResolver.openInputStream(uri)?.use {
                    it.readBytes()
                } ?: throw IllegalStateException("无法读取文件")
                act.runOnUiThread {
                    if (bytes.size > EditorLogic.MAX_EDIT_BYTES) {
                        act.toast("文件过大，编辑器上限 2MB")
                        return@runOnUiThread
                    }
                    if (EditorLogic.looksBinary(bytes)) {
                        act.toast("二进制文件，不能在编辑器打开")
                        return@runOnUiThread
                    }
                    val text = bytes.toString(Charsets.UTF_8)
                    setSession(EditorLogic.open(session(), EditorLogic.Doc(
                        key = EditorLogic.safKey(uri.toString()), title = name,
                        kind = EditorLogic.DocKind.SAF_FILE,
                        locator = uri.toString(), text = text, savedText = text,
                    )))
                    treePanel.visibility = View.GONE
                    refreshTabs()
                    showActiveDoc(loadIfNeeded = false)
                }
            } catch (e: Exception) {
                act.runOnUiThread { act.toast("打开失败：${e.message}") }
            }
        }.start()
    }

    private fun refreshRepoTree() {
        val repo = repoPick
        if (repo == null) {
            treePathText.text = "选择仓库（保存即提交到默认分支）"
            treeList.addView(act.textView("加载我的仓库…", 13f, p.textDim))
            Thread {
                try {
                    val page = act.api.myRepos()
                    act.runOnUiThread {
                        if (treeMode != TreeMode.REPO || repoPick != null) {
                            return@runOnUiThread
                        }
                        treeList.removeAllViews()
                        for (r in page.items) {
                            treeRow(r.fullName, true) {
                                repoPick = r
                                repoPath = ""
                                refreshTree()
                            }
                        }
                    }
                } catch (e: Exception) {
                    act.runOnUiThread {
                        treeList.removeAllViews()
                        treeList.addView(act.textView(
                            "加载失败：${e.message}", 13f, p.danger,
                        ))
                    }
                }
            }.start()
            return
        }
        treePathText.text = "${repo.fullName}@${repo.defaultBranch}" +
            if (repoPath.isEmpty()) "" else " / $repoPath"
        treeRow("切换仓库", true) {
            repoPick = null
            repoPath = ""
            refreshTree()
        }
        if (repoPath.isNotEmpty()) {
            treeRow(".. 上级", true) {
                repoPath = repoPath.substringBeforeLast('/', "")
                refreshTree()
            }
        }
        val holder = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        treeList.addView(holder)
        act.async(holder) {
            val items = act.api.contents(
                repo.owner, repo.name, repoPath, repo.defaultBranch,
            )
            val inner = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            val entries = items.map {
                EditorLogic.TreeEntry(it.name, it.type == "dir", it.size)
            }
            val byName = items.associateBy { it.name }
            for (e in EditorLogic.sortTree(entries, showHidden = true)) {
                val item = byName[e.name] ?: continue
                inner.addView(treeRowView(item.name, item.type == "dir") {
                    if (item.type == "dir") {
                        repoPath = item.path
                        refreshTree()
                    } else {
                        openRepoDoc(repo, item.path)
                    }
                })
            }
            if (items.isEmpty()) {
                inner.addView(act.textView("空目录", 13f, p.textDim))
            }
            inner
        }
        treeList.addView(pill("新建仓库文件") {
            promptName("新建仓库文件", "仓库内路径，如 docs/note.md", allowPath = true) { path ->
                val clean = path.trim().trimStart('/')
                if (clean.isEmpty()) return@promptName
                val full = if (repoPath.isEmpty()) clean else "$repoPath/$clean"
                setSession(EditorLogic.open(session(), EditorLogic.Doc(
                    key = EditorLogic.repoKey(
                        repo.owner, repo.name, repo.defaultBranch, full,
                    ),
                    title = full.substringAfterLast('/'),
                    kind = EditorLogic.DocKind.REPO_FILE,
                    locator = full, repoOwner = repo.owner, repoName = repo.name,
                    branch = repo.defaultBranch, sha = "new",
                    text = "", savedText = "\u0000new",
                )))
                treePanel.visibility = View.GONE
                refreshTabs()
                showActiveDoc(loadIfNeeded = false)
            }
        })
    }

    private fun openRepoDoc(repo: Repo, path: String) {
        setSession(EditorLogic.open(session(), EditorLogic.Doc(
            key = EditorLogic.repoKey(repo.owner, repo.name, repo.defaultBranch, path),
            title = path.substringAfterLast('/'),
            kind = EditorLogic.DocKind.REPO_FILE,
            locator = path, repoOwner = repo.owner, repoName = repo.name,
            branch = repo.defaultBranch,
        )))
        treePanel.visibility = View.GONE
        refreshTabs()
        showActiveDoc(loadIfNeeded = true)
    }

    // ---------- 标签与文档呈现 ----------

    private fun refreshTabs() {
        if (!::tabRow.isInitialized) return
        tabRow.removeAllViews()
        val s = session()
        s.docs.forEachIndexed { idx, doc ->
            val selected = idx == s.active
            val tab = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = if (selected) act.rounded(p.accentSoft, Palette.R_PILL)
                    else act.rounded(p.surface, Palette.R_PILL, p.divider)
                minimumHeight = act.dp(40)
                setPadding(act.dp(14), act.dp(8), act.dp(8), act.dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { rightMargin = act.dp(7) }
                isClickable = true
                setOnClickListener {
                    if (idx != session().active) {
                        persistActiveCursor()
                        setSession(EditorLogic.activate(session(), idx))
                        refreshTabs()
                        showActiveDoc(loadIfNeeded = true)
                    }
                }
            }
            tab.addView(act.textView(
                EditorLogic.tabLabel(doc), Palette.T_LABEL,
                if (selected) p.accent else p.text, bold = selected, maxLines = 1,
            ))
            tab.addView(act.textView("×", 15f, p.textFaint).apply {
                setPadding(act.dp(8), 0, act.dp(4), 0)
                isClickable = true
                setOnClickListener { closeTab(idx) }
            })
            tabRow.addView(tab)
        }
        tabRow.addView(pill("+") {
            newScratch()
            refreshTabs()
            showActiveDoc(loadIfNeeded = false)
        })
    }

    private fun closeTab(idx: Int) {
        val doc = session().docs.getOrNull(idx) ?: return
        fun doClose() {
            histories.remove(doc.key)
            setSession(EditorLogic.close(session(), idx))
            if (session().docs.isEmpty()) newScratch()
            saveDrafts()
            refreshTabs()
            showActiveDoc(loadIfNeeded = true)
        }
        if (doc.dirty) {
            act.confirm(
                "关闭标签",
                "「${doc.title}」有未保存修改，关闭将丢弃（草稿同步清除）。",
                "丢弃并关闭",
            ) { doClose() }
        } else {
            doClose()
        }
    }

    private fun newScratch() {
        EditorSessionStore.scratchSeq++
        val n = EditorSessionStore.scratchSeq
        setSession(EditorLogic.open(session(), EditorLogic.Doc(
            key = EditorLogic.scratchKey(n),
            title = "未命名$n.txt",
            kind = EditorLogic.DocKind.SCRATCH,
            text = "", savedText = "",
        )))
    }

    private fun persistActiveCursor() {
        val doc = activeDoc() ?: return
        setSession(EditorLogic.updateDoc(session(), doc.key) {
            it.copy(cursor = edit.selectionStart.coerceAtLeast(0))
        })
    }

    private fun showActiveDoc(loadIfNeeded: Boolean) {
        val doc = activeDoc() ?: return
        setEditText(doc.text, doc.cursor)
        updateGutter()
        updateStatus()
        applyHighlight()
        updateCompletions()
        if (loadIfNeeded && doc.kind == EditorLogic.DocKind.REPO_FILE &&
            doc.sha.isEmpty()
        ) {
            loadRepoDoc(doc)
        }
    }

    private fun loadRepoDoc(doc: EditorLogic.Doc) {
        statusText.text = "正在拉取 ${doc.repoOwner}/${doc.repoName} ${doc.locator}…"
        Thread {
            try {
                val text = act.api.fileText(
                    doc.repoOwner, doc.repoName, doc.locator, doc.branch,
                )
                val sha = act.api.fileSha(
                    doc.repoOwner, doc.repoName, doc.locator, doc.branch,
                ) ?: ""
                act.runOnUiThread {
                    val current = session().docs.firstOrNull { it.key == doc.key }
                        ?: return@runOnUiThread
                    if (current.dirty) {
                        statusText.text = "远端已拉取，但本地有未保存修改，未覆盖"
                        return@runOnUiThread
                    }
                    setSession(EditorLogic.updateDoc(session(), doc.key) {
                        it.copy(text = text, savedText = text, sha = sha)
                    })
                    if (activeDoc()?.key == doc.key) {
                        setEditText(text, 0)
                        updateGutter()
                        updateStatus()
                        applyHighlight()
                        refreshTabs()
                    }
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    statusText.text = "拉取失败：${e.message}"
                }
            }
        }.start()
    }

    private fun setEditText(text: String, cursor: Int) {
        programmatic = true
        edit.setText(text)
        edit.setSelection(cursor.coerceIn(0, text.length))
        programmatic = false
    }

    private var lastLineCount = -1
    private fun updateGutter() {
        val lines = edit.text.count { it == '\n' } + 1
        if (lines == lastLineCount) return
        lastLineCount = lines
        gutter.text = (1..lines).joinToString("\n")
    }

    private fun updateStatus(extra: String? = null) {
        val doc = activeDoc() ?: run {
            statusText.text = ""
            return
        }
        val (line, col) = EditorLogic.lineCol(
            edit.text.toString(), edit.selectionStart.coerceAtLeast(0),
        )
        val match = com.prism.githubclient.core.FormatLogic.matchingBracket(
            edit.text.toString(), edit.selectionStart.coerceAtLeast(0),
        )
        val matchText = match?.let {
            val (ml, _) = EditorLogic.lineCol(edit.text.toString(), it)
            " · 配对括号第 ${ml + 1} 行"
        } ?: ""
        statusText.text = EditorLogic.statusLine(doc, line, col) + matchText +
            (extra?.let { " · $it" } ?: "")
    }

    private fun historyOf(key: String): EditorLogic.History =
        histories.getOrPut(key) { EditorLogic.History() }

    private fun onDocEdited(key: String, text: String, cursor: Int) {
        lastEditMs = System.currentTimeMillis()
        setSession(EditorLogic.updateDoc(session(), key) {
            it.copy(text = text, cursor = cursor.coerceAtLeast(0))
        })
        updateGutter()
        updateStatus()
        val dirtyKeys = session().docs.filter { it.dirty }.map { it.key }.toSet()
        if (dirtyKeys != lastDirtyKeys) {
            lastDirtyKeys = dirtyKeys
            refreshTabs()
        }
        updateCompletions()
        scheduleHighlight()
        scheduleAutosave()
        scheduleDraftSave()
    }

    private fun applyEdit(
        transform: (EditorLogic.Doc, String, Int) -> EditorLogic.ReplaceResult,
    ) {
        val doc = activeDoc() ?: return
        historyOf(doc.key).pushDiscrete(
            EditorLogic.Snapshot(edit.text.toString(), edit.selectionStart),
            System.currentTimeMillis(),
        )
        val r = transform(
            doc, edit.text.toString(), edit.selectionStart.coerceAtLeast(0),
        )
        setEditText(r.text, r.cursor)
        onDocEdited(doc.key, r.text, r.cursor)
    }

    private fun undoRedo(undo: Boolean) {
        val doc = activeDoc() ?: return
        val current = EditorLogic.Snapshot(
            edit.text.toString(), edit.selectionStart.coerceAtLeast(0),
        )
        val target = if (undo) historyOf(doc.key).undo(current)
            else historyOf(doc.key).redo(current)
        if (target == null) {
            act.toast(if (undo) "没有可撤销的编辑" else "没有可重做的编辑")
            return
        }
        setEditText(target.text, target.cursor)
        onDocEdited(doc.key, target.text, target.cursor)
    }

    // ---------- 高亮与补全 ----------

    private val highlightRunnable = Runnable { applyHighlight() }
    private fun scheduleHighlight() {
        handler.removeCallbacks(highlightRunnable)
        handler.postDelayed(highlightRunnable, 300)
    }

    private fun applyHighlight() {
        val doc = activeDoc() ?: return
        val editable = edit.text ?: return
        val text = editable.toString()
        if (text.length > CodeView.HIGHLIGHT_MAX_CHARS) return
        programmatic = true
        try {
            editable.getSpans(0, editable.length, ForegroundColorSpan::class.java)
                .forEach { editable.removeSpan(it) }
            val colors = EditorColors(p.dark)
            for (span in CodeView.highlight(text, doc.language)) {
                if (span.start < span.end && span.end <= text.length) {
                    editable.setSpan(
                        ForegroundColorSpan(colors.of(span.type)),
                        span.start, span.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
        } catch (_: Exception) {
            // 高亮失败不影响编辑
        } finally {
            programmatic = false
        }
    }

    private fun updateCompletions() {
        if (!::completionRow.isInitialized) return
        val doc = activeDoc() ?: return
        val candidates = EditorLogic.completions(
            edit.text.toString(), edit.selectionStart.coerceAtLeast(0), doc.language,
        )
        completionRow.removeAllViews()
        if (candidates.isEmpty()) {
            completionScroll.visibility = View.GONE
            return
        }
        completionScroll.visibility = View.VISIBLE
        for (c in candidates) {
            completionRow.addView(pill(c) {
                val r = EditorLogic.applyCompletion(
                    edit.text.toString(),
                    edit.selectionStart.coerceAtLeast(0), c,
                )
                setEditText(r.text, r.cursor)
                onDocEdited(doc.key, r.text, r.cursor)
                edit.requestFocus()
            })
        }
    }

    // ---------- 查找替换 ----------

    private fun runFind() {
        val query = findInput.text.toString()
        val result = EditorLogic.findAll(edit.text.toString(), query, findOpts)
        if (result == null) {
            hits = emptyList()
            hitIndex = -1
            findCount.text = "正则非法"
            return
        }
        hits = result
        hitIndex = -1
        findCount.text = if (query.isEmpty()) "" else "${hits.size} 处命中"
        paintFindHits()
    }

    private fun paintFindHits() {
        val editable = edit.text ?: return
        programmatic = true
        try {
            editable.getSpans(0, editable.length, BackgroundColorSpan::class.java)
                .forEach { editable.removeSpan(it) }
            val bg = EditorColors(p.dark).findBg
            for (hit in hits) {
                if (hit.end <= editable.length) {
                    editable.setSpan(
                        BackgroundColorSpan(bg), hit.start, hit.end,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
        } catch (_: Exception) {
        } finally {
            programmatic = false
        }
    }

    private fun gotoHit(forward: Boolean) {
        if (hits.isEmpty()) {
            runFind()
            if (hits.isEmpty()) {
                act.toast("无命中")
                return
            }
        }
        val cursor = if (hitIndex in hits.indices) {
            if (forward) hits[hitIndex].end else hits[hitIndex].start
        } else {
            edit.selectionStart.coerceAtLeast(0)
        }
        hitIndex = EditorLogic.nextHit(hits, cursor, forward)
        val hit = hits.getOrNull(hitIndex) ?: return
        edit.requestFocus()
        edit.setSelection(hit.start, hit.end)
        findCount.text = "第 ${hitIndex + 1} / ${hits.size} 处"
        updateStatus()
    }

    private fun replaceCurrent() {
        val doc = activeDoc() ?: return
        if (hitIndex !in hits.indices) {
            gotoHit(forward = true)
            return
        }
        historyOf(doc.key).pushDiscrete(
            EditorLogic.Snapshot(edit.text.toString(), edit.selectionStart),
            System.currentTimeMillis(),
        )
        val r = EditorLogic.replaceOne(
            edit.text.toString(), hits[hitIndex], replaceInput.text.toString(),
        )
        setEditText(r.text, r.cursor)
        onDocEdited(doc.key, r.text, r.cursor)
        runFind()
        gotoHit(forward = true)
    }

    private fun replaceAllHits() {
        val doc = activeDoc() ?: return
        val query = findInput.text.toString()
        if (query.isEmpty()) return
        historyOf(doc.key).pushDiscrete(
            EditorLogic.Snapshot(edit.text.toString(), edit.selectionStart),
            System.currentTimeMillis(),
        )
        val r = EditorLogic.replaceAll(
            edit.text.toString(), query, replaceInput.text.toString(), findOpts,
        )
        if (r == null) {
            act.toast("正则非法，未替换")
            return
        }
        setEditText(r.text, edit.selectionStart.coerceAtMost(r.text.length))
        onDocEdited(doc.key, r.text, edit.selectionStart)
        runFind()
        act.toast("已替换 ${r.count} 处")
    }

    // ---------- 保存与同步 ----------

    private val autosaveRunnable = Runnable { maybeAutosave() }
    private fun scheduleAutosave() {
        handler.removeCallbacks(autosaveRunnable)
        handler.postDelayed(autosaveRunnable, 2_100)
    }

    private fun maybeAutosave() {
        val doc = activeDoc() ?: return
        if (EditorLogic.shouldAutosave(
                doc.dirty, lastEditMs, System.currentTimeMillis(), saving, doc.kind,
            )
        ) {
            saveActive(manual = false)
        }
    }

    private fun saveActive(manual: Boolean) {
        val doc = activeDoc() ?: return
        when (doc.kind) {
            EditorLogic.DocKind.LOCAL_FILE -> {
                try {
                    val f = File(workspaceDir(), doc.locator)
                    f.parentFile?.mkdirs()
                    f.writeText(doc.text, Charsets.UTF_8)
                    markSaved(doc.key, doc.text, doc.sha)
                    updateStatus(if (manual) "已保存" else "已自动保存")
                } catch (e: Exception) {
                    act.toast("保存失败：${e.message}")
                }
            }
            EditorLogic.DocKind.SAF_FILE -> {
                if (saving) return
                saving = true
                Thread {
                    try {
                        val uri = Uri.parse(doc.locator)
                        act.contentResolver.openOutputStream(uri, "wt")?.use {
                            it.write(doc.text.toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("无法打开输出流")
                        act.runOnUiThread {
                            saving = false
                            markSaved(doc.key, doc.text, doc.sha)
                            updateStatus(if (manual) "已保存" else "已自动保存")
                        }
                    } catch (e: Exception) {
                        act.runOnUiThread {
                            saving = false
                            act.toast("保存失败：${e.message}")
                        }
                    }
                }.start()
            }
            EditorLogic.DocKind.REPO_FILE -> {
                if (!manual) return // 仓库文件不自动提交，只存草稿
                if (!doc.dirty && doc.sha != "new") {
                    act.toast("无修改")
                    return
                }
                promptCommit(doc)
            }
            EditorLogic.DocKind.SCRATCH -> {
                if (!manual) {
                    saveDrafts()
                    updateStatus("草稿已自动保存")
                    return
                }
                promptName("保存到本地工作区", "文件名，如 note.md") { name ->
                    val f = File(workspaceDir(), name)
                    if (f.exists()) {
                        act.confirm("覆盖文件", "$name 已存在，覆盖？", "覆盖") {
                            saveScratchAs(doc, f, name)
                        }
                    } else {
                        saveScratchAs(doc, f, name)
                    }
                }
            }
        }
    }

    private fun saveScratchAs(doc: EditorLogic.Doc, f: File, name: String) {
        try {
            f.writeText(doc.text, Charsets.UTF_8)
            setSession(EditorLogic.updateDoc(session(), doc.key) {
                it.copy(
                    key = EditorLogic.localKey(name), title = name,
                    kind = EditorLogic.DocKind.LOCAL_FILE, locator = name,
                    savedText = it.text,
                )
            })
            saveDrafts()
            refreshTabs()
            updateStatus("已保存到本地工作区")
        } catch (e: Exception) {
            act.toast("保存失败：${e.message}")
        }
    }

    private fun markSaved(key: String, savedText: String, sha: String) {
        setSession(EditorLogic.updateDoc(session(), key) {
            it.copy(savedText = savedText, sha = sha)
        })
        saveDrafts()
        refreshTabs()
    }

    private fun promptCommit(doc: EditorLogic.Doc) {
        val input = act.input(
            p, "提交信息",
            if (doc.sha == "new") "Create ${doc.locator}"
            else "Update ${doc.locator}",
        )
        editorInputSheet(
            "提交到 ${doc.repoOwner}/${doc.repoName}@${doc.branch}",
            doc.locator + if (doc.sha == "new") "（新建文件）" else "",
            input, "提交",
        ) {
            val message = input.text.toString().trim()
                .ifEmpty { "Update ${doc.locator}" }
            commitRepoDoc(doc, message)
        }
    }

    private fun commitRepoDoc(doc: EditorLogic.Doc, message: String) {
        if (saving) return
        saving = true
        updateStatus("正在提交…")
        Thread {
            try {
                act.api.createOrUpdateFile(
                    doc.repoOwner, doc.repoName, doc.locator,
                    doc.text.toByteArray(Charsets.UTF_8), message, doc.branch,
                    if (doc.sha == "new") null else doc.sha.ifEmpty { null },
                )
                val newSha = act.api.fileSha(
                    doc.repoOwner, doc.repoName, doc.locator, doc.branch,
                ) ?: ""
                act.runOnUiThread {
                    saving = false
                    markSaved(doc.key, doc.text, newSha)
                    updateStatus("已提交到仓库")
                    act.toast("已提交 ${doc.locator}")
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    saving = false
                    updateStatus("提交失败")
                    act.confirm(
                        "提交失败",
                        "${e.message}\n\n若提示冲突，说明远端已被修改：" +
                            "点「同步」拉取远端对照，或改名另存本地。",
                        "知道了",
                    ) { }
                }
            }
        }.start()
    }

    /** 同步：仓库文件拉取远端（脏时先确认）；本地/外部重新读盘。 */
    private fun syncActive() {
        val doc = activeDoc() ?: return
        fun doSync() {
            when (doc.kind) {
                EditorLogic.DocKind.REPO_FILE -> {
                    setSession(EditorLogic.updateDoc(session(), doc.key) {
                        it.copy(sha = "")
                    })
                    loadRepoDoc(doc.copy(sha = ""))
                }
                EditorLogic.DocKind.LOCAL_FILE -> {
                    val f = File(workspaceDir(), doc.locator)
                    if (!f.exists()) {
                        act.toast("本地文件已不存在")
                        return
                    }
                    val text = f.readText(Charsets.UTF_8)
                    setSession(EditorLogic.updateDoc(session(), doc.key) {
                        it.copy(text = text, savedText = text)
                    })
                    setEditText(text, 0)
                    updateGutter(); updateStatus("已重新读盘")
                    applyHighlight(); refreshTabs()
                }
                EditorLogic.DocKind.SAF_FILE ->
                    openSafFile(Uri.parse(doc.locator), doc.title)
                EditorLogic.DocKind.SCRATCH -> act.toast("草稿无同步源")
            }
        }
        if (doc.dirty) {
            act.confirm(
                "同步覆盖",
                "「${doc.title}」有未保存修改，同步将用源内容覆盖当前编辑。",
                "覆盖同步",
            ) { doSync() }
        } else {
            doSync()
        }
    }

    private fun formatActive() {
        val doc = activeDoc() ?: return
        applyEdit { d, text, cursor ->
            val out = com.prism.githubclient.core.FormatLogic.format(text, d.language)
            EditorLogic.ReplaceResult(out, 1, cursor.coerceAtMost(out.length))
        }
        updateStatus("已格式化（${com.prism.githubclient.core.FormatLogic.displayName(doc.language)}）")
    }

    private fun checkActive() {
        val doc = activeDoc() ?: return
        val issues = com.prism.githubclient.core.FormatLogic.check(
            edit.text.toString(), doc.language,
        )
        if (issues.isEmpty()) {
            act.toast("静态检查通过：括号/引号/结构无问题")
            updateStatus("检查通过")
            return
        }
        editorListSheet(
            "静态检查：${issues.size} 个问题",
            issues.map { it.display() },
        ) { i ->
            val issue = issues[i]
            val lines = edit.text.toString().split("\n")
            var offset = lines.take(issue.line).sumOf { it.length + 1 } + issue.col
            offset = offset.coerceIn(0, edit.text.length)
            edit.requestFocus()
            edit.setSelection(offset)
            updateStatus()
        }
    }

    /** 一键云端运行：生成 workflow 提交到仓库并触发，日志产物在 Actions 看。 */
    private fun cloudRunActive() {
        val doc = activeDoc() ?: return
        if (doc.kind != EditorLogic.DocKind.REPO_FILE) {
            act.toast("云端运行需仓库文件：先另存同步到仓库，或用语言模板建仓")
            return
        }
        val plan = CloudRun.planForFile(doc.locator)
        if (plan == null) {
            act.toast("该文件类型暂不支持云端运行")
            return
        }
        val input = act.input(p, "运行命令（可改）", plan.command)
        editorInputSheet(
            "云端运行 · ${com.prism.githubclient.core.FormatLogic.displayName(plan.language)}",
            "将提交 ${CloudRun.WORKFLOW_PATH} 并在 GitHub Actions " +
                "运行（不下载语言包）。当前文件未保存修改会先提交。",
            input, "提交并运行",
        ) {
            runCloud(doc, plan, input.text.toString().trim())
        }
    }

    private fun runCloud(
        doc: EditorLogic.Doc, plan: CloudRun.Plan, command: String,
    ) {
        updateStatus("云端运行准备中…")
        Thread {
            try {
                if (doc.dirty) {
                    act.api.createOrUpdateFile(
                        doc.repoOwner, doc.repoName, doc.locator,
                        doc.text.toByteArray(Charsets.UTF_8),
                        "Update ${doc.locator}", doc.branch,
                        if (doc.sha == "new") null else doc.sha.ifEmpty { null },
                    )
                }
                val yaml = CloudRun.workflowYaml(plan, command)
                val problems = CloudRun.validate(yaml)
                require(problems.isEmpty()) { problems.joinToString("；") }
                val wfSha = act.api.fileSha(
                    doc.repoOwner, doc.repoName, CloudRun.WORKFLOW_PATH, doc.branch,
                )
                act.api.createOrUpdateFile(
                    doc.repoOwner, doc.repoName, CloudRun.WORKFLOW_PATH,
                    yaml.toByteArray(Charsets.UTF_8),
                    "ci: cloud run workflow", doc.branch, wfSha,
                )
                // 新 workflow 注册有延迟，轮询查找后触发
                var workflowId: Long? = null
                repeat(10) {
                    if (workflowId == null) {
                        workflowId = act.api.workflows(doc.repoOwner, doc.repoName)
                            .firstOrNull { it.path == CloudRun.WORKFLOW_PATH }?.id
                        if (workflowId == null) Thread.sleep(2000)
                    }
                }
                val id = workflowId
                    ?: throw IllegalStateException("workflow 已提交但尚未注册，稍后在 Actions 手动触发")
                act.api.dispatchWorkflow(
                    doc.repoOwner, doc.repoName, id, doc.branch, emptyMap(),
                )
                act.runOnUiThread {
                    updateStatus("已触发云端运行")
                    act.toast("已触发云端运行，日志在 Actions 查看")
                    act.push("Actions") {
                        act.actionsView(Repo(
                            0, "${doc.repoOwner}/${doc.repoName}",
                            doc.repoOwner, doc.repoName, null, false, false,
                            null, 0, 0, doc.branch, null, null, emptyList(),
                        ))
                    }
                }
            } catch (e: Exception) {
                act.runOnUiThread {
                    updateStatus("云端运行失败")
                    act.confirm("云端运行失败", e.message ?: "未知错误", "知道了") { }
                }
            }
        }.start()
    }

    private fun moreMenu() {
        val doc = activeDoc()
        val items = arrayOf(
            "关闭其他标签", "另存到本地工作区", "导出当前文件",
            "在仓库网页打开", "编辑器说明",
        )
        editorListSheet(doc?.title ?: "编辑器", items.toList()) { i ->
                when (i) {
                    0 -> {
                        val idx = session().active
                        if (idx >= 0) {
                            setSession(EditorLogic.closeOthers(session(), idx))
                            saveDrafts()
                            refreshTabs()
                        }
                    }
                    1 -> if (doc != null) {
                        promptName("另存到本地工作区", "文件名") { name ->
                            saveScratchAs(doc, File(workspaceDir(), name), name)
                        }
                    }
                    2 -> if (doc != null) {
                        act.saveFile(doc.title) { uri ->
                            if (uri == null) return@saveFile
                            Thread {
                                try {
                                    act.contentResolver.openOutputStream(uri)?.use {
                                        it.write(doc.text.toByteArray(Charsets.UTF_8))
                                    }
                                    act.runOnUiThread { act.toast("已导出 ${doc.title}") }
                                } catch (e: Exception) {
                                    act.runOnUiThread {
                                        act.toast("导出失败：${e.message}")
                                    }
                                }
                            }.start()
                        }
                    }
                    3 -> if (doc?.kind == EditorLogic.DocKind.REPO_FILE) {
                        act.openGithubWeb(
                            "${doc.repoOwner}/${doc.repoName}/blob/" +
                                "${doc.branch}/${doc.locator}",
                        )
                    } else {
                        act.toast("当前不是仓库文件")
                    }
                    4 -> act.confirm(
                        "编辑器说明",
                        "多标签编辑；本地/外部文件停笔 2 秒自动保存；" +
                            "仓库文件点保存才提交（带 sha 防冲突），草稿自动落盘防丢。\n" +
                            "补全来自语言关键字与文档标识符；符号键配对插入、" +
                            "有选区时包裹选区。格式化/静态检查本地完成，编译运行交 GitHub Actions 云端。",
                        "知道了",
                    ) { }
            }
        }
    }

    private fun promptName(
        title: String, hint: String, allowPath: Boolean = false,
        onOk: (String) -> Unit,
    ) {
        val input = act.input(p, hint, mono = true)
        editorInputSheet(title, null, input, "确定") {
            val name = input.text.toString().trim()
            val err = if (allowPath) {
                if (name.isEmpty() || name.contains("..")) "路径非法" else null
            } else {
                EditorLogic.validateFileName(name)
            }
            if (err != null) act.toast(err) else onOk(name)
        }
    }

    // ---------- 草稿 ----------

    private val draftRunnable = Runnable { saveDrafts() }
    private fun scheduleDraftSave() {
        handler.removeCallbacks(draftRunnable)
        handler.postDelayed(draftRunnable, 800)
    }

    private fun saveDrafts() {
        try {
            val docs = EditorLogic.draftDocs(session())
            val f = draftsFile()
            if (docs.isEmpty()) {
                f.delete()
            } else {
                f.writeText(
                    EditorLogic.encodeDrafts(docs, activeDoc()?.key),
                    Charsets.UTF_8,
                )
            }
        } catch (_: Exception) {
            // 草稿落盘失败不打扰编辑
        }
    }

    private fun loadDraftsOnce() {
        if (EditorSessionStore.loaded) return
        EditorSessionStore.loaded = true
        try {
            val f = draftsFile()
            if (!f.exists()) return
            val (docs, activeKey) = EditorLogic.decodeDrafts(
                f.readText(Charsets.UTF_8),
            )
            var s = EditorLogic.Session()
            for (doc in docs) s = EditorLogic.open(s, doc)
            val idx = s.docs.indexOfFirst { it.key == activeKey }
            if (idx >= 0) s = EditorLogic.activate(s, idx)
            // 草稿序号避免与恢复的 scratch 重号
            EditorSessionStore.scratchSeq = docs
                .mapNotNull {
                    it.key.removePrefix("scratch:").toIntOrNull()
                }.maxOrNull() ?: 0
            setSession(s)
        } catch (_: Exception) {
            // 草稿损坏则空会话起步
        }
    }
}
