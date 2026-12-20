package com.prism.githubclient.ui

import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.CacheMissException
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.notifications
import com.prism.githubclient.api.repoHealth
import com.prism.githubclient.core.ActionsHealth
import com.prism.githubclient.core.HealthJudge
import com.prism.githubclient.core.HealthLevel
import com.prism.githubclient.core.RepoHealth
import com.prism.githubclient.net.ApiException

/**
 * 仓库健康看板：我的仓库一屏红黄绿总览。
 * 取数分批并行（每批 5 仓），走缓存+ETag 条件请求；先出缓存、后台覆盖；
 * 限流时停批如实提示并保留已加载视图。点卡进仓库详情，
 * 点 Actions 行进 Actions 页，点 Release 行进 Releases 页。
 */

private data class HealthRow(val repo: Repo, val health: RepoHealth)

private fun placeholder(repo: Repo, unread: Int): RepoHealth = RepoHealth(
    fullName = repo.fullName, owner = repo.owner, name = repo.name,
    private = repo.private, unread = unread,
    pushedAt = repo.pushedAt ?: repo.updatedAt, loaded = false,
)

fun MainActivity.healthBoardView(): View {
    val (scroll, col) = scrollColumn(p)
    var filter = HealthJudge.Filter.ALL
    var abnormalFirst = true
    var loading = false
    var notice: String? = null
    var authExpired = false
    var progress = ""
    var nextPage: Int? = null
    val rows = mutableListOf<HealthRow>()

    col.addView(card(p).apply {
        addView(textView("仓库健康看板", 16f, p.text, bold = true))
        addView(textView(
            "红：构建失败 · 黄：运行中或有安全告警 · 绿：构建成功无告警 · 灰：无记录/未加载。" +
                "告警未开启或无权限如实标注，不编造数字。",
            13f, p.textDim,
        ))
    })

    val summaryBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
    col.addView(summaryBox)

    // 筛选 + 排序 chips
    val chipRow = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(0, dp(4), 0, dp(8))
    }
    col.addView(chipRow)
    val statusView = textView("", 13f, p.textFaint)
    col.addView(statusView)
    // 登录失效引导位（v0.20.2）：401 时在此放重登/切换入口，不只留红字
    val authBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(authBox)
    val listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(listBox)
    lateinit var moreBtn: Button
    lateinit var refreshBtn: Button

    fun levelColor(l: HealthLevel): Int = when (l) {
        HealthLevel.RED -> p.danger
        HealthLevel.YELLOW -> p.amber
        HealthLevel.GREEN -> p.success
        HealthLevel.GRAY -> p.textFaint
    }

    fun healthCard(row: HealthRow): View {
        val h = row.health
        return card(p).apply {
            val nameRow = LinearLayout(this@healthBoardView).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            nameRow.addView(View(this@healthBoardView).apply {
                background = rounded(levelColor(h.level), Palette.R_PILL)
                layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { rightMargin = dp(8) }
            })
            nameRow.addView(textView(h.owner + "/", 15f, p.textFaint))
            nameRow.addView(textView(h.name, 15f, p.text, bold = true).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            })
            nameRow.addView(badge(
                p, if (h.private) "私有" else "公开",
                if (h.private) p.amberSoft else p.surfaceMuted,
                if (h.private) p.amber else p.textDim,
            ))
            addView(nameRow)
            addView(spacer(6))

            val actionsText = when {
                !h.loaded -> "Actions：加载中…"
                h.actions == ActionsHealth.SUCCESS -> "Actions：成功"
                h.actions == ActionsHealth.FAILURE -> "Actions：失败"
                h.actions == ActionsHealth.RUNNING -> "Actions：运行中"
                h.actions == ActionsHealth.NONE -> "Actions：无记录"
                else -> "Actions：未知"
            } + listOf(h.actionsName, relativeTime(h.actionsAt))
                .filter { it.isNotBlank() }
                .let { if (it.isEmpty()) "" else it.joinToString(" · ", prefix = " · ") }
            addView(textView(actionsText, 13f, levelColor(
                when (h.actions) {
                    ActionsHealth.SUCCESS -> HealthLevel.GREEN
                    ActionsHealth.FAILURE -> HealthLevel.RED
                    ActionsHealth.RUNNING -> HealthLevel.YELLOW
                    else -> HealthLevel.GRAY
                }
            )).apply {
                setPadding(0, dp(3), 0, dp(3))
                setOnClickListener { push("${h.fullName} Actions") { actionsHomeView(row.repo) } }
            })

            val alertsText = when {
                !h.loaded -> "安全告警：加载中…"
                h.alerts.unavailable -> "安全告警：未开启/无权限"
                h.alerts.count == null -> "安全告警：未知"
                else -> "安全告警：${h.alerts.count}${if (h.alerts.capped) "+" else ""} 个未处理" +
                    if (h.alerts.partial) "（部分未开启）" else ""
            }
            addView(textView(
                alertsText, 13f,
                if ((h.alerts.count ?: 0) > 0) p.amber else p.textDim,
            ).apply { setPadding(0, dp(3), 0, dp(3)) })

            val releaseText = when {
                !h.loaded || !h.releaseLoaded -> "最新 Release：加载中…"
                h.releaseTag == null -> "最新 Release：无"
                else -> "最新 Release：${h.releaseTag}" +
                    relativeTime(h.releaseAt).let { if (it.isBlank()) "" else " · $it" }
            }
            addView(textView(releaseText, 13f, p.textDim).apply {
                setPadding(0, dp(3), 0, dp(3))
                setOnClickListener { push("${h.fullName} Releases") { releasesHomeView(row.repo) } }
            })

            val meta = mutableListOf<String>()
            if (h.unread > 0) meta += "未读通知 ${h.unread}"
            relativeTime(h.pushedAt).takeIf { it.isNotBlank() }?.let { meta += "最近推送 $it" }
            if (meta.isNotEmpty()) {
                addView(textView(meta.joinToString(" · "), 12.5f, p.textFaint).apply {
                    setPadding(0, dp(3), 0, 0)
                })
            }
            if (!h.error.isNullOrBlank()) {
                addView(textView("部分数据获取失败：${h.error}", 12.5f, p.danger))
            }
            setOnClickListener { push(h.fullName) { repoDetailView(row.repo) } }
        }
    }

    fun render() {
        // 顶部汇总：红 x 黄 y 绿 z 灰 w
        val s = HealthJudge.summary(rows.map { it.health })
        summaryBox.removeAllViews()
        fun sumCell(label: String, value: Int, color: Int, last: Boolean = false): View =
            card(p).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (!last) rightMargin = dp(8) }
                setPadding(dp(13), dp(10), dp(13), dp(9))
                addView(textView("$value", 20f, color, bold = true, serif = true))
                addView(textView(label, 12f, p.textFaint))
            }
        summaryBox.addView(sumCell("异常（红）", s.red, p.danger))
        summaryBox.addView(sumCell("注意（黄）", s.yellow, p.amber))
        summaryBox.addView(sumCell("正常（绿）", s.green, p.success))
        summaryBox.addView(sumCell("无记录（灰）", s.gray, p.textFaint, last = true))

        chipRow.removeAllViews()
        fun chip(label: String, selected: Boolean, onClick: () -> Unit): TextView =
            textView(label, 13f, if (selected) p.onAccent else p.textDim, gravity = Gravity.CENTER).apply {
                background = rounded(
                    if (selected) p.accent else p.surface, Palette.R_PILL,
                    if (selected) null else p.border,
                )
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { rightMargin = dp(8) }
                setOnClickListener { onClick() }
            }
        chipRow.addView(chip("全部", filter == HealthJudge.Filter.ALL) {
            filter = HealthJudge.Filter.ALL; render()
        })
        chipRow.addView(chip("异常", filter == HealthJudge.Filter.ABNORMAL) {
            filter = HealthJudge.Filter.ABNORMAL; render()
        })
        chipRow.addView(chip("正常", filter == HealthJudge.Filter.NORMAL) {
            filter = HealthJudge.Filter.NORMAL; render()
        })
        chipRow.addView(chip(if (abnormalFirst) "异常优先" else "最近推送", abnormalFirst) {
            abnormalFirst = !abnormalFirst; render()
        })

        statusView.text = listOfNotNull(progress.takeIf { it.isNotBlank() }, notice)
            .joinToString(" · ")
        statusView.setTextColor(if (notice != null) p.danger else p.textFaint)
        authBox.removeAllViews()
        if (authExpired) {
            authBox.addView(authExpiredCard(
                com.prism.githubclient.auth.TokenRefresher.failureText(),
            ))
        }

        val byName = rows.associateBy { it.health.fullName }
        val shown = HealthJudge.sort(
            HealthJudge.filter(rows.map { it.health }, filter), abnormalFirst,
        )
        listBox.removeAllViews()
        if (rows.isEmpty() && !loading) {
            listBox.addView(emptyState(p, "暂无仓库"))
        } else if (shown.isEmpty() && !loading) {
            listBox.addView(emptyState(p, "该筛选下无仓库"))
        }
        shown.forEach { h -> byName[h.fullName]?.let { listBox.addView(healthCard(it)) } }

        moreBtn.visibility = if (nextPage != null && !loading) View.VISIBLE else View.GONE
        refreshBtn.isEnabled = !loading
        refreshBtn.text = if (loading) "加载中…" else "刷新"
    }

    fun unreadMap(): Map<String, Int> = try {
        api.notifications().filter { it.unread }
            .groupingBy { it.repoFullName }.eachCount()
    } catch (_: Exception) {
        emptyMap()
    }

    /** 分批并行取健康数据，逐批回 UI 更新进度；限流停批并提示。 */
    fun loadBatches(repos: List<Repo>, unread: Map<String, Int>, append: Boolean) {
        val old = rows.associate { it.health.fullName to it.health }
        val base = repos.map { repo ->
            HealthRow(repo, old[repo.fullName] ?: placeholder(repo, unread[repo.fullName] ?: 0))
        }
        if (append) {
            val known = rows.map { it.health.fullName }.toSet()
            rows += base.filter { it.health.fullName !in known }
        } else {
            rows.clear(); rows += base
        }
        runOnUiThread { render() }
        var done = 0
        for (batch in repos.chunked(5)) {
            val results = arrayOfNulls<RepoHealth>(batch.size)
            var rateLimited = false
            val threads = batch.mapIndexed { i, repo ->
                Thread {
                    api.fetchMode = GithubApi.FetchMode.NETWORK
                    try {
                        results[i] = api.repoHealth(repo, unread[repo.fullName] ?: 0)
                    } catch (e: ApiException) {
                        if (e.rateLimited) synchronized(results) { rateLimited = true }
                        results[i] = placeholder(repo, unread[repo.fullName] ?: 0)
                            .copy(loaded = true, error = e.message)
                    } catch (e: Exception) {
                        results[i] = placeholder(repo, unread[repo.fullName] ?: 0)
                            .copy(loaded = true, error = e.message)
                    } finally {
                        api.fetchMode = GithubApi.FetchMode.NORMAL
                    }
                }
            }
            threads.forEach { it.start() }
            threads.forEach { it.join() }
            batch.forEachIndexed { i, repo ->
                val idx = rows.indexOfFirst { it.health.fullName == repo.fullName }
                val h = results[i]
                if (idx >= 0 && h != null) rows[idx] = HealthRow(repo, h)
            }
            done += batch.size
            progress = "已加载 $done/${repos.size} 个仓库"
            runOnUiThread { render() }
            if (rateLimited) {
                notice = "触发 GitHub 限流，已停批，保留已加载数据，稍后点刷新"
                break
            }
        }
        progress = ""
    }

    fun load(appendPage: Int? = null) {
        if (loading) return
        loading = true
        notice = null
        authExpired = false
        render()
        Thread {
            try {
                if (appendPage == null && rows.isEmpty()) {
                    // 缓存遍：先出缓存视图，后台网络覆盖
                    try {
                        api.fetchMode = GithubApi.FetchMode.CACHE_ONLY
                        val cached = api.myRepos(1)
                        val unread = unreadMap()
                        val cachedRows = cached.items.map { repo ->
                            val h = try {
                                api.repoHealth(repo, unread[repo.fullName] ?: 0)
                            } catch (_: CacheMissException) {
                                placeholder(repo, unread[repo.fullName] ?: 0)
                            }
                            HealthRow(repo, h)
                        }
                        if (cachedRows.isNotEmpty()) {
                            rows.clear(); rows += cachedRows
                            progress = "缓存数据，刷新中…"
                            runOnUiThread { render() }
                        }
                    } catch (_: Exception) {
                        // 无缓存，等网络遍
                    } finally {
                        api.fetchMode = GithubApi.FetchMode.NORMAL
                    }
                }
                api.fetchMode = GithubApi.FetchMode.NETWORK
                val page = api.myRepos(appendPage ?: 1)
                nextPage = if (page.nextUrl != null) (appendPage ?: 1) + 1 else null
                val unread = unreadMap()
                loadBatches(page.items, unread, append = appendPage != null)
            } catch (e: ApiException) {
                authExpired = com.prism.githubclient.core.AuthGuide.isAuthExpired(e.status)
                notice = when {
                    e.rateLimited -> "触发 GitHub 限流，请稍后再试（已保留缓存视图）"
                    authExpired -> null // 失效引导卡自带文案与入口，不重复红字
                    else -> e.message ?: "请求失败"
                }
                progress = ""
            } catch (e: Exception) {
                notice = e.message ?: "请求失败"
                progress = ""
            } finally {
                api.fetchMode = GithubApi.FetchMode.NORMAL
                loading = false
                runOnUiThread { render() }
            }
        }.start()
    }

    refreshBtn = ghostButton("刷新") { load() }
    col.addView(refreshBtn)
    moreBtn = ghostButton("加载更多仓库") { nextPage?.let { load(it) } }
    col.addView(moreBtn)
    // 列表在按钮上方：把 listBox 移到按钮之前
    col.removeView(listBox)
    col.addView(listBox, col.indexOfChild(refreshBtn))

    render()
    load()
    return scroll
}
