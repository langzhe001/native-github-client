package com.prism.githubclient

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.net.GithubHttp
import com.prism.githubclient.net.HttpResponse
import com.prism.githubclient.ui.Palette
import com.prism.githubclient.ui.myPackagesView
import com.prism.githubclient.ui.notificationsView
import com.prism.githubclient.ui.searchHomeView
import com.prism.githubclient.ui.trendingView
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 通知页分段切换崩溃回归（v0.33.2 后）+ 同类「持久视图重挂」回归。
 *
 * 旧 notificationsView 每次切换新建 head 并把仍挂在旧 head 上的
 * 持久 status 塞进新 head，点「全部」抛
 * IllegalStateException: The specified child already has a parent。
 * 修复后 head 常驻、removeAllViews 后重建，本测试反复点
 * 未读/全部断言不崩且只有一个 head（「全部标为已读」只出现一次、
 * col 子视图数恒定）。
 *
 * 网络隔离：注入假 GithubHttp（open 类，覆写 request），所有请求
 * 本地回空列表/空搜索结果，绝不联网、无需 token。
 *
 * Activity 泵法：只 buildActivity().get() 不 create()，避免
 * onCreate 的登录/保险库/下载管理/雷达等副作用；p/api 两个
 * lateinit 字段用反射注入（api 为假网络实例）。视图构建、async
 * 后台线程与 runOnUiThread 回放走真实路径，主 Looper 用
 * shadow idle 泵送。限制：未 attach 到窗口，postDelayed 的骨架
 * Runnable 不执行（不影响分段重挂断言）；segmentedControl 假定
 * 分段标签以 TextView 或 contentDescription 呈现且可点（地基实现
 * 约定），否则 tap() 会明确 fail 并指出找不到标签。
 * 另需协调者在 build.gradle 开 testOptions.unitTests
 * .includeAndroidResources = true，否则图标资源加载可能失败。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NotificationsCrashTest {

    /** 假网络层：只回空数据，记录请求次数证明 load 真的触发。 */
    private class FakeHttp : GithubHttp(tokenProvider = { null }) {
        val requestCount = AtomicInteger(0)

        override fun request(
            method: String,
            url: String,
            body: ByteArray?,
            contentType: String?,
            accept: String,
            extraHeaders: Map<String, String>,
            downloadContext: Boolean,
            maxBodyBytes: Int,
        ): HttpResponse {
            requestCount.incrementAndGet()
            val payload = if (url.contains("/search/")) {
                """{"total_count":0,"incomplete_results":false,"items":[]}"""
            } else {
                "[]"
            }
            return HttpResponse(200, emptyMap(), payload.toByteArray(Charsets.UTF_8), url)
        }
    }

    private lateinit var fakeHttp: FakeHttp

    private fun newActivity(): MainActivity {
        fakeHttp = FakeHttp()
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        setField(activity, "p", Palette(ThemeSettingsLogic.DEFAULT, false))
        setField(activity, "api", GithubApi(fakeHttp))
        return activity
    }

    private fun setField(target: Any, name: String, value: Any) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    /** 泵主 Looper 直到条件成立或超时（async 后台线程靠它回放建视图）。 */
    private fun pumpUntil(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pump() = pumpUntil(timeoutMs = 300) { false }

    private fun collect(root: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) collect(root.getChildAt(i), out)
        }
        return out
    }

    private fun countText(root: View, label: String): Int =
        collect(root).count { (it as? TextView)?.text?.toString() == label }

    private fun countEditTexts(root: View): Int =
        collect(root).count { it is EditText }

    /**
     * 按标签找可点目标：标签 TextView 本身可点就点它，否则点最近的
     * 可点祖先（segmentedControl 的分段容器形态）。找不到明确 fail。
     */
    private fun tap(root: View, label: String) {
        val target = findClickable(root, label, null)
        assertNotNull("找不到可点的分段标签：$label", target)
        assertTrue("分段标签 $label 点击未被消费", target!!.performClick())
        pump()
    }

    private fun findClickable(view: View, label: String, clickableAncestor: View?): View? {
        val ancestor = if (view.isClickable) view else clickableAncestor
        val text = (view as? TextView)?.text?.toString()
        if (text == label || view.contentDescription?.toString() == label) {
            if (ancestor != null) return ancestor
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findClickable(view.getChildAt(i), label, ancestor)?.let { return it }
            }
        }
        return null
    }

    @Test
    fun notificationsSegmentTapDoesNotCrashAndKeepsSingleHead() {
        val activity = newActivity()
        val root = activity.notificationsView()
        pumpUntil { fakeHttp.requestCount.get() > 0 }

        val col = (root as ScrollView).getChildAt(0) as LinearLayout
        val colChildCount = col.childCount
        assertEquals("通知页应为页眉+head+列表三段", 3, colChildCount)
        assertEquals(1, countText(root, "全部标为已读"))
        assertEquals(1, countText(root, "未读"))
        assertEquals(1, countText(root, "全部"))

        // 未读 -> 全部 -> 未读 反复切换（旧实现第一次点「全部」即崩）
        for (label in listOf("全部", "未读", "全部", "未读", "全部")) {
            val before = fakeHttp.requestCount.get()
            try {
                tap(root, label)
            } catch (e: IllegalStateException) {
                fail("点分段「$label」抛 IllegalStateException（持久视图重挂崩溃复发）：${e.message}")
            }
            pumpUntil { fakeHttp.requestCount.get() > before }
            assertTrue(
                "点「$label」后应触发重新加载",
                fakeHttp.requestCount.get() > before,
            )
            assertEquals("切换后 head 不得累积", colChildCount, col.childCount)
            assertEquals(1, countText(root, "全部标为已读"))
            assertEquals(1, countText(root, "未读"))
            assertEquals(1, countText(root, "全部"))
        }
    }

    @Test
    fun searchSegmentTapKeepsSingleQueryInput() {
        val activity = newActivity()
        val root = activity.searchHomeView()
        pump()
        assertEquals(1, countEditTexts(root))
        for (label in listOf("用户", "代码", "提交", "Issue", "讨论", "仓库", "用户")) {
            tap(root, label)
            assertEquals("搜索输入框不得重复挂载", 1, countEditTexts(root))
        }
        val input = collect(root).filterIsInstance<EditText>().single()
        assertEquals("搜索用户，如 torvalds", input.hint?.toString())
    }

    @Test
    fun trendingSegmentTapKeepsSingleLanguageInputAndText() {
        val activity = newActivity()
        val root = activity.trendingView()
        pumpUntil { fakeHttp.requestCount.get() > 0 }
        assertEquals(1, countEditTexts(root))
        collect(root).filterIsInstance<EditText>().single().setText("Kotlin")
        for (label in listOf("近 1 天", "近 30 天", "近 7 天", "近 1 天")) {
            tap(root, label)
            assertEquals("语言过滤输入框不得重复挂载", 1, countEditTexts(root))
            assertEquals(
                "持久输入框文本应保留",
                "Kotlin",
                collect(root).filterIsInstance<EditText>().single().text.toString(),
            )
        }
    }

    @Test
    fun packagesSegmentTapDoesNotCrashOrDuplicateHead() {
        val activity = newActivity()
        val root = activity.myPackagesView()
        pumpUntil { fakeHttp.requestCount.get() > 0 }
        val col = (root as ScrollView).getChildAt(0) as LinearLayout
        val colChildCount = col.childCount
        for (label in listOf("maven", "docker", "nuget", "container", "npm")) {
            tap(root, label)
            assertEquals("切换后 head 不得累积", colChildCount, col.childCount)
            assertEquals(1, countText(root, "npm"))
            assertEquals(1, countText(root, "container"))
        }
    }
}
