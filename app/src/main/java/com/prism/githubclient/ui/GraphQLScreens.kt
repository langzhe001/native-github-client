package com.prism.githubclient.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.ContributionCalendar
import com.prism.githubclient.api.ContributionParse
import com.prism.githubclient.api.contributionCalendar
import com.prism.githubclient.api.pinnedRepos

/**
 * GraphQL 面 UI：贡献日历热力图 / 置顶 / Discussions / ProjectsV2 / Blame。
 * 沿用 Codex 配色 + Claude 布局令牌，时间走统一规则，数据走 SWR 缓存。
 */

/** 贡献热力图：周为列、星期为行，原生 Canvas 绘制，可横向滚动。 */
class ContributionHeatmapView(
    context: Context,
    private val calendar: ContributionCalendar,
    private val palette: Palette,
) : View(context) {
    private val cell = context.dp(11)
    private val gap = context.dp(3)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    private fun levelColor(level: Int): Int = when {
        level == 0 -> palette.surfaceMuted
        palette.dark -> when (level) {
            1 -> Color.rgb(14, 68, 41); 2 -> Color.rgb(0, 109, 50)
            3 -> Color.rgb(38, 166, 65); else -> Color.rgb(57, 211, 83)
        }
        else -> when (level) {
            1 -> Color.rgb(155, 233, 168); 2 -> Color.rgb(64, 196, 99)
            3 -> Color.rgb(48, 161, 78); else -> Color.rgb(33, 110, 57)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = calendar.weeks.size * (cell + gap)
        val h = 7 * (cell + gap)
        setMeasuredDimension(w, h)
    }

    override fun onDraw(canvas: Canvas) {
        val rect = RectF()
        calendar.weeks.forEachIndexed { wi, week ->
            week.forEachIndexed { di, day ->
                val x = wi * (cell + gap)
                val y = di * (cell + gap)
                rect.set(x.toFloat(), y.toFloat(), (x + cell).toFloat(), (y + cell).toFloat())
                paint.color = levelColor(ContributionParse.level(day.count))
                canvas.drawRoundRect(rect, context.dp(2).toFloat(), context.dp(2).toFloat(), paint)
            }
        }
    }
}

/** 贡献日历卡（资料页/我的页共用）：独立 SWR，失败静默不阻断页面。 */
fun MainActivity.contributionCard(login: String): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    async(holder) {
        val cal = runCatching { api.contributionCalendar(login) }.getOrNull()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (cal != null && cal.weeks.isNotEmpty()) {
            inner.addView(card(p).apply {
                addView(textView("贡献日历", 16f, p.text, bold = true))
                addView(textView("过去一年共 ${cal.total} 次贡献", 13f, p.textDim))
                addView(spacer(8))
                val heat = ContributionHeatmapView(this@contributionCard, cal, p)
                val hScroll = HorizontalScrollView(this@contributionCard).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(heat)
                }
                addView(hScroll)
                hScroll.post { hScroll.scrollTo(heat.measuredWidth, 0) }
                addView(spacer(6))
                addView(textView("少 → 多 · 颜色越深贡献越多", 11.5f, p.textFaint))
            })
        }
        inner
    }
    return holder
}

/** 置顶仓库卡（只读）：无置顶时不显示；写入无公开接口，页脚如实标注。 */
fun MainActivity.pinnedCard(login: String): View {
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    async(holder) {
        val repos = runCatching { api.pinnedRepos(login) }.getOrDefault(emptyList())
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isNotEmpty()) {
            inner.addView(groupLabel(p, "置顶仓库"))
            repos.forEach { inner.addView(repoCard(it)) }
            inner.addView(textView(
                "置顶增删无公开接口，请到 github.com 个人主页编辑",
                11.5f, p.textFaint,
            ))
        }
        inner
    }
    return holder
}
