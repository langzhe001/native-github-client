package com.prism.githubclient.ui

import android.view.View
import android.widget.LinearLayout
import com.prism.githubclient.MainActivity
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.UserListInfo
import com.prism.githubclient.api.createUserList
import com.prism.githubclient.api.deleteMySubscription
import com.prism.githubclient.api.deleteThreadSubscription
import com.prism.githubclient.api.deleteUserList
import com.prism.githubclient.api.feedKinds
import com.prism.githubclient.api.myIssues
import com.prism.githubclient.api.mySubscriptions
import com.prism.githubclient.api.markNotificationDone
import com.prism.githubclient.api.myUserLists
import com.prism.githubclient.api.publicEvents
import com.prism.githubclient.api.repoNodeId
import com.prism.githubclient.api.revokeAppAuthorization
import com.prism.githubclient.api.setListsForItem
import com.prism.githubclient.api.setMySubscription
import com.prism.githubclient.api.setThreadSubscription
import com.prism.githubclient.api.sponsorInfo
import com.prism.githubclient.api.threadSubscription
import com.prism.githubclient.api.trendingRepos
import com.prism.githubclient.api.updateUserList
import com.prism.githubclient.core.UserSocialLogic

/**
 * 社交长尾 UI 之二（v0.19.0）：订阅仓库 / 我的 Issue 跨仓 / 自定义 Lists /
 * 全站动态与 Feed / 趋势近似 / 赞助与成就 / 撤销应用授权 / 通知线程订阅。
 */

// ---------------------------------------------------------------- 订阅的仓库

fun MainActivity.subscriptionsView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val repos = api.mySubscriptions()
            val inner = LinearLayout(this@subscriptionsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (repos.isEmpty()) inner.addView(textView("暂无订阅仓库", 15f, p.textDim))
            for (repo in repos) {
                inner.addView(repoCard(repo))
                inner.addView(ghostButton("静音 ${repo.fullName}") {
                    confirm("静音仓库", "静音 ${repo.fullName} 的通知？仍保持订阅但不提醒。", "静音") {
                        runBg(status, "处理中…", {
                            api.setMySubscription(repo.owner, repo.name, ignored = true)
                            "已静音 ${repo.fullName}"
                        }) { load() }
                    }
                })
                inner.addView(ghostButton("恢复通知 ${repo.fullName}") {
                    runBg(status, "处理中…", {
                        api.setMySubscription(repo.owner, repo.name, ignored = false)
                        "已恢复 ${repo.fullName} 通知"
                    }) { load() }
                })
                inner.addView(dangerButton(p, "取消订阅 ${repo.fullName}") {
                    confirm("取消订阅", "取消订阅 ${repo.fullName}？之后不再收到其通知。", "取消订阅") {
                        runBg(status, "处理中…", {
                            api.deleteMySubscription(repo.owner, repo.name)
                            "已取消订阅 ${repo.fullName}"
                        }) { load() }
                    }
                })
            }
            inner
        }
    }
    load()
    return scroll
}

// ---------------------------------------------------------------- 我的 Issue 跨仓

fun MainActivity.myIssuesView(): View {
    val (scroll, col) = scrollColumn(p)
    val filters = listOf(
        "assigned" to "指派给我",
        "created" to "我创建的",
        "mentioned" to "提及我的",
        "subscribed" to "我订阅的",
        "all" to "全部相关",
    )
    var filterIdx = 0
    var state = "open"
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        val filter = filters[filterIdx].first
        async(holder) {
            val items = api.myIssues(filter, state)
            val inner = LinearLayout(this@myIssuesView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) inner.addView(textView("暂无", 15f, p.textDim))
            for (item in items) {
                val issue = item.issue
                inner.addView(card(p).apply {
                    addView(textView(
                        "${if (issue.isPullRequest) "PR" else "Issue"} #${issue.number}  ${issue.title}",
                        15f, p.text, bold = true,
                    ))
                    addView(textView(
                        listOfNotNull(
                            item.repoFullName.takeIf { it.isNotBlank() },
                            "@${issue.author}",
                            issue.state,
                            "评论 ${issue.comments}",
                            relativeTime(issue.createdAt).takeIf { it.isNotBlank() },
                        ).joinToString("  ·  "),
                        13f, p.textDim,
                    ))
                    val owner = item.repoFullName.substringBefore('/')
                    val name = item.repoFullName.substringAfter('/', "")
                    if (owner.isNotBlank() && name.isNotBlank()) {
                        setOnClickListener {
                            val repo = Repo(
                                id = 0, fullName = item.repoFullName,
                                owner = owner, name = name,
                                description = null, private = false, fork = false,
                                language = null, stars = 0, forks = 0,
                                defaultBranch = "main", updatedAt = null,
                                htmlUrl = null, topics = emptyList(),
                            )
                            push("#${issue.number}") { issueDetailPlusView(repo, issue) }
                        }
                    }
                })
            }
            inner
        }
    }

    fun renderHead() {
        head.removeAllViews()
        head.addView(socialSegmentRow(
            filters.subList(0, 3).map { it.second },
            if (filterIdx < 3) filterIdx else -1,
        ) { idx ->
            filterIdx = idx
            renderHead()
            load()
        })
        head.addView(socialSegmentRow(
            filters.subList(3, 5).map { it.second },
            if (filterIdx >= 3) filterIdx - 3 else -1,
        ) { idx ->
            filterIdx = idx + 3
            renderHead()
            load()
        })
        head.addView(socialSegmentRow(listOf("进行中", "全部状态"), if (state == "open") 0 else 1) { idx ->
            state = if (idx == 0) "open" else "all"
            renderHead()
            load()
        })
    }
    renderHead()
    col.addView(head)
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 自定义 Lists

fun MainActivity.userListsView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val lists = api.myUserLists()
            val inner = LinearLayout(this@userListsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (lists.isEmpty()) inner.addView(textView("暂无自定义列表", 15f, p.textDim))
            for (list in lists) {
                inner.addView(userListCard(list, lists, status) { load() })
            }
            inner.addView(sectionTitle(p, "新建列表"))
            val nameInput = input(p, "列表名，如 待读项目")
            val descInput = input(p, "描述（可空）")
            val (privateRow, privateSwitch) = switchRow(
                p, "私密列表", "只有自己可见", false,
            )
            inner.addView(fieldLabel(p, "名称")); inner.addView(nameInput)
            inner.addView(fieldLabel(p, "描述")); inner.addView(descInput)
            inner.addView(privateRow)
            inner.addView(spacer(8))
            inner.addView(primaryButton("创建列表") {
                val name = nameInput.text.toString().trim()
                val err = UserSocialLogic.validateListName(name)
                if (err != null) {
                    status.text = err
                    return@primaryButton
                }
                val desc = descInput.text.toString().trim()
                val priv = privateSwitch.isChecked
                confirm("创建列表", "创建${if (priv) "私密" else "公开"}列表「$name」？", "创建") {
                    runBg(status, "创建中…", {
                        api.createUserList(name, desc.ifBlank { null }, priv)
                        "已创建列表"
                    }) { load() }
                }
            })
            inner
        }
    }
    load()
    return scroll
}

private fun MainActivity.userListCard(
    list: UserListInfo,
    allLists: List<UserListInfo>,
    status: android.widget.TextView,
    reload: () -> Unit,
): View = card(p).apply {
    addView(textView(
        list.name + if (list.isPrivate) "（私密）" else "",
        16f, p.text, bold = true,
    ))
    if (!list.description.isNullOrBlank()) {
        addView(textView(list.description, 14f, p.textDim))
    }
    addView(textView("条目 ${list.itemCount}", 13f, p.textDim))
    for (item in list.items) {
        addView(textView("· ${item.label}", 14f, p.text))
        addView(ghostButton("移出 ${item.label}") {
            confirm("移出列表", "把 ${item.label} 移出「${list.name}」？其他列表归属不受影响。", "移出") {
                runBg(status, "处理中…", {
                    // 整表替换语义：先算该条目当前全部归属，再去掉本列表
                    val current = allLists
                        .filter { l -> l.items.any { it.id == item.id } }
                        .map { it.id }
                    val next = UserSocialLogic.listsAfterToggle(current, list.id, add = false)
                    api.setListsForItem(item.id, next)
                    "已移出"
                }) { reload() }
            }
        })
    }
    if (list.itemCount > list.items.size) {
        addView(textView("只显示前 ${list.items.size} 个条目。", 13f, p.textDim))
    }
    addView(spacer(6))
    val repoInput = input(p, "添加仓库 owner/name")
    addView(repoInput)
    addView(spacer(6))
    addView(ghostButton("添加仓库到此列表") {
        val full = repoInput.text.toString().trim()
        val owner = full.substringBefore('/')
        val name = full.substringAfter('/', "")
        if (owner.isBlank() || name.isBlank() || full.count { it == '/' } != 1) {
            status.text = "请按 owner/name 填写仓库"
            return@ghostButton
        }
        confirm("添加仓库", "把 $full 加入「${list.name}」？（同时会 Star 该仓库）", "添加") {
            runBg(status, "添加中…", {
                val itemId = api.repoNodeId(owner, name)
                val current = allLists
                    .filter { l -> l.items.any { it.id == itemId } }
                    .map { it.id }
                val next = UserSocialLogic.listsAfterToggle(current, list.id, add = true)
                api.setListsForItem(itemId, next)
                "已添加 $full"
            }) { reload() }
        }
    })
    addView(ghostButton("编辑列表") {
        push("编辑列表") { editUserListView(list) }
    })
    addView(dangerButton(p, "删除此列表") {
        confirm("删除列表", "删除列表「${list.name}」？条目本身与 Star 不受影响。", "删除") {
            runBg(status, "删除中…", {
                api.deleteUserList(list.id)
                "已删除列表"
            }) { reload() }
        }
    })
}

private fun MainActivity.editUserListView(list: UserListInfo): View {
    val (scroll, col) = scrollColumn(p)
    val nameInput = input(p, "列表名", list.name)
    val descInput = input(p, "描述（可空）", list.description ?: "")
    val (privateRow, privateSwitch) = switchRow(p, "私密列表", "只有自己可见", list.isPrivate)
    val status = textView("", 14f, p.textDim)
    col.addView(fieldLabel(p, "名称")); col.addView(nameInput)
    col.addView(fieldLabel(p, "描述")); col.addView(descInput)
    col.addView(privateRow)
    col.addView(spacer(8))
    col.addView(primaryButton("保存") {
        val name = nameInput.text.toString().trim()
        val err = UserSocialLogic.validateListName(name)
        if (err != null) {
            status.text = err
            return@primaryButton
        }
        val desc = descInput.text.toString().trim()
        val priv = privateSwitch.isChecked
        confirm("保存列表", "保存「$name」的修改？", "保存") {
            runBg(status, "保存中…", {
                api.updateUserList(list.id, name, desc.ifBlank { null }, priv)
                "已保存，返回上一页刷新可见"
            }) { onBackPressed() }
        }
    })
    col.addView(status)
    return scroll
}

// ---------------------------------------------------------------- 全站动态与 Feed

fun MainActivity.publicEventsView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val feedKinds = runCatching { api.feedKinds() }.getOrNull()
        val events = api.publicEvents()
        val inner = LinearLayout(this@publicEventsView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(card(p).apply {
            addView(textView("Feed 订阅", 16f, p.text, bold = true))
            addView(textView(
                if (feedKinds == null) {
                    "Feed 类型读取失败（可能无权限）。"
                } else {
                    "可用 Feed 类型：${feedKinds.joinToString("、")}。" +
                        "私有 Feed 链接含访问令牌，应用内不展示、不保存；" +
                        "需要时到网页版订阅。"
                },
                13f, p.textDim,
            ))
        })
        inner.addView(sectionTitle(p, "全站公开动态"))
        if (events.isEmpty()) inner.addView(textView("暂无动态", 15f, p.textDim))
        for (e in events) {
            inner.addView(card(p).apply {
                addView(textView("@${e.actor}  ${e.summary}", 15f, p.text))
                addView(textView(
                    listOfNotNull(
                        e.repoFullName.takeIf { it.isNotBlank() },
                        relativeTime(e.createdAt).takeIf { it.isNotBlank() },
                    ).joinToString("  ·  "),
                    13f, p.textDim,
                ))
            })
        }
        inner
    }
    return scroll
}

// ---------------------------------------------------------------- 趋势近似

fun MainActivity.trendingView(): View {
    val (scroll, col) = scrollColumn(p)
    var daysIdx = 1
    val daysOptions = listOf(1, 7, 30)
    val langInput = input(p, "语言过滤（可空），如 Kotlin")
    val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    fun load() {
        holder.removeAllViews()
        val days = daysOptions[daysIdx]
        val lang = langInput.text.toString().trim().ifBlank { null }
        async(holder) {
            val repos = api.trendingRepos(days, lang)
            val inner = LinearLayout(this@trendingView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (repos.isEmpty()) inner.addView(textView("暂无结果", 15f, p.textDim))
            repos.forEach { inner.addView(repoCard(it)) }
            inner
        }
    }

    fun renderHead() {
        head.removeAllViews()
        head.addView(textView(
            "近似口径：近 N 天新建仓库按星数排序（search 接口）。" +
                "官方 Trending 无公开 API，结果与 github.com/trending 不同，仅供参考。",
            13f, p.textDim,
        ))
        head.addView(spacer(8))
        head.addView(socialSegmentRow(listOf("近 1 天", "近 7 天", "近 30 天"), daysIdx) { idx ->
            daysIdx = idx
            renderHead()
            load()
        })
        head.addView(langInput)
        head.addView(spacer(8))
        head.addView(primaryButton("按语言刷新") { load() })
        head.addView(ghostButton("到网页看官方 Trending") {
            openGithubWeb("trending")
        })
    }
    renderHead()
    col.addView(head)
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 赞助与成就

fun MainActivity.sponsorView(login: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val info = runCatching { api.sponsorInfo(login) }.getOrNull()
        val inner = LinearLayout(this@sponsorView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(card(p).apply {
            addView(textView("赞助（只读）", 16f, p.text, bold = true))
            if (info == null) {
                addView(textView(
                    "赞助信息读取失败或该用户未开启赞助。赞助付款只能到网页完成。",
                    14f, p.textDim,
                ))
            } else {
                addView(textView(
                    listOfNotNull(
                        if (info.isSponsorable) "已开启赞助" else "未开启赞助",
                        if (info.viewerIsSponsoring) "你正在赞助" else null,
                        info.sponsorCount?.let { "赞助者 $it 人" },
                        info.maintainerCount?.let { "维护中赞助 $it 个" },
                    ).joinToString("  ·  "),
                    14f, p.textDim,
                ))
                if (info.goalTitle != null) {
                    addView(textView(
                        "目标：${info.goalTitle}" +
                            (info.goalPercent?.let { "（已完成 $it%）" } ?: ""),
                        14f, p.text,
                    ))
                }
                for (tier in info.tiers) {
                    addView(textView(
                        "· ${tier.name}" +
                            (tier.monthlyDollars?.let {
                                "  $" + it + if (tier.oneTime) "（一次性）" else "/月"
                            } ?: ""),
                        14f, p.text,
                    ))
                }
            }
        })
        inner.addView(ghostButton("到网页赞助 @$login") {
            openGithubWeb("sponsors/$login")
        })
        inner.addView(sectionTitle(p, "成就"))
        inner.addView(textView(
            "成就徽章无公开 API，应用内不编造数据；到网页资料页查看。",
            14f, p.textDim,
        ))
        inner.addView(ghostButton("到网页看 @$login 的成就") {
            openGithubWeb("$login?tab=achievements")
        })
        inner
    }
    return scroll
}

// ---------------------------------------------------------------- 撤销应用授权

fun MainActivity.revokeAppView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val clientIdInput = input(
        p, "OAuth App Client ID",
        com.prism.githubclient.BuildConfig.OAUTH_CLIENT_ID,
        mono = true,
    )
    val secretInput = input(p, "Client Secret（只用一次，不保存）", password = true, mono = true)
    val (grantRow, grantSwitch) = switchRow(
        p, "撤销整个授权", "关：只撤销当前 token；开：撤销该应用全部授权", false,
    )
    col.addView(card(p).apply {
        addView(textView("撤销应用授权", 16f, p.text, bold = true))
        addView(textView(
            "官方接口要求用 OAuth App 的 Client ID + Client Secret 做认证。" +
                "Secret 绝不能内置进应用，只能由 App 所有者当场输入、内存使用一次，" +
                "不落盘、不入日志。撤销后当前登录立即失效，需重新登录。" +
                "PAT 登录无此面，请到网页删除 PAT。",
            13f, p.textDim,
        ))
    })
    col.addView(fieldLabel(p, "Client ID")); col.addView(clientIdInput)
    col.addView(fieldLabel(p, "Client Secret")); col.addView(secretInput)
    col.addView(grantRow)
    col.addView(spacer(8))
    col.addView(dangerButton(p, "撤销授权") {
        val clientId = clientIdInput.text.toString().trim()
        val secret = secretInput.text.toString()
        val accessToken = token
        when {
            clientId.isEmpty() -> status.text = "Client ID 不能为空"
            secret.isEmpty() -> status.text = "Client Secret 不能为空"
            accessToken.isNullOrEmpty() -> status.text = "当前未登录"
            else -> {
                val whole = grantSwitch.isChecked
                confirmTyped(
                    "撤销应用授权",
                    if (whole) "撤销该应用的整个授权？所有设备上的该应用登录都会失效。"
                    else "撤销当前 token？本机登录立即失效。",
                    "撤销",
                    "确认撤销",
                ) {
                    runBg(status, "撤销中…", {
                        api.revokeAppAuthorization(clientId, secret, accessToken, whole)
                        "已撤销，请退出当前账号后重新登录"
                    }) {
                        secretInput.setText("")
                    }
                }
            }
        }
    })
    col.addView(status)
    col.addView(spacer(8))
    col.addView(ghostButton("到网页管理授权与 PAT") {
        openGithubWeb("settings/applications")
    })
    return scroll
}

// ---------------------------------------------------------------- 通知线程订阅

fun MainActivity.threadSubscriptionView(threadId: String, title: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView(title, 16f, p.text, bold = true))
    col.addView(status)
    col.addView(holder)

    fun load() {
        holder.removeAllViews()
        async(holder) {
            val sub = api.threadSubscription(threadId)
            val inner = LinearLayout(this@threadSubscriptionView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(card(p).apply {
                addView(textView(
                    UserSocialLogic.threadSubscriptionLabel(sub?.subscribed, sub?.ignored),
                    16f, p.text, bold = true,
                ))
                sub?.reason?.let { addView(textView("原因：$it", 13f, p.textDim)) }
            })
            inner.addView(ghostButton("订阅此线程") {
                runBg(status, "处理中…", {
                    api.setThreadSubscription(threadId, ignored = false)
                    "已订阅此线程"
                }) { load() }
            })
            inner.addView(ghostButton("静音此线程") {
                confirm("静音线程", "静音后此线程的新动态不再提醒，确定？", "静音") {
                    runBg(status, "处理中…", {
                        api.setThreadSubscription(threadId, ignored = true)
                        "已静音此线程"
                    }) { load() }
                }
            })
            inner.addView(dangerButton(p, "取消订阅此线程") {
                confirm("取消订阅", "取消订阅此线程？之后只在被提及时收到通知。", "取消订阅") {
                    runBg(status, "处理中…", {
                        api.deleteThreadSubscription(threadId)
                        "已取消订阅"
                    }) { load() }
                }
            })
            inner.addView(dangerButton(p, "标为完成（移出收件箱）") {
                confirm("标为完成", "把这条通知标为完成并移出收件箱？", "标为完成") {
                    runBg(status, "处理中…", {
                        api.markNotificationDone(threadId)
                        "已标为完成，返回上一页刷新可见"
                    }) { onBackPressed() }
                }
            })
            inner
        }
    }
    load()
    return scroll
}
