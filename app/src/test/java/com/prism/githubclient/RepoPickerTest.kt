package com.prism.githubclient

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import com.prism.githubclient.api.Repo
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.ui.Palette
import com.prism.githubclient.ui.RepoPickerLogic
import com.prism.githubclient.ui.RepoPickerState
import com.prism.githubclient.ui.repoPickerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 目标仓库多选器回归：纯逻辑（搜索过滤/计数表头/全选清空/推送顺序）
 * + Robolectric 视图路径（搜索输入过滤行、点行切换、表头计数、
 * 全选当前只选可见、清空已选清全部、重建视图状态不丢）。
 */

private fun pickerRepo(
    owner: String,
    name: String,
    description: String? = null,
    private: Boolean = false,
    language: String? = null,
    topics: List<String> = emptyList(),
): Repo = Repo(
    id = (owner + name).hashCode().toLong(),
    fullName = "$owner/$name",
    owner = owner,
    name = name,
    description = description,
    private = private,
    fork = false,
    language = language,
    stars = 3,
    forks = 1,
    defaultBranch = "main",
    updatedAt = null,
    htmlUrl = null,
    topics = topics,
)

private val pickerRepos = listOf(
    pickerRepo("alice", "alpha-app", "安卓签名工具", private = true, language = "Kotlin"),
    pickerRepo("alice", "beta-lib", "通用工具库", language = "Java"),
    pickerRepo("bob", "gamma", "签名工作流模板", topics = listOf("signing", "ci")),
)

class RepoPickerLogicTest {

    @Test
    fun searchFilterMatchesNameDescriptionLanguageTopicsAndVisibility() {
        assertEquals(3, RepoPickerLogic.filter(pickerRepos, "").size)
        assertEquals(3, RepoPickerLogic.filter(pickerRepos, "  ").size)
        assertEquals(
            listOf("alice/alpha-app"),
            RepoPickerLogic.filter(pickerRepos, "ALPHA").map { it.fullName },
        )
        // 描述命中（两仓描述含「签名」）
        assertEquals(
            listOf("alice/alpha-app", "bob/gamma"),
            RepoPickerLogic.filter(pickerRepos, "签名").map { it.fullName },
        )
        // 语言 / topics / 私有标记命中
        assertEquals(
            listOf("alice/beta-lib"),
            RepoPickerLogic.filter(pickerRepos, "java").map { it.fullName },
        )
        assertEquals(
            listOf("bob/gamma"),
            RepoPickerLogic.filter(pickerRepos, "signing").map { it.fullName },
        )
        assertEquals(
            listOf("alice/alpha-app"),
            RepoPickerLogic.filter(pickerRepos, "私有").map { it.fullName },
        )
        // 多词 AND：alice + 签名只剩 alpha-app；无命中为空
        assertEquals(
            listOf("alice/alpha-app"),
            RepoPickerLogic.filter(pickerRepos, "alice 签名").map { it.fullName },
        )
        assertTrue(RepoPickerLogic.filter(pickerRepos, "不存在的词").isEmpty())
    }

    @Test
    fun selectionCountHeaderAndToggle() {
        assertEquals(
            "已选 0 / 共 3 个仓库",
            RepoPickerLogic.headerText(0, 3, 3, ""),
        )
        assertEquals(
            "已选 2 个 · 显示 1 / 3 个仓库",
            RepoPickerLogic.headerText(2, 3, 1, "alpha"),
        )
        val state = RepoPickerState()
        assertTrue(state.toggle("alice/alpha-app"))
        assertTrue(state.toggle("bob/gamma"))
        assertEquals(2, state.selected.size)
        assertFalse(state.toggle("alice/alpha-app"))
        assertEquals(setOf("bob/gamma"), state.selected)
    }

    @Test
    fun selectAllVisibleOnlyAddsVisibleAndClearClearsAll() {
        val state = RepoPickerState()
        state.toggle("bob/gamma")
        val visible = RepoPickerLogic.filter(pickerRepos, "alice")
        assertEquals(2, state.selectAllVisible(visible))
        // 重复全选不新增
        assertEquals(0, state.selectAllVisible(visible))
        assertTrue(RepoPickerLogic.allVisibleSelected(state.selected, visible))
        assertFalse(RepoPickerLogic.allVisibleSelected(state.selected, emptyList()))
        // 清空清全部（含过滤隐藏的 bob/gamma）
        assertEquals(3, state.clearAll())
        assertTrue(state.selected.isEmpty())
        assertEquals(0, state.clearAll())
    }

    @Test
    fun selectedInOrderFollowsRepoListOrder() {
        val state = RepoPickerState()
        state.rememberOrder(pickerRepos)
        // 逆序点选，推送顺序仍按仓库列表序
        state.toggle("bob/gamma")
        state.toggle("alice/alpha-app")
        assertEquals(
            listOf("alice/alpha-app", "bob/gamma"),
            state.selectedInOrder(),
        )
    }

    @Test
    fun initialAndSeedAreStable() {
        assertEquals("A", RepoPickerLogic.initial(pickerRepos[0]))
        assertEquals("G", RepoPickerLogic.initial(pickerRepos[2]))
        assertEquals(
            "F",
            RepoPickerLogic.initial(pickerRepo("alice", "-foo")),
        )
        assertEquals(
            "alice/alpha-app".hashCode(),
            RepoPickerLogic.seed(pickerRepos[0]),
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepoPickerViewTest {

    private fun collect(root: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) collect(root.getChildAt(i), out)
        }
        return out
    }

    private fun texts(root: View): List<String> =
        collect(root).mapNotNull { (it as? TextView)?.text?.toString() }

    private fun clickByDescription(root: View, description: String) {
        val target = collect(root).firstOrNull {
            it.isClickable && it.contentDescription?.toString() == description
        }
        assertNotNull("找不到可点目标：$description", target)
        assertTrue(target!!.performClick())
    }

    private fun clickRow(root: View, fullName: String) {
        val target = collect(root).firstOrNull {
            it.isClickable &&
                it.contentDescription?.toString()?.startsWith("$fullName，") == true
        }
        assertNotNull("找不到仓库行：$fullName", target)
        assertTrue(target!!.performClick())
    }

    @Test
    fun searchToggleSelectAllClearAndRebuildKeepsState() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        val palette = Palette(ThemeSettingsLogic.DEFAULT, false)
        val state = RepoPickerState()
        val root = activity.repoPickerView(palette, pickerRepos, state)

        // 初始：三行 + 计数表头 + 未选胶囊
        assertTrue(texts(root).contains("已选 0 / 共 3 个仓库"))
        assertEquals(3, texts(root).count { it == "选择" })
        assertTrue(texts(root).contains("安卓签名工具"))

        // 点行切换：已选胶囊与计数同步
        clickRow(root, "alice/alpha-app")
        assertEquals(setOf("alice/alpha-app"), state.selected)
        assertTrue(texts(root).contains("已选 1 / 共 3 个仓库"))
        assertEquals(1, texts(root).count { it == "✓ 已选" })

        // 搜索过滤：只剩 beta-lib，表头带显示数，已选不丢
        val search = collect(root).filterIsInstance<EditText>().single()
        search.setText("beta")
        assertEquals("beta", state.query)
        assertTrue(texts(root).contains("已选 1 个 · 显示 1 / 3 个仓库"))
        assertFalse(texts(root).contains("安卓签名工具"))
        assertEquals(setOf("alice/alpha-app"), state.selected)

        // 全选当前只加可见的 beta-lib（alpha 已选保留）
        clickByDescription(root, "全选当前")
        assertEquals(
            setOf("alice/alpha-app", "alice/beta-lib"),
            state.selected,
        )

        // 无命中空状态
        search.setText("zzz-no-match")
        assertTrue(texts(root).any { it.contains("没有匹配") })

        // 清除搜索恢复全部行；清空已选清全部
        clickByDescription(root, "清除搜索")
        assertEquals("", state.query)
        assertEquals(3, texts(root).count { it == "选择" || it == "✓ 已选" })
        clickByDescription(root, "清空已选")
        assertTrue(state.selected.isEmpty())
        assertTrue(texts(root).contains("已选 0 / 共 3 个仓库"))

        // async 双遍重建：同一 state 重建视图，已选与搜索词恢复
        clickRow(root, "bob/gamma")
        search.setText("gamma")
        val rebuilt = activity.repoPickerView(palette, pickerRepos, state)
        assertTrue(texts(rebuilt).contains("已选 1 个 · 显示 1 / 3 个仓库"))
        assertEquals(1, texts(rebuilt).count { it == "✓ 已选" })
        assertEquals(
            "gamma",
            collect(rebuilt).filterIsInstance<EditText>().single().text.toString(),
        )
    }
}
