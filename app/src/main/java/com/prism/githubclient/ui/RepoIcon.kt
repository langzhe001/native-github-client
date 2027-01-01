package com.prism.githubclient.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Outline
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import com.prism.githubclient.api.Repo
import com.prism.githubclient.core.RepoIconLogic
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.net.GithubHttp
import java.util.concurrent.Executors

/**
 * 仓库列表图标（UI4 Slice B）：真图优先、首字母语言色片兜底。
 * 候选链见 [RepoIconLogic.candidates]（仓库 icon.png/logo.png ->
 * owner 头像）；逐个懒加载、命中即停，正/负结果都进有界内存缓存，
 * 同 owner 头像多行共享一份，不对每行发 API 请求。图片只走现有
 * [GithubHttp]（官方域白名单 + 逐跳重定向纪律不变，raw 域带令牌
 * 故私有仓图标也能取；头像域不带令牌）。
 * 加载期间/全部落空时显示兜底片（首字母 + 语言色，按仓/语言变化），
 * 真图到达后圆角裁剪覆盖其上；无 elevation（扁平）。
 */
private object RepoIconLoader {
    private const val MAX_BITMAPS = 64
    private const val MAX_NEGATIVE = 512
    private const val MAX_ICON_BYTES = 512 * 1024
    private const val MAX_ICON_PX = 192

    private val pool = Executors.newFixedThreadPool(3) { r ->
        Thread(r, "repo-icon").apply { isDaemon = true }
    }
    private val bitmaps = LinkedHashMap<String, Bitmap>()
    private val negative = LinkedHashSet<String>()

    @Synchronized
    private fun cached(url: String): Bitmap? = bitmaps[url]

    @Synchronized
    private fun isNegative(url: String): Boolean = url in negative

    @Synchronized
    private fun putBitmap(url: String, bmp: Bitmap) {
        bitmaps[url] = bmp
        while (bitmaps.size > MAX_BITMAPS) bitmaps.remove(bitmaps.keys.first())
    }

    @Synchronized
    private fun putNegative(url: String) {
        negative.add(url)
        while (negative.size > MAX_NEGATIVE) negative.remove(negative.first())
    }

    private fun fetch(http: GithubHttp, url: String): Bitmap? {
        cached(url)?.let { return it }
        if (isNegative(url)) return null
        val bmp = try {
            val resp = http.request(
                "GET", url, accept = "image/*", maxBodyBytes = MAX_ICON_BYTES,
            )
            if (resp.status in 200..299) {
                BitmapFactory.decodeByteArray(resp.body, 0, resp.body.size)
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
        if (bmp == null) {
            putNegative(url)
            return null
        }
        val scaled = if (bmp.width > MAX_ICON_PX || bmp.height > MAX_ICON_PX) {
            val scale = MAX_ICON_PX.toFloat() / maxOf(bmp.width, bmp.height)
            Bitmap.createScaledBitmap(
                bmp,
                maxOf(1, (bmp.width * scale).toInt()),
                maxOf(1, (bmp.height * scale).toInt()),
                true,
            )
        } else {
            bmp
        }
        putBitmap(url, scaled)
        return scaled
    }

    /** 候选链首个缓存命中直接回调；否则后台逐个试，命中/落空都回调一次。 */
    fun load(http: GithubHttp, candidates: List<String>, done: (Bitmap?) -> Unit) {
        for (url in candidates) cached(url)?.let { done(it); return }
        val pending = candidates.filterNot { isNegative(it) }
        if (pending.isEmpty()) {
            done(null)
            return
        }
        pool.execute {
            var hit: Bitmap? = null
            for (url in pending) {
                hit = fetch(http, url)
                if (hit != null) break
            }
            done(hit)
        }
    }
}

/**
 * 仓库图标片（默认 40dp、13dp 圆角，与旧 ic_repo 片同尺寸，行高不变）。
 * [http] 为空（如无网络层上下文）时只显示兜底片。
 */
fun Context.repoIconView(
    p: Palette, repo: Repo, http: GithubHttp?,
    sizeDp: Int = 40, radiusDp: Int = 13, rightMarginDp: Int = 0,
): View {
    val chip = RepoIconLogic.chip(repo.owner, repo.name, repo.language, p.dark)
    val mono = p.settings.color == ThemeSettingsLogic.ColorStyle.MONO
    val box = FrameLayout(this).apply {
        background = rounded(if (mono) p.surfaceMuted else chip.bg, radiusDp)
        elevation = 0f
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = android.widget.LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            .apply { rightMargin = dp(rightMarginDp) }
        addView(
            textView(
                chip.initial, if (sizeDp >= 40) 17f else 15f,
                if (mono) p.textDim else chip.fg,
                bold = true, gravity = Gravity.CENTER, maxLines = 1,
            ),
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
                Gravity.CENTER,
            ),
        )
    }
    val candidates = RepoIconLogic.candidates(
        repo.owner, repo.name, repo.defaultBranch, repo.ownerAvatarUrl,
    )
    if (http != null && candidates.isNotEmpty()) {
        val key = candidates.first()
        box.tag = key
        RepoIconLoader.load(http, candidates) { bmp ->
            if (bmp != null) {
                box.post {
                    // 视图已被复用/换仓时不贴错图
                    if (box.tag == key && box.childCount == 1) {
                        box.addView(
                            ImageView(this@repoIconView).apply {
                                setImageBitmap(bmp)
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                importantForAccessibility =
                                    View.IMPORTANT_FOR_ACCESSIBILITY_NO
                                outlineProvider = object : ViewOutlineProvider() {
                                    override fun getOutline(view: View, outline: Outline) {
                                        outline.setRoundRect(
                                            0, 0, view.width, view.height,
                                            dp(radiusDp).toFloat(),
                                        )
                                    }
                                }
                                clipToOutline = true
                            },
                            FrameLayout.LayoutParams(
                                FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                }
            }
        }
    }
    return box
}
