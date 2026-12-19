package com.prism.githubclient.core

/**
 * 更新雷达纯逻辑层（v0.14.0）：关注清单、基线判定、轮询退避、序列化。
 * 口径：首次检查只建基线不发提醒（防历史事件洪水）；之后新 Release /
 * Actions 失败 / 未读通知增量才产生事件。配置默认关闭，后台轮询须大王开启。
 */

data class RadarConfig(
    val enabled: Boolean = false,
    val intervalMinutes: Int = 60,
    val watchReleases: Boolean = true,
    val watchActions: Boolean = true,
    val watchNotifications: Boolean = true,
    /** 关注仓库 fullName 列表（owner/repo，已归一化去重）。 */
    val repos: List<String> = emptyList(),
    val lastCheckAt: Long = 0,
    val nextCheckAt: Long = 0,
    val failStreak: Int = 0,
    val lastError: String? = null,
)

data class RepoBaseline(
    val releaseId: Long = 0,
    val releaseTag: String = "",
    val runId: Long = 0,
    val runConclusion: String = "",
)

data class RadarState(
    val baselines: Map<String, RepoBaseline> = emptyMap(),
    /** 通知基线是否已建立（未建立时首查只记录不提醒）。 */
    val notifBaselineDone: Boolean = false,
    val seenNotifIds: List<String> = emptyList(),
)

enum class RadarEventKind { RELEASE, ACTIONS_FAILED, NOTIFICATION }

data class RadarEvent(
    val kind: RadarEventKind,
    /** owner/repo；通知事件可为空。 */
    val repo: String,
    val title: String,
    val body: String,
    val at: Long,
) {
    val dedupeKey: String get() = "${kind.name}|$repo|$title"
    fun toJson(): Json.Obj = Json.objOf(
        "kind" to kind.name, "repo" to repo, "title" to title, "body" to body, "at" to at,
    )
    companion object {
        fun fromJson(o: Json.Obj): RadarEvent? {
            val kind = runCatching { RadarEventKind.valueOf(o.str("kind") ?: "") }.getOrNull()
                ?: return null
            return RadarEvent(
                kind, o.str("repo") ?: "", o.str("title") ?: "",
                o.str("body") ?: "", o.long("at") ?: 0,
            )
        }
    }
}

object RadarLogic {
    val INTERVAL_CHOICES = listOf(15, 30, 60, 180, 360)
    const val MAX_REPOS = 50
    const val MAX_SEEN_NOTIFS = 200
    const val MAX_EVENTS = 50
    private val FAIL_CONCLUSIONS = setOf("failure", "timed_out", "action_required", "startup_failure")
    private val REPO_RE = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")

    /** 归一化 owner/repo 输入；非法返回 null。允许粘贴 github.com 链接。 */
    fun normalizeRepoInput(raw: String): String? {
        var s = raw.trim()
        s = s.removePrefix("https://github.com/").removePrefix("http://github.com/")
            .removePrefix("github.com/")
        s = s.substringBefore('?').substringBefore('#').trim('/').removeSuffix(".git")
        val parts = s.split('/')
        if (parts.size != 2) return null
        val full = "${parts[0]}/${parts[1]}"
        if (!REPO_RE.matches(full)) return null
        if (parts.any { it == "." || it == ".." }) return null
        return full
    }

    fun addRepo(repos: List<String>, raw: String): List<String>? {
        val full = normalizeRepoInput(raw) ?: return null
        if (repos.any { it.equals(full, ignoreCase = true) }) return repos
        if (repos.size >= MAX_REPOS) return null
        return repos + full
    }

    /** 新 Release 判定：无基线（首查）或同一 id 不提醒。 */
    fun decideRelease(repo: String, baseline: RepoBaseline?, latestId: Long, tag: String, at: Long): RadarEvent? {
        if (baseline == null || latestId <= 0) return null
        if (baseline.releaseId == latestId) return null
        // 基线为 0 表示当时无 Release，现在有了即新发布
        return RadarEvent(
            RadarEventKind.RELEASE, repo,
            "$repo 新 Release $tag", "点击查看发布说明与附件", at,
        )
    }

    /** Actions 失败判定：新运行且结论为失败类才提醒，成功/取消不打扰。 */
    fun decideRun(
        repo: String, baseline: RepoBaseline?, runId: Long,
        conclusion: String?, workflowName: String, at: Long,
    ): RadarEvent? {
        if (baseline == null || runId <= 0) return null
        if (baseline.runId == runId) return null
        if (conclusion == null || conclusion !in FAIL_CONCLUSIONS) return null
        return RadarEvent(
            RadarEventKind.ACTIONS_FAILED, repo,
            "$repo 构建失败", "$workflowName · $conclusion，点击查看日志", at,
        )
    }

    /** 未读通知增量：基线未建时不提醒；之后只报没见过的 id。 */
    fun decideNotifications(
        state: RadarState,
        current: List<Triple<String, String, String>>, // id, repoFullName, title
        at: Long,
    ): List<RadarEvent> {
        if (!state.notifBaselineDone) return emptyList()
        val seen = state.seenNotifIds.toSet()
        return current.filter { it.first.isNotBlank() && it.first !in seen }.map { (id, repo, title) ->
            RadarEvent(
                RadarEventKind.NOTIFICATION, repo,
                if (repo.isBlank()) "新通知" else "$repo 新通知",
                title.ifBlank { "点击查看通知" }, at,
            )
        }
    }

    /** 合并已见通知 id（新在前，去重，截断上限）。 */
    fun mergeSeenNotifIds(old: List<String>, currentIds: List<String>): List<String> =
        (currentIds + old).distinct().take(MAX_SEEN_NOTIFS)

    /** 失败退避：间隔按 2^streak 放大，上限 12 小时；成功 streak=0 用原间隔。 */
    fun effectiveIntervalMinutes(intervalMinutes: Int, failStreak: Int): Int {
        val base = intervalMinutes.coerceIn(15, 360)
        val mult = 1 shl failStreak.coerceIn(0, 3)
        return (base * mult).coerceAtMost(720)
    }

    fun nextCheckAt(now: Long, intervalMinutes: Int, failStreak: Int): Long =
        now + effectiveIntervalMinutes(intervalMinutes, failStreak) * 60_000L

    /** 距下次检查毫秒；未开启返回 null，已到期返回 0。 */
    fun delayMs(config: RadarConfig, now: Long): Long? {
        if (!config.enabled) return null
        return (config.nextCheckAt - now).coerceAtLeast(0)
    }

    /** 单轮轮询请求量估算（每仓 Release+Actions 各 1，通知 1），供 UI 明示耗量。 */
    fun requestsPerPoll(config: RadarConfig): Int {
        var n = 0
        if (config.watchReleases) n += config.repos.size
        if (config.watchActions) n += config.repos.size
        if (config.watchNotifications) n += 1
        return n
    }

    fun trimEvents(events: List<RadarEvent>): List<RadarEvent> =
        events.distinctBy { it.dedupeKey }.sortedByDescending { it.at }.take(MAX_EVENTS)

    // ---- 序列化（落盘；损坏条目跳过）----
    fun encodeConfig(c: RadarConfig): Json.Obj = Json.objOf(
        "enabled" to c.enabled, "intervalMinutes" to c.intervalMinutes,
        "watchReleases" to c.watchReleases, "watchActions" to c.watchActions,
        "watchNotifications" to c.watchNotifications,
        "repos" to c.repos, "lastCheckAt" to c.lastCheckAt,
        "nextCheckAt" to c.nextCheckAt, "failStreak" to c.failStreak,
        "lastError" to c.lastError,
    )

    fun decodeConfig(o: Json.Obj?): RadarConfig {
        if (o == null) return RadarConfig()
        val interval = (o.long("intervalMinutes") ?: 60).toInt()
        return RadarConfig(
            enabled = o.bool("enabled") ?: false,
            intervalMinutes = if (interval in INTERVAL_CHOICES) interval else 60,
            watchReleases = o.bool("watchReleases") ?: true,
            watchActions = o.bool("watchActions") ?: true,
            watchNotifications = o.bool("watchNotifications") ?: true,
            repos = o.arr("repos").mapNotNull { (it as? Json.Str)?.value }
                .mapNotNull(::normalizeRepoInput).distinct().take(MAX_REPOS),
            lastCheckAt = o.long("lastCheckAt") ?: 0,
            nextCheckAt = o.long("nextCheckAt") ?: 0,
            failStreak = (o.long("failStreak") ?: 0).toInt().coerceAtLeast(0),
            lastError = o.str("lastError"),
        )
    }

    fun encodeState(s: RadarState): Json.Obj = Json.objOf(
        "notifBaselineDone" to s.notifBaselineDone,
        "seenNotifIds" to s.seenNotifIds,
        "baselines" to s.baselines.entries.map { (repo, b) ->
            Json.objOf(
                "repo" to repo, "releaseId" to b.releaseId, "releaseTag" to b.releaseTag,
                "runId" to b.runId, "runConclusion" to b.runConclusion,
            )
        },
    )

    fun decodeState(o: Json.Obj?): RadarState {
        if (o == null) return RadarState()
        val baselines = o.arr("baselines").mapNotNull { it as? Json.Obj }
            .mapNotNull { b ->
                val repo = b.str("repo")?.let(::normalizeRepoInput) ?: return@mapNotNull null
                repo to RepoBaseline(
                    releaseId = b.long("releaseId") ?: 0,
                    releaseTag = b.str("releaseTag") ?: "",
                    runId = b.long("runId") ?: 0,
                    runConclusion = b.str("runConclusion") ?: "",
                )
            }.toMap()
        return RadarState(
            baselines = baselines,
            notifBaselineDone = o.bool("notifBaselineDone") ?: false,
            seenNotifIds = o.arr("seenNotifIds")
                .mapNotNull { (it as? Json.Str)?.value }.take(MAX_SEEN_NOTIFS),
        )
    }
}
