package com.prism.githubclient.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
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
    col.addView(pageHeader(
        p, "更新雷达",
        "本地定时检查关注仓库的新 Release、Actions 失败与未读通知增量，有变化发本地通知。",
    ))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    // 状态文本跨 render 保留（检查结果不被重渲染抹掉）；重加前先 detach，
    // 否则持久视图已挂在旧 holder 子树里再 addView 会抛 already-has-a-parent。
    val checkStatus = textView("", 13.5f, p.textDim)

    fun save(c: RadarConfig) {
        RadarStore.saveConfig(this, c)
        if (c.enabled) RadarPoller.schedule(this) else RadarPoller.cancel(this)
    }

    fun render() {
        holder.removeAllViews()
        val config = RadarStore.config
        holder.addView(heroCard(p).apply {
            addView(textView(
                if (config.enabled) "雷达运行中 · 每 ${config.intervalMinutes} 分钟检查"
                else "雷达已关闭，不后台联网",
                16f, p.text, bold = true,
            ))
            addView(textView(
                "默认关闭；开启后按间隔后台轮询（非精确闹钟，系统省电策略下可能延迟，不保证实时）。" +
                    "请求走 ETag 条件请求，没变化不占限额；当前每轮约 ${RadarLogic.requestsPerPoll(config)} 个请求。",
                13.5f, p.textDim,
            ))
        })
        val statusRows = mutableListOf<View>()
        run {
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
            statusRows.add(row)
            if (config.lastCheckAt > 0) {
                statusRows.add(keyValueRow(
                    p, "上次检查", TimeFmt.format(config.lastCheckAt, withTime = true),
                ))
                if (config.enabled && config.nextCheckAt > 0) {
                    statusRows.add(keyValueRow(
                        p, "下次检查", TimeFmt.format(config.nextCheckAt, withTime = true),
                    ))
                }
            }
            if (!config.lastError.isNullOrBlank()) {
                statusRows.add(keyValueRow(
                    p, "最近异常", config.lastError, valueColor = p.amber,
                ))
            }
        }
        holder.addView(groupedSection(p, "雷达开关", R.drawable.ic_radar, statusRows))

        // 间隔与事件类型：分段控件选间隔，事件类型收进分组开关行
        holder.addView(groupLabel(p, "轮询间隔", R.drawable.ic_radar))
        holder.addView(segmentedControl(
            p,
            RadarLogic.INTERVAL_CHOICES.map { minutes ->
                when {
                    minutes < 60 -> "${minutes}分"
                    minutes == 60 -> "1小时"
                    else -> "${minutes / 60}小时"
                }
            },
            RadarLogic.INTERVAL_CHOICES.indexOf(config.intervalMinutes).coerceAtLeast(0),
        ) { idx ->
            val minutes = RadarLogic.INTERVAL_CHOICES[idx]
            if (minutes != config.intervalMinutes) {
                val now = System.currentTimeMillis()
                save(config.copy(
                    intervalMinutes = minutes,
                    nextCheckAt = if (config.enabled)
                        RadarLogic.nextCheckAt(now, minutes, config.failStreak) else 0,
                ))
                render()
            }
        })
        val (r1, s1) = switchRow(p, "新 Release", null, config.watchReleases)
        s1.setOnCheckedChangeListener { _, v -> save(config.copy(watchReleases = v)); render() }
        val (r2, s2) = switchRow(p, "Actions 失败", null, config.watchActions)
        s2.setOnCheckedChangeListener { _, v -> save(config.copy(watchActions = v)); render() }
        val (r3, s3) = switchRow(p, "未读通知增量", null, config.watchNotifications)
        s3.setOnCheckedChangeListener { _, v -> save(config.copy(watchNotifications = v)); render() }
        holder.addView(groupedSection(
            p, "监控事件", R.drawable.ic_bell, listOf(r1, r2, r3),
        ))

        // 关注仓库
        if (config.repos.isEmpty()) {
            holder.addView(groupedSection(p, "关注仓库（0）", R.drawable.ic_repo, listOf(
                navRow(p, R.drawable.ic_repo, "还没关注任何仓库", "在下方添加，或从我的仓库里选") {},
            )))
        } else {
            holder.addView(groupedSection(
                p, "关注仓库（${config.repos.size}）", R.drawable.ic_repo,
                config.repos.map { full ->
                navRow(p, null, full, "点按移除关注", trailing = "移除") {
                    confirm("移除关注", "不再检查 $full 的更新？", "移除") {
                        save(config.copy(repos = config.repos - full))
                        render()
                    }
                }
                },
            ))
        }
        val repoInput = input(p, "owner/repo 或粘贴仓库链接", mono = true)
        holder.addView(card(p).apply {
            addView(fieldLabel(p, "添加关注仓库"))
            addView(repoInput)
        })
        holder.addView(groupedSection(p, "添加方式", R.drawable.ic_repo, listOf(
            navRow(p, R.drawable.ic_check, "添加关注", "按上方输入的 owner/repo 添加") {
                val updated = RadarLogic.addRepo(config.repos, repoInput.text.toString())
                when {
                    updated == null -> toast("格式不对，填 owner/repo（最多关注 ${RadarLogic.MAX_REPOS} 个）")
                    updated.size == config.repos.size -> toast("已在关注清单里")
                    else -> { save(config.copy(repos = updated)); render() }
                }
            },
            navRow(p, R.drawable.ic_book, "从我的仓库添加", "在我的仓库列表里点选关注") {
                push("选择关注仓库") { radarPickReposView { render() } }
            },
        )))

        holder.addView(primaryButton("立即检查一次") {
            checkStatus.text = "检查中…"
            Thread {
                val events = runCatching { RadarPoller.checkNow(this, manual = true) }
                    .getOrElse { emptyList() }
                runOnUiThread {
                    checkStatus.text = if (events.isEmpty()) "检查完成，无新事件（首查只建基线）"
                    else "发现 ${events.size} 条新事件，已发通知"
                    render()
                }
            }.start()
        })
        checkStatus.detachFromParent()
        holder.addView(checkStatus)

        // 最近事件
        val events = RadarStore.events
        if (events.isEmpty()) {
            holder.addView(groupedSection(p, "最近事件", R.drawable.ic_bell, listOf(
                navRow(
                    p, R.drawable.ic_bell, "暂无事件",
                    "开启雷达并关注仓库后，新 Release / 构建失败 / 新通知会出现在这里。",
                ) {},
            )))
        } else {
            holder.addView(groupedSection(
                p, "最近事件", R.drawable.ic_bell,
                events.map { e ->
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
                },
            ))
            holder.addView(groupedSection(p, "整理", R.drawable.ic_note, listOf(
                navRow(p, R.drawable.ic_note, "清空事件记录", "删除全部雷达事件记录，基线不受影响", danger = true) {
                    confirm("清空事件", "删除全部雷达事件记录？基线不受影响。", "清空") {
                        RadarStore.clearEvents(this)
                        render()
                    }
                },
            )))
        }
    }
    render()
    return scroll
}

/** 从我的仓库勾选关注（已关注的标示，点按添加）。 */
private fun MainActivity.radarPickReposView(after: () -> Unit): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(pageHeader(p, "选择关注仓库", "点按仓库即添加关注，已关注的会标示。"))
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val page = api.myRepos(1)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val watched = RadarStore.config.repos.map { it.lowercase() }.toSet()
        if (page.items.isEmpty()) inner.addView(emptyState(p, "暂无仓库"))
        inner.addView(groupedSection(
            p, "我的仓库（${page.items.size}）", R.drawable.ic_repo,
            page.items.map { repo ->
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
            },
        ))
        inner
    }
    return scroll
}
