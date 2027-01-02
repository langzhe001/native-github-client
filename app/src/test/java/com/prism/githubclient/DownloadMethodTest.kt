package com.prism.githubclient

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.prism.githubclient.core.DownloadMethod
import com.prism.githubclient.ui.DownloadMethodStore
import com.prism.githubclient.ui.choiceSheet
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

/**
 * 下载方式（v0.38.0）Robolectric 路径：默认外部浏览器、设置持久化往返、
 * 选择弹层点选回调。入口分发纯逻辑在 TestMain 核心断言覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DownloadMethodTest {

    private fun findByText(root: View, text: String): View? {
        if (root is TextView && root.text?.toString() == text) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findByText(root.getChildAt(i), text)?.let { return it }
            }
        }
        return null
    }

    @Test
    fun defaultExternalAndPersistRoundtrip() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        activity.getSharedPreferences("download_settings", 0).edit().clear().commit()
        assertEquals(DownloadMethod.EXTERNAL_BROWSER, DownloadMethodStore.load(activity))
        DownloadMethodStore.save(activity, DownloadMethod.INTERNAL)
        assertEquals(DownloadMethod.INTERNAL, DownloadMethodStore.load(activity))
        DownloadMethodStore.save(activity, DownloadMethod.EXTERNAL_BROWSER)
        assertEquals(DownloadMethod.EXTERNAL_BROWSER, DownloadMethodStore.load(activity))
        // 损坏值回默认，不崩
        activity.getSharedPreferences("download_settings", 0).edit()
            .putString("method", "garbage").commit()
        assertEquals(DownloadMethod.EXTERNAL_BROWSER, DownloadMethodStore.load(activity))
    }

    @Test
    fun choiceSheetPickInternal() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        var picked = -1
        activity.choiceSheet(
            "下载方式",
            DownloadMethod.entries.map { it.label to it.subtitle },
            DownloadMethod.entries.indexOf(DownloadMethod.EXTERNAL_BROWSER),
        ) { picked = it }
        val dialog = ShadowDialog.getLatestDialog()
        val root = dialog.window!!.decorView
        val row = findByText(root, "内部下载器")
        assertEquals(true, row != null)
        // 点标题文本的父行（整行可点）
        (row!!.parent as View).performClick()
        assertEquals(DownloadMethod.entries.indexOf(DownloadMethod.INTERNAL), picked)
    }
}
