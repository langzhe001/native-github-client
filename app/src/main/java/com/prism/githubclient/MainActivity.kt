package com.prism.githubclient

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.ScrollView
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.api.CacheMissException
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.api.Issue
import com.prism.githubclient.api.Repo
import com.prism.githubclient.auth.DeviceFlow
import com.prism.githubclient.auth.PageCacheStore
import com.prism.githubclient.core.AuthGuide
import com.prism.githubclient.core.NavState
import com.prism.githubclient.core.PageCache
import com.prism.githubclient.auth.TokenRefresher
import com.prism.githubclient.auth.TokenStore
import com.prism.githubclient.core.Markdown
import com.prism.githubclient.net.ApiException
import com.prism.githubclient.net.GithubHttp
import com.prism.githubclient.ui.Palette
import com.prism.githubclient.ui.card
import com.prism.githubclient.ui.bgGradient
import com.prism.githubclient.ui.dp
import com.prism.githubclient.ui.glass
import com.prism.githubclient.ui.palette
import com.prism.githubclient.ui.ThemeRuntime
import com.prism.githubclient.ui.ThemeStore
import com.prism.githubclient.ui.hairlinePx
import com.prism.githubclient.ui.themeTypeface
import com.prism.githubclient.ui.themeSettingsView
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.ui.rounded
import com.prism.githubclient.ui.scrollColumn
import com.prism.githubclient.ui.spacer
import com.prism.githubclient.ui.textView
import com.prism.githubclient.ui.uploadView
import com.prism.githubclient.ui.accountsView
import com.prism.githubclient.ui.enhancedFileView
import com.prism.githubclient.ui.markdownView
import com.prism.githubclient.ui.mdCtx
import com.prism.githubclient.ui.newFileView
import com.prism.githubclient.ui.fileActionsView
import com.prism.githubclient.ui.repoSettingsView
import com.prism.githubclient.ui.createRepoView
import com.prism.githubclient.ui.secretsView
import com.prism.githubclient.ui.actionsHomeView
import com.prism.githubclient.ui.releasesHomeView
import com.prism.githubclient.ui.repoAdminView
import com.prism.githubclient.ui.issuesHomeView
import com.prism.githubclient.ui.notificationsView
import com.prism.githubclient.ui.searchHomeView
import com.prism.githubclient.ui.gistsHomeView
import com.prism.githubclient.ui.orgsView
import com.prism.githubclient.ui.userProfileView
import com.prism.githubclient.ui.userSocialHubView
import com.prism.githubclient.ui.branchesView
import com.prism.githubclient.ui.commitsView
import com.prism.githubclient.ui.compareView
import com.prism.githubclient.ui.repoSocialView
import com.prism.githubclient.ui.repoInsightsView
import com.prism.githubclient.ui.repoSecurityView
import com.prism.githubclient.ui.repoTailHubView
import com.prism.githubclient.ui.codespacesHubView
import com.prism.githubclient.ui.platformToolsView
import com.prism.githubclient.ui.repoCodespacesView
import com.prism.githubclient.ui.repoDependabotSecretsView
import com.prism.githubclient.ui.repoEventsView
import com.prism.githubclient.ui.signingHomeView
import com.prism.githubclient.ui.downloadsView
import com.prism.githubclient.ui.dataKeyView
import com.prism.githubclient.ui.editorView
import com.prism.githubclient.ui.opsHomeView
import com.prism.githubclient.ui.healthBoardView
import com.prism.githubclient.ui.radarView
import com.prism.githubclient.ui.offlineView
import com.prism.githubclient.offline.OfflineManager
import com.prism.githubclient.radar.RadarPoller
import com.prism.githubclient.radar.RadarStore
import com.prism.githubclient.ui.contributionCard
import com.prism.githubclient.ui.pinnedCard
import com.prism.githubclient.ui.discussionsView
import com.prism.githubclient.ui.myProjectsView
import com.prism.githubclient.ui.repoProjectsView
import com.prism.githubclient.ui.blameView
import com.prism.githubclient.ui.myStatusCard
import com.prism.githubclient.core.DownloadKind
import com.prism.githubclient.core.DownloadRecord
import com.prism.githubclient.core.DownloadMethod
import com.prism.githubclient.core.DownloadMethodLogic
import com.prism.githubclient.api.downloadSource
import com.prism.githubclient.ui.DownloadMethodStore
import com.prism.githubclient.ui.choiceSheet
import com.prism.githubclient.download.DownloadManager
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import com.prism.githubclient.ui.confirm
import com.prism.githubclient.ui.toast
import com.prism.githubclient.ui.badge
import com.prism.githubclient.ui.bigTitle
import com.prism.githubclient.ui.emptyState
import com.prism.githubclient.ui.groupCard
import com.prism.githubclient.ui.groupLabel
import com.prism.githubclient.ui.languageColor
import com.prism.githubclient.ui.repoIconView
import com.prism.githubclient.ui.navRow
import com.prism.githubclient.ui.groupedSection
import com.prism.githubclient.ui.heroCard
import com.prism.githubclient.ui.floatingGlass
import com.prism.githubclient.ui.rowPressedBg
import com.prism.githubclient.ui.relativeTime
import com.prism.githubclient.ui.skeleton
import com.prism.githubclient.api.notifications
import com.prism.githubclient.api.myGists
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class MainActivity : Activity() {
    internal lateinit var p: Palette
    private lateinit var tokenStore: TokenStore
    internal val tokenStoreRef: TokenStore get() = tokenStore
    /** 当前账号 login（多账号 v0.15.0），全站隔离与标识以此为准。 */
    internal var currentLogin: String? = null
    private lateinit var pageCacheStore: PageCacheStore
    internal var token: String? = null
    private var tokenKind: String = "pat"
    internal lateinit var http: GithubHttp
    internal lateinit var api: GithubApi
    /** 导航条目（v0.25.0）：保留已建视图，返回/切页原样复用不重建。 */
    internal class NavEntry(val title: String, val builder: () -> View) {
        var view: View? = null
        var scrollY: Int = 0
        var contentH: Int = 0
        var builtAtMs: Long = 0L
        var writeGen: Long = -1L
        var themeGen: Long = -1L
        /** 敏感页（Secrets/签名/账号等）构建时设 FLAG_SECURE，保留页复用时恢复。 */
        var secure: Boolean = false
    }

    private val navStack = mutableListOf<NavEntry>()
    private val tabEntries = mutableMapOf<Int, NavEntry>()
    private var themeGeneration: Long = 0L
    private var tab = 0
    private var lastContent: View? = null
    private val polling = AtomicBoolean(false)
    internal var pickCallback: ((List<Uri>) -> Unit)? = null
    internal fun pickFiles(multiple: Boolean, cb: (List<Uri>) -> Unit) {
        pickCallback = cb
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
            if (multiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, 4101)
    }
    internal fun pickTree(cb: (List<Uri>) -> Unit) {
        pickCallback = cb
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE), 4102)
    }
    internal fun saveFile(suggestedName: String, cb: (Uri?) -> Unit) {
        saveCallback = cb
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            type = "application/octet-stream"
            addCategory(Intent.CATEGORY_OPENABLE)
            putExtra(Intent.EXTRA_TITLE, suggestedName)
        }
        startActivityForResult(intent, 4103)
    }
    internal var saveCallback: ((Uri?) -> Unit)? = null
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) {
            // 取消也要回调空结果，调用方据此收尾，不留悬空等待状态
            val cb = pickCallback; pickCallback = null; cb?.invoke(emptyList())
            saveCallback?.invoke(null); saveCallback = null; return
        }
        when (requestCode) {
            4101, 4102 -> {
                val uris = mutableListOf<Uri>()
                data?.clipData?.let { cd -> for (i in 0 until cd.itemCount) uris.add(cd.getItemAt(i).uri) }
                if (uris.isEmpty()) data?.data?.let { uris.add(it) }
                val cb = pickCallback; pickCallback = null; cb?.invoke(uris)
            }
            4103 -> { val cb = saveCallback; saveCallback = null; cb?.invoke(data?.data) }
        }
    }

    companion object {
        private const val STAMP_SLOT_TAG = "cache_stamp_slot"
        @Volatile private var excessWarned = false
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
        const val EXTRA_OPEN_NOTIFICATIONS = "open_notifications"
        const val EXTRA_OPEN_REPO = "open_repo"
        const val EXTRA_OPEN_REPO_TAB = "open_repo_tab"
    }

    /** 雷达通知跳转：通知页 / 仓库 Actions / Releases。 */
    private fun handleRadarIntent(intent: Intent?) {
        if (token == null || intent == null) return
        if (intent.getBooleanExtra(EXTRA_OPEN_NOTIFICATIONS, false)) {
            switchTab(2)
            return
        }
        val full = intent.getStringExtra(EXTRA_OPEN_REPO) ?: return
        // 外部应用也可构造此 Intent，只接受严格 owner/repo 形态
        val normalized = com.prism.githubclient.core.RadarLogic.normalizeRepoInput(full)
            ?: return
        val owner = normalized.substringBefore('/')
        val name = normalized.substringAfter('/')
        val dest = intent.getStringExtra(EXTRA_OPEN_REPO_TAB)
        push(normalized) {
            val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val (scroll, col) = scrollColumn(p)
            col.addView(holder)
            async(holder) {
                val repo = api.repo(owner, name)
                when (dest) {
                    "actions" -> actionsHomeView(repo)
                    "releases" -> releasesHomeView(repo)
                    else -> repoDetailView(repo)
                }
            }
            scroll
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 启动兜底（v0.31.1）：每步独立成败，任一步失败只降级该功能，
        // 绝不闪退；最后必进主页或登录页并提示降级项。
        val steps = mutableListOf<com.prism.githubclient.core.StartupLogic.StepResult>()
        fun step(name: String, block: () -> Unit) {
            steps += com.prism.githubclient.core.StartupLogic.runStep(name, block)
        }
        // 主题与系统栏分开：系统栏在个别机型/Android 版本会抛异常，
        // 不能把已成功的主题误报降级（v0.31.2 真机实证）
        step("主题") { p = palette() }
        runCatching { applySystemBars() }
        if (!::p.isInitialized) {
            p = Palette(com.prism.githubclient.core.ThemeSettingsLogic.DEFAULT, false)
        }
        step("下载管理") { DownloadManager.init(this) }
        step("保险库网关") {
            com.prism.githubclient.ui.VaultBackupGatewayHolder.gateway =
                com.prism.githubclient.ui.VaultGatewayAdapter(this)
        }
        step("账号存储") {
            tokenStore = TokenStore(this)
            pageCacheStore = PageCacheStore(this)
            tokenStore.load()?.let { (kind, tok) -> tokenKind = kind; token = tok }
            currentLogin = tokenStore.vault().active?.login
        }
        if (!::tokenStore.isInitialized) {
            step("账号存储降级") { tokenStore = TokenStore(this) }
        }
        if (!::pageCacheStore.isInitialized) {
            step("缓存存储降级") { pageCacheStore = PageCacheStore(this) }
        }
        DownloadManager.currentAccount = currentLogin
        step("网络") {
            val refresher = TokenRefresher(this) { newToken -> token = newToken }
            http = GithubHttp(
                tokenProvider = { token },
                authRefresher = { force, used -> refresher.ensureFresh(force, used) },
            )
            api = GithubApi(http)
            token?.let { api.cache = pageCacheStore.cacheFor(it) }
        }
        if (!::api.isInitialized) {
            step("网络降级") {
                http = GithubHttp(tokenProvider = { token })
                api = GithubApi(http)
            }
        }
        val homeStep = com.prism.githubclient.core.StartupLogic.runStep("主页") {
            if (com.prism.githubclient.core.StartupLogic.destination(token) == "login") {
                showLogin()
            } else showShell()
        }
        steps += homeStep
        if (!homeStep.ok) {
            // 主页构建失败：降级登录页，绝不留白屏/闪退；账号态一并清掉防串号
            token = null
            currentLogin = null
            DownloadManager.currentAccount = null
            if (::api.isInitialized) api.cache = null
            step("登录页降级") { showLogin() }
        }
        if (token != null && intent?.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false) == true) {
            step("下载页") { push("下载管理") { downloadsView() } }
        }
        step("通知跳转") { handleRadarIntent(intent) }
        if (token != null) step("更新雷达") { RadarPoller.schedule(this) }
        step("密钥检测") { checkMasterKeyExcess() }
        // 主动迁移（v0.31.2）：后台逐模块读一遍，旧独立密钥密文
        // 读时即以唯一主密钥重加密，旧密钥停用（绝不删除）；
        // 不等用户打开对应页面才迁，避免旧密钥长期被依赖。
        Thread {
            runCatching { com.prism.githubclient.auth.SigningProfileStore(this).list() }
            runCatching { com.prism.githubclient.auth.OpsTemplateStore(this).list() }
            runCatching { pageCacheStore.migrateAll() }
        }.start()
        com.prism.githubclient.core.StartupLogic.failureNotice(steps)?.let { notice ->
            window.decorView.post { runCatching { toast(notice) } }
        }
    }

    /**
     * 打开时检测主密钥数量（v0.28.0）：≥2 把提示超额与处理方法，
     * 绝不删除任何密钥；每进程只提醒一次。
     */
    private fun checkMasterKeyExcess() {
        if (excessWarned) return
        val count = com.prism.githubclient.auth.MasterKey.count()
        if (count < 2) return
        excessWarned = true
        window.decorView.post {
            if (isFinishing || isDestroyed) return@post
            runCatching {
            android.app.AlertDialog.Builder(this)
                .setTitle("主密钥超额（共 $count 把）")
                .setMessage(com.prism.githubclient.core.MasterKeyLogic.EXCESS_GUIDANCE)
                .setNegativeButton("知道了", null)
                .setPositiveButton("去导出数据") { _, _ ->
                    push("数据与密钥") { dataKeyView() }
                }
                .show()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (token != null && intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) {
            push("下载管理") { downloadsView() }
        }
        handleRadarIntent(intent)
    }

    /** 当前下载方式（设置持久化，默认外部浏览器）。 */
    internal fun downloadMethod(): DownloadMethod = DownloadMethodStore.load(this)

    /** 下载入口副标题随当前方式走。 */
    internal fun downloadEntrySubtitle(): String =
        DownloadMethodLogic.entrySubtitle(downloadMethod())

    /**
     * 全站下载统一入口（v0.38.0 按设置分发）：
     * 外部浏览器 = 点击时现取官方签名链接跳系统浏览器，不建下载记录；
     * 内部下载器 = 原下载中心全链（进度/暂停/续传/通知/安装）。
     * 离线包走 OfflineManager 直连下载中心，不受此设置影响（整包离线语义）。
     */
    internal fun enqueueDownload(draft: DownloadRecord) {
        if (downloadMethod() == DownloadMethod.EXTERNAL_BROWSER) {
            openExternalDownload(draft)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            // 拒绝也继续下载，只是没有通知栏进度（降级）
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4201)
        }
        DownloadManager.enqueue(draft)
        push("下载管理") { downloadsView() }
    }

    /** 外部模式：后台现取签名链接（不落盘/不进日志），主线程跳浏览器。 */
    private fun openExternalDownload(draft: DownloadRecord) {
        toast("正在获取下载链接…")
        Thread {
            val url = runCatching {
                val source = api.downloadSource(draft)
                val location = api.http.resolveDownloadRedirect(source.url, source.accept)
                DownloadMethodLogic.externalUrl(draft, location)
            }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (url == null) {
                    toast("获取下载链接失败，可在「我的」切换内部下载器重试")
                    return@runOnUiThread
                }
                runCatching {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }.onFailure {
                    toast("无可用浏览器，可在「我的」切换内部下载器")
                }
            }
        }.start()
    }

    override fun onDestroy() {
        polling.set(false)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (navStack.size > 1) {
            navStack.removeAt(navStack.lastIndex)
            renderTop()
        } else super.onBackPressed()
    }

    /** 找视图层级里第一个 ScrollView（页面主滚动区）。 */
    private fun findScroll(root: View?): ScrollView? {
        if (root == null) return null
        if (root is ScrollView) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                findScroll(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun captureScroll(entry: NavEntry) {
        val scroll = findScroll(entry.view) ?: return
        entry.scrollY = scroll.scrollY
        entry.contentH = scroll.getChildAt(0)?.height ?: 0
    }

    private fun restoreScroll(entry: NavEntry) {
        if (entry.scrollY <= 0) return
        val scroll = findScroll(entry.view) ?: return
        scroll.post {
            val newH = scroll.getChildAt(0)?.height ?: 0
            val y = NavState.restoreY(entry.scrollY, entry.contentH, newH, scroll.height)
            if (y > 0) scroll.scrollTo(0, y)
        }
    }

    /** 强制重建当前页（手动刷新/清缓存后），滚动位置保留。 */
    internal fun refreshCurrentPage() {
        val entry = navStack.lastOrNull() ?: return
        captureScroll(entry)
        entry.view = null
        renderTop()
    }

    /** 切底栏页：保留各页视图与滚动，回来原样呈现。 */
    internal fun switchTab(idx: Int) {
        tab = idx
        navStack.lastOrNull()?.let { captureScroll(it) }
        navStack.clear()
        val entry = tabEntries.getOrPut(idx) { NavEntry(tabTitle(idx)) { tabView(idx) } }
        navStack.add(entry)
        renderTop()
    }

    // ---------- 壳与导航 ----------
    private fun showShell() {
        cancelPrefetch() // 换账号/重登后旧账号预取作废，防串号取数
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        navStack.clear()
        tabEntries.clear() // 换账号/重登后旧页一律作废
        switchTab(tab)
        prefetchTabs()
    }

    private fun tabTitle(t: Int) = when (t) { 0 -> "我的仓库"; 1 -> "搜索"; 2 -> "通知"; 3 -> "Gist"; else -> "我的" }

    internal fun push(title: String, builder: () -> View) {
        navStack.lastOrNull()?.let { captureScroll(it) }
        navStack.add(NavEntry(title, builder))
        renderTop()
    }

    internal fun renderTop() {
        if (navStack.isEmpty()) return
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val entry = navStack.last()
        val title = entry.title
        // 保留页复用判定：没写过、主题没变、不太旧 → 原视图直接挂回，
        // 滚动/表单/已加载图片全保留，零重建零闪烁（v0.25.0）
        captureScroll(entry)
        val rebuild = NavState.shouldRebuild(
            hasView = entry.view != null,
            builtAtMs = entry.builtAtMs,
            nowMs = System.currentTimeMillis(),
            entryWriteGen = entry.writeGen,
            currentWriteGen = api.writeGeneration,
            entryThemeGen = entry.themeGen,
            currentThemeGen = themeGeneration,
        )
        if (rebuild) {
            entry.view = try {
                entry.builder()
            } catch (t: Throwable) {
                // 页面构建失败降级为错误卡（可重试/重登），不闪退（v0.31.1）
                val (scroll, col) = scrollColumn(p)
                col.addView(card(p).apply {
                    background = rounded(p.dangerSoft, Palette.R_CARD)
                    addView(textView(
                        "页面打开失败：" +
                            com.prism.githubclient.core.StartupLogic.summarize(t),
                        15f, p.danger,
                    ))
                    addView(spacer(10))
                    addView(primaryButton("重试") { refreshCurrentPage() })
                    addView(ghostButton("重新登录") { showLogin() })
                })
                scroll
            }
            entry.builtAtMs = System.currentTimeMillis()
            entry.writeGen = api.writeGeneration
            entry.themeGen = themeGeneration
            // 敏感页在构建时同步设 FLAG_SECURE，记下供保留页复用时恢复
            entry.secure = (window.attributes.flags and
                WindowManager.LayoutParams.FLAG_SECURE) != 0
        }
        if (entry.secure) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bgGradient(p)
        }
        // 顶栏（DSH Go 设置页标准）：根页 28 大标题左 + 刷新胶囊右；
        // 子页 40 圆返回钮（白面发丝边）+ 17 粗标题真居中 + 刷新胶囊右。
        // 手动刷新（v0.27.0）：重建当前页（缓存先行+保滚动），不丢位置
        val refreshCapsule = textView("刷新", 13.5f, p.accent, bold = true).apply {
            background = floatingGlass(p, Palette.R_PILL)
            setPadding(dp(13), dp(7), dp(13), dp(7))
            isClickable = true
            isFocusable = true
            contentDescription = "刷新"
            setOnClickListener { refreshCurrentPage() }
        }
        val bar: View = if (navStack.size == 1) {
            LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(12), dp(16), dp(8))
                addView(textView(title, 28f, p.text, bold = true, maxLines = 1).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                    )
                })
                addView(refreshCapsule)
            }
        } else {
            // FrameLayout 绝对居中：标题不随返回钮/刷新胶囊宽度偏移；
            // 左右对称留白防长标题压住两侧控件
            android.widget.FrameLayout(this).apply {
                setPadding(dp(16), dp(10), dp(16), dp(8))
                addView(textView(
                    title, 17f, p.text, bold = true,
                    gravity = Gravity.CENTER, maxLines = 1,
                ).apply {
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                        Gravity.CENTER,
                    ).apply { leftMargin = dp(68); rightMargin = dp(68) }
                })
                addView(LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER
                    background = rounded(p.surface, Palette.R_PILL, p.divider)
                    elevation = 0f
                    isClickable = true
                    isFocusable = true
                    contentDescription = "返回"
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        dp(40), dp(40), Gravity.START or Gravity.CENTER_VERTICAL,
                    )
                    setOnClickListener { onBackPressed() }
                    addView(ImageView(this@MainActivity).apply {
                        setImageResource(R.drawable.ic_back)
                        setColorFilter(p.text)
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                    })
                })
                refreshCapsule.layoutParams = android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.END or Gravity.CENTER_VERTICAL,
                )
                addView(refreshCapsule)
            }
        }
        column.addView(bar)
        val content = entry.view ?: return
        (content.parent as? android.view.ViewGroup)?.removeView(content)
        lastContent = content
        column.addView(content, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        val root = android.widget.FrameLayout(this).apply { background = bgGradient(p) }
        root.addView(column, android.widget.FrameLayout.LayoutParams(
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
            android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
        ))
        // 液态玻璃悬浮底栏（仅根层显示，覆盖在内容之上）
        if (navStack.size == 1) {
            (content as? android.view.ViewGroup)?.apply {
                clipToPadding = false
                val bottomPad = if (p.settings.bar == ThemeSettingsLogic.BarStyle.FLOATING) 104 else 84
                setPadding(paddingLeft, paddingTop, paddingRight, dp(bottomPad))
            }
            root.addView(bottomBar(), android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            ))
        }
        setContentView(root)
        restoreScroll(entry)
    }

    private var unreadCount = 0

    /**
     * 底栏（FlClash 式）：悬浮=白底大圆角胶囊浮于内容上，选中浅灰胶囊+蓝色图标文字；
     * 固定=贴底通栏+顶部发丝线，选中只变蓝。玻璃档位决定底栏透明度/高光边/阴影。
     */
    private fun bottomBar(): View {
        val floating = p.settings.bar == ThemeSettingsLogic.BarStyle.FLOATING
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            if (floating) setPadding(dp(20), dp(6), dp(20), dp(14))
        }
        if (!floating) {
            wrap.addView(View(this).apply {
                setBackgroundColor(p.divider)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, hairlinePx(),
                )
            })
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            // 悬浮层统一 floatingGlass（深色高光/描边已在令牌层调好）
            background = if (floating) floatingGlass(p, 32) else rounded(p.barBg, 0)
            elevation = dp(p.barElevationDp).toFloat()
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        val items = listOf(
            Triple(R.drawable.ic_book, "仓库", 0),
            Triple(R.drawable.ic_search, "搜索", 1),
            Triple(R.drawable.ic_bell, "通知", 2),
            Triple(R.drawable.ic_note, "Gist", 3),
            Triple(R.drawable.ic_person, "我的", 4),
        )
        for ((icon, label, idx) in items) {
            val selected = tab == idx
            val cell = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setPadding(0, dp(7), 0, dp(5))
                if (selected && floating) background = rounded(p.barSelected, Palette.R_PILL)
                setOnClickListener {
                    if (tab != idx) {
                        animate().scaleX(0.94f).scaleY(0.94f).setDuration(90)
                            .withEndAction { switchTab(idx) }.start()
                    }
                }
            }
            // 图标盒定宽居中：竖直 LinearLayout 默认子宽 MATCH_PARENT，
            // 不显式定宽会让图标文本靠左、选中胶囊显偏（v0.9.1 修）
            val iconBox = android.widget.FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(24)).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
            }
            iconBox.addView(ImageView(this).apply {
                setImageResource(icon)
                setColorFilter(if (selected) p.accent else p.textFaint)
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    dp(24), dp(24), Gravity.CENTER,
                )
            })
            if (idx == 2 && unreadCount > 0) {
                iconBox.addView(textView(
                    if (unreadCount > 99) "99+" else "$unreadCount", 10f, Color.WHITE, bold = true,
                    gravity = Gravity.CENTER,
                ).apply {
                    background = rounded(p.danger, Palette.R_PILL)
                    setPadding(dp(5), 0, dp(5), 0)
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, dp(16),
                        Gravity.TOP or Gravity.END,
                    )
                })
            }
            cell.addView(iconBox)
            cell.addView(textView(label, 11f, if (selected) p.accent else p.textFaint,
                bold = selected, gravity = Gravity.CENTER).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { gravity = Gravity.CENTER_HORIZONTAL }
            })
            bar.addView(cell)
        }
        wrap.addView(bar)
        return wrap
    }

    /** 应用主题设置：持久化 + 全站令牌重建 + 当前页原地重绘（保留滚动位置）。 */
    internal fun applyTheme(s: ThemeSettingsLogic.Settings) {
        ThemeStore.save(this, s)
        p = palette()
        applySystemBars()
        themeGeneration++ // 保留页逐页按新主题重建，滚动位置由条目保留
        renderTop()
    }

    /** 系统栏颜色与图标深浅随主题（深色/纯黑时白图标，浅色时黑图标）。 */
    private fun applySystemBars() {
        // 逐项容错：任一系统栏 API 抛异常只跳过该项，不影响主题与启动
        runCatching { window.statusBarColor = p.bg }
        runCatching { window.navigationBarColor = p.bg }
        runCatching {
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (p.dark) 0 else mask, mask)
        }
    }

    private fun tabView(t: Int): View = when (t) {
        0 -> repoListView()
        1 -> searchHomeView()
        2 -> notificationsView()
        3 -> gistsHomeView()
        else -> meView()
    }

    // ---------- 通用 ----------
    /**
     * SWR 双遍渲染：先缓存遍立即显示（带「缓存·x分钟前」小字），
     * 再网络遍（ETag 条件请求）覆盖；数据无变化不重绘（防表单重置/闪烁），
     * 网络失败保留缓存视图。无缓存才显示加载中。
     */
    internal fun async(
        container: LinearLayout,
        work: () -> View,
    ) {
        val startToken = token
        // 骨架延迟出现（v0.25.0）：缓存命中通常先于骨架出图，
        // 不再先闪骨架再换内容；无缓存慢请求才显示骨架
        val skeletonView = skeleton(p)
        val showSkeleton = Runnable {
            if (container.childCount == 0) container.addView(skeletonView)
        }
        container.postDelayed(showSkeleton, NavState.SKELETON_DELAY_MS)
        fun cancelSkeleton() {
            container.removeCallbacks(showSkeleton)
        }
        Thread {
            var shownCache = false
            // 第一遍：后台只预热取数（work 混有建视图，产物丢弃；
            // Switch 等带 Animator 的控件在后台线程建会抛
            // "Animators may only be run on Looper threads"，预热阶段吞掉，
            // 真正建视图统一回主线程用缓存回放执行）
            var stamp: Long? = null
            var cacheHit = false
            try {
                api.fetchMode = GithubApi.FetchMode.CACHE_ONLY
                api.resetCacheStamp()
                work()
                stamp = api.oldestCacheStamp()
                cacheHit = true
            } catch (_: CacheMissException) {
                // 无缓存，等网络遍
            } catch (_: Throwable) {
                stamp = api.oldestCacheStamp()
                cacheHit = stamp != null
            } finally {
                api.fetchMode = GithubApi.FetchMode.NORMAL
            }
            if (cacheHit && token == startToken) {
                shownCache = buildOnMain(container, work, stamp, keepStampSlot = true)
                if (shownCache) runOnUiThread { cancelSkeleton() }
            }
            // 第二遍：真实请求预热覆盖缓存，再回主线程建视图
            var primeView: View? = null
            var primeError: Throwable? = null
            try {
                api.fetchMode = GithubApi.FetchMode.NETWORK
                api.resetChanged()
                primeView = work()
            } catch (e: Throwable) {
                primeError = e
            } finally {
                api.fetchMode = GithubApi.FetchMode.NORMAL
            }
            if (token != startToken) return@Thread // 已切账号，旧结果丢弃不渲染
            val changed = api.dataChanged()
            val authExpired = primeError is ApiException &&
                AuthGuide.isAuthExpired(primeError.status)
            when (NavState.decideRefresh(
                shownCache = shownCache,
                changed = changed,
                hasError = primeError != null,
                authExpired = authExpired,
            )) {
                NavState.RefreshAction.SHOW_AUTH_CARD -> {
                    // 登录失效：保留缓存视图顶部加引导（重登/切换），
                    // 不许静默装没事、也不许只留红字无入口（v0.20.2）
                    runOnUiThread {
                        cancelSkeleton()
                        swapViews(container) {
                            removeStampSlot(container)
                            if (!shownCache) container.removeAllViews()
                            container.addView(
                                authExpiredCard(TokenRefresher.failureText()), 0,
                            )
                        }
                    }
                    return@Thread
                }
                NavState.RefreshAction.KEEP_CLEAR_STAMP -> {
                    // 数据无变化：不重绘，只清时间戳小字（槽高保留防跳动）
                    runOnUiThread { cancelSkeleton(); clearStampSlot(container) }
                    return@Thread
                }
                NavState.RefreshAction.KEEP_SILENT -> {
                    // 已显示缓存且网络失败：静默保留，清时间戳小字
                    runOnUiThread { cancelSkeleton(); clearStampSlot(container) }
                    return@Thread
                }
                NavState.RefreshAction.SHOW_ERROR -> {
                    val e = primeError
                    runOnUiThread {
                        cancelSkeleton()
                        swapViews(container) {
                            container.removeAllViews()
                            if (com.prism.githubclient.core.Scopes.isScopeError(e?.message)) {
                                container.addView(authExpiredCard(
                                    com.prism.githubclient.core.Scopes
                                        .friendlyScopeError(e?.message)
                                ))
                            } else {
                                val msg = when {
                                    e is ApiException && e.rateLimited ->
                                        "触发 GitHub 限流，请稍后再试"
                                    else -> e?.message ?: "请求失败"
                                }
                                container.addView(card(p).apply {
                                    background = rounded(p.dangerSoft, Palette.R_CARD)
                                    addView(textView(msg, 15f, p.danger))
                                })
                            }
                        }
                    }
                    return@Thread
                }
                NavState.RefreshAction.REDRAW_PRESERVE_SCROLL -> Unit
            }
            // 主线程回放建视图（取数命中刚预热的缓存，不联网）；
            // 有缓存遍时保留时间戳槽高，换内容保滚动位置
            val shown = buildOnMain(
                container, work, null, keepStampSlot = shownCache,
            )
            if (shown) {
                runOnUiThread { cancelSkeleton() }
                return@Thread
            }
            // 回放失败（如页面含未缓存的原始请求）：退回预热产物
            val pv = primeView
            if (pv != null) {
                runOnUiThread {
                    cancelSkeleton()
                    swapViews(container) {
                        container.removeAllViews()
                        container.addView(pv)
                    }
                }
            } else {
                runOnUiThread { cancelSkeleton(); clearStampSlot(container) }
            }
        }.start()
    }

    private fun stampSlot(container: LinearLayout): TextView? {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.tag == STAMP_SLOT_TAG) return child as? TextView
        }
        return null
    }

    private fun clearStampSlot(container: LinearLayout) {
        stampSlot(container)?.text = ""
    }

    private fun removeStampSlot(container: LinearLayout) {
        stampSlot(container)?.let { container.removeView(it) }
    }

    /**
     * 容器换内容保滚动（v0.25.0）：换前记祖先 ScrollView 位置与内容高，
     * 容器先撑住旧高度防塌陷，换后按 NavState.restoreY 恢复位置。
     */
    private fun swapViews(container: LinearLayout, block: () -> Unit) {
        var scroll: ScrollView? = null
        var parent = container.parent
        while (parent != null) {
            if (parent is ScrollView) { scroll = parent; break }
            parent = parent.parent
        }
        val savedY = scroll?.scrollY ?: 0
        val savedH = scroll?.getChildAt(0)?.height ?: 0
        val oldContainerH = container.height
        if (oldContainerH > 0) container.minimumHeight = oldContainerH
        block()
        container.post {
            container.minimumHeight = 0
            if (scroll != null && savedY > 0) {
                val newH = scroll.getChildAt(0)?.height ?: 0
                val y = NavState.restoreY(savedY, savedH, newH, scroll.height)
                if (y > 0) scroll.scrollTo(0, y)
                // minHeight 清除后再布局一次，位置再对齐一遍防回弹
                scroll.post { if (y > 0) scroll.scrollTo(0, y) }
            }
        }
    }

    /**
     * 主线程回放建视图：CACHE_ONLY 模式下重跑 work()，
     * 取数全部命中缓存、视图与动画都在主线程构建。成功返回 true。
     * 时间戳槽定高（STAMP_SLOT_DP），清字/换内容都不改变占高。
     */
    private fun buildOnMain(
        container: LinearLayout,
        work: () -> View,
        stamp: Long?,
        keepStampSlot: Boolean,
    ): Boolean {
        val latch = java.util.concurrent.CountDownLatch(1)
        val ok = AtomicBoolean(false)
        runOnUiThread {
            try {
                api.fetchMode = GithubApi.FetchMode.CACHE_ONLY
                val v = work()
                swapViews(container) {
                    container.removeAllViews()
                    if (stamp != null || keepStampSlot) {
                        container.addView(textView(
                            stamp?.let {
                                PageCache.ageLabel(it, System.currentTimeMillis())
                            } ?: "",
                            11.5f, p.textFaint,
                        ).apply {
                            tag = STAMP_SLOT_TAG
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                dp(NavState.STAMP_SLOT_DP),
                            )
                        })
                    }
                    container.addView(v)
                }
                ok.set(true)
            } catch (_: Throwable) {
                // 回放失败由调用方兜底
            } finally {
                api.fetchMode = GithubApi.FetchMode.NORMAL
                latch.countDown()
            }
        }
        latch.await(15, java.util.concurrent.TimeUnit.SECONDS)
        return ok.get()
    }

    /** 并行执行两个取数（详情页多接口并行），模式/时间戳/变化标记正确传播合并。 */
    internal fun <A, B> parallel(a: () -> A, b: () -> B): Pair<A, B> {
        val mode = api.fetchMode
        var ra: Result<A>? = null
        var rb: Result<B>? = null
        var stampA: Long? = null
        var stampB: Long? = null
        var changedA = false
        var changedB = false
        val ta = Thread {
            api.fetchMode = mode; api.resetCacheStamp(); api.resetChanged()
            ra = runCatching(a); stampA = api.oldestCacheStamp(); changedA = api.dataChanged()
            api.fetchMode = GithubApi.FetchMode.NORMAL
        }
        val tb = Thread {
            api.fetchMode = mode; api.resetCacheStamp(); api.resetChanged()
            rb = runCatching(b); stampB = api.oldestCacheStamp(); changedB = api.dataChanged()
            api.fetchMode = GithubApi.FetchMode.NORMAL
        }
        ta.start(); tb.start(); ta.join(); tb.join()
        api.mergeStamp(stampA); api.mergeStamp(stampB)
        if (changedA || changedB) api.markDataChanged()
        return ra!!.getOrThrow() to rb!!.getOrThrow()
    }

    // ---------- 预取（低优先级单线程，可取消，10 分钟内不重复）----------
    private val prefetchExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "prefetch").apply { priority = Thread.MIN_PRIORITY; isDaemon = true }
    }
    private val prefetchGeneration = AtomicInteger(0)
    private val prefetchedAt = mutableMapOf<String, Long>()

    internal fun prefetch(key: String, task: () -> Unit) {
        val now = System.currentTimeMillis()
        synchronized(prefetchedAt) {
            val last = prefetchedAt[key] ?: 0L
            if (now - last < 10 * 60_000) return
            prefetchedAt[key] = now
        }
        val gen = prefetchGeneration.get()
        prefetchExecutor.execute {
            if (gen != prefetchGeneration.get() || token == null) return@execute
            try {
                api.fetchMode = GithubApi.FetchMode.NORMAL
                task()
                Thread.sleep(150) // 限流友好：预取之间留间隔
            } catch (_: Exception) { /* 预取失败静默 */ }
            finally { api.fetchMode = GithubApi.FetchMode.NORMAL }
        }
    }

    internal fun cancelPrefetch() {
        prefetchGeneration.incrementAndGet()
        synchronized(prefetchedAt) { prefetchedAt.clear() }
    }

    /** 底栏五页预加载：通知/Gist/我的先热身，点过去即出缓存。 */
    private fun prefetchTabs() {
        prefetch("tab:notifications") { api.notifications() }
        prefetch("tab:gists") { api.myGists() }
        prefetch("tab:me") { api.me() }
    }

    /**
     * 登录失效引导卡（v0.20.2）：提示 +「重新登录」主按钮直达设备码登录页
     * +「切换账号」次入口进账号管理。全站 401 统一用此卡，不许无入口。
     */
    internal fun authExpiredCard(msg: String): View = card(p).apply {
        background = rounded(p.dangerSoft, Palette.R_CARD)
        addView(textView(msg, 15f, p.danger))
        addView(spacer(10))
        addView(primaryButton(AuthGuide.RELOGIN_LABEL) { showLogin() })
        addView(ghostButton(AuthGuide.SWITCH_LABEL) {
            push("账号管理") { accountsView() }
        })
    }

    internal fun primaryButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 15f * ThemeRuntime.settings.textScale
        typeface = themeTypeface(true, false, false)
        setTextColor(p.onAccent)
        background = rounded(p.accent, Palette.R_BUTTON)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    internal fun ghostButton(label: String, onClick: () -> Unit): Button = Button(this).apply {
        text = label
        textSize = 15f * ThemeRuntime.settings.textScale
        typeface = themeTypeface(false, false, false)
        setTextColor(p.text)
        background = rounded(p.surface, Palette.R_BUTTON, p.divider)
        setPadding(dp(16), dp(10), dp(16), dp(10))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(10) }
        setOnClickListener { onClick() }
    }

    internal fun repoCard(repo: Repo): View = card(p).apply {
        val nameRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        // 图标自适应：仓库 icon/logo -> owner 头像 -> 首字母语言色片
        nameRow.addView(repoIconView(p, repo, http, sizeDp = 36, radiusDp = 12, rightMarginDp = 10))
        nameRow.addView(textView(repo.owner + "/", 15.5f, p.textFaint))
        nameRow.addView(textView(repo.name, 15.5f, p.text, bold = true).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        nameRow.addView(badge(
            p, if (repo.private) "私有" else "公开",
            if (repo.private) p.amberSoft else p.surfaceMuted,
            if (repo.private) p.amber else p.textDim,
        ))
        addView(nameRow)
        if (!repo.description.isNullOrBlank()) {
            addView(spacer(4))
            addView(textView(repo.description, 13f, p.textDim).apply { maxLines = 2 })
        }
        addView(spacer(10))
        val meta = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (!repo.language.isNullOrBlank()) {
            meta.addView(View(this@MainActivity).apply {
                background = rounded(languageColor(repo.language), Palette.R_PILL)
                layoutParams = LinearLayout.LayoutParams(dp(9), dp(9)).apply { rightMargin = dp(5) }
            })
            meta.addView(textView(repo.language, 12.5f, p.textFaint))
            meta.addView(textView("    ", 12.5f, p.textFaint))
        }
        meta.addView(textView("★ ${repo.stars}    ⑂ ${repo.forks}", 12.5f, p.textFaint))
        val rel = relativeTime(repo.updatedAt)
        if (rel.isNotEmpty()) {
            meta.addView(textView(rel, 12.5f, p.textFaint).apply {
                gravity = Gravity.END
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
        }
        addView(meta)
        setOnClickListener { push(repo.fullName) { repoDetailView(repo) } }
    }

    /** 彩色头像片：chipColors(seed) 底色 + 首字母前景色（DSH Go 账号卡形态）。 */
    private fun avatarChip(
        login: String?, sizeDp: Int, radiusDp: Int, textSp: Float, rightMarginDp: Int = 0,
    ): TextView {
        val (chipBg, chipFg) = p.chipColors((login ?: "GitHub").hashCode())
        return textView(
            login?.firstOrNull()?.uppercase() ?: "G", textSp, chipFg,
            bold = true, gravity = Gravity.CENTER, maxLines = 1,
        ).apply {
            background = rounded(chipBg, radiusDp)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
                .apply { rightMargin = dp(rightMarginDp) }
        }
    }

    /** 彩色图标片：chipColors(seed) 底色 + 图标前景色。 */
    private fun iconChip(
        iconRes: Int, seed: Int, sizeDp: Int, radiusDp: Int, iconDp: Int,
        rightMarginDp: Int = 0,
    ): LinearLayout {
        val (chipBg, chipFg) = p.chipColors(seed)
        return LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = rounded(chipBg, radiusDp)
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
                .apply { rightMargin = dp(rightMarginDp) }
            addView(ImageView(this@MainActivity).apply {
                setImageResource(iconRes)
                setColorFilter(chipFg)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(iconDp), dp(iconDp))
            })
        }
    }

    /**
     * 分组卡内仓库行（DSH Go 行形态）：40 自适应图标片（仓库 icon/logo ->
     * owner 头像 -> 首字母语言色片，见 ui.repoIconView）+ 名称/描述/元信息列 + 箭头。
     * tag = 16+40+12，分隔线缩进对齐文字起始。
     */
    internal fun repoRow(repo: Repo): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        background = rowPressedBg(p)
        isClickable = true
        isFocusable = true
        contentDescription = repo.fullName
        setPadding(dp(16), dp(12), dp(14), dp(12))
        tag = 16 + 40 + 12
        addView(repoIconView(p, repo, http, sizeDp = 40, radiusDp = 13, rightMarginDp = 12))
        addView(LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            val nameRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(textView(repo.owner + "/", Palette.T_BODY, p.textFaint, maxLines = 1))
            nameRow.addView(textView(repo.name, Palette.T_BODY, p.text, bold = true, maxLines = 1).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            nameRow.addView(badge(
                p, if (repo.private) "私有" else "公开",
                if (repo.private) p.amberSoft else p.surfaceMuted,
                if (repo.private) p.amber else p.textDim,
            ).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { leftMargin = dp(6) }
            })
            addView(nameRow)
            if (!repo.description.isNullOrBlank()) {
                addView(textView(repo.description, Palette.T_CAPTION, p.textDim, maxLines = 2).apply {
                    setPadding(0, dp(3), 0, 0)
                })
            }
            val meta = mutableListOf<String>()
            if (!repo.language.isNullOrBlank()) meta.add(repo.language)
            meta.add("★ ${repo.stars}")
            meta.add("⑂ ${repo.forks}")
            relativeTime(repo.updatedAt).takeIf { it.isNotEmpty() }?.let { meta.add(it) }
            addView(textView(meta.joinToString("  ·  "), Palette.T_CAPTION, p.textFaint, maxLines = 1).apply {
                setPadding(0, dp(5), 0, 0)
            })
        })
        addView(textView("›", 20f, p.textFaint).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setPadding(dp(8), 0, 0, 0)
        })
        setOnClickListener { push(repo.fullName) { repoDetailView(repo) } }
    }

    // ---------- 登录 ----------
    internal fun showLogin(addAccount: Boolean = false) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val (scroll, col) = scrollColumn(p)
        col.addView(spacer(28))
        col.addView(bigTitle(p, if (addAccount) "添加账号" else "GitHub 客户端"))
        if (addAccount) {
            col.addView(textView(
                "当前账号 ${currentLogin?.let { "@$it" } ?: "无"} 保留，登录新账号后自动切换。",
                14f, p.textDim,
            ))
            col.addView(ghostButton("返回（不添加）") { showShell() })
        }
        col.addView(textView("原生客户端 · 只连 GitHub 官方域名 · 无遥测无代理", 14f, p.textDim))
        col.addView(spacer(16))

        val status = textView("", 14f, p.textDim)
        // 设备码
        col.addView(card(p).apply {
            addView(textView("设备码登录（全量权限）", 16f, p.text, bold = true))
            addView(textView(
                "将申请以下全部权限，授权页请核对后确认。本应用不接触密码，只连 GitHub 官方域名。",
                14f, p.textDim,
            ))
            for ((scope, label) in com.prism.githubclient.core.Scopes.LABELS) {
                addView(textView("· $scope — $label", 13f, p.textDim))
            }
            addView(spacer(8))
            addView(primaryButton("获取设备码并登录") { startDeviceFlow(status) })
        })
        // PAT
        val patInput = EditText(this).apply {
            hint = "粘贴 fine-grained PAT"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setTextColor(p.text)
            setHintTextColor(p.textDim)
            background = glass(p, Palette.R_INPUT)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        col.addView(card(p).apply {
            addView(textView("PAT 登录（全量权限）", 16f, p.text, bold = true))
            addView(textView(
                "建议经典 PAT 勾全量 scope：repo、workflow、delete_repo、admin:org、project、gist、notifications、user、write:packages、codespace、security_events。fine-grained 需逐项给足仓库与组织权限，Projects 等面可能仍受限。粘贴后请清空剪贴板。",
                14f, p.textDim,
            ))
            addView(spacer(8))
            addView(patInput)
            addView(spacer(8))
            addView(primaryButton("用 PAT 登录") {
                val tok = patInput.text.toString().trim()
                if (tok.isEmpty()) { status.text = "请先粘贴 PAT"; return@primaryButton }
                patInput.setText("")
                clearClipboardIfMatches(tok)
                verifyAndSave(tok, "pat", status)
            })
        })
        col.addView(status)
        col.addView(textView(
            "防钓鱼：设备码只在 github.com 官方页面输入；任何让你把码或 Token 发给他人/第三方网站的都是诈骗。",
            13f, p.danger,
        ))
        setContentView(scroll)
    }

    /** 剪贴板里若正是刚粘贴的令牌，提交后立即清空，不留给其他应用读。 */
    private fun clearClipboardIfMatches(secret: String) {
        runCatching {
            val cm = getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                as android.content.ClipboardManager
            val clip = cm.primaryClip
            val text = if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
            } else null
            if (text == secret) {
                if (android.os.Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
                else cm.setPrimaryClip(android.content.ClipData.newPlainText("", ""))
            }
        }
    }

    private fun startDeviceFlow(status: TextView) {
        val clientId = BuildConfig.OAUTH_CLIENT_ID
        if (clientId.isBlank() || clientId.startsWith("REPLACE")) {
            status.text = "尚未配置 OAuth App client_id：请先在 GitHub 建 OAuth App（开设备流），把 client_id 填入构建配置；或先用 PAT 登录。"
            return
        }
        status.text = "正在获取设备码…"
        // 裸 http：添加账号时不把现有账号令牌发到登录端点
        val bareHttp = GithubHttp(tokenProvider = { null })
        Thread {
            try {
                val dc = DeviceFlow.requestCode(bareHttp, clientId)
                runOnUiThread {
                    status.text = "一次性码：${dc.userCode}\n已打开浏览器，请在官方页面输入确认（${dc.expiresInSec / 60} 分钟内有效）"
                    runCatching {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(dc.verificationUri)))
                    }.onFailure {
                        status.text = "一次性码：${dc.userCode}\n未找到浏览器，请手动打开 ${dc.verificationUri} 输入确认"
                    }
                }
                polling.set(true)
                var interval = dc.intervalSec
                val deadline = System.currentTimeMillis() + dc.expiresInSec * 1000
                while (polling.get() && System.currentTimeMillis() < deadline) {
                    Thread.sleep(interval * 1000)
                    when (val r = DeviceFlow.poll(bareHttp, clientId, dc.deviceCode)) {
                        is DeviceFlow.PollResult.Success -> {
                            polling.set(false)
                            runOnUiThread { verifyAndSave(r.grant.accessToken, "device", status, r.grant) }
                            return@Thread
                        }
                        is DeviceFlow.PollResult.Pending -> Unit
                        is DeviceFlow.PollResult.SlowDown -> interval = r.intervalSec
                        is DeviceFlow.PollResult.Failed -> {
                            polling.set(false)
                            runOnUiThread { status.text = r.message }
                            return@Thread
                        }
                    }
                }
                runOnUiThread { status.text = "设备码已过期，请重新获取" }
            } catch (e: Exception) {
                runOnUiThread { status.text = e.message ?: "获取设备码失败" }
            }
        }.start()
    }

    private fun verifyAndSave(
        tok: String, kind: String, status: TextView,
        grant: com.prism.githubclient.core.TokenGrant? = null,
    ) {
        status.text = "正在验证…"
        val old = token
        token = tok
        Thread {
            try {
                api.cache = pageCacheStore.cacheFor(tok)
                val me = api.me()
                tokenStore.saveAccount(me.login, kind, tok, grant)
                tokenKind = kind
                currentLogin = me.login
                DownloadManager.currentAccount = me.login
                com.prism.githubclient.radar.RadarStore.init(this, me.login)
                runCatching { RadarPoller.schedule(this) }
                runOnUiThread {
                    status.text = "已登录 @${me.login}"
                    showShell()
                }
            } catch (e: Exception) {
                if (token == tok) {
                    token = old
                    old?.let { api.cache = pageCacheStore.cacheFor(it) }
                }
                runOnUiThread { status.text = "验证失败：${e.message}" }
            }
        }.start()
    }


    /** 切换当前账号：取消预取、换令牌与缓存、雷达/下载隔离跟随、回首页。 */
    internal fun switchAccount(login: String) {
        // 保险库损坏时 vaultForWrite 抛错拒覆盖（审查修复）：提示而非崩溃
        val switched = try {
            tokenStore.switchAccount(login)
        } catch (e: Exception) {
            toast("账号保险库损坏，已拒绝覆盖：${e.message}")
            return
        }
        val (kind, tok) = switched ?: run {
            toast("账号不存在或令牌已失效，请重新添加")
            return
        }
        cancelPrefetch()
        token = tok
        tokenKind = kind
        currentLogin = login
        DownloadManager.currentAccount = login
        api.cache = pageCacheStore.cacheFor(tok)
        com.prism.githubclient.radar.RadarStore.init(this, login)
        runCatching { RadarPoller.schedule(this) }
        unreadCount = 0
        tab = 0
        toast("已切换到 @$login")
        showShell()
    }

    /** 移除账号：清令牌/缓存/雷达/下载；移除当前账号时切剩余账号或回登录页。 */
    internal fun removeAccountFlow(login: String) {
        val wasActive = login.equals(currentLogin, ignoreCase = true)
        val removedToken = tokenStore.vault().tokenOf(login)
        val vault = try {
            tokenStore.removeAccount(login)
        } catch (e: Exception) {
            toast("账号保险库损坏，已拒绝覆盖：${e.message}")
            return
        }
        removedToken?.let { pageCacheStore.clearAccount(it) }
        com.prism.githubclient.radar.RadarStore.clearAccount(this, login)
        OfflineManager.clearAccount(this, login)
        DownloadManager.clearAccount(login)
        if (!wasActive) {
            toast("已移除 @$login")
            renderTop()
            return
        }
        cancelPrefetch()
        val next = vault.active
        if (next == null) {
            com.prism.githubclient.radar.RadarPoller.cancel(this)
            api.cache = null
            token = null
            currentLogin = null
            DownloadManager.currentAccount = null
            navStack.clear()
            showLogin()
        } else {
            switchAccount(next.login)
        }
    }

    // ---------- 仓库列表 / 搜索 / 我的 ----------
    /** 首页（FlClash 骨架：状态总览卡 + 指标小卡 + 快捷入口 + 列表；Muse 令牌融合）。 */
    private fun repoListView(): View {
        val (scroll, col) = scrollColumn(p)
        async(col) {
            val page = api.myRepos()
            val me = runCatching { api.me() }.getOrNull()
            val unread = runCatching { api.notifications().count { it.unread } }.getOrDefault(0)
            if (unread != unreadCount) {
                unreadCount = unread
                runOnUiThread { if (navStack.size == 1) renderTop() }
            }
            page.items.take(5).forEach { repo ->
                prefetch("repo:${repo.fullName}") {
                    api.repo(repo.owner, repo.name)
                    api.readme(repo.owner, repo.name)
                    api.contents(repo.owner, repo.name, "", repo.defaultBranch)
                }
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            // 账号 hero（白卡）：48 彩色头像片 + 名称/副题 + 已连接 + 箭头，点进「我的」
            inner.addView(heroCard(p).apply {
                isClickable = true
                isFocusable = true
                contentDescription = me?.let { "@${it.login}，已连接" } ?: "GitHub，已连接"
                setOnClickListener { switchTab(4) }
                val top = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(avatarChip(me?.login, 48, 16, 19f, rightMarginDp = 13))
                top.addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(textView(me?.let { "@${it.login}" } ?: "GitHub", 17f, p.text, bold = true, maxLines = 1))
                    addView(textView(
                        if (tokenKind == "device") "设备码登录 · 全量权限" else "PAT 登录",
                        13f, p.textDim, maxLines = 1,
                    ))
                })
                top.addView(badge(p, "已连接", p.successSoft, p.success))
                top.addView(textView("›", 20f, p.textFaint).apply {
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    setPadding(dp(6), 0, 0, 0)
                })
                addView(top)
            })
            // 指标：一张白分组卡三列，发丝竖分隔（值 22 粗非衬线 + 标签 12 灰）
            fun metric(value: String, label: String, onClick: (() -> Unit)? = null): View =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    setPadding(dp(4), dp(2), dp(4), dp(2))
                    addView(textView(value, 22f, p.text, bold = true, gravity = Gravity.CENTER, maxLines = 1))
                    addView(textView(label, 12f, p.textFaint, gravity = Gravity.CENTER, maxLines = 1).apply {
                        setPadding(0, dp(2), 0, 0)
                    })
                    if (onClick != null) {
                        isClickable = true
                        isFocusable = true
                        contentDescription = "$label $value"
                        setOnClickListener { onClick() }
                    }
                }
            fun metricDivider(): View = View(this).apply {
                setBackgroundColor(p.divider)
                layoutParams = LinearLayout.LayoutParams(hairlinePx(), dp(36))
                    .apply { gravity = Gravity.CENTER_VERTICAL }
            }
            inner.addView(card(p).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = rounded(p.surface, 24, p.divider)
                setPadding(dp(6), dp(14), dp(6), dp(14))
                addView(metric("${page.items.size}", "本页仓库") {
                    push("健康看板") { healthBoardView() }
                })
                addView(metricDivider())
                addView(metric("$unread", "未读通知") { switchTab(2) })
                addView(metricDivider())
                addView(metric("${page.items.count { it.private }}", "私有仓库"))
            })
            // 快捷入口：小标题 + 白卡四宫格（48 彩色图标片 + 12 标签）
            inner.addView(groupLabel(p, "快捷入口"))
            fun shortcut(iconRes: Int, label: String, desc: String, onClick: () -> Unit): View =
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    isClickable = true
                    isFocusable = true
                    contentDescription = "$label，$desc"
                    addView(iconChip(iconRes, label.hashCode(), 48, 16, 23))
                    addView(textView(label, 12f, p.textDim, gravity = Gravity.CENTER, maxLines = 1).apply {
                        setPadding(0, dp(7), 0, 0)
                    })
                    setOnClickListener { onClick() }
                }
            inner.addView(card(p).apply {
                orientation = LinearLayout.HORIZONTAL
                background = rounded(p.surface, 24, p.divider)
                setPadding(dp(10), dp(16), dp(10), dp(14))
                addView(shortcut(R.drawable.ic_book, "新建仓库", "从模板或空白创建") {
                    push("新建仓库") { createRepoView() }
                })
                addView(shortcut(R.drawable.ic_search, "搜索", "仓库 · 用户 · 代码 · Issue") { switchTab(1) })
                addView(shortcut(R.drawable.ic_key, "软件签名", "生成签名并推送到仓库") {
                    push("软件签名") { signingHomeView() }
                })
                addView(shortcut(R.drawable.ic_download, "下载管理", "Release / 产物 / 归档") {
                    push("下载管理") { downloadsView() }
                })
            })
            inner.addView(groupLabel(p, "我的仓库"))
            if (page.items.isEmpty()) {
                inner.addView(emptyState(p, "暂无仓库，点上方新建仓库开始"))
            } else {
                // 单张分组卡装全部仓库行（发丝线分隔），不再一仓一卡
                inner.addView(groupCard(p, page.items.map { repoRow(it) }))
            }
            if (page.nextUrl != null) {
                var nextPage = 2
                lateinit var moreBtn: Button
                moreBtn = ghostButton("加载更多") {
                    moreBtn.text = "加载中…"
                    moreBtn.isEnabled = false
                    Thread {
                        try {
                            api.fetchMode = GithubApi.FetchMode.NETWORK
                            val more = api.myRepos(nextPage)
                            runOnUiThread {
                                inner.addView(groupCard(p, more.items.map { repoRow(it) }), inner.childCount - 1)
                                if (more.nextUrl == null) inner.removeView(moreBtn)
                                else { nextPage++; moreBtn.text = "加载更多"; moreBtn.isEnabled = true }
                            }
                        } catch (e: Exception) {
                            runOnUiThread { moreBtn.text = "加载失败，点重试"; moreBtn.isEnabled = true }
                        } finally {
                            api.fetchMode = GithubApi.FetchMode.NORMAL
                        }
                    }.start()
                }
                inner.addView(moreBtn)
            }
            inner
        }
        return scroll
    }

    private fun searchView(): View {
        val (scroll, col) = scrollColumn(p)
        val input = EditText(this).apply {
            hint = "搜索公开仓库，如 kotlin android"
            setTextColor(p.text); setHintTextColor(p.textFaint)
            background = rounded(p.surface, 16, p.divider)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        col.addView(input)
        col.addView(spacer(8))
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(primaryButton("搜索") {
            val q = input.text.toString().trim()
            if (q.isEmpty()) return@primaryButton
            results.removeAllViews()
            async(results) {
                val page = api.searchRepos(q)
                val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                if (page.items.isEmpty()) inner.addView(emptyState(p, "无结果"))
                else inner.addView(groupCard(p, page.items.map { repoRow(it) }))
                inner
            }
        })
        col.addView(results)
        return scroll
    }

    private fun meView(): View {
        val (scroll, col) = scrollColumn(p)
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val me = api.me()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            // 账号 hero（白卡）：52 彩色头像片 + @login 19 粗 + 名称/登录方式行
            inner.addView(heroCard(p).apply {
                val top = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                top.addView(avatarChip(me.login, 52, 16, 21f, rightMarginDp = 14))
                top.addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    addView(textView("@${me.login}", 19f, p.text, bold = true, maxLines = 1))
                    if (!me.name.isNullOrBlank()) {
                        addView(textView(me.name, 14f, p.textDim, maxLines = 1).apply {
                            setPadding(0, dp(2), 0, 0)
                        })
                    }
                    addView(textView(
                        "登录方式：${if (tokenKind == "device") "设备码（全量权限）" else "PAT"}",
                        13f, p.textFaint, maxLines = 1,
                    ).apply { setPadding(0, dp(2), 0, 0) })
                    addView(textView("外连：仅 GitHub 官方域名 + 下载窄例外", 13f, p.textFaint, maxLines = 1))
                })
                addView(top)
            })
            inner.addView(myStatusCard())
            inner.addView(pinnedCard(me.login))
            inner.addView(contributionCard(me.login))
            // 设置与工具按 DSH Go 分组：外观 / 工具 / 账号与数据 / 数据，小标题 + 分组卡
            inner.addView(groupedSection(p, "外观", null, listOf(
                navRow(
                    p, R.drawable.ic_theme, "主题",
                    "模式 · 纯黑 · 底栏 · 液态玻璃 · 字体 · 配色",
                    trailing = ThemeSettingsLogic.summary(p.settings),
                ) {
                    push("主题") { themeSettingsView() }
                },
            )))
            inner.addView(textView(
                "权限只留联网 · 无遥测 · 无自填代理",
                13f, p.textFaint,
            ).apply { setPadding(dp(6), 0, dp(6), dp(2)) })
            inner.addView(groupedSection(p, "工具", null, listOf(
                navRow(p, R.drawable.ic_key, "软件签名", "生成签名并推送到仓库") {
                    push("软件签名") { signingHomeView() }
                },
                navRow(p, R.drawable.ic_repo, "批量运维台", "模板中心 · 多仓一键下发 · 新仓向导") {
                    push("批量运维台") { opsHomeView() }
                },
                navRow(p, R.drawable.ic_health, "健康看板", "多仓构建/告警/Release 红黄绿总览") {
                    push("健康看板") { healthBoardView() }
                },
                navRow(
                    p, R.drawable.ic_radar, "更新雷达",
                    RadarStore.apply { init(this@MainActivity) }.config.let {
                        if (it.enabled) "已开启 · 关注 ${it.repos.size} 个仓库 · 每 ${it.intervalMinutes} 分钟"
                        else "默认关闭 · 新 Release / 构建失败 / 新通知提醒"
                    },
                ) {
                    push("更新雷达") { radarView() }
                },
                navRow(
                    p, R.drawable.ic_offline, "离线包",
                    OfflineManager.packs(this).let {
                        if (it.isEmpty()) "源码 + Release 附件整包离线保存"
                        else "${it.size} 个包 · 断网看文件装 APK"
                    },
                ) {
                    push("离线包") { offlineView() }
                },
                navRow(
                    p, R.drawable.ic_download, "下载管理",
                    DownloadManager.activeCount().let {
                        if (it > 0) "$it 个任务进行中" else "Release / 产物 / 归档 / 文件下载"
                    },
                ) {
                    push("下载管理") { downloadsView() }
                },
                navRow(
                    p, R.drawable.ic_download, "下载方式",
                    "Release / 产物 / 日志 / 源码 / 文件下载走哪条路",
                    trailing = downloadMethod().label,
                ) {
                    val current = downloadMethod()
                    choiceSheet(
                        "下载方式",
                        DownloadMethod.entries.map { it.label to it.subtitle },
                        DownloadMethod.entries.indexOf(current),
                    ) { index ->
                        val picked = DownloadMethod.entries[index]
                        DownloadMethodStore.save(this@MainActivity, picked)
                        toast("下载方式已切换为${picked.label}")
                        renderTop()
                    }
                },
                navRow(p, R.drawable.ic_code, "代码编辑器", "多标签 · 本地/仓库文件 · 高亮补全") {
                    push("编辑器") { editorView() }
                },
            )))
            inner.addView(groupedSection(p, "账号与数据", null, listOf(
                navRow(
                    p, R.drawable.ic_key, "数据与密钥",
                    com.prism.githubclient.core.MasterKeyLogic.statusText(
                        com.prism.githubclient.auth.MasterKey.count(),
                    ) + " · 导出/导入",
                ) {
                    push("数据与密钥") { dataKeyView() }
                },
                navRow(
                    p, R.drawable.ic_person, "账号管理",
                    tokenStore.vault().accounts.size.let {
                        if (it > 1) "$it 个账号 · 当前 @${me.login}" else "多账号切换 · 当前 @${me.login}"
                    },
                ) {
                    push("账号管理") { accountsView() }
                },
                navRow(p, R.drawable.ic_person, "我的资料", "@${me.login}") {
                    push("我的资料") { userProfileView(me.login) }
                },
                navRow(p, R.drawable.ic_book, "我的组织", "组织与团队") {
                    push("我的组织") { orgsView() }
                },
                navRow(p, R.drawable.ic_book, "我的 Projects", "项目看板") {
                    push("我的 Projects") { myProjectsView() }
                },
                navRow(p, R.drawable.ic_play, "Codespaces", "实例启停 · Codespaces Secrets") {
                    push("Codespaces") { codespacesHubView() }
                },
                navRow(p, R.drawable.ic_search, "平台工具", "限流 · Meta · 模板 · 企业只读") {
                    push("平台工具") { platformToolsView() }
                },
                navRow(
                    p, R.drawable.ic_person, "用户与社交",
                    "封锁 · 邮箱 · 密钥 · 邀请 · Packages · 账单 · Lists · 趋势",
                ) {
                    push("用户与社交") { userSocialHubView(me.login) }
                },
            )))
            // 数据：页面缓存行式布局 + ghost 清除胶囊（确认/清缓存逻辑不变）
            val (cacheCount, cacheBytes) = api.cache?.stats() ?: (0 to 0L)
            inner.addView(groupedSection(p, "数据", null, listOf(
                LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(Palette.ROW_MIN_H)
                    setPadding(dp(16), dp(12), dp(14), dp(12))
                    tag = Palette.PAD_CARD_H
                    addView(LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                        )
                        addView(textView("页面缓存", Palette.T_HEADLINE, p.text, maxLines = 1))
                        addView(textView(
                            "已缓存 $cacheCount 页 · " +
                                "${"%.1f".format(cacheBytes / 1024.0 / 1024.0)} MB" +
                                "（加密存本机，打开先出缓存再刷新）",
                            Palette.T_CAPTION, p.textFaint, maxLines = 2,
                        ).apply { setPadding(0, dp(2), 0, 0) })
                    })
                    addView(textView("清除缓存", 13.5f, p.text, gravity = Gravity.CENTER, maxLines = 1).apply {
                        background = rounded(p.surface, Palette.R_PILL, p.divider)
                        setPadding(dp(13), dp(7), dp(13), dp(7))
                        isClickable = true
                        isFocusable = true
                        contentDescription = "清除缓存"
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { leftMargin = dp(12) }
                        setOnClickListener {
                            confirm("清除缓存", "删除本机全部页面缓存？下次打开将重新加载。", "清除") {
                                Thread {
                                    api.cache?.clear()
                                    runOnUiThread { refreshCurrentPage() }
                                }.start()
                            }
                        }
                    })
                },
            )))
            inner.addView(ghostButton("退出当前账号 @${me.login}") {
                confirm(
                    "退出当前账号",
                    "移除 @${me.login} 并删除本机其令牌、缓存、雷达与下载记录？" +
                        "其他已保存账号不受影响。",
                    "退出",
                ) { removeAccountFlow(me.login) }
            })
            inner.addView(textView(
                "退出只删本机令牌；彻底撤销 OAuth 授权在「用户与社交」里（需 Client Secret），PAT 到网页删除。",
                13f, p.textDim,
            ))
            inner
        }
        return scroll
    }

    /** 仓库权限显隐：(showAdmin, showWrite)，与旧版详情页判定完全一致。 */
    internal fun repoAccessFlags(repo: Repo): Pair<Boolean, Boolean> {
        val access = com.prism.githubclient.core.RepoAccess.resolve(
            repo.owner, currentLogin,
            if (repo.permAdmin == null && repo.permPush == null) null
            else com.prism.githubclient.core.RepoAccess.Perms(
                repo.permAdmin == true, repo.permPush == true, true
            ),
        )
        return com.prism.githubclient.core.RepoAccess.showAdmin(access) to
            com.prism.githubclient.core.RepoAccess.showWrite(access)
    }

    /**
     * 仓库详情一级分类（UI4 分类收纳）：代码/协作/运维/设置四入口，
     * [items] 为该类二级项标题清单（顺序即二级页行序，项数即一级尾标）。
     * 无权限的项不进清单、无项的类不出现（与旧版整段隐藏一致，
     * 不摆点进去为空的死入口）：管理员四类 5/5/8/2=20 项，
     * 只读仓三类 4/5/3=12 项，与收纳前平铺清单逐项相同。
     * 清单与 [repoCategoryView] 的实际行由 RepoDetailCategoryTest 锁死一致。
     */
    internal class RepoCategory(
        val key: String,
        val title: String,
        val iconRes: Int,
        val items: List<String>,
    )

    internal fun repoDetailCategories(repo: Repo): List<RepoCategory> {
        val (showAdmin, showWrite) = repoAccessFlags(repo)
        return listOfNotNull(
            RepoCategory(
                "code", "代码", R.drawable.ic_folder,
                listOfNotNull(
                    "文件",
                    if (showWrite) "上传文件" else null,
                    "分支", "提交历史", "比较",
                ),
            ),
            RepoCategory(
                "collab", "协作", R.drawable.ic_issue,
                listOf("Issue / PR", "Discussions", "Projects", "贡献者 / Star / Fork", "动态"),
            ),
            RepoCategory(
                "ops", "运维", R.drawable.ic_play,
                listOfNotNull(
                    "Actions", "Releases",
                    if (showAdmin) "Secrets / Variables" else null,
                    "洞察 / 下载源码",
                    if (showAdmin) "安全" else null,
                    if (showAdmin) "仓库长尾" else null,
                    if (showWrite) "Codespaces" else null,
                    if (showAdmin) "Dependabot Secrets" else null,
                ),
            ),
            if (showAdmin) RepoCategory(
                "settings", "设置", R.drawable.ic_key,
                listOf("仓库设置", "高级设置"),
            ) else null,
        )
    }

    /**
     * 仓库详情二级页：某一级分类下的全部原有行（DSH Go 分组平铺：
     * 分组标签 + 一张分组卡装行）。行与点击 handler 为收纳前原样搬移，
     * 每次构建新建行视图（不复用已挂载视图，防重复 addView 崩溃）；
     * 权限门控与旧版相同（设置类非管理员直达亦为空）。
     */
    internal fun repoCategoryView(repo: Repo, key: String): View {
        val (scroll, col) = scrollColumn(p)
        val (showAdmin, showWrite) = repoAccessFlags(repo)
        val rows: List<View> = when (key) {
            "code" -> listOfNotNull(
                navRow(p, R.drawable.ic_folder, "文件", "浏览 ${repo.defaultBranch} 分支文件树") {
                    push("文件") { fileTreeView(repo, "") }
                },
                if (showWrite) navRow(p, R.drawable.ic_file, "上传文件", "多文件 / 目录 / 压缩包原子提交") {
                    push("上传文件") { uploadView(repo) }
                } else null,
                navRow(p, R.drawable.ic_repo, "分支", "分支管理与保护") {
                    push("分支") { branchesView(repo) }
                },
                navRow(p, R.drawable.ic_tag, "提交历史", "最近提交记录") {
                    push("提交历史") { commitsView(repo) }
                },
                navRow(p, R.drawable.ic_search, "比较", "分支 / 标签差异") {
                    push("比较") { compareView(repo) }
                },
            )
            "collab" -> listOf(
                navRow(p, R.drawable.ic_issue, "Issue / PR", "议题、拉取请求与评审") {
                    push("Issue / PR") { issuesHomeView(repo) }
                },
                navRow(p, R.drawable.ic_note, "Discussions", "讨论区 · 问答采纳") {
                    push("Discussions") { discussionsView(repo) }
                },
                navRow(p, R.drawable.ic_book, "Projects", "项目看板 · 状态流转") {
                    push("Projects") { repoProjectsView(repo) }
                },
                navRow(p, R.drawable.ic_person, "贡献者 / Star / Fork", "参与者与社交") {
                    push("贡献者 / Star / Fork") { repoSocialView(repo) }
                },
                navRow(p, R.drawable.ic_bell, "动态", "仓库事件流") {
                    push("动态") { repoEventsView(repo.owner, repo.name) }
                },
            )
            "ops" -> listOfNotNull(
                navRow(p, R.drawable.ic_play, "Actions", "工作流运行、日志与产物") {
                    push("Actions") { actionsHomeView(repo) }
                },
                navRow(p, R.drawable.ic_tag, "Releases", "版本发布与附件") {
                    push("Releases") { releasesHomeView(repo) }
                },
                if (showAdmin) navRow(p, R.drawable.ic_key, "Secrets / Variables", "密钥与变量管理") {
                    push("Secrets / Variables") { secretsView(repo) }
                } else null,
                navRow(p, R.drawable.ic_search, "洞察 / 下载源码", "语言占比与归档下载") {
                    push("洞察") { repoInsightsView(repo) }
                },
                if (showAdmin) navRow(p, R.drawable.ic_issue, "安全", "安全告警与规则集") {
                    push("安全") { repoSecurityView(repo) }
                } else null,
                if (showAdmin) navRow(p, R.drawable.ic_search, "仓库长尾", "流量统计、Check/部署、公告、Autolinks 等") {
                    push("仓库长尾") { repoTailHubView(repo) }
                } else null,
                if (showWrite) navRow(p, R.drawable.ic_play, "Codespaces", "本仓库实例列表与创建") {
                    push("Codespaces") { repoCodespacesView(repo) }
                } else null,
                if (showAdmin) navRow(p, R.drawable.ic_key, "Dependabot Secrets", "Dependabot 专用密钥") {
                    push("Dependabot Secrets") { repoDependabotSecretsView(repo) }
                } else null,
            )
            "settings" -> if (!showAdmin) emptyList() else listOf(
                navRow(p, R.drawable.ic_person, "仓库设置", "名称、可见性、合并选项") {
                    push("仓库设置") { repoSettingsView(repo) }
                },
                navRow(p, R.drawable.ic_key, "高级设置", "协作者、Pages、Webhook、环境") {
                    push("高级设置") { repoAdminView(repo) }
                },
            )
            else -> emptyList()
        }
        if (rows.isEmpty()) {
            col.addView(emptyState(p, "暂无可用功能"))
        } else {
            col.addView(groupedSection(p, repo.fullName, null, rows))
        }
        return scroll
    }

    // ---------- 仓库详情 ----------
    internal fun repoDetailView(repo: Repo): View {
        val (scroll, col) = scrollColumn(p)
        col.addView(heroCard(p).apply {
            val nameRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(textView(repo.name, 20f, p.text, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            nameRow.addView(badge(
                p, if (repo.private) "私有" else "公开",
                if (repo.private) p.amberSoft else p.surfaceMuted,
                if (repo.private) p.amber else p.textDim,
            ))
            addView(nameRow)
            if (!repo.description.isNullOrBlank()) {
                addView(spacer(5))
                addView(textView(repo.description, 14f, p.textDim))
            }
            addView(spacer(10))
            addView(textView(
                "默认分支 ${repo.defaultBranch} · ★ ${repo.stars} · ⑂ ${repo.forks}" +
                    (repo.language?.let { " · $it" } ?: ""),
                13f, p.textFaint,
            ))
            if (repo.topics.isNotEmpty()) {
                addView(spacer(8))
                val topics = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                repo.topics.take(4).forEach { t ->
                    topics.addView(badge(p, t, p.accentSoft, p.accent).apply {
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { rightMargin = dp(6) }
                    })
                }
                addView(topics)
            }
        })
        // 快捷行：常用四项直达（与二级页同 handler 的别名入口，不新增路由）；
        // 其余全部收进下方四类二级页，详情页不再平铺 20 行。
        col.addView(groupLabel(p, "快捷入口"))
        fun shortcut(iconRes: Int, label: String, desc: String, onClick: () -> Unit): View =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                isClickable = true
                isFocusable = true
                contentDescription = "$label，$desc"
                addView(iconChip(iconRes, label.hashCode(), 48, 16, 23))
                addView(textView(label, 12f, p.textDim, gravity = Gravity.CENTER, maxLines = 1).apply {
                    setPadding(0, dp(7), 0, 0)
                })
                setOnClickListener { onClick() }
            }
        col.addView(card(p).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(p.surface, 24, p.divider)
            setPadding(dp(10), dp(16), dp(10), dp(14))
            addView(shortcut(R.drawable.ic_folder, "文件", "浏览 ${repo.defaultBranch} 分支文件树") {
                push("文件") { fileTreeView(repo, "") }
            })
            addView(shortcut(R.drawable.ic_issue, "Issue / PR", "议题、拉取请求与评审") {
                push("Issue / PR") { issuesHomeView(repo) }
            })
            addView(shortcut(R.drawable.ic_play, "Actions", "工作流运行、日志与产物") {
                push("Actions") { actionsHomeView(repo) }
            })
            addView(shortcut(R.drawable.ic_tag, "Releases", "版本发布与附件") {
                push("Releases") { releasesHomeView(repo) }
            })
        })
        // 一级菜单：代码/协作/运维/设置四入口（DSH Go 分组平铺：一张
        // 分组卡 + 发丝线行），副题列二级项名、尾标项数，点进二级页；
        // 无权限的类不出现（见 repoDetailCategories），不留死入口。
        col.addView(groupedSection(
            p, "仓库功能", null,
            repoDetailCategories(repo).map { cat ->
                navRow(
                    p, cat.iconRes, cat.title,
                    cat.items.joinToString(" · "),
                    trailing = "${cat.items.size} 项",
                ) {
                    push(cat.title) { repoCategoryView(repo, cat.key) }
                }
            },
        ))
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val (fresh, readme) = parallel(
                { runCatching { api.repo(repo.owner, repo.name) }.getOrNull() },
                { api.readme(repo.owner, repo.name) },
            )
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (fresh != null && (fresh.stars != repo.stars || fresh.forks != repo.forks)) {
                inner.addView(textView(
                    "最新：★ ${fresh.stars} · ⑂ ${fresh.forks}", 13f, p.textDim,
                ))
            }
            if (readme != null) {
                inner.addView(textView("README", 16f, p.text, bold = true))
                inner.addView(spacer(6))
                inner.addView(markdownView(readme, repo.mdCtx()))
            }
            inner
        }
        return scroll
    }

    internal fun fileTreeView(repo: Repo, path: String): View {
        val (scroll, col) = scrollColumn(p)
        if (path.isNotEmpty()) col.addView(textView(path, 14f, p.textDim, mono = true))
        val canWrite = com.prism.githubclient.core.RepoAccess.showWrite(
            com.prism.githubclient.core.RepoAccess.resolve(
                repo.owner, currentLogin,
                if (repo.permAdmin == null && repo.permPush == null) null
                else com.prism.githubclient.core.RepoAccess.Perms(repo.permAdmin == true, repo.permPush == true, true),
            )
        )
        if (canWrite) {
            col.addView(ghostButton("上传到此目录") { push("上传文件") { uploadView(repo) } })
            col.addView(ghostButton("新建文件") { push("新建文件") { newFileView(repo, path) } })
        }
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val items = api.contents(repo.owner, repo.name, path, repo.defaultBranch)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(emptyState(p, "空目录"))
            for (item in items) {
                inner.addView(card(p).apply {
                    val row = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    row.addView(ImageView(this@MainActivity).apply {
                        setImageResource(if (item.type == "dir") R.drawable.ic_folder else R.drawable.ic_file)
                        setColorFilter(if (item.type == "dir") p.accent else p.textDim)
                    })
                    row.addView(textView("  ${item.name}", 15f, p.text).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    if (item.type == "file") row.addView(textView("${item.size} B", 12f, p.textDim))
                    addView(row)
                    setOnClickListener {
                        if (item.type == "dir") push(item.name) { fileTreeView(repo, item.path) }
                        else push(item.name) { fileView(repo, item.path) }
                    }
                })
            }
            inner
        }
        return scroll
    }

    internal fun fileView(repo: Repo, path: String): View = enhancedFileView(repo, path)

    // ---------- Issue/PR ----------
    internal fun issueListView(repo: Repo): View {
        val (scroll, col) = scrollColumn(p)
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val items = api.issues(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) inner.addView(emptyState(p, "暂无开放 Issue/PR"))
            for (issue in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "${if (issue.isPullRequest) "PR" else "Issue"} #${issue.number}  ${issue.title}",
                        15f, p.text, bold = true,
                    ))
                    addView(textView("@${issue.author} · ${issue.state} · 评论 ${issue.comments}", 13f, p.textDim))
                    setOnClickListener { push("#${issue.number}") { issueDetailView(repo, issue) } }
                })
            }
            inner
        }
        return scroll
    }

    internal fun issueDetailView(repo: Repo, issue: Issue): View {
        val (scroll, col) = scrollColumn(p)
        col.addView(textView(issue.title, 20f, p.text, bold = true))
        col.addView(textView("@${issue.author} · ${issue.state}", 14f, p.textDim))
        col.addView(spacer(8))
        if (!issue.body.isNullOrBlank()) col.addView(markdownView(issue.body, repo.mdCtx()))
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        fun loadComments() {
            holder.removeAllViews()
            async(holder) {
                val comments = api.issueComments(repo.owner, repo.name, issue.number)
                val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                inner.addView(textView("评论 ${comments.size}", 16f, p.text, bold = true))
                for (c in comments) {
                    inner.addView(card(p).apply {
                        addView(textView("@${c.author} · ${relativeTime(c.createdAt)}", 14f, p.text, bold = true))
                        if (!c.body.isNullOrBlank()) addView(markdownView(c.body, repo.mdCtx()))
                    })
                }
                inner
            }
        }
        loadComments()
        val input = EditText(this).apply {
            hint = "写评论…"
            setTextColor(p.text); setHintTextColor(p.textDim)
            background = glass(p, Palette.R_INPUT)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            minLines = 2
        }
        col.addView(spacer(8))
        col.addView(input)
        col.addView(spacer(8))
        col.addView(primaryButton("发表评论") {
            val body = input.text.toString().trim()
            if (body.isEmpty()) return@primaryButton
            input.setText("")
            Thread {
                try {
                    api.addComment(repo.owner, repo.name, issue.number, body)
                    runOnUiThread { loadComments() }
                } catch (e: Exception) {
                    runOnUiThread { input.hint = "发表失败：${e.message}" }
                }
            }.start()
        })
        col.addView(ghostButton(if (issue.state == "open") "关闭此 Issue/PR" else "重新打开") {
            Thread {
                try {
                    api.setIssueState(repo.owner, repo.name, issue.number, issue.state != "open")
                    runOnUiThread { onBackPressed() }
                } catch (_: Exception) { }
            }.start()
        })
        return scroll
    }


    // ---------- Actions / Releases ----------
    internal fun actionsView(repo: Repo): View {
        val (scroll, col) = scrollColumn(p)
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val runs = api.workflowRuns(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (runs.isEmpty()) inner.addView(emptyState(p, "暂无运行记录"))
            for (run in runs) {
                inner.addView(card(p).apply {
                    addView(textView(run.name, 15f, p.text, bold = true))
                    val state = run.conclusion ?: run.status
                    addView(textView(
                        "$state · ${run.branch ?: ""} · ${run.event ?: ""} · ${relativeTime(run.createdAt)}",
                        13f, if (state == "success") p.success else if (state == "failure") p.danger else p.textDim,
                    ))
                })
            }
            inner
        }
        return scroll
    }

    internal fun releasesView(repo: Repo): View {
        val (scroll, col) = scrollColumn(p)
        val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(holder)
        async(holder) {
            val releases = api.releases(repo.owner, repo.name)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (releases.isEmpty()) inner.addView(emptyState(p, "暂无 Release"))
            for (rel in releases) {
                inner.addView(card(p).apply {
                    addView(textView(rel.name?.takeIf { it.isNotBlank() } ?: rel.tag, 16f, p.text, bold = true))
                    addView(textView(
                        "${rel.tag}${if (rel.prerelease) " · 预发布" else ""}${if (rel.draft) " · 草稿" else ""} · ${relativeTime(rel.publishedAt)}",
                        13f, p.textDim,
                    ))
                    for (asset in rel.assets) {
                        addView(textView("附件 ${asset.name}（${asset.size / 1024}KB，下载 ${asset.downloadCount}）", 13f, p.textDim))
                    }
                    if (!rel.body.isNullOrBlank()) addView(markdownView(rel.body, repo.mdCtx()))
                })
            }
            inner
        }
        return scroll
    }
}
