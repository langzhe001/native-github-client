package com.prism.githubclient

import android.view.View
import android.view.ViewGroup
import com.prism.githubclient.api.GithubApi
import com.prism.githubclient.api.Repo
import com.prism.githubclient.core.ThemeSettingsLogic
import com.prism.githubclient.net.GithubHttp
import com.prism.githubclient.net.HttpResponse
import com.prism.githubclient.ui.Palette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * 仓库详情分类收纳（UI4 Slice C）路由可达性回归。
 *
 * 收纳前：代码5/协作5/运维8/设置2 共 20 项平铺（管理员视角）。
 * 收纳后：一级菜单 代码/协作/运维/设置 四入口（+ 快捷行四项别名），
 * 点入口 push 到 repoCategoryView 二级页，二级行即原 20 项。
 * 本测试锁死 L1→L2 清单与收纳前逐项相同（顺序、项数、无重复、
 * 无死入口），且权限门控不变：只读仓 4/5/3=12 项、无设置类，
 * 可写非管理员 5/5/4=14 项。
 *
 * 泵法同 NotificationsCrashTest：只 buildActivity().get() 不
 * create()，p/api 反射注入假网络（全回空数据，绝不联网）。
 * 未 create 的 Activity 无 window，push 的 renderTop 不可达，
 * 故不真点行，而是直接调用 push 的 builder（repoCategoryView）
 * 并断言每行可点——builder 即点击后构建的同一页面。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepoDetailCategoryTest {

    private class FakeHttp : GithubHttp(tokenProvider = { null }) {
        override fun request(
            method: String,
            url: String,
            body: ByteArray?,
            contentType: String?,
            accept: String,
            extraHeaders: Map<String, String>,
            downloadContext: Boolean,
            maxBodyBytes: Int,
        ): HttpResponse =
            HttpResponse(200, emptyMap(), "[]".toByteArray(Charsets.UTF_8), url)
    }

    private fun newActivity(login: String = "me"): MainActivity {
        val activity = Robolectric.buildActivity(MainActivity::class.java).get()
        setField(activity, "p", Palette(ThemeSettingsLogic.DEFAULT, false))
        setField(activity, "api", GithubApi(FakeHttp()))
        activity.currentLogin = login
        return activity
    }

    private fun setField(target: Any, name: String, value: Any) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    private fun repo(
        owner: String = "me",
        permAdmin: Boolean? = null,
        permPush: Boolean? = null,
    ): Repo = Repo(
        id = 1L,
        fullName = "$owner/demo",
        owner = owner,
        name = "demo",
        description = "demo repo",
        private = false,
        fork = false,
        language = "Kotlin",
        stars = 1L,
        forks = 2L,
        defaultBranch = "main",
        updatedAt = null,
        htmlUrl = null,
        topics = emptyList(),
        permAdmin = permAdmin,
        permPush = permPush,
    )

    /** 页面内全部可点入口标题（contentDescription 首段），按出现顺序。 */
    private fun clickableTitles(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(view: View) {
            val desc = view.contentDescription?.toString()
            if (view.isClickable && !desc.isNullOrBlank()) {
                out.add(desc.substringBefore("，"))
            }
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    private fun clickableDescs(root: View): List<String> {
        val out = mutableListOf<String>()
        fun walk(view: View) {
            val desc = view.contentDescription?.toString()
            if (view.isClickable && !desc.isNullOrBlank()) out.add(desc)
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) walk(view.getChildAt(i))
            }
        }
        walk(root)
        return out
    }

    companion object {
        /** 收纳前平铺清单（管理员视角，顺序即旧分区行序）。 */
        val BEFORE_ADMIN: List<Pair<String, List<String>>> = listOf(
            "代码" to listOf("文件", "上传文件", "分支", "提交历史", "比较"),
            "协作" to listOf(
                "Issue / PR", "Discussions", "Projects", "贡献者 / Star / Fork", "动态",
            ),
            "运维" to listOf(
                "Actions", "Releases", "Secrets / Variables", "洞察 / 下载源码",
                "安全", "仓库长尾", "Codespaces", "Dependabot Secrets",
            ),
            "设置" to listOf("仓库设置", "高级设置"),
        )
        val SHORTCUTS = listOf("文件", "Issue / PR", "Actions", "Releases")
    }

    @Test
    fun adminCategoriesMatchBeforeInventoryExactly() {
        val activity = newActivity()
        val categories = activity.repoDetailCategories(repo())
        assertEquals(
            "一级应为代码/协作/运维/设置四入口",
            BEFORE_ADMIN.map { it.first },
            categories.map { it.title },
        )
        assertEquals(
            "L1→L2 项数应为 5/5/8/2（收纳前 code5/collab5/ops8/settings2）",
            listOf(5, 5, 8, 2),
            categories.map { it.items.size },
        )
        assertEquals(
            "二级清单应与收纳前 20 项逐项相同（含顺序）",
            BEFORE_ADMIN.map { it.second },
            categories.map { it.items },
        )
        assertEquals(20, categories.sumOf { it.items.size })
        assertEquals(
            "二级项不得重复（无一物两挂）",
            20,
            categories.flatMap { it.items }.toSet().size,
        )
    }

    @Test
    fun everyL2PageRowsMatchCategoryItemsAndAreClickable() {
        val activity = newActivity()
        val r = repo()
        val reached = mutableListOf<String>()
        for (cat in activity.repoDetailCategories(r)) {
            // push(cat.title) { repoCategoryView(repo, cat.key) } 的 builder 本体
            val page = activity.repoCategoryView(r, cat.key)
            assertEquals(
                "二级页「${cat.title}」行清单应与一级声明一致",
                cat.items,
                clickableTitles(page),
            )
            reached += clickableTitles(page)
            // 重建同一二级页不崩（行视图每次新建，不复用已挂载视图）
            val rebuilt = activity.repoCategoryView(r, cat.key)
            assertEquals(cat.items, clickableTitles(rebuilt))
        }
        assertEquals(
            "L1→L2 全部可达项应等于收纳前 20 项",
            BEFORE_ADMIN.flatMap { it.second },
            reached,
        )
    }

    @Test
    fun detailPageShowsOnlyShortcutsPlusFourLevel1Entries() {
        val activity = newActivity()
        val page = activity.repoDetailView(repo())
        assertEquals(
            "详情页可点入口应只有快捷行四项 + 一级四类（不再平铺 20 行）",
            SHORTCUTS + BEFORE_ADMIN.map { it.first },
            clickableTitles(page),
        )
        val descs = clickableDescs(page)
        for ((title, items) in BEFORE_ADMIN) {
            assertTrue(
                "一级入口「$title」应带项数尾标 ${items.size} 项",
                descs.any { it.startsWith("$title，") && it.endsWith("${items.size} 项") },
            )
        }
        // 快捷行是二级项的别名，不新增路由：四项都在二级清单内
        val allItems = BEFORE_ADMIN.flatMap { it.second }.toSet()
        assertTrue(SHORTCUTS.all { it in allItems })
    }

    @Test
    fun readOnlyRepoKeepsGatingAndHasNoSettingsEntry() {
        val activity = newActivity()
        val r = repo(owner = "other", permAdmin = false, permPush = false)
        val categories = activity.repoDetailCategories(r)
        assertEquals(listOf("代码", "协作", "运维"), categories.map { it.title })
        assertEquals(listOf(4, 5, 3), categories.map { it.items.size })
        assertEquals(
            listOf("文件", "分支", "提交历史", "比较"),
            categories[0].items,
        )
        assertEquals(
            listOf("Actions", "Releases", "洞察 / 下载源码"),
            categories[2].items,
        )
        assertEquals(12, categories.sumOf { it.items.size })
        // 设置二级页非管理员直达亦无行（门控与旧版相同，不留死路由内容）
        assertEquals(
            emptyList<String>(),
            clickableTitles(activity.repoCategoryView(r, "settings")),
        )
        // 详情页一级入口同步收为三类
        assertEquals(
            SHORTCUTS + listOf("代码", "协作", "运维"),
            clickableTitles(activity.repoDetailView(r)),
        )
    }

    @Test
    fun writeNonAdminKeepsUploadAndCodespacesOnly() {
        val activity = newActivity()
        val r = repo(owner = "other", permAdmin = false, permPush = true)
        val categories = activity.repoDetailCategories(r)
        assertEquals(listOf("代码", "协作", "运维"), categories.map { it.title })
        assertEquals(listOf(5, 5, 4), categories.map { it.items.size })
        assertEquals(
            listOf("Actions", "Releases", "洞察 / 下载源码", "Codespaces"),
            categories[2].items,
        )
        assertEquals(14, categories.sumOf { it.items.size })
        for (cat in categories) {
            assertEquals(
                cat.items,
                clickableTitles(activity.repoCategoryView(r, cat.key)),
            )
        }
    }
}
