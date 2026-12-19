package com.prism.githubclient.core

/**
 * 仓库健康看板判定（纯逻辑，可单测）。
 *
 * 红黄绿口径：
 * - 红：Actions 最近运行失败
 * - 黄：Actions 运行中，或有未处理安全告警
 * - 绿：Actions 最近运行成功且无未处理告警（告警未开启/无权限不降级，只如实标注）
 * - 灰：无 Actions 记录、未加载或取数失败（不编造状态）
 * 未读通知只作信息展示，不参与定级（否则满屏黄，失去区分度）。
 */
enum class HealthLevel { RED, YELLOW, GREEN, GRAY }

enum class ActionsHealth { SUCCESS, FAILURE, RUNNING, NONE, UNKNOWN }

/**
 * 安全告警状态：count=null 且 unavailable=true 表示未开启/无权限；
 * count=null 且 unavailable=false 表示未知/未加载；partial=true 表示
 * Dependabot 与代码扫描只有一类可读，count 为可读部分之和。
 */
data class AlertHealth(
    val count: Int?,
    val capped: Boolean = false,
    val unavailable: Boolean = false,
    val partial: Boolean = false,
)

data class RepoHealth(
    val fullName: String,
    val owner: String,
    val name: String,
    val private: Boolean,
    val actions: ActionsHealth = ActionsHealth.UNKNOWN,
    val actionsName: String = "",
    val actionsAt: String? = null,
    val alerts: AlertHealth = AlertHealth(null),
    val releaseTag: String? = null,
    val releaseAt: String? = null,
    val releaseLoaded: Boolean = false,
    val unread: Int = 0,
    val pushedAt: String? = null,
    val loaded: Boolean = false,
    val error: String? = null,
) {
    val level: HealthLevel get() = HealthJudge.level(this)
}

object HealthJudge {

    /** Actions status/conclusion → 健康状态。status 非 completed 一律运行中。 */
    fun actionsState(status: String?, conclusion: String?): ActionsHealth = when {
        status.isNullOrBlank() -> ActionsHealth.UNKNOWN
        status != "completed" -> ActionsHealth.RUNNING
        conclusion == "success" -> ActionsHealth.SUCCESS
        conclusion == "failure" || conclusion == "timed_out" ||
            conclusion == "startup_failure" -> ActionsHealth.FAILURE
        // cancelled / skipped / neutral / action_required 等：有记录但非成败，按无记录灰
        else -> ActionsHealth.NONE
    }

    fun level(h: RepoHealth): HealthLevel {
        if (!h.loaded) return HealthLevel.GRAY
        if (h.actions == ActionsHealth.FAILURE) return HealthLevel.RED
        val alertCount = h.alerts.count
        if (alertCount != null && alertCount > 0) return HealthLevel.YELLOW
        if (h.actions == ActionsHealth.RUNNING) return HealthLevel.YELLOW
        if (h.actions == ActionsHealth.SUCCESS) return HealthLevel.GREEN
        return HealthLevel.GRAY
    }

    data class Summary(val red: Int, val yellow: Int, val green: Int, val gray: Int) {
        val total: Int get() = red + yellow + green + gray
    }

    fun summary(list: List<RepoHealth>): Summary = Summary(
        red = list.count { it.level == HealthLevel.RED },
        yellow = list.count { it.level == HealthLevel.YELLOW },
        green = list.count { it.level == HealthLevel.GREEN },
        gray = list.count { it.level == HealthLevel.GRAY },
    )

    enum class Filter { ALL, ABNORMAL, NORMAL }

    /** 异常=红+黄，正常=绿；灰只在全部里出现。 */
    fun filter(list: List<RepoHealth>, f: Filter): List<RepoHealth> = when (f) {
        Filter.ALL -> list
        Filter.ABNORMAL -> list.filter { it.level == HealthLevel.RED || it.level == HealthLevel.YELLOW }
        Filter.NORMAL -> list.filter { it.level == HealthLevel.GREEN }
    }

    private fun rank(l: HealthLevel): Int = when (l) {
        HealthLevel.RED -> 0
        HealthLevel.YELLOW -> 1
        HealthLevel.GRAY -> 2
        HealthLevel.GREEN -> 3
    }

    /**
     * 排序：异常优先时红>黄>灰>绿，同级最近推送在前；
     * 否则纯最近推送在前。pushedAt 为 ISO 字符串，字典序即时间序，空值垫底。
     */
    fun sort(list: List<RepoHealth>, abnormalFirst: Boolean): List<RepoHealth> =
        if (abnormalFirst) {
            list.sortedWith(
                compareBy<RepoHealth> { rank(it.level) }
                    .thenByDescending { it.pushedAt ?: "" }
                    .thenBy { it.fullName.lowercase() }
            )
        } else {
            list.sortedWith(
                compareByDescending<RepoHealth> { it.pushedAt ?: "" }
                    .thenBy { it.fullName.lowercase() }
            )
        }

    /** 分批加载的批次大小序列（限额友好：不一次性打爆）。 */
    fun batchSizes(total: Int, batchSize: Int): List<Int> {
        if (total <= 0 || batchSize <= 0) return emptyList()
        val out = mutableListOf<Int>()
        var left = total
        while (left > 0) {
            val n = minOf(batchSize, left)
            out += n
            left -= n
        }
        return out
    }
}
