package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.core.OrgLogic
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.net.ApiException
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * 组织域长尾（v0.16.0）：设置编辑 / 组织建仓 / 成员管理 / 团队增删改与仓库权限 /
 * 封锁 / 公开成员 / 组织级 Secrets·Variables / 审计日志 / 互动限制。
 * 已有组织资料/仓库/成员/团队列表/团队成员/邀请在 SocialApi，此处只补缺口。
 * 全部自拼 api.github.com 路径，不跟随服务端返回 URL；无权限时服务端回 403/404，
 * 由上层如实报出，不吞错不编造。
 */

internal fun GithubApi.orgBase(org: String): String = "https://api.github.com/orgs/${enc(org)}"

/** 204=是 / 404=否 的检查类端点统一形态；其余错误照常抛。 */
internal fun GithubApi.check204(url: String): Boolean = try {
    requestRaw("GET", url)
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

// ---------------------------------------------------------------- 组织设置

/**
 * PATCH /orgs/{org}。payload 由 OrgLogic.settingsPatch 差分生成；
 * 空 payload 直接抛错，避免无意义请求。返回更新后的组织对象。
 * 注：blog 字段官方 PATCH 不支持修改，表单不提供。
 */
fun GithubApi.updateOrg(org: String, patch: Json.Obj): Json.Obj {
    require(patch.map.isNotEmpty()) { "没有改动，未发送" }
    val j = patchJson(orgBase(org), patch)
    return j as? Json.Obj ?: throw ApiException(0, "组织更新响应异常")
}

// ---------------------------------------------------------------- 在组织建仓

/**
 * POST /orgs/{org}/repos。visibility: public/private/internal（internal 仅企业组织，
 * 普通组织选它服务端会报错，原样报出）。teamId 非空时新仓同时授给该团队。
 */
fun GithubApi.createOrgRepo(
    org: String,
    name: String,
    description: String?,
    visibility: String,
    autoInit: Boolean,
    gitignoreTemplate: String?,
    licenseTemplate: String?,
    hasIssues: Boolean,
    hasProjects: Boolean,
    hasWiki: Boolean,
    teamId: Long?,
): Repo {
    OrgLogic.validateRepoName(name)?.let { throw IllegalArgumentException(it) }
    require(visibility in listOf("public", "private", "internal")) { "可见性取值非法：$visibility" }
    val j = postJson(
        "${orgBase(org)}/repos",
        Json.objOf(
            "name" to name.trim(),
            "description" to description?.takeIf { it.isNotBlank() },
            "visibility" to visibility,
            "private" to (visibility == "private"),
            "auto_init" to autoInit,
            "gitignore_template" to gitignoreTemplate?.takeIf { it.isNotBlank() },
            "license_template" to licenseTemplate?.takeIf { it.isNotBlank() },
            "has_issues" to hasIssues,
            "has_projects" to hasProjects,
            "has_wiki" to hasWiki,
            "team_id" to teamId,
        ),
    )
    return Parse.repo(j as Json.Obj)
}
