package com.prism.githubclient.ui

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.prism.githubclient.MainActivity
import com.prism.githubclient.R
import com.prism.githubclient.api.Repo
import com.prism.githubclient.api.cancelOrgInvitation
import com.prism.githubclient.api.codeownersErrors
import com.prism.githubclient.api.collaboratorPermission
import com.prism.githubclient.api.createSecurityAdvisory
import com.prism.githubclient.api.deleteGitRef
import com.prism.githubclient.api.emojis
import com.prism.githubclient.api.enterpriseActionsOrganizations
import com.prism.githubclient.api.enterpriseActionsPermissions
import com.prism.githubclient.api.enterpriseArtifactRetention
import com.prism.githubclient.api.enterpriseAuditLog
import com.prism.githubclient.api.enterpriseCodespaces
import com.prism.githubclient.api.enterpriseForkApproval
import com.prism.githubclient.api.enterpriseRunnerGroups
import com.prism.githubclient.api.enterpriseRunners
import com.prism.githubclient.api.enterpriseSelectedActions
import com.prism.githubclient.api.enterpriseSelfHostedRunnersPolicy
import com.prism.githubclient.api.enterpriseWorkflowPermissions
import com.prism.githubclient.api.envVariableDetail
import com.prism.githubclient.api.generateReleaseNotesGet
import com.prism.githubclient.api.gitignoreTemplate
import com.prism.githubclient.api.gitignoreTemplates
import com.prism.githubclient.api.licenseTemplate
import com.prism.githubclient.api.licenseTemplates
import com.prism.githubclient.api.meta
import com.prism.githubclient.api.octocat
import com.prism.githubclient.api.orgClassicProjects
import com.prism.githubclient.api.orgInvitations
import com.prism.githubclient.api.rateLimit
import com.prism.githubclient.api.renderMarkdown
import com.prism.githubclient.api.renderMarkdownRaw
import com.prism.githubclient.api.repoActivity
import com.prism.githubclient.api.repoOrganizationSecrets
import com.prism.githubclient.api.repoOrganizationVariables
import com.prism.githubclient.api.teamMembersById
import com.prism.githubclient.api.teamReposById
import com.prism.githubclient.api.updateGitRef
import com.prism.githubclient.api.zen
import com.prism.githubclient.core.FinalTailLogic
import com.prism.githubclient.core.Json

/**
 * 长尾第 5 批杂项 UI（v0.20.0）：平台工具（限流/Meta/模板/Emoji/Markdown 渲染）、
 * 企业只读、仓库杂项（活动/CODEOWNERS/组织 Secrets 只读/环境变量详情/ref 工具/
 * 安全公告新建）、组织邀请与经典 Projects。
 * 无权限时各页如实显示服务端错误，不吞错。
 */

// ---------------------------------------------------------------- 平台工具枢纽

fun MainActivity.platformToolsView(): View {
    val (scroll, col) = scrollColumn(p)
    col.addView(groupLabel(p, "额度与平台"))
    col.addView(groupCard(p, listOf(
        navRow(p, R.drawable.ic_health, "限流额度", "各资源桶剩余 / 上限 / 重置时间") {
            push("限流额度") { rateLimitView() }
        },
        navRow(p, R.drawable.ic_search, "Meta", "官方域名 / IP 段 / 服务状态") {
            push("Meta") { metaView() }
        },
        navRow(p, R.drawable.ic_note, "Emoji 表", "emoji 名与图片地址（只展示不请求）") {
            push("Emoji 表") { emojisView() }
        },
    )))
    col.addView(groupLabel(p, "模板与渲染"))
    col.addView(groupCard(p, listOf(
        navRow(p, R.drawable.ic_file, "gitignore 模板", "浏览官方模板内容") {
            push("gitignore 模板") { gitignoreTemplatesView() }
        },
        navRow(p, R.drawable.ic_book, "许可证模板", "浏览官方许可证全文") {
            push("许可证模板") { licenseTemplatesView() }
        },
        navRow(p, R.drawable.ic_note, "Markdown 服务端渲染", "POST /markdown 校验渲染结果") {
            push("Markdown 渲染") { markdownRenderView() }
        },
    )))
    col.addView(groupLabel(p, "企业（只读）"))
    col.addView(groupCard(p, listOf(
        navRow(p, R.drawable.ic_repo, "企业只读面", "Actions 权限 / Runner / 审计日志") {
            push("企业只读") { enterpriseView() }
        },
    )))
    return scroll
}

fun MainActivity.rateLimitView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView(
        "查询本身不计额度。重置时间为服务端返回的 epoch 秒。",
        13f, p.textDim,
    ))
    col.addView(spacer(8))
    col.addView(holder)
    async(holder) {
        val buckets = api.rateLimit()
        val inner = LinearLayout(this@rateLimitView).apply {
            orientation = LinearLayout.VERTICAL
        }
        if (buckets.isEmpty()) inner.addView(textView("无数据。", 15f, p.textDim))
        for (b in buckets) {
            inner.addView(card(p).apply {
                addView(textView(b.name, 15f, p.text, bold = true, mono = true))
                addView(textView(FinalTailLogic.ratePercentLabel(b), 14f, p.textDim))
                addView(textView(
                    "已用 ${b.used} · 重置 epoch ${b.resetEpochSec}",
                    13f, p.textFaint, mono = true,
                ))
            })
        }
        inner
    }
    return scroll
}

fun MainActivity.metaView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val m = api.meta()
        val inner = LinearLayout(this@metaView).apply {
            orientation = LinearLayout.VERTICAL
        }
        for ((k, v) in m.map.entries) {
            inner.addView(card(p).apply {
                addView(textView(k, 14f, p.text, bold = true, mono = true))
                val text = when (v) {
                    is Json.Arr -> v.items.mapNotNull { (it as? Json.Str)?.value }
                        .joinToString("\n").ifBlank { "（空）" }
                    is Json.Str -> v.value
                    is Json.Bool -> v.value.toString()
                    else -> v.render()
                }
                addView(textView(
                    if (text.length > 2000) text.take(2000) + "\n…（已截断）" else text,
                    12f, p.textDim, mono = true,
                ))
            })
        }
        inner.addView(ghostButton("Octocat / Zen 彩蛋") {
            push("彩蛋") { octocatZenView() }
        })
        inner
    }
    return scroll
}

private fun MainActivity.octocatZenView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val cat = runCatching { api.octocat() }.getOrDefault("（获取失败）")
        val z = runCatching { api.zen() }.getOrDefault("（获取失败）")
        val inner = LinearLayout(this@octocatZenView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(card(p).apply {
            addView(textView("Zen", 15f, p.text, bold = true))
            addView(textView(z.trim(), 14f, p.textDim))
        })
        inner.addView(card(p).apply {
            addView(textView("Octocat", 15f, p.text, bold = true))
            addView(textView(cat.trim().take(3000), 10f, p.textDim, mono = true))
        })
        inner
    }
    return scroll
}

fun MainActivity.emojisView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val searchInput = input(p, "按名称过滤，如 rocket")
    col.addView(searchInput)
    col.addView(spacer(8))
    col.addView(holder)
    fun load(filter: String) {
        holder.removeAllViews()
        async(holder) {
            val all = api.emojis()
            val items = all.entries
                .filter { filter.isBlank() || it.key.contains(filter, ignoreCase = true) }
                .sortedBy { it.key }
                .take(200)
            val inner = LinearLayout(this@emojisView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(textView(
                "共 ${all.size} 个，显示 ${items.size} 个。图片地址只展示，应用不请求。",
                13f, p.textDim,
            ))
            for ((name, url) in items) {
                inner.addView(card(p).apply {
                    addView(textView(":$name:", 14f, p.text, bold = true, mono = true))
                    addView(textView(url, 11f, p.textFaint, mono = true))
                })
            }
            inner
        }
    }
    load("")
    col.addView(primaryButton("过滤") { load(searchInput.text.toString().trim()) })
    return scroll
}

fun MainActivity.gitignoreTemplatesView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val names = api.gitignoreTemplates()
        val inner = LinearLayout(this@gitignoreTemplatesView).apply {
            orientation = LinearLayout.VERTICAL
        }
        for (name in names) {
            inner.addView(card(p).apply {
                addView(textView(name, 15f, p.text, bold = true))
                setOnClickListener {
                    push(name) { templateTextView(name) { api.gitignoreTemplate(name) } }
                }
            })
        }
        inner
    }
    return scroll
}

fun MainActivity.licenseTemplatesView(): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val items = api.licenseTemplates()
        val inner = LinearLayout(this@licenseTemplatesView).apply {
            orientation = LinearLayout.VERTICAL
        }
        for (lic in items) {
            inner.addView(card(p).apply {
                addView(textView(lic.name, 15f, p.text, bold = true))
                addView(textView(
                    listOfNotNull(lic.key, lic.spdxId).joinToString(" · "),
                    13f, p.textDim, mono = true,
                ))
                setOnClickListener {
                    push(lic.name) {
                        templateTextView(lic.name) {
                            val full = api.licenseTemplate(lic.key)
                            listOfNotNull(full.description, full.body)
                                .joinToString("\n\n")
                        }
                    }
                }
            })
        }
        inner
    }
    return scroll
}

private fun MainActivity.templateTextView(title: String, load: () -> String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(holder)
    async(holder) {
        val text = load()
        val inner = LinearLayout(this@templateTextView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(card(p).apply {
            addView(textView(title, 16f, p.text, bold = true))
            addView(spacer(6))
            addView(textView(
                if (text.length > 20000) text.take(20000) + "\n…（已截断）" else text,
                12f, p.text, mono = true,
            ))
        })
        inner
    }
    return scroll
}

fun MainActivity.markdownRenderView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val resultHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val textInput = input(p, "Markdown 文本", "# 标题\n\n- 列表项\n- @octocat #1", minLines = 5)
    val contextInput = input(p, "仓库上下文 owner/repo（gfm 模式，可空）")
    var modeIdx = 0
    val modes = listOf("gfm", "raw")
    val modeHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun renderMode() {
        modeHolder.removeAllViews()
        modeHolder.addView(finalSegmentRow(listOf("GFM", "Raw"), modeIdx) { idx ->
            modeIdx = idx
            renderMode()
        })
    }
    renderMode()
    col.addView(textView(
        "服务端渲染为 HTML 后只展示源码校验，不内嵌 WebView 渲染；" +
            "日常阅读仍用应用内本地 Markdown 渲染。",
        13f, p.textDim,
    ))
    col.addView(fieldLabel(p, "模式")); col.addView(modeHolder)
    col.addView(fieldLabel(p, "文本")); col.addView(textInput)
    col.addView(fieldLabel(p, "仓库上下文")); col.addView(contextInput)
    col.addView(spacer(10))
    col.addView(primaryButton("渲染") {
        val text = textInput.text.toString()
        if (text.isBlank()) {
            status.text = "文本不能为空"
            return@primaryButton
        }
        val mode = modes[modeIdx]
        val ctx = contextInput.text.toString().trim().ifBlank { null }
        resultHolder.removeAllViews()
        status.text = "渲染中…"
        Thread {
            try {
                val html = if (mode == "raw") api.renderMarkdownRaw(text)
                else api.renderMarkdown(text, mode, ctx)
                runOnUiThread {
                    status.text = "渲染完成"
                    resultHolder.addView(card(p).apply {
                        addView(textView("HTML 源码", 15f, p.text, bold = true))
                        addView(textView(html.take(8000), 12f, p.text, mono = true))
                    })
                }
            } catch (e: Exception) {
                runOnUiThread { status.text = "失败：${e.message}" }
            }
        }.start()
    })
    col.addView(status)
    col.addView(resultHolder)
    return scroll
}

// ---------------------------------------------------------------- 企业只读

fun MainActivity.enterpriseView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val slugInput = input(p, "企业 slug，如 my-enterprise", mono = true)
    col.addView(textView(
        "只读查看企业 Actions 权限、Runner 与审计日志。需要企业管理员权限；" +
            "无权限或企业不存在时如实报错。策略修改跳网页，不在应用内写。",
        13f, p.textDim,
    ))
    col.addView(fieldLabel(p, "企业 slug")); col.addView(slugInput)
    col.addView(spacer(10))
    col.addView(primaryButton("查询") {
        val slug = slugInput.text.toString().trim()
        FinalTailLogic.validateEnterpriseSlug(slug)?.let {
            status.text = it
            return@primaryButton
        }
        holder.removeAllViews()
        async(holder) {
            val inner = LinearLayout(this@enterpriseView).apply {
                orientation = LinearLayout.VERTICAL
            }
            fun section(title: String, load: () -> String) {
                inner.addView(card(p).apply {
                    addView(textView(title, 15f, p.text, bold = true))
                    val text = runCatching { load() }
                        .getOrElse { "无权限或不存在：${it.message}" }
                    addView(textView(text.take(3000), 12f, p.textDim, mono = true))
                })
            }
            section("Actions 总权限") { api.enterpriseActionsPermissions(slug).render() }
            section("允许的 Actions") { api.enterpriseSelectedActions(slug).render() }
            section("产物/日志保留期") { api.enterpriseArtifactRetention(slug).render() }
            section("Fork PR 审批") { api.enterpriseForkApproval(slug).render() }
            section("自托管 Runner 策略") {
                api.enterpriseSelfHostedRunnersPolicy(slug).render()
            }
            section("默认 workflow 权限") { api.enterpriseWorkflowPermissions(slug).render() }
            section("启用 Actions 的组织") {
                val orgs = api.enterpriseActionsOrganizations(slug)
                if (orgs.isEmpty()) "（空）"
                else orgs.joinToString("\n") { it.str("login") ?: it.render() }
            }
            section("企业 Runner") {
                val runners = api.enterpriseRunners(slug)
                if (runners.isEmpty()) "（空）"
                else runners.joinToString("\n") {
                    "${it.name} · ${it.os} · ${it.status}" +
                        if (it.busy) " · 忙碌" else ""
                }
            }
            section("企业 Runner 组") {
                val groups = api.enterpriseRunnerGroups(slug)
                if (groups.isEmpty()) "（空）"
                else groups.joinToString("\n") { "${it.name} · ${it.visibility}" }
            }
            section("企业 Codespaces") {
                val items = api.enterpriseCodespaces(slug)
                if (items.isEmpty()) "（空）"
                else items.joinToString("\n") {
                    "${it.name} · ${FinalTailLogic.codespaceStateLabel(it.state)} · ${it.repoFullName ?: ""}"
                }
            }
            inner.addView(ghostButton("企业审计日志（只读）") {
                push("企业审计日志") { enterpriseAuditLogView(slug) }
            })
            inner.addView(ghostButton("在网页打开企业设置") {
                openGithubWeb("enterprises/$slug/settings")
            })
            inner
        }
    })
    col.addView(status)
    col.addView(holder)
    return scroll
}

private fun MainActivity.enterpriseAuditLogView(slug: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val phraseInput = input(p, "过滤 phrase（可空，如 action:repo.create）")
    col.addView(textView(
        "审计日志敏感，不进页面缓存、不落盘。需要企业管理员权限。",
        13f, p.textDim,
    ))
    col.addView(fieldLabel(p, "过滤")); col.addView(phraseInput)
    col.addView(spacer(10))
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.enterpriseAuditLog(
                slug, phraseInput.text.toString().trim().ifBlank { null },
            )
            val inner = LinearLayout(this@enterpriseAuditLogView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) inner.addView(textView("暂无审计记录。", 15f, p.textDim))
            for (item in items) {
                inner.addView(card(p).apply {
                    addView(textView(
                        item.str("action") ?: "事件", 14f, p.text, bold = true, mono = true,
                    ))
                    addView(textView(
                        listOfNotNull(
                            item.str("actor")?.let { "@$it" },
                            item.str("repo"),
                            item.long("@timestamp")?.let { "epoch ${it / 1000}" },
                        ).joinToString(" · "),
                        13f, p.textDim,
                    ))
                })
            }
            inner
        }
    }
    col.addView(primaryButton("查询") { load() })
    col.addView(holder)
    load()
    return scroll
}

// ---------------------------------------------------------------- 仓库杂项

/** 仓库活动 + CODEOWNERS 错误 + 协作者权限查询。 */
fun MainActivity.repoActivityView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(status)
    col.addView(holder)
    async(holder) {
        val activity = runCatching { api.repoActivity(repo.owner, repo.name) }
            .getOrDefault(emptyList())
        val errors = runCatching { api.codeownersErrors(repo.owner, repo.name) }
            .getOrDefault(emptyList())
        val inner = LinearLayout(this@repoActivityView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(sectionTitle(p, "CODEOWNERS 错误 ${errors.size}"))
        if (errors.isEmpty()) {
            inner.addView(textView("无错误（或仓库无 CODEOWNERS 文件）。", 14f, p.textDim))
        }
        for (e in errors) {
            inner.addView(card(p).apply {
                addView(textView(
                    e.str("message") ?: e.render(), 13f, p.danger,
                ))
                e.long("line")?.let { addView(textView("第 $it 行", 12f, p.textFaint)) }
            })
        }
        inner.addView(sectionTitle(p, "仓库活动 ${activity.size}"))
        if (activity.isEmpty()) inner.addView(textView("暂无活动记录。", 14f, p.textDim))
        for (a in activity) {
            inner.addView(card(p).apply {
                addView(textView(
                    listOfNotNull(
                        a.str("activity_type"),
                        a.obj("actor")?.str("login")?.let { "@$it" },
                        a.str("ref"),
                    ).joinToString(" · ").ifBlank { "活动" },
                    14f, p.text, bold = true,
                ))
                a.str("timestamp")?.let {
                    addView(textView(relativeTime(it, withTime = true), 13f, p.textFaint))
                }
            })
        }
        inner
    }
    val userInput = input(p, "用户名")
    col.addView(sectionTitle(p, "协作者权限查询"))
    col.addView(fieldLabel(p, "用户名")); col.addView(userInput)
    col.addView(spacer(10))
    col.addView(primaryButton("查询权限") {
        val user = userInput.text.toString().trim().removePrefix("@")
        if (user.isEmpty()) {
            status.text = "请填写用户名"
            return@primaryButton
        }
        runBg(status, "查询中…", {
            val perm = api.collaboratorPermission(repo.owner, repo.name, user)
            "@$user 在本仓库的权限：$perm"
        })
    })
    return scroll
}

/** 本仓可用组织 Secrets/Variables 只读。 */
fun MainActivity.repoOrgSecretsReadView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView(
        "${repo.fullName} 可用的组织级 Secrets（只回名称）与 Variables（明文）。" +
            "修改到组织页「组织 Secrets / Variables」。",
        13f, p.textDim,
    ))
    col.addView(spacer(8))
    col.addView(holder)
    async(holder) {
        val secrets = runCatching { api.repoOrganizationSecrets(repo.owner, repo.name) }
            .getOrDefault(emptyList())
        val variables = runCatching { api.repoOrganizationVariables(repo.owner, repo.name) }
            .getOrDefault(emptyList())
        val inner = LinearLayout(this@repoOrgSecretsReadView).apply {
            orientation = LinearLayout.VERTICAL
        }
        inner.addView(sectionTitle(p, "组织 Secrets ${secrets.size}"))
        if (secrets.isEmpty()) inner.addView(textView("无可用组织 Secrets。", 14f, p.textDim))
        for (s in secrets) {
            inner.addView(card(p).apply {
                addView(textView(s.name, 14f, p.text, bold = true, mono = true))
                s.updatedAt?.let {
                    addView(textView("更新 ${relativeTime(it)}", 13f, p.textFaint))
                }
            })
        }
        inner.addView(sectionTitle(p, "组织 Variables ${variables.size}"))
        if (variables.isEmpty()) inner.addView(textView("无可用组织 Variables。", 14f, p.textDim))
        for (v in variables) {
            inner.addView(card(p).apply {
                addView(textView(v.name, 14f, p.text, bold = true, mono = true))
                addView(textView(v.value, 13f, p.textDim, mono = true))
            })
        }
        inner
    }
    return scroll
}

/** 环境 Variable 详情查询 + generate-notes GET 预览。 */
fun MainActivity.envVariableDetailView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val envInput = input(p, "环境名，如 production")
    val nameInput = input(p, "Variable 名，如 DEPLOY_ENV", mono = true)
    col.addView(sectionTitle(p, "环境 Variable 详情"))
    col.addView(fieldLabel(p, "环境")); col.addView(envInput)
    col.addView(fieldLabel(p, "名称")); col.addView(nameInput)
    col.addView(spacer(10))
    col.addView(primaryButton("查询") {
        val env = envInput.text.toString().trim()
        val name = nameInput.text.toString().trim()
        if (env.isEmpty() || name.isEmpty()) {
            status.text = "环境与名称都要填"
            return@primaryButton
        }
        holder.removeAllViews()
        async(holder) {
            val v = api.envVariableDetail(repo.owner, repo.name, env, name)
            val inner = LinearLayout(this@envVariableDetailView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (v == null) {
                inner.addView(textView("不存在该环境 Variable。", 15f, p.textDim))
            } else {
                inner.addView(card(p).apply {
                    addView(textView(v.name, 15f, p.text, bold = true, mono = true))
                    addView(textView(v.value, 14f, p.text, mono = true))
                    v.updatedAt?.let {
                        addView(textView("更新 ${relativeTime(it)}", 13f, p.textFaint))
                    }
                })
            }
            inner
        }
    })
    col.addView(status)
    col.addView(holder)

    col.addView(sectionTitle(p, "发行说明预览（GET）"))
    val tagInput = input(p, "tag 名，如 v1.0.0", mono = true)
    val prevInput = input(p, "上一 tag（可空）", mono = true)
    col.addView(fieldLabel(p, "Tag")); col.addView(tagInput)
    col.addView(fieldLabel(p, "上一 Tag")); col.addView(prevInput)
    col.addView(spacer(10))
    col.addView(primaryButton("生成预览") {
        val tag = tagInput.text.toString().trim()
        if (tag.isEmpty()) {
            status.text = "请填写 tag"
            return@primaryButton
        }
        holder.removeAllViews()
        async(holder) {
            val body = api.generateReleaseNotesGet(
                repo.owner, repo.name, tag,
                previousTag = prevInput.text.toString().trim().ifBlank { null },
            )
            val inner = LinearLayout(this@envVariableDetailView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(card(p).apply {
                addView(textView("生成说明", 15f, p.text, bold = true))
                addView(spacer(6))
                addView(markdownView(body.ifBlank { "（空）" }, repo.mdCtx()))
            })
            inner
        }
    })
    return scroll
}

/** 通用 ref 更新/删除工具（危险，红色确认）。 */
fun MainActivity.gitRefToolsView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val refInput = input(p, "ref，如 heads/feature-x 或 tags/v1.0", mono = true)
    val shaInput = input(p, "目标 sha（更新时填）", mono = true)
    val (forceRow, forceSwitch) = switchRow(p, "强制更新（force）", "非快进也强推，危险", false)
    col.addView(textView(
        "通用 ref 操作直接改仓库引用，误操作会丢分支/标签。更新与删除都要二次确认。",
        13f, p.danger,
    ))
    col.addView(fieldLabel(p, "Ref")); col.addView(refInput)
    col.addView(fieldLabel(p, "目标 SHA")); col.addView(shaInput)
    col.addView(forceRow)
    col.addView(spacer(10))
    col.addView(primaryButton("更新 Ref") {
        val ref = refInput.text.toString().trim()
        val sha = shaInput.text.toString().trim()
        FinalTailLogic.validateRefName(ref)?.let { status.text = it; return@primaryButton }
        FinalTailLogic.validateSha(sha)?.let { status.text = it; return@primaryButton }
        confirm(
            "更新 Ref",
            "把 $ref 指向 ${sha.take(12)}${if (forceSwitch.isChecked) "（强制）" else ""}？",
            "更新",
        ) {
            runBg(status, "更新中…", {
                api.updateGitRef(repo.owner, repo.name, ref, sha, forceSwitch.isChecked)
                "已更新 $ref"
            })
        }
    })
    col.addView(dangerButton(p, "删除 Ref") {
        val ref = refInput.text.toString().trim()
        FinalTailLogic.validateRefName(ref)?.let { status.text = it; return@dangerButton }
        confirmTyped("删除 Ref", "删除 $ref 后对应分支/标签消失。", ref, "删除") {
            runBg(status, "删除中…", {
                api.deleteGitRef(repo.owner, repo.name, ref)
                "已删除 $ref"
            })
        }
    })
    col.addView(status)
    return scroll
}

/** 安全公告新建表单。 */
fun MainActivity.createAdvisoryView(repo: Repo): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val summaryInput = input(p, "标题 summary")
    val descInput = input(p, "描述 description（Markdown）", minLines = 5)
    var severityIdx = 1
    val severities = listOf("low", "medium", "high", "critical")
    val sevHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    fun renderSev() {
        sevHolder.removeAllViews()
        sevHolder.addView(finalSegmentRow(
            listOf("低", "中", "高", "严重"), severityIdx,
        ) { idx -> severityIdx = idx; renderSev() })
    }
    renderSev()
    val ecoInput = input(p, "生态（可空，如 npm/pip/maven）", mono = true)
    val pkgInput = input(p, "包名（与生态同时填）", mono = true)
    val rangeInput = input(p, "受影响版本范围（可空）", mono = true)
    val patchedInput = input(p, "修复版本（可空）", mono = true)
    val cveInput = input(p, "CVE 编号（可空）", mono = true)
    val cweInput = input(p, "CWE 列表逗号分隔（可空，如 CWE-79）", mono = true)
    col.addView(textView(
        "新建为草稿公告；需仓库管理员且已开启私密漏洞报告。发布/关闭在网页完成。",
        13f, p.textDim,
    ))
    col.addView(fieldLabel(p, "标题")); col.addView(summaryInput)
    col.addView(fieldLabel(p, "描述")); col.addView(descInput)
    col.addView(fieldLabel(p, "严重程度")); col.addView(sevHolder)
    col.addView(fieldLabel(p, "受影响生态")); col.addView(ecoInput)
    col.addView(fieldLabel(p, "受影响包名")); col.addView(pkgInput)
    col.addView(fieldLabel(p, "受影响版本范围")); col.addView(rangeInput)
    col.addView(fieldLabel(p, "修复版本")); col.addView(patchedInput)
    col.addView(fieldLabel(p, "CVE")); col.addView(cveInput)
    col.addView(fieldLabel(p, "CWE")); col.addView(cweInput)
    col.addView(spacer(10))
    col.addView(primaryButton("创建草稿公告") {
        val form = FinalTailLogic.AdvisoryForm(
            summary = summaryInput.text.toString(),
            description = descInput.text.toString(),
            severity = severities[severityIdx],
            cveId = cveInput.text.toString().trim().ifBlank { null },
            packageEcosystem = ecoInput.text.toString().trim().ifBlank { null },
            packageName = pkgInput.text.toString().trim().ifBlank { null },
            vulnerableVersionRange = rangeInput.text.toString().trim().ifBlank { null },
            patchedVersions = patchedInput.text.toString().trim().ifBlank { null },
            cwes = cweInput.text.toString().split(',')
                .map { it.trim() }.filter { it.isNotEmpty() },
        )
        FinalTailLogic.validateAdvisory(form)?.let {
            status.text = it
            return@primaryButton
        }
        confirm("创建安全公告", "在 ${repo.fullName} 创建草稿安全公告？", "创建") {
            runBg(status, "创建中…", {
                val created = api.createSecurityAdvisory(repo.owner, repo.name, form)
                "已创建草稿 ${created.str("ghsa_id") ?: ""}（发布到网页完成）"
            })
        }
    })
    col.addView(status)
    return scroll
}

// ---------------------------------------------------------------- 组织邀请 / 经典 Projects / 团队 id

fun MainActivity.orgInvitationsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView("组织 @$org 待接受邀请；需要管理员权限。", 13f, p.textDim))
    col.addView(spacer(8))
    col.addView(status)
    col.addView(holder)
    fun load() {
        holder.removeAllViews()
        async(holder) {
            val items = api.orgInvitations(org)
            val inner = LinearLayout(this@orgInvitationsView).apply {
                orientation = LinearLayout.VERTICAL
            }
            if (items.isEmpty()) inner.addView(textView("暂无待接受邀请。", 15f, p.textDim))
            for (item in items) {
                val id = item.long("id") ?: 0
                inner.addView(card(p).apply {
                    addView(textView(
                        item.str("email") ?: item.obj("invitee")?.str("login")
                            ?: "邀请 #$id",
                        15f, p.text, bold = true,
                    ))
                    addView(textView(
                        listOfNotNull(
                            item.str("role"),
                            item.str("created_at")?.let { relativeTime(it) },
                        ).joinToString(" · "),
                        13f, p.textDim,
                    ))
                    addView(spacer(6))
                    addView(dangerButton(p, "撤销邀请") {
                        confirm("撤销邀请", "撤销邀请 #$id？", "撤销") {
                            runBg(status, "撤销中…", {
                                api.cancelOrgInvitation(org, id); "已撤销邀请 #$id"
                            }) { load() }
                        }
                    })
                })
            }
            inner
        }
    }
    load()
    return scroll
}

fun MainActivity.orgClassicProjectsView(org: String): View {
    val (scroll, col) = scrollColumn(p)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    col.addView(textView(
        "经典 Projects 官方已下线，此列表多为空；现行看板用 Projects（GraphQL）。",
        13f, p.textDim,
    ))
    col.addView(spacer(8))
    col.addView(holder)
    async(holder) {
        val items = api.orgClassicProjects(org)
        val inner = LinearLayout(this@orgClassicProjectsView).apply {
            orientation = LinearLayout.VERTICAL
        }
        if (items.isEmpty()) inner.addView(textView("无经典 Projects。", 15f, p.textDim))
        for (item in items) {
            inner.addView(card(p).apply {
                addView(textView(item.str("name") ?: "项目", 15f, p.text, bold = true))
                item.str("body")?.takeIf { it.isNotBlank() }?.let {
                    addView(textView(it, 13f, p.textDim))
                }
            })
        }
        inner
    }
    return scroll
}

/** 按团队数字 id 查询成员/仓库（旧式路径）。 */
fun MainActivity.teamByIdView(): View {
    val (scroll, col) = scrollColumn(p)
    val status = textView("", 14f, p.textDim)
    val holder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    val idInput = input(p, "团队数字 ID", mono = true)
    col.addView(fieldLabel(p, "团队 ID")); col.addView(idInput)
    col.addView(spacer(10))
    col.addView(primaryButton("查询") {
        val id = idInput.text.toString().trim().toLongOrNull()
        if (id == null || id <= 0) {
            status.text = "团队 ID 须为正整数"
            return@primaryButton
        }
        holder.removeAllViews()
        async(holder) {
            val members = runCatching { api.teamMembersById(id) }.getOrDefault(emptyList())
            val repos = runCatching { api.teamReposById(id) }.getOrDefault(emptyList())
            val inner = LinearLayout(this@teamByIdView).apply {
                orientation = LinearLayout.VERTICAL
            }
            inner.addView(sectionTitle(p, "成员 ${members.size}"))
            for (u in members) {
                inner.addView(card(p).apply {
                    addView(textView("@${u.login}", 15f, p.text, bold = true))
                })
            }
            inner.addView(sectionTitle(p, "仓库 ${repos.size}"))
            for (r in repos) inner.addView(repoCard(r))
            inner
        }
    })
    col.addView(status)
    col.addView(holder)
    return scroll
}
