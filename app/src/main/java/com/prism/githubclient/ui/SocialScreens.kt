package com.prism.githubclient.ui

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.EventItem
import com.prism.githubclient.api.Gist
import com.prism.githubclient.api.Notification
import com.prism.githubclient.api.OrgInfo
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.Team
import com.prism.githubclient.api.User
import com.prism.githubclient.api.addGistComment
import com.prism.githubclient.api.addTeamMember
import com.prism.githubclient.api.createGist
import com.prism.githubclient.api.deleteGist
import com.prism.githubclient.api.deleteOrganization
import com.prism.githubclient.api.followUser
import com.prism.githubclient.api.followers
import com.prism.githubclient.api.following
import com.prism.githubclient.api.forkGist
import com.prism.githubclient.api.gist
import com.prism.githubclient.api.gistComments
import com.prism.githubclient.api.inviteToOrg
import com.prism.githubclient.api.isFollowing
import com.prism.githubclient.api.isGistStarred
import com.prism.githubclient.api.markAllNotificationsRead
import com.prism.githubclient.api.markNotificationRead
import com.prism.githubclient.api.myGists
import com.prism.githubclient.api.notifications
import com.prism.githubclient.api.orgMembers
import com.prism.githubclient.api.orgMembership
import com.prism.githubclient.api.orgProfile
import com.prism.githubclient.api.orgRepos
import com.prism.githubclient.api.orgTeams
import com.prism.githubclient.api.orgsOfUser
import com.prism.githubclient.api.publicGists
import com.prism.githubclient.api.receivedEvents
import com.prism.githubclient.api.removeTeamMember
import com.prism.githubclient.api.repoEvents
import com.prism.githubclient.api.searchCode
import com.prism.githubclient.api.searchCommits
import com.prism.githubclient.api.searchIssues
import com.prism.githubclient.api.searchUsers
import com.prism.githubclient.api.starGist
import com.prism.githubclient.api.starredGists
import com.prism.githubclient.api.starredRepos
import com.prism.githubclient.api.teamMembers
import com.prism.githubclient.api.unfollowUser
import com.prism.githubclient.api.unstarGist
import com.prism.githubclient.api.updateGist
import com.prism.githubclient.api.updateOrgMembership
import com.prism.githubclient.api.updateProfile
import com.prism.githubclient.api.userEvents
import com.prism.githubclient.api.userOrgs
import com.prism.githubclient.api.userProfile
import com.prism.githubclient.api.userRepos
import com.prism.githubclient.api.blockUser
import com.prism.githubclient.api.deleteGistComment
import com.prism.githubclient.api.gistCommits
import com.prism.githubclient.api.isBlocked
import com.prism.githubclient.api.markNotificationDone
import com.prism.githubclient.api.searchDiscussions
import com.prism.githubclient.api.unblockUser
import com.prism.githubclient.api.updateGistComment

/**
 * 社交 UI（第三批）：通知 / 搜索 / 用户资料 / Gist / 组织 / 动态。
 * 全部为 MainActivity 扩展函数，接入时在调用处 import 本包对应函数即可，
 * 例如 push("通知") { notificationsView() }、push("搜索") { searchHomeView() }。
 * Issue 搜索分段复用 IssuesPrApi 的 searchIssues（该文件已落地）。
 */

// ---------------------------------------------------------------- 通用小件

/** 全站时间规则：一天内相对，超过一天具体日期（core.TimeFmt）。 */
private fun dateShort(s: String?): String = relativeTime(s)

/** 分组卡内的表单行：标签 + 输入控件（供 groupedSection 作行）。 */
private fun MainActivity.fieldRow(label: String, field: View): View =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(4), dp(16), dp(10))
        tag = Palette.PAD_CARD_H
        addView(fieldLabel(p, label))
        addView(field)
    }

/** 分组卡内的信息行：标题 + 副标题（不可点，与 navRow 同缩进）。 */
private fun MainActivity.infoRow(
    title: String, subtitle: String? = null, monoSubtitle: Boolean = false,
): View = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    setPadding(dp(16), dp(10), dp(14), dp(10))
    tag = Palette.PAD_CARD_H
    addView(textView(title, Palette.T_HEADLINE, p.text, maxLines = 2))
    if (!subtitle.isNullOrBlank()) {
        addView(textView(subtitle, Palette.T_CAPTION, p.textFaint, mono = monoSubtitle))
    }
}

private fun MainActivity.userCard(user: User): View = navRow(
    p, R.drawable.ic_person, "@${user.login}",
    user.name?.takeIf { it.isNotBlank() },
) { push("@${user.login}") { userProfileView(user.login) } }

/** 通用用户列表屏（粉丝 / 关注 / 成员共用）。 */
private fun MainActivity.userListView(loader: () -> List<User>): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val users = loader()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (users.isEmpty()) {
            inner.addView(emptyState(p, "暂无"))
        } else {
            inner.addView(groupedSection(
                p, "用户", R.drawable.ic_person, users.map { userCard(it) },
            ))
        }
        inner
    }
    return scroll
}

/** 通用仓库列表屏（用户仓库 / Star 列表 / 组织仓库共用）。 */
private fun MainActivity.repoListScreen(loader: () -> List<Repo>): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val repos = loader()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (repos.isEmpty()) {
            inner.addView(emptyState(p, "暂无仓库"))
        } else {
            inner.addView(groupLabel(p, "仓库", R.drawable.ic_repo))
            repos.forEach { inner.addView(repoCard(it)) }
        }
        inner
    }
    return scroll
}

private fun MainActivity.orgCard(org: OrgInfo): View = navRow(
    p, R.drawable.ic_person, org.login,
    org.description?.takeIf { it.isNotBlank() },
) { push(org.login) { orgDetailView(org.login) } }

// ---------------------------------------------------------------- 通知

private fun reasonLabel(reason: String): String = when (reason) {
    "assign" -> "被指派"
    "author" -> "自己创建"
    "comment" -> "有新评论"
    "ci_activity" -> "CI 活动"
    "invitation" -> "邀请"
    "manual" -> "手动订阅"
    "mention" -> "被提及"
    "review_requested" -> "请求评审"
    "security_alert" -> "安全告警"
    "state_change" -> "状态变更"
    "subscribed" -> "订阅的仓库"
    "team_mention" -> "团队被提及"
    else -> reason
}

private fun notifTypeLabel(type: String): String = when (type) {
    "Issue" -> "Issue"
    "PullRequest" -> "PR"
    "Release" -> "Release"
    "Commit" -> "提交"
    "Discussion" -> "讨论"
    "CheckSuite" -> "CI"
    "RepositoryVulnerabilityAlert" -> "安全告警"
    else -> type
}

/**
 * 通知中心：未读/全部切换，点击单条标已读，顶部可全部已读。
 * 崩溃修复（v0.33.2 后）：head 容器只建一次、常驻 col；每次切换
 * head.removeAllViews() 先把持久 status 从旧内容脱离再重建，
 * 不再新建 head 把仍挂在旧 head 上的 status 塞进新 head
 * （旧实现 col 里旧 head 不移除、status 已有父视图，点「全部」
 * 必抛 IllegalStateException: child already has a parent）。
 */
fun MainActivity.notificationsView(): View {
    val (scroll, col) = scrollColumn(p)
    var all = false
    val status = textView("", 14f, p.textDim)
    // head / holder 均只建一次并常驻 col，切换只重建 head 的子视图
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        val wantAll = all
        holder.removeAllViews()
        async(holder) {
            val items = api.notifications(all = wantAll)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (items.isEmpty()) {
                inner.addView(emptyState(p, if (wantAll) "暂无通知" else "没有未读通知"))
            } else {
                inner.addView(groupLabel(
                    p, if (wantAll) "全部通知" else "未读通知", R.drawable.ic_bell,
                ))
                for (n in items) inner.addView(notificationCard(n) { load() })
            }
            inner
        }
    }

    fun renderHead() {
        // removeAllViews 把 status 等持久子视图一并脱离，之后重挂合法；
        // detachFromParent 再兜底一层，防将来改动漏脱离重演崩溃。
        head.removeAllViews()
        status.detachFromParent()
        head.addView(segmentedControl(p, listOf("未读", "全部"), if (all) 1 else 0) { idx ->
            all = idx == 1
            renderHead()
            load()
        })
        head.addView(groupedSection(p, "批量操作", R.drawable.ic_check, listOf(
            navRow(p, R.drawable.ic_check, "全部标为已读", "把当前全部通知标为已读") {
                runBg(status, "处理中…", {
                    api.markAllNotificationsRead()
                    "已全部标为已读"
                }) { load() }
            },
        )))
        head.addView(status)
    }

    col.addView(pageHeader(p, "通知", "未读与全部通知，点击单条标为已读"))
    col.addView(head)
    col.addView(holder)
    renderHead()
    load()
    return scroll
}

private fun MainActivity.notificationCard(n: Notification, afterRead: () -> Unit): View =
    card(p).apply {
        val titleRow = LinearLayout(this@notificationCard).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        if (n.unread) {
            titleRow.addView(textView("● ", 13f, p.accent, bold = true))
        }
        titleRow.addView(textView(
            n.title, 15f, p.text, bold = n.unread,
        ).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        addView(titleRow)
        addView(spacer(6))
        addView(LinearLayout(this@notificationCard).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(badge(
                p, notifTypeLabel(n.type),
                if (n.unread) p.accentSoft else p.surfaceMuted,
                if (n.unread) p.accent else p.textDim,
            ))
            addView(textView(
                "  " + listOfNotNull(
                    n.repoFullName.takeIf { it.isNotBlank() },
                    reasonLabel(n.reason),
                    dateShort(n.updatedAt).takeIf { it.isNotBlank() },
                ).joinToString("  ·  "),
                13f, p.textDim,
            ))
        })
        if (n.unread) {
            addView(textView("点击标为已读", 12f, p.accent))
            setOnClickListener {
                Thread {
                    try {
                        api.markNotificationRead(n.id)
                        runOnUiThread { afterRead() }
                    } catch (_: Exception) {
                        // 标已读失败不打扰，列表保持原样，用户可重试
                    }
                }.start()
            }
        }
        val status = textView("", 13f, p.textDim)
        addView(spacer(8))
        addView(LinearLayout(this@notificationCard).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(ghostButton("线程订阅 / 静音") {
                push("线程订阅") { threadSubscriptionView(n.id, n.title) }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                ).apply { rightMargin = dp(8); bottomMargin = 0 }
            })
            addView(ghostButton("标为完成") {
                confirm("标为完成", "把这条通知标为完成并移出收件箱？", "标为完成") {
                    runBg(status, "处理中…", {
                        api.markNotificationDone(n.id)
                        "已标为完成"
                    }) { afterRead() }
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f,
                ).apply { bottomMargin = 0 }
            })
        })
        addView(status)
    }

// ---------------------------------------------------------------- 搜索

/**
 * 搜索首页：仓库 / 用户 / 代码 / 提交 / Issue 五分段。
 * Issue 分段复用 IssuesPrApi.searchIssues；Issue 模型不带仓库名，
 * 结果只做文本卡展示、不跳详情（要跳需集成方给 Issue 补 repoFullName）。
 */
fun MainActivity.searchHomeView(): View {
    val (scroll, col) = scrollColumn(p)
    var kind = 0 // 0 仓库 1 用户 2 代码 3 提交 4 Issue 5 讨论
    val kinds = listOf("仓库", "用户", "代码", "提交", "Issue", "讨论")
    val hints = listOf(
        "搜索仓库，如 kotlin android",
        "搜索用户，如 torvalds",
        "搜索代码，如 fun main language:kotlin",
        "搜索提交，如 fix crash",
        "搜索 Issue/PR，如 is:issue label:bug",
        "搜索 Discussions，如 repo:owner/name 关键词",
    )
    val queryInput = input(p, hints[0])
    val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun renderHead() {
        // head 常驻、只重建子视图；queryInput/results 在 head 外，不参与重挂
        head.removeAllViews()
        head.addView(segmentedControl(p, kinds, kind) { idx ->
            kind = idx
            queryInput.hint = hints[idx]
            renderHead()
        })
    }
    renderHead()
    col.addView(pageHeader(p, "搜索", "仓库、用户、代码、提交、Issue 与讨论"))
    col.addView(head)
    val searchForm = heroCard(p)
    searchForm.addView(fieldLabel(p, "关键词"))
    searchForm.addView(queryInput)
    searchForm.addView(spacer(10))
    searchForm.addView(primaryButton("搜索") {
        val q = queryInput.text.toString().trim()
        if (q.isEmpty()) return@primaryButton
        results.removeAllViews()
        val wantKind = kind
        async(results) {
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(groupLabel(p, "${kinds[wantKind]}结果", R.drawable.ic_search))
            when (wantKind) {
                0 -> {
                    val page = api.searchRepos(q)
                    if (page.items.isEmpty()) inner.addView(emptyState(p, "无结果"))
                    page.items.forEach { inner.addView(repoCard(it)) }
                }
                1 -> {
                    val users = api.searchUsers(q)
                    if (users.isEmpty()) {
                        inner.addView(emptyState(p, "无结果"))
                    } else {
                        inner.addView(groupedSection(
                            p, "用户", R.drawable.ic_person,
                            users.map { userCard(it) },
                        ))
                    }
                }
                2 -> {
                    val hits = api.searchCode(q)
                    if (hits.isEmpty()) inner.addView(emptyState(p, "无结果"))
                    for (hit in hits) {
                        inner.addView(card(p).apply {
                            addView(textView(hit.path, 14f, p.text, mono = true))
                            addView(textView(hit.repoFullName, 13f, p.textDim))
                        })
                    }
                }
                3 -> {
                    val hits = api.searchCommits(q)
                    if (hits.isEmpty()) inner.addView(emptyState(p, "无结果"))
                    for (hit in hits) {
                        inner.addView(card(p).apply {
                            addView(textView(hit.message, 15f, p.text))
                            addView(textView(
                                "${hit.repoFullName}  ·  ${hit.sha.take(7)}",
                                13f, p.textDim, mono = true,
                            ))
                        })
                    }
                }
                5 -> {
                    val hits = api.searchDiscussions(q)
                    if (hits.isEmpty()) inner.addView(emptyState(p, "无结果"))
                    for (hit in hits) {
                        inner.addView(card(p).apply {
                            addView(textView(
                                "讨论 #${hit.number}  ${hit.title}",
                                15f, p.text, bold = true,
                            ))
                            addView(textView(
                                listOfNotNull(
                                    hit.repoFullName.takeIf { it.isNotBlank() },
                                    "@${hit.author}",
                                    hit.category,
                                    "评论 ${hit.comments}",
                                    dateShort(hit.createdAt).takeIf { it.isNotBlank() },
                                ).joinToString("  ·  "),
                                13f, p.textDim,
                            ))
                        })
                    }
                }
                else -> {
                    val issues = api.searchIssues(q)
                    if (issues.isEmpty()) inner.addView(emptyState(p, "无结果"))
                    for (issue in issues) {
                        inner.addView(card(p).apply {
                            addView(textView(
                                "${if (issue.isPullRequest) "PR" else "Issue"} #${issue.number}  ${issue.title}",
                                15f, p.text, bold = true,
                            ))
                            addView(textView(
                                "@${issue.author}  ·  ${issue.state}  ·  评论 ${issue.comments}" +
                                    if (issue.labels.isNotEmpty()) {
                                        "  ·  " + issue.labels.joinToString(" ")
                                    } else "",
                                13f, p.textDim,
                            ))
                        })
                    }
                }
            }
            inner
        }
    })
    col.addView(searchForm)
    col.addView(results)
    return scroll
}

// ---------------------------------------------------------------- 用户资料

/** 用户资料页：资料卡 + 关注/取关（自己不显示）+ 仓库/Star/粉丝/关注/组织/动态入口。 */
fun MainActivity.userProfileView(login: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "@$login", "用户资料"))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val profile = api.userProfile(login)
            val me = api.me()
            val isSelf = me.login.equals(login, ignoreCase = true)
            // 关注状态查不到（如权限不足）时不显示按钮，不阻断资料页
            val followingState: Boolean? =
                if (isSelf) null else runCatching { api.isFollowing(login) }.getOrNull()
            val blockedState: Boolean? =
                if (isSelf) null else runCatching { api.isBlocked(login) }.getOrNull()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(textView(
                    profile.name?.takeIf { it.isNotBlank() } ?: "@${profile.login}",
                    22f, p.text, bold = true,
                ))
                addView(textView("@${profile.login}", 15f, p.textDim))
                if (!profile.bio.isNullOrBlank()) {
                    addView(spacer(6))
                    addView(textView(profile.bio, 15f, p.text))
                }
                val meta = listOfNotNull(
                    profile.company?.takeIf { it.isNotBlank() },
                    profile.location?.takeIf { it.isNotBlank() },
                    profile.blog,
                    profile.createdAt?.let { com.prism.githubclient.core.TimeFmt.parseIso(it) }?.let { "加入于 ${com.prism.githubclient.core.TimeFmt.formatDate(it)}" },
                )
                if (meta.isNotEmpty()) {
                    addView(spacer(6))
                    meta.forEach { addView(textView(it, 14f, p.textDim)) }
                }
                addView(spacer(6))
                addView(keyValueRow(p, "公开仓库", "${profile.publicRepos}"))
                addView(keyValueRow(p, "粉丝", "${profile.followers}"))
                addView(keyValueRow(p, "关注", "${profile.following}"))
            })
            inner.addView(pinnedCard(login))
            inner.addView(contributionCard(login))
            val status = textView("", 14f, p.textDim)
            val actionRows = mutableListOf<View>()
            if (followingState != null) {
                actionRows.add(
                    if (followingState) navRow(
                        p, R.drawable.ic_person, "取消关注", "不再关注 @$login",
                    ) {
                        runBg(status, "处理中…", { api.unfollowUser(login); "已取消关注" }) { load() }
                    } else navRow(
                        p, R.drawable.ic_person, "关注", "关注 @$login 的公开动态",
                    ) {
                        runBg(status, "处理中…", { api.followUser(login); "已关注" }) { load() }
                    }
                )
            }
            if (isSelf) {
                actionRows.add(navRow(p, R.drawable.ic_note, "编辑资料", "名字、简介、公司、地点、博客") {
                    push("编辑资料") {
                        editProfileView(
                            profile.name, profile.bio, profile.company,
                            profile.location, profile.blog,
                        )
                    }
                })
                actionRows.add(navRow(p, R.drawable.ic_bell, "我收到的动态", "关注的人与仓库的动态") {
                    push("动态") { receivedEventsView(login) }
                })
            }
            if (actionRows.isNotEmpty()) {
                inner.addView(groupedSection(p, "操作", R.drawable.ic_person, actionRows))
            }
            // status 只挂一次（操作反馈就近显示；封锁操作亦复用同一 status）
            inner.addView(status)
            inner.addView(groupedSection(p, "内容", R.drawable.ic_repo, listOf(
                navRow(p, R.drawable.ic_repo, "仓库", null, "${profile.publicRepos}") {
                    push("仓库") { repoListScreen { api.userRepos(login) } }
                },
                navRow(p, R.drawable.ic_tag, "Star 的仓库") {
                    push("Star 的仓库") { repoListScreen { api.starredRepos(login) } }
                },
                navRow(p, R.drawable.ic_person, "粉丝", null, "${profile.followers}") {
                    push("粉丝") { userListView { api.followers(login) } }
                },
                navRow(p, R.drawable.ic_person, "关注中", null, "${profile.following}") {
                    push("关注中") { userListView { api.following(login) } }
                },
                navRow(p, R.drawable.ic_person, "组织") {
                    push("组织") {
                        val (s2, c2) = scrollColumn(p)
                        val h2 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                        c2.addView(pageHeader(p, "组织", "@$login 加入的组织"))
                        c2.addView(h2)
                        async(h2) {
                            val orgs = if (isSelf) api.userOrgs() else api.orgsOfUser(login)
                            val inner2 = LinearLayout(this).apply {
                                orientation = LinearLayout.VERTICAL
                            }
                            if (orgs.isEmpty()) {
                                inner2.addView(emptyState(p, "暂无组织"))
                            } else {
                                inner2.addView(groupedSection(
                                    p, "组织", R.drawable.ic_person,
                                    orgs.map { orgCard(it) },
                                ))
                            }
                            inner2
                        }
                        s2
                    }
                },
                navRow(p, R.drawable.ic_radar, "动态") {
                    push("动态") { userEventsView(login) }
                },
                navRow(p, R.drawable.ic_note, "社交账号链接") {
                    push("社交账号链接") { socialAccountsView(login, isSelf = isSelf) }
                },
                navRow(p, R.drawable.ic_check, "赞助与成就") {
                    push("赞助与成就") { sponsorView(login) }
                },
            )))
            if (blockedState != null) {
                inner.addView(groupedSection(p, "危险操作", null, listOf(
                    if (blockedState) navRow(
                        p, R.drawable.ic_person, "解除封锁",
                        "对方将可与你互动", danger = true,
                    ) {
                        confirm("解除封锁", "解除对 @$login 的封锁？对方将可与你互动。", "解封") {
                            runBg(status, "处理中…", {
                                api.unblockUser(login)
                                "已解除封锁"
                            }) { load() }
                        }
                    } else navRow(
                        p, R.drawable.ic_person, "封锁此用户",
                        "对方不能关注你、不能在你的仓库互动", danger = true,
                    ) {
                        confirm(
                            "封锁用户",
                            "封锁 @$login？对方将不能关注你、不能在你的仓库互动，" +
                                "且不会收到通知。",
                            "封锁",
                        ) {
                            runBg(status, "处理中…", {
                                api.blockUser(login)
                                "已封锁 @$login"
                            }) { load() }
                        }
                    },
                )))
            }
            inner
        }
    }
    load()
    return scroll
}

/** 编辑自己的资料（PATCH /user；清空字段本批不支持，留空即不修改该字段的说明见 API 注释）。 */
private fun MainActivity.editProfileView(
    name: String?, bio: String?, company: String?, location: String?, blog: String?,
): View {
    val (scroll, col) = scrollColumn(p)
    val nameInput = input(p, "名字", name ?: "")
    val bioInput = input(p, "简介", bio ?: "", minLines = 3)
    val companyInput = input(p, "公司", company ?: "")
    val locationInput = input(p, "地点", location ?: "")
    val blogInput = input(p, "博客 / 网站", blog ?: "")
    val status = textView("", 14f, p.textDim)
    col.addView(pageHeader(p, "编辑资料", "留空的字段不修改"))
    col.addView(groupedSection(p, "资料", R.drawable.ic_person, listOf(
        fieldRow("名字", nameInput),
        fieldRow("简介", bioInput),
        fieldRow("公司", companyInput),
        fieldRow("地点", locationInput),
        fieldRow("博客 / 网站", blogInput),
    )))
    col.addView(primaryButton("保存") {
        runBg(status, "保存中…", {
            api.updateProfile(
                nameInput.text.toString().trim().ifBlank { null },
                bioInput.text.toString().trim().ifBlank { null },
                companyInput.text.toString().trim().ifBlank { null },
                locationInput.text.toString().trim().ifBlank { null },
                blogInput.text.toString().trim().ifBlank { null },
            )
            "已保存，返回上一页刷新可见"
        })
    })
    col.addView(status)
    return scroll
}

// ---------------------------------------------------------------- Gist

private fun MainActivity.gistCard(g: Gist): View = card(p).apply {
    addView(textView(
        g.description?.takeIf { it.isNotBlank() } ?: g.files.firstOrNull() ?: g.id,
        16f, p.text, bold = true,
    ))
    addView(spacer(6))
    addView(LinearLayout(this@gistCard).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(badge(
            p, if (g.public) "公开" else "私密",
            if (g.public) p.surfaceMuted else p.amberSoft,
            if (g.public) p.textDim else p.amber,
        ))
        addView(textView(
            "  " + listOfNotNull(
                "${g.files.size} 个文件",
                g.owner.takeIf { it.isNotBlank() }?.let { "@$it" },
                "评论 ${g.comments}",
                dateShort(g.updatedAt).takeIf { it.isNotBlank() },
            ).joinToString("  ·  "),
            13f, p.textDim,
        ))
    })
    if (g.files.isNotEmpty()) {
        addView(textView(g.files.joinToString("  "), 13f, p.textDim, mono = true))
    }
    setOnClickListener { push("Gist") { gistDetailView(g.id) } }
}

/** Gist 首页：我的 / 已 Star / 公开分段 + 新建入口。 */
fun MainActivity.gistsHomeView(): View {
    val (scroll, col) = scrollColumn(p)
    var tab = 0 // 0 我的 1 已 Star 2 公开
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        val wantTab = tab
        holder.removeAllViews()
        async(holder) {
            val gists = when (wantTab) {
                0 -> api.myGists()
                1 -> api.starredGists()
                else -> api.publicGists()
            }
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (gists.isEmpty()) {
                inner.addView(emptyState(p, "暂无 Gist"))
            } else {
                inner.addView(groupLabel(p, "Gist", R.drawable.ic_note))
                gists.forEach { inner.addView(gistCard(it)) }
            }
            inner
        }
    }
    fun renderHead() {
        // head 常驻、只重建子视图，holder 不参与重挂
        head.removeAllViews()
        head.addView(segmentedControl(p, listOf("我的", "已 Star", "公开"), tab) { idx ->
            tab = idx
            renderHead()
            load()
        })
        head.addView(groupedSection(p, "操作", R.drawable.ic_note, listOf(
            navRow(p, R.drawable.ic_note, "新建 Gist", "创建公开或私密 Gist") {
                push("新建 Gist") { gistEditView(null) }
            },
        )))
    }
    renderHead()
    col.addView(pageHeader(p, "Gist", "我的、已 Star 与公开 Gist"))
    col.addView(head)
    col.addView(holder)
    load()
    return scroll
}

/** Gist 详情：文件内容（mono）+ Star/Fork + 自己的可编辑/删除 + 评论。 */
fun MainActivity.gistDetailView(id: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "Gist", "文件、评论与操作"))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val (gist, contents) = api.gist(id)
            val me = api.me()
            val isOwner = me.login.equals(gist.owner, ignoreCase = true)
            val starred: Boolean? = runCatching { api.isGistStarred(id) }.getOrNull()
            val comments = api.gistComments(id)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(textView(
                    gist.description?.takeIf { it.isNotBlank() } ?: "（无描述）",
                    17f, p.text, bold = true,
                ))
                addView(spacer(6))
                addView(LinearLayout(this@gistDetailView).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    addView(badge(
                        p, if (gist.public) "公开" else "私密",
                        if (gist.public) p.surfaceMuted else p.amberSoft,
                        if (gist.public) p.textDim else p.amber,
                    ))
                    addView(textView(
                        "  " + listOfNotNull(
                            gist.owner.takeIf { it.isNotBlank() }?.let { "@$it" },
                            dateShort(gist.updatedAt).takeIf { it.isNotBlank() },
                        ).joinToString("  ·  "),
                        13f, p.textDim,
                    ))
                })
            })
            val status = textView("", 14f, p.textDim)
            val actionRows = mutableListOf<View>()
            if (starred != null) {
                actionRows.add(
                    if (starred) navRow(p, R.drawable.ic_tag, "取消 Star") {
                        runBg(status, "处理中…", { api.unstarGist(id); "已取消 Star" }) { load() }
                    } else navRow(p, R.drawable.ic_tag, "Star") {
                        runBg(status, "处理中…", { api.starGist(id); "已 Star" }) { load() }
                    }
                )
            }
            actionRows.add(navRow(p, R.drawable.ic_repo, "Fork", "复制到自己的账号") {
                runBg(status, "Fork 中…", {
                    val forked = api.forkGist(id)
                    "已 Fork，新 Gist ${forked.id}"
                }) { load() }
            })
            actionRows.add(navRow(p, R.drawable.ic_note, "提交历史") {
                push("Gist 提交历史") { gistCommitsView(id) }
            })
            if (isOwner) {
                actionRows.add(navRow(p, R.drawable.ic_note, "编辑") {
                    push("编辑 Gist") { gistEditView(id) }
                })
                actionRows.add(navRow(
                    p, R.drawable.ic_note, "删除此 Gist", "删除后不可恢复", danger = true,
                ) {
                    confirm("删除 Gist", "删除后不可恢复，确定删除？", "删除") {
                        runBg(status, "删除中…", { api.deleteGist(id); "已删除" }) {
                            onBackPressed()
                        }
                    }
                })
            }
            inner.addView(groupedSection(p, "操作", R.drawable.ic_note, actionRows))
            inner.addView(status)
            inner.addView(groupLabel(p, "文件", R.drawable.ic_file))
            for ((name, content) in contents) {
                inner.addView(sectionTitle(p, name))
                inner.addView(card(p).apply {
                    addView(textView(content, 13f, p.text, mono = true))
                })
            }
            inner.addView(groupLabel(p, "评论 ${comments.size}", R.drawable.ic_note))
            if (comments.isEmpty()) inner.addView(emptyState(p, "暂无评论"))
            for (c in comments) {
                inner.addView(card(p).apply {
                    addView(textView(
                        "@${c.author} · ${dateShort(c.createdAt)}",
                        14f, p.text, bold = true,
                    ))
                    if (!c.body.isNullOrBlank()) addView(markdownView(c.body))
                    if (c.author.equals(me.login, ignoreCase = true)) {
                        addView(spacer(6))
                        addView(ghostButton("编辑评论") {
                            push("编辑 Gist 评论") {
                                editTextView("评论内容", c.body ?: "", "写评论…") { body ->
                                    api.updateGistComment(id, c.id, body)
                                    "已保存"
                                }
                            }
                        })
                        addView(dangerButton(p, "删除评论") {
                            confirm("删除评论", "删除后不可恢复，确定删除这条评论？", "删除") {
                                runBg(status, "删除中…", {
                                    api.deleteGistComment(id, c.id)
                                    "已删除评论"
                                }) { load() }
                            }
                        })
                    }
                })
            }
            val commentInput = input(p, "写评论…", minLines = 2)
            inner.addView(heroCard(p).apply {
                addView(fieldLabel(p, "写评论"))
                addView(commentInput)
                addView(spacer(10))
                addView(primaryButton("发表评论") {
                    val body = commentInput.text.toString().trim()
                    if (body.isEmpty()) return@primaryButton
                    commentInput.setText("")
                    runBg(status, "发表中…", { api.addGistComment(id, body); "已发表" }) { load() }
                })
            })
            inner
        }
    }
    load()
    return scroll
}

/**
 * 新建 / 编辑 Gist。existingId 为 null 是新建（含公开开关）；
 * 编辑时 GitHub 不允许改可见性，故不显示开关；删掉的文件块保存时以 null 值删除。
 */
fun MainActivity.gistEditView(existingId: String?): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(
        p, if (existingId == null) "新建 Gist" else "编辑 Gist",
        "描述、可见性与文件内容",
    ))
    col.addView(holder)

    fun buildForm(
        initialDesc: String,
        initialPublic: Boolean,
        initialFiles: List<Pair<String, String>>,
        originalNames: Set<String>,
    ): View {
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val descInput = input(p, "描述（可空）", initialDesc)
        var publicSwitch: android.widget.Switch? = null
        val basicRows = mutableListOf<View>(fieldRow("描述", descInput))
        if (existingId == null) {
            val (row, sw) = switchRow(p, "公开", "关则为私密 Gist（仅知道链接的人可见）", initialPublic)
            publicSwitch = sw
            basicRows.add(row)
        } else {
            basicRows.add(infoRow("可见性", "编辑时不能更改公开/私密"))
        }
        form.addView(groupedSection(p, "基本信息", R.drawable.ic_note, basicRows))
        form.addView(groupLabel(p, "文件", R.drawable.ic_file))
        val filesCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val blocks = mutableListOf<Pair<EditText, EditText>>()
        fun addBlock(name: String, content: String) {
            val block = heroCard(p)
            val nameInput = input(p, "文件名，如 note.md", name, mono = true)
            val contentInput = input(p, "文件内容", content, mono = true, minLines = 6)
            block.addView(fieldLabel(p, "文件名"))
            block.addView(nameInput)
            block.addView(spacer(6))
            block.addView(contentInput)
            block.addView(spacer(6))
            block.addView(ghostButton("删除此文件块") {
                if (blocks.size <= 1) {
                    toast("至少保留一个文件")
                } else {
                    blocks.remove(nameInput to contentInput)
                    filesCol.removeView(block)
                }
            })
            blocks.add(nameInput to contentInput)
            filesCol.addView(block)
        }
        if (initialFiles.isEmpty()) addBlock("", "") else initialFiles.forEach { addBlock(it.first, it.second) }
        form.addView(filesCol)
        form.addView(ghostButton("添加文件") { addBlock("", "") })
        val status = textView("", 14f, p.textDim)
        form.addView(primaryButton(if (existingId == null) "创建 Gist" else "保存修改") {
            val files = LinkedHashMap<String, String>()
            for ((nameInput, contentInput) in blocks) {
                val name = nameInput.text.toString().trim()
                val content = contentInput.text.toString()
                if (name.isEmpty()) { status.text = "文件名不能为空"; return@primaryButton }
                if (content.isEmpty()) { status.text = "文件 $name 内容不能为空"; return@primaryButton }
                if (files.containsKey(name)) { status.text = "文件名重复：$name"; return@primaryButton }
                files[name] = content
            }
            val desc = descInput.text.toString().trim()
            if (existingId == null) {
                val pub = publicSwitch?.isChecked ?: true
                var createdId: String? = null
                runBg(status, "创建中…", {
                    val created = api.createGist(desc.ifBlank { null }, pub, files)
                    createdId = created.id
                    "已创建"
                }) {
                    createdId?.let { push("Gist") { gistDetailView(it) } }
                }
            } else {
                runBg(status, "保存中…", {
                    val payload = LinkedHashMap<String, String?>()
                    payload.putAll(files)
                    // 原有但表单里已删掉的文件，以 null 值通知服务端删除
                    for (old in originalNames) if (!files.containsKey(old)) payload[old] = null
                    api.updateGist(existingId, desc, payload)
                    "已保存，返回上一页刷新可见"
                })
            }
        })
        form.addView(status)
        return form
    }

    if (existingId == null) {
        holder.addView(buildForm("", true, emptyList(), emptySet()))
    } else {
        async(holder) {
            val (gist, contents) = api.gist(existingId)
            buildForm(
                gist.description ?: "",
                gist.public,
                contents.entries.map { it.key to it.value },
                contents.keys.toSet(),
            )
        }
    }
    return scroll
}

// ---------------------------------------------------------------- 组织

/** 我的组织列表。 */
fun MainActivity.orgsView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "我的组织", "加入的组织与管理入口"))
    col.addView(holder)
    async(holder) {
        val orgs = api.userOrgs()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (orgs.isEmpty()) {
            inner.addView(emptyState(p, "暂无组织"))
        } else {
            inner.addView(groupedSection(
                p, "组织", R.drawable.ic_person, orgs.map { orgCard(it) },
            ))
        }
        inner
    }
    return scroll
}

/** 组织详情：资料 + 待接受邀请 + 仓库/成员/团队入口 + 邀请成员表单。 */
fun MainActivity.orgDetailView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, org, "组织资料与管理"))
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val profile = api.orgProfile(org)
            val membership = runCatching { api.orgMembership(org) }.getOrNull()
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            inner.addView(heroCard(p).apply {
                addView(textView(
                    profile.str("name")?.takeIf { it.isNotBlank() } ?: org,
                    22f, p.text, bold = true,
                ))
                addView(textView("@$org", 15f, p.textDim))
                profile.str("description")?.takeIf { it.isNotBlank() }?.let {
                    addView(spacer(6))
                    addView(textView(it, 15f, p.text))
                }
                val meta = listOfNotNull(
                    profile.str("location")?.takeIf { it.isNotBlank() }?.let { "地点" to it },
                    profile.str("blog")?.takeIf { it.isNotBlank() }?.let { "网站" to it },
                    profile.long("public_repos")?.let { "公开仓库" to "$it" },
                    membership?.str("role")?.let { "我的角色" to it },
                    membership?.str("state")?.let { "成员状态" to it },
                )
                if (meta.isNotEmpty()) {
                    addView(spacer(6))
                    meta.forEach { (label, value) -> addView(keyValueRow(p, label, value)) }
                }
            })
            val status = textView("", 14f, p.textDim)
            if (membership?.str("state") == "pending") {
                inner.addView(primaryButton("接受组织邀请") {
                    runBg(status, "处理中…", {
                        api.updateOrgMembership(org, "active")
                        "已加入组织"
                    }) { load() }
                })
            }
            inner.addView(groupedSection(p, "组织管理", R.drawable.ic_person, listOf(
                navRow(p, R.drawable.ic_repo, "仓库") {
                    push("仓库") { repoListScreen { api.orgRepos(org) } }
                },
                navRow(p, R.drawable.ic_repo, "在组织建仓") {
                    push("在组织建仓") { orgCreateRepoView(org) }
                },
                navRow(p, R.drawable.ic_person, "成员管理") {
                    push("成员管理") { orgMembersManageView(org) }
                },
                navRow(p, R.drawable.ic_person, "公开成员") {
                    push("公开成员") { orgPublicMembersView(org) }
                },
                navRow(p, R.drawable.ic_person, "团队管理") {
                    push("团队管理") { orgTeamsManageView(org) }
                },
                navRow(p, R.drawable.ic_note, "组织设置") {
                    push("组织设置") { orgSettingsView(org) }
                },
                navRow(p, R.drawable.ic_bell, "组织邀请（待接受）") {
                    push("组织邀请") { orgInvitationsView(org) }
                },
            )))
            inner.addView(groupedSection(p, "安全与用量", R.drawable.ic_key, listOf(
                navRow(p, R.drawable.ic_key, "组织 Secrets / Variables") {
                    push("组织 Secrets / Variables") { orgSecretsView(org) }
                },
                navRow(p, R.drawable.ic_play, "组织 Actions（权限/缓存/Runner/用量）") {
                    push("组织 Actions") { orgActionsHubView(org) }
                },
                navRow(p, R.drawable.ic_person, "封锁名单") {
                    push("封锁名单") { orgBlocksView(org) }
                },
                navRow(p, R.drawable.ic_note, "审计日志（只读）") {
                    push("审计日志") { orgAuditLogView(org) }
                },
                navRow(p, R.drawable.ic_check, "互动限制") {
                    push("互动限制") { orgInteractionLimitView(org) }
                },
                navRow(p, R.drawable.ic_code, "组织 Codespaces") {
                    push("组织 Codespaces") { orgCodespacesView(org) }
                },
                navRow(p, R.drawable.ic_key, "组织 Codespaces Secrets") {
                    push("组织 Codespaces Secrets") { orgCodespaceSecretsView(org) }
                },
                navRow(p, R.drawable.ic_key, "组织 Dependabot Secrets") {
                    push("组织 Dependabot Secrets") { orgDependabotSecretsView(org) }
                },
                navRow(p, R.drawable.ic_book, "经典 Projects（已下线）") {
                    push("经典 Projects") { orgClassicProjectsView(org) }
                },
            )))
            inner.addView(groupedSection(p, "危险操作", null, listOf(
                navRow(
                    p, R.drawable.ic_person, "删除组织",
                    "全部仓库与团队消失，不可恢复", danger = true,
                ) {
                    confirmTyped(
                        "删除组织",
                        "删除组织 @$org 后全部仓库与团队消失，不可恢复。需要组织管理员权限。",
                        org, "删除组织",
                    ) {
                        runBg(status, "删除中…", {
                            api.deleteOrganization(org); "已删除组织 @$org"
                        }) { onBackPressed() }
                    }
                },
            )))
            // 邀请成员表单：roleHead 常驻 inner、只重建子视图（同类安全模式）
            val emailInput = input(p, "被邀请人邮箱", email = true)
            var roleIdx = 1 // 0 admin 1 direct_member 2 billing_manager
            val roles = listOf("admin", "direct_member", "billing_manager")
            val roleLabels = listOf("管理员", "成员", "账单管理")
            val roleHead = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            fun renderRoles() {
                roleHead.removeAllViews()
                roleHead.addView(segmentedControl(p, roleLabels, roleIdx) { idx ->
                    roleIdx = idx
                    renderRoles()
                })
            }
            renderRoles()
            inner.addView(groupedSection(p, "邀请成员", R.drawable.ic_person, listOf(
                infoRow("按邮箱邀请", "需要组织管理员权限；角色选一。"),
                fieldRow("邮箱", emailInput),
                fieldRow("角色", roleHead),
            )))
            inner.addView(primaryButton("发送邀请") {
                val email = emailInput.text.toString().trim()
                if (email.isEmpty()) { status.text = "请填写邮箱"; return@primaryButton }
                runBg(status, "发送中…", {
                    api.inviteToOrg(org, email, null, roles[roleIdx])
                    "邀请已发送到 $email"
                })
            })
            inner.addView(status)
            inner
        }
    }
    load()
    return scroll
}

/** 组织团队列表，点击进团队成员。 */
private fun MainActivity.orgTeamsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "团队", "@$org 的团队"))
    col.addView(holder)
    async(holder) {
        val teams = api.orgTeams(org)
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (teams.isEmpty()) {
            inner.addView(emptyState(p, "暂无团队"))
        } else {
            inner.addView(groupedSection(p, "团队", R.drawable.ic_person, teams.map { team ->
                navRow(
                    p, R.drawable.ic_person, team.name,
                    listOfNotNull(
                        team.slug.takeIf { it.isNotBlank() },
                        team.privacy,
                        team.description?.takeIf { it.isNotBlank() },
                    ).joinToString("  ·  ").takeIf { it.isNotBlank() },
                ) { push(team.name) { teamMembersView(org, team) } }
            }))
        }
        inner
    }
    return scroll
}

/** 团队成员：列表（可移除）+ 按用户名添加。需要团队维护者/组织管理员权限。 */
private fun MainActivity.teamMembersView(org: String, team: Team): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val addInput = input(p, "GitHub 用户名")
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, team.name, "@$org · 团队成员"))

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val members = api.teamMembers(org, team.slug)
            val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            if (members.isEmpty()) {
                inner.addView(emptyState(p, "暂无成员"))
            } else {
                val rows = mutableListOf<View>()
                for (member in members) {
                    rows.add(navRow(
                        p, R.drawable.ic_person, "@${member.login}",
                        member.name?.takeIf { it.isNotBlank() },
                    ) { push("@${member.login}") { userProfileView(member.login) } })
                    rows.add(navRow(
                        p, R.drawable.ic_person, "移出团队 @${member.login}",
                        danger = true,
                    ) {
                        confirm("移出团队", "确定把 @${member.login} 移出 ${team.name}？", "移出") {
                            runBg(status, "处理中…", {
                                api.removeTeamMember(org, team.slug, member.login)
                                "已移出 @${member.login}"
                            }) { load() }
                        }
                    })
                }
                inner.addView(groupedSection(
                    p, "成员 ${members.size}", R.drawable.ic_person, rows,
                ))
            }
            inner
        }
    }

    col.addView(groupedSection(p, "添加成员", R.drawable.ic_person, listOf(
        fieldRow("GitHub 用户名", addInput),
    )))
    col.addView(primaryButton("添加") {
        val username = addInput.text.toString().trim().removePrefix("@")
        if (username.isEmpty()) { status.text = "请填写用户名"; return@primaryButton }
        addInput.setText("")
        runBg(status, "添加中…", {
            api.addTeamMember(org, team.slug, username)
            "已添加 @$username"
        }) { load() }
    })
    col.addView(status)
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 动态

/**
 * 动态列表屏（通用）：loader 在后台线程执行，返回事件列表。
 * 三个现成入口：receivedEventsView（我收到的）/ userEventsView（某人自己的）/
 * repoEventsView（某仓库的）。接入示例：push("动态") { receivedEventsView(meLogin) }。
 */
fun MainActivity.eventsView(loader: () -> List<EventItem>): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val events = loader()
        val inner = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (events.isEmpty()) {
            inner.addView(emptyState(p, "暂无动态"))
        } else {
            inner.addView(groupLabel(p, "动态", R.drawable.ic_radar))
        }
        for (e in events) {
            inner.addView(card(p).apply {
                addView(textView("@${e.actor}  ${e.summary}", 15f, p.text))
                addView(textView(
                    listOfNotNull(
                        e.repoFullName.takeIf { it.isNotBlank() },
                        dateShort(e.createdAt).takeIf { it.isNotBlank() },
                    ).joinToString("  ·  "),
                    13f, p.textDim,
                ))
            })
        }
        inner
    }
    return scroll
}

/** 某用户收到的动态（关注的人与仓库）。 */
fun MainActivity.receivedEventsView(user: String): View = eventsView { api.receivedEvents(user) }

/** 某用户自己的公开动态。 */
fun MainActivity.userEventsView(user: String): View = eventsView { api.userEvents(user) }

/** 某仓库的动态。 */
fun MainActivity.repoEventsView(owner: String, name: String): View =
    eventsView { api.repoEvents(owner, name) }

/** Gist 提交历史（v0.19.0）。 */
fun MainActivity.gistCommitsView(id: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(pageHeader(p, "提交历史", "Gist 的历次版本"))
    col.addView(holder)
    async(holder) {
        val commits = api.gistCommits(id)
        val inner = LinearLayout(this@gistCommitsView).apply {
            orientation = LinearLayout.VERTICAL
        }
        if (commits.isEmpty()) {
            inner.addView(emptyState(p, "暂无提交历史"))
        } else {
            inner.addView(groupLabel(p, "版本", R.drawable.ic_note))
        }
        for (c in commits) {
            inner.addView(card(p).apply {
                addView(textView(c.version.take(12), 14f, p.text, bold = true, mono = true))
                addView(textView(
                    listOfNotNull(
                        c.author.takeIf { it.isNotBlank() }?.let { "@$it" },
                        "+${c.additions} −${c.deletions}",
                        dateShort(c.committedAt).takeIf { it.isNotBlank() },
                    ).joinToString("  ·  "),
                    13f, p.textDim,
                ))
            })
        }
        inner
    }
    return scroll
}
