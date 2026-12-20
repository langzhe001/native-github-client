package com.prism.githubclient.core

/**
 * 导航返回体验纯逻辑（v0.25.0）：页面保留/重建判定、滚动位置恢复、
 * SWR 后台刷新无变化判定。UI 层（MainActivity）只执行判定结果，
 * 本文件可单测。
 */
object NavState {

    /** 保留页最长存活：超过则返回时重建（缓存先行 + 滚动恢复，不闪烁）。 */
    const val MAX_ENTRY_AGE_MS = 10 * 60_000L

    /** 缓存时间戳槽固定高度（dp）：清字不摘槽，防内容上下跳动。 */
    const val STAMP_SLOT_DP = 18

    /** Markdown 图片加载占位高度（dp）：先预留再换真图，防高度跳动。 */
    const val IMAGE_PLACEHOLDER_DP = 180

    /** 骨架屏延迟出现（ms）：缓存命中通常在此之前出图，不闪骨架。 */
    const val SKELETON_DELAY_MS = 160L

    /**
     * 返回/切页时是否重建页面：
     * 无保留视图、主题已变、期间发生过写操作（缓存已失效，须看新数据）、
     * 或页面太旧 → 重建；否则原样复用保留视图（滚动/表单状态全保留）。
     */
    fun shouldRebuild(
        hasView: Boolean,
        builtAtMs: Long,
        nowMs: Long,
        entryWriteGen: Long,
        currentWriteGen: Long,
        entryThemeGen: Long,
        currentThemeGen: Long,
        maxAgeMs: Long = MAX_ENTRY_AGE_MS,
    ): Boolean {
        if (!hasView) return true
        if (entryThemeGen != currentThemeGen) return true
        if (entryWriteGen != currentWriteGen) return true
        if (nowMs - builtAtMs > maxAgeMs) return true
        return false
    }

    /**
     * 滚动位置恢复：内容高度基本未变（±3%）按原像素恢复；
     * 高度变化大时按比例映射，避免落在完全无关的位置；
     * 结果钳制在可滚动范围内。
     */
    fun restoreY(
        savedY: Int,
        savedContentH: Int,
        newContentH: Int,
        viewportH: Int,
    ): Int {
        if (savedY <= 0) return 0
        val maxScroll = (newContentH - viewportH).coerceAtLeast(0)
        if (maxScroll == 0) return 0
        if (savedContentH <= 0 || newContentH <= 0) return savedY.coerceAtMost(maxScroll)
        val diffRatio = kotlin.math.abs(newContentH - savedContentH).toDouble() /
            savedContentH.toDouble()
        val target = if (diffRatio <= 0.03) {
            savedY
        } else {
            (savedY.toDouble() * newContentH.toDouble() / savedContentH.toDouble())
                .toInt()
        }
        return target.coerceIn(0, maxScroll)
    }

    enum class RefreshAction {
        /** 已显示缓存且数据无变化：只清时间戳小字，不重绘。 */
        KEEP_CLEAR_STAMP,

        /** 数据有变化（或无缓存已拿到新数据）：重绘并保滚动位置。 */
        REDRAW_PRESERVE_SCROLL,

        /** 登录失效：保留缓存视图并加失效引导卡（无缓存时整页引导卡）。 */
        SHOW_AUTH_CARD,

        /** 无缓存且请求失败：显示错误卡。 */
        SHOW_ERROR,

        /** 已显示缓存且网络失败（非登录失效）：静默保留缓存视图。 */
        KEEP_SILENT,
    }

    /**
     * SWR 网络遍结束后的动作判定。
     * [authExpired] 为真时优先引导重登（即使数据无变化也不能装没事）。
     */
    fun decideRefresh(
        shownCache: Boolean,
        changed: Boolean,
        hasError: Boolean,
        authExpired: Boolean,
    ): RefreshAction = when {
        authExpired -> RefreshAction.SHOW_AUTH_CARD
        shownCache && hasError -> RefreshAction.KEEP_SILENT
        shownCache && !changed -> RefreshAction.KEEP_CLEAR_STAMP
        hasError && !shownCache -> RefreshAction.SHOW_ERROR
        else -> RefreshAction.REDRAW_PRESERVE_SCROLL
    }
}
