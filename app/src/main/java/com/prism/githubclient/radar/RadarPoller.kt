package com.prism.githubclient.radar

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.api.notifications
import com.prism.githubclient.auth.PageCacheStore
import com.prism.githubclient.auth.TokenRefresher
import com.prism.githubclient.auth.TokenStore
import com.prism.githubclient.core.RadarEvent
import com.prism.githubclient.core.RadarEventKind
import com.prism.githubclient.core.RadarLogic
import com.prism.githubclient.core.RepoBaseline
import com.prism.githubclient.net.ApiException
import com.prism.githubclient.net.GithubHttp
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 更新雷达轮询（v0.14.0）：不引入 WorkManager 依赖，用 AlarmManager
 * 非精确闹钟（setAndAllowWhileIdle，不需精确闹钟权限）+ 开机/升级恢复。
 * 默认关闭，大王在雷达页开启后才排程；请求走页面缓存 ETag 条件请求省限额，
 * 失败/限流按退避拉长间隔。后台限制下不保证实时，页面明示。
 */
object RadarPoller {
    private const val CHANNEL_ID = "radar"
    private const val REQ_ALARM = 4301
    private val checking = AtomicBoolean(false)

    fun schedule(context: Context) {
        RadarStore.init(context)
        val config = RadarStore.config
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent(context)
        if (!config.enabled) {
            am.cancel(pi)
            return
        }
        val now = System.currentTimeMillis()
        val triggerAt = if (config.nextCheckAt > now) config.nextCheckAt
        else RadarLogic.nextCheckAt(now, config.intervalMinutes, config.failStreak)
        if (triggerAt != config.nextCheckAt) {
            RadarStore.saveConfig(context, config.copy(nextCheckAt = triggerAt))
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
    }

    fun cancel(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        am.cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent {
        val intent = Intent(context, RadarReceiver::class.java).setAction("com.prism.githubclient.RADAR_POLL")
        return PendingIntent.getBroadcast(
            context, REQ_ALARM, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 执行一轮检查（阻塞，须在后台线程调用）。
     * 返回本轮新事件；未登录/未开启返回空。首查只建基线不提醒。
     */
    fun checkNow(context: Context, manual: Boolean = false): List<RadarEvent> {
        if (!checking.compareAndSet(false, true)) return emptyList()
        try {
            RadarStore.init(context, TokenStore(context).vault().active?.login)
            val config = RadarStore.config
            if (!config.enabled && !manual) return emptyList()
            val token = TokenStore(context).load()?.second
            if (token == null) {
                val paused = config.copy(
                    lastError = "未登录，雷达暂停",
                    nextCheckAt = RadarLogic.nextCheckAt(
                        System.currentTimeMillis(), config.intervalMinutes, config.failStreak,
                    ),
                )
                RadarStore.saveConfig(context, paused)
                if (paused.enabled) schedule(context)
                return emptyList()
            }
            val refresher = TokenRefresher(context)
            val api = GithubApi(GithubHttp(
                tokenProvider = { TokenStore(context).load()?.second },
                authRefresher = { force, used -> refresher.ensureFresh(force, used) },
            ))
            api.cache = PageCacheStore(context).cacheFor(token)
            val now = System.currentTimeMillis()
            var state = RadarStore.state
            val events = mutableListOf<RadarEvent>()
            var firstError: Exception? = null

            for (full in config.repos) {
                val owner = full.substringBefore('/')
                val name = full.substringAfter('/')
                val baseline = state.baselines[full]
                var releaseId = baseline?.releaseId ?: 0
                var releaseTag = baseline?.releaseTag ?: ""
                var runId = baseline?.runId ?: 0
                var runConclusion = baseline?.runConclusion ?: ""
                // 请求失败时保留旧基线：清零会让下轮把旧 Release/失败运行误报为新事件
                var releaseOk = !config.watchReleases
                var runOk = !config.watchActions
                if (config.watchReleases) {
                    try {
                        val latest = api.releases(owner, name).firstOrNull { !it.draft }
                        releaseOk = true
                        if (latest != null) {
                            RadarLogic.decideRelease(full, baseline, latest.id, latest.tag, now)
                                ?.let(events::add)
                            releaseId = latest.id
                            releaseTag = latest.tag
                        } else {
                            releaseId = 0
                            releaseTag = ""
                        }
                    } catch (e: Exception) { if (firstError == null) firstError = e }
                }
                if (config.watchActions) {
                    try {
                        val run = api.workflowRuns(owner, name).firstOrNull()
                        runOk = true
                        if (run != null) {
                            RadarLogic.decideRun(full, baseline, run.id, run.conclusion, run.name, now)
                                ?.let(events::add)
                            // 只在运行结束时推进基线，运行中不吞掉后续失败结论
                            if (run.status == "completed") {
                                runId = run.id
                                runConclusion = run.conclusion ?: ""
                            }
                        }
                    } catch (e: Exception) { if (firstError == null) firstError = e }
                }
                if (baseline != null || (releaseOk && runOk)) {
                    state = state.copy(
                        baselines = state.baselines + (full to RepoBaseline(
                            releaseId, releaseTag, runId, runConclusion,
                        ))
                    )
                }
            }

            if (config.watchNotifications) {
                try {
                    val notifs = api.notifications().filter { it.unread }
                    val current = notifs.map { Triple(it.id, it.repoFullName, it.title) }
                    events += RadarLogic.decideNotifications(state, current, now)
                    state = state.copy(
                        notifBaselineDone = true,
                        seenNotifIds = RadarLogic.mergeSeenNotifIds(
                            state.seenNotifIds, current.map { it.first },
                        ),
                    )
                } catch (e: Exception) { if (firstError == null) firstError = e }
            }

            val failed = firstError != null
            val streak = if (failed) config.failStreak + 1 else 0
            val errText = when {
                !failed -> null
                firstError is ApiException && (firstError as ApiException).rateLimited ->
                    "触发限流，已退避拉长间隔"
                else -> firstError?.message?.take(120)
            }
            val newConfig = config.copy(
                lastCheckAt = now,
                failStreak = streak,
                lastError = errText,
                nextCheckAt = RadarLogic.nextCheckAt(now, config.intervalMinutes, streak),
            )
            RadarStore.saveAll(context, newConfig, state, events)
            events.forEach { notify(context, it) }
            if (newConfig.enabled) schedule(context)
            return events
        } finally {
            checking.set(false)
        }
    }

    private fun notify(context: Context, event: RadarEvent) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "更新雷达", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            when (event.kind) {
                RadarEventKind.NOTIFICATION -> putExtra(MainActivity.EXTRA_OPEN_NOTIFICATIONS, true)
                else -> {
                    putExtra(MainActivity.EXTRA_OPEN_REPO, event.repo)
                    putExtra(
                        MainActivity.EXTRA_OPEN_REPO_TAB,
                        if (event.kind == RadarEventKind.RELEASE) "releases" else "actions",
                    )
                }
            }
        }
        val pi = PendingIntent.getActivity(
            context, event.dedupeKey.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_bell)
            .setContentTitle(event.title)
            .setContentText(event.body)
            .setContentIntent(pi)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(event.dedupeKey.hashCode(), notification) }
    }
}

/** 闹钟到点：后台跑一轮检查并自动排下一轮（checkNow 内 schedule）。 */
class RadarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        Thread {
            try {
                RadarPoller.checkNow(context.applicationContext)
            } catch (_: Exception) {
                // 失败已记入配置退避，下轮再试
                runCatching { RadarPoller.schedule(context.applicationContext) }
            } finally {
                pending.finish()
            }
        }.apply { isDaemon = true }.start()
    }
}

/** 开机/应用升级后恢复雷达排程（仅已开启时生效）。 */
class RadarBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        runCatching { RadarPoller.schedule(context.applicationContext) }
    }
}
