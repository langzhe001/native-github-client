package com.prism.githubclient.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.core.RadarConfig
import com.prism.githubclient.core.RadarLogic
import com.prism.githubclient.core.TimeFmt
import com.prism.githubclient.radar.RadarPoller
import com.prism.githubclient.radar.RadarStore

/**
 * 更新雷达页（v0.14.0）：默认关闭，大王开启后本地定时轮询关注仓库的
 * 新 Release / Actions 失败 / 未读通知增量，本地通知提醒。
 * 后台用 AlarmManager 非精确闹钟，不保证实时；ETag 条件请求省限额。
 */
fun MainActivity.radarView(): View {
    RadarStore.init(this, currentLogin)
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)

    fun save(c: RadarConfig) {
        RadarStore.saveConfig(this, c)
        if (c.enabled) RadarPoller.schedule(this) else RadarPoller.cancel(this)
    }

    fun render() {
        holder.removeAllViews()
        val config = RadarStore.config
        holder.addView(card(p).apply {
            addView(textView("更新雷达", 16f, p.text, bold = true))
            addView(textView(
                "本地定时检查关注仓库的新 Release、Actions 失败与未读通知增量，有变化发本地通知。" +
                    "默认关闭；开启后按间隔后台轮询（非精确闹钟，系统省电策略下可能延迟，不保证实时）。" +
                    "请求走 ETag 条件请求，没变化不占限额；当前每轮约 ${RadarLogic.requestsPerPoll(config)} 个请求。",
                13.5f, p.textDim,
            ))
            val (row, sw) = switchRow(
                p, "开启更新雷达",
                if (config.enabled) "已开启 · 每 ${config.intervalMinutes} 分钟检查" else "已关闭，不后台联网",
                config.enabled,
            )
            sw.setOnCheckedChangeListener { _, checked ->
                if (checked && Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED
                ) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4202)
                }
                val now = System.currentTimeMillis()
                save(config.copy(
                    enabled = checked,
                    nextCheckAt = if (checked) RadarLogic.nextCheckAt(now, config.intervalMinutes, 0) else 0,
                    failStreak = 0,
                ))
                toast(if (checked) "雷达已开启，首次检查只建基线不提醒" else "雷达已关闭")
                render()
            }
            addView(row)
            if (config.lastCheckAt > 0) {
                addView(textView(
                    "上次检查 ${TimeFmt.format(config.lastCheckAt, withTime = true)}" +
                        if (config.enabled && config.nextCheckAt > 0)
                            " · 下次 ${TimeFmt.format(config.nextCheckAt, withTime = true)}" else "",
                    12.5f, p.textFaint,
                ))
            }
            if (!config.lastError.isNullOrBlank()) {
                addView(textView("最近异常：${config.lastError}", 12.5f, p.amber))
            }
        })

        // 间隔与事件类型
        holder.addView(groupLabel(p, "轮询间隔"))
        holder.addView(card(p).apply {
            val row = LinearLayout(this@radarView).apply { orientation = LinearLayout.HORIZONTAL }
            for (minutes in RadarLogic.INTERVAL_CHOICES) {
                val selected = config.intervalMinutes == minutes
                val label = when {
                    minutes < 60 -> "${minutes}分"
                    minutes == 60 -> "1小时"
                    else -> "${minutes / 60}小时"
                }
                row.addView(textView(label, 13f, if (selected) p.onAccent else p.textDim,
                    bold = selected, gravity = Gravity.CENTER).apply {
                    background = rounded(
                        if (selected) p.accent else p.surface,
                        Palette.R_PILL, if (selected) null else p.border,
                    )
                    setPadding(dp(4), dp(7), dp(4), dp(7))
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { rightMargin = dp(6) }
                    setOnClickListener {
                        val now = System.currentTimeMillis()
                        save(config.copy(
                            intervalMinutes = minutes,
                            nextCheckAt = if (config.enabled)
                                RadarLogic.nextCheckAt(now, minutes, config.failStreak) else 0,
                        ))
                        render()
                    }
                })
            }
            addView(row)
            addView(spacer(4))
            val (r1, s1) = switchRow(p, "新 Release", null, config.watchReleases)
            s1.setOnCheckedChangeListener { _, v -> save(config.copy(watchReleases = v)); render() }
            addView(r1)
            val (r2, s2) = switchRow(p, "Actions 失败", null, config.watchActions)
            s2.setOnCheckedChangeListener { _, v -> save(config.copy(watchActions = v)); render() }
            addView(r2)
            val (r3, s3) = switchRow(p, "未读通知增量", null, config.watchNotifications)
            s3.setOnCheckedChangeListener { _, v -> save(config.copy(watchNotifications = v)); render() }
            addView(r3)
        })

        // 关注仓库
        holder.addView(groupLabel(p, "关注仓库（${config.repos.size}）"))
        if (config.repos.isEmpty()) {
            holder.addView(card(p).apply {
                addView(textView("还没关注任何仓库。在下方添加，或从我的仓库里选。", 14f, p.textDim))
            })
        } else {
            holder.addView(groupCard(p, config.repos.map { full ->
                navRow(p, null, full, "点按移除关注", trailing = "移除") {
                    confirm("移除关注", "不再检查 $full 的更新？", "移除") {
                        save(config.copy(repos = config.repos - full))
                        render()
                    }
                }
            }))
        }
        holder.addView(card(p).apply {
            val input = input(p, "owner/repo 或粘贴仓库链接", mono = true)
            addView(input)
            addView(spacer(8))
            addView(ghostButton("添加关注") {
                val updated = RadarLogic.addRepo(config.repos, input.text.toString())
                when {
                    updated == null -> toast("格式不对，填 owner/repo（最多关注 ${RadarLogic.MAX_REPOS} 个）")
                    updated.size == config.repos.size -> toast("已在关注清单里")
                    else -> { save(config.copy(repos = updated)); render() }
                }
            })
            addView(ghostButton("从我的仓库添加") {
                push("选择关注仓库") { radarPickReposView { render() } }
            })
        })

        val status = textView("", 13.5f, p.textDim)
        holder.addView(primaryButton("立即检查一次") {
            status.text = "检查中…"
            Thread {
                val events = runCatching { RadarPoller.checkNow(this, manual = true) }
                    .getOrElse { emptyList() }
                runOnUiThread {
                    status.text = if (events.isEmpty()) "检查完成，无新事件（首查只建基线）"
                    else "发现 ${events.size} 条新事件，已发通知"
                    render()
                }
            }.start()
        })
        holder.addView(status)

        // 最近事件
        val events = RadarStore.events
        holder.addView(groupLabel(p, "最近事件"))
        if (events.isEmpty()) {
            holder.addView(card(p).apply {
                addView(textView("暂无事件。开启雷达并关注仓库后，新 Release / 构建失败 / 新通知会出现在这里。", 14f, p.textDim))
            })
        } else {
            holder.addView(groupCard(p, events.map { e ->
                navRow(
                    p, null, e.title,
                    "${e.body} · ${TimeFmt.format(e.at, withTime = true)}",
                ) {
                    when {
                        e.kind.name == "NOTIFICATION" -> push("通知") { notificationsView() }
                        e.repo.contains('/') -> {
                            val owner = e.repo.substringBefore('/')
                            val name = e.repo.substringAfter('/')
                            push(e.repo) {
                                val holder2 = LinearLayout(this).apply {
                                    orientation = LinearLayout.VERTICAL
                                }
                                val (s2, c2) = scrollColumn(p)
                                c2.addView(holder2)
                                async(holder2) { repoDetailView(api.repo(owner, name)) }
                                s2
                            }
                        }
                    }
                }
            }))
            holder.addView(ghostButton("清空事件记录") {
                confirm("清空事件", "删除全部雷达事件记录？基线不受影响。", "清空") {
                    RadarStore.clearEvents(this)
                    render()
                }
            })
        }
    }
    render()
    return scroll
}

/** 从我的仓库勾选关注（已关注的标示，点按添加）。 */
private fun MainActivity.radarPickReposView(after: () -> Unit): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val page = api.myRepos(1)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val watched = RadarStore.config.repos.map { it.lowercase() }.toSet()
        if (page.items.isEmpty()) inner.addView(emptyState(p, "暂无仓库"))
        inner.addView(groupCard(p, page.items.map { repo ->
            val already = repo.fullName.lowercase() in watched
            navRow(
                p, null, repo.fullName,
                if (already) "已关注" else "点按添加关注",
                trailing = if (already) "已关注" else "添加",
            ) {
                if (!already) {
                    val config = RadarStore.config
                    RadarLogic.addRepo(config.repos, repo.fullName)?.let { updated ->
                        RadarStore.saveConfig(this, config.copy(repos = updated))
                        if (config.enabled) RadarPoller.schedule(this)
                        toast("已关注 ${repo.fullName}")
                        after()
                    } ?: toast("关注已达上限 ${RadarLogic.MAX_REPOS} 个")
                }
            }
        }))
        inner
    }
    return scroll
}
