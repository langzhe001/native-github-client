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

// ---------------------------------------------------------------- 成员管理

/** GET /orgs/{org}/members/{username}：204=是成员，404=不是（或无权查看私有成员）。 */
fun GithubApi.isOrgMember(org: String, username: String): Boolean =
    check204("${orgBase(org)}/members/${enc(username.trim().removePrefix("@"))}")

/** DELETE /orgs/{org}/members/{username}：移出组织（其组织仓访问随之撤销）。需管理员。 */
fun GithubApi.removeOrgMember(org: String, username: String) {
    deleteJson("${orgBase(org)}/members/${enc(username.trim().removePrefix("@"))}")
}

/**
 * GET /orgs/{org}/memberships/{username}：成员资格详情（role/state）。
 * 非成员回 404 映射为 null；无权限同样可能 404，上层须如实标注不确定性。
 */
fun GithubApi.orgMembershipOf(org: String, username: String): Json.Obj? = try {
    val (j, _) = getJson("${orgBase(org)}/memberships/${enc(username.trim().removePrefix("@"))}")
    j as? Json.Obj
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /orgs/{org}/memberships/{username}：设置成员角色 admin/member（也可借此邀请加入）。 */
fun GithubApi.setOrgMembership(org: String, username: String, role: String): Json.Obj {
    require(role in listOf("admin", "member")) { "组织角色取值非法：$role" }
    val j = putJson(
        "${orgBase(org)}/memberships/${enc(username.trim().removePrefix("@"))}",
        Json.objOf("role" to role),
    )
    return j as? Json.Obj ?: Json.objOf()
}

// ---------------------------------------------------------------- 封锁

/** GET /orgs/{org}/blocks：组织封锁名单。需管理员。 */
fun GithubApi.orgBlocks(org: String): List<User> {
    val (j, _) = getJson("${orgBase(org)}/blocks?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) }
        ?: emptyList()
}

/** GET /orgs/{org}/blocks/{username}：204=已封锁，404=未封锁。 */
fun GithubApi.isOrgBlocked(org: String, username: String): Boolean =
    check204("${orgBase(org)}/blocks/${enc(username.trim().removePrefix("@"))}")

/** PUT /orgs/{org}/blocks/{username}：封锁用户（不能评论/开 Issue/PR/Star 等互动）。 */
fun GithubApi.blockOrgUser(org: String, username: String) {
    putJson("${orgBase(org)}/blocks/${enc(username.trim().removePrefix("@"))}", null)
}

/** DELETE /orgs/{org}/blocks/{username}：解除封锁。 */
fun GithubApi.unblockOrgUser(org: String, username: String) {
    deleteJson("${orgBase(org)}/blocks/${enc(username.trim().removePrefix("@"))}")
}

// ---------------------------------------------------------------- 公开成员

/** GET /orgs/{org}/public_members：公开成员列表。 */
fun GithubApi.orgPublicMembers(org: String): List<User> {
    val (j, _) = getJson("${orgBase(org)}/public_members?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) }
        ?: emptyList()
}

/** GET /orgs/{org}/public_members/{username}：204=公开成员，404=非公开/非成员。 */
fun GithubApi.isOrgPublicMember(org: String, username: String): Boolean =
    check204("${orgBase(org)}/public_members/${enc(username.trim().removePrefix("@"))}")

/** PUT /orgs/{org}/public_members/{username}：公开成员身份（官方限定本人操作）。 */
fun GithubApi.publicizeOrgMembership(org: String, username: String) {
    putJson("${orgBase(org)}/public_members/${enc(username.trim().removePrefix("@"))}", null)
}

/** DELETE /orgs/{org}/public_members/{username}：隐藏成员身份（官方限定本人操作）。 */
fun GithubApi.concealOrgMembership(org: String, username: String) {
    deleteJson("${orgBase(org)}/public_members/${enc(username.trim().removePrefix("@"))}")
}

// ---------------------------------------------------------------- 团队增删改查

data class TeamDetail(
    val id: Long,
    val name: String,
    val slug: String,
    val description: String?,
    val privacy: String?,
    val permission: String?,
    val parentSlug: String?,
    val membersCount: Long?,
    val reposCount: Long?,
)

private fun parseTeamDetail(o: Json.Obj) = TeamDetail(
    id = o.long("id") ?: 0,
    name = o.str("name") ?: "",
    slug = o.str("slug") ?: "",
    description = o.str("description"),
    privacy = o.str("privacy"),
    permission = o.str("permission"),
    parentSlug = o.obj("parent")?.str("slug"),
    membersCount = o.long("members_count"),
    reposCount = o.long("repos_count"),
)

/**
 * POST /orgs/{org}/teams。privacy: closed/secret；permission 为默认仓库权限
 * pull/push/admin（旧式字段，细粒度权限走团队仓库权限端点）；
 * parentTeamId 非空建子团队；repoNames 为 "org/repo" 列表，建队同时授权。
 */
fun GithubApi.createTeam(
    org: String,
    name: String,
    description: String?,
    privacy: String,
    permission: String?,
    parentTeamId: Long?,
    repoNames: List<String>,
): TeamDetail {
    OrgLogic.validateTeamName(name)?.let { throw IllegalArgumentException(it) }
    require(privacy in listOf("closed", "secret")) { "团队可见性取值非法：$privacy" }
    if (permission != null) {
        require(permission in listOf("pull", "push", "admin")) { "团队默认权限取值非法：$permission" }
    }
    val j = postJson(
        "${orgBase(org)}/teams",
        Json.objOf(
            "name" to name.trim(),
            "description" to description?.takeIf { it.isNotBlank() },
            "privacy" to privacy,
            "permission" to permission,
            "parent_team_id" to parentTeamId,
            "repo_names" to repoNames.takeIf { it.isNotEmpty() },
        ),
    )
    return parseTeamDetail(j as Json.Obj)
}

/** GET /orgs/{org}/teams/{team_slug}：团队详情。 */
fun GithubApi.teamDetail(org: String, teamSlug: String): TeamDetail {
    val (j, _) = getJson("${orgBase(org)}/teams/${enc(teamSlug)}")
    return parseTeamDetail(j as Json.Obj)
}

/** PATCH /orgs/{org}/teams/{team_slug}：改名/描述/可见性/默认权限/父团队（parentTeamId=null 不动，-1 表示脱离父团队）。 */
fun GithubApi.updateTeam(
    org: String,
    teamSlug: String,
    name: String?,
    description: String?,
    privacy: String?,
    permission: String?,
    parentTeamId: Long?,
): TeamDetail {
    if (name != null) OrgLogic.validateTeamName(name)?.let { throw IllegalArgumentException(it) }
    if (privacy != null) require(privacy in listOf("closed", "secret")) { "团队可见性取值非法：$privacy" }
    if (permission != null) {
        require(permission in listOf("pull", "push", "admin")) { "团队默认权限取值非法：$permission" }
    }
    val pairs = mutableListOf<Pair<String, Any?>>(
        "name" to name?.trim(),
        "description" to description,
        "privacy" to privacy,
        "permission" to permission,
    )
    // parent_team_id 传 null 才是脱离父团队，objOf 会丢 null，故手动组装
    val base = Json.objOf(*pairs.toTypedArray())
    val payload = when {
        parentTeamId == null -> base
        parentTeamId == -1L -> Json.Obj(LinkedHashMap(base.map).apply { put("parent_team_id", Json.Null) })
        else -> Json.Obj(LinkedHashMap(base.map).apply {
            put("parent_team_id", Json.Num(parentTeamId.toString(), parentTeamId, parentTeamId.toDouble()))
        })
    }
    require(payload.map.isNotEmpty()) { "没有改动，未发送" }
    val j = patchJson("${orgBase(org)}/teams/${enc(teamSlug)}", payload)
    return parseTeamDetail(j as Json.Obj)
}

/** DELETE /orgs/{org}/teams/{team_slug}：删除团队（成员的团队仓库访问随之撤销，不可逆）。 */
fun GithubApi.deleteTeam(org: String, teamSlug: String) {
    deleteJson("${orgBase(org)}/teams/${enc(teamSlug)}")
}

// ---------------------------------------------------------------- 团队仓库权限

data class TeamRepo(val repo: Repo, val permission: String?)

/** GET /orgs/{org}/teams/{team_slug}/repos：团队有权限的仓库及各自权限档。 */
fun GithubApi.teamRepos(org: String, teamSlug: String): List<TeamRepo> {
    val (j, _) = getJson("${orgBase(org)}/teams/${enc(teamSlug)}/repos?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            TeamRepo(Parse.repo(o), OrgLogic.highestTeamPermission(o.obj("permissions")))
        }
    } ?: emptyList()
}

/**
 * GET /orgs/{org}/teams/{team_slug}/repos/{owner}/{repo}：
 * 有权限回仓库对象（含 permissions），无权限 404 映射为 null。
 */
fun GithubApi.teamRepoPermission(org: String, teamSlug: String, owner: String, repo: String): String? = try {
    val (j, _) = getJson(
        "${orgBase(org)}/teams/${enc(teamSlug)}/repos/${enc(owner)}/${enc(repo)}"
    )
    OrgLogic.highestTeamPermission((j as? Json.Obj)?.obj("permissions")) ?: "pull"
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /orgs/{org}/teams/{team_slug}/repos/{owner}/{repo}：授/改团队仓库权限。 */
fun GithubApi.setTeamRepoPermission(
    org: String, teamSlug: String, owner: String, repo: String, permission: String,
) {
    require(permission in OrgLogic.teamRepoPermissions) { "团队仓库权限取值非法：$permission" }
    putJson(
        "${orgBase(org)}/teams/${enc(teamSlug)}/repos/${enc(owner)}/${enc(repo)}",
        Json.objOf("permission" to permission),
    )
}

/** DELETE /orgs/{org}/teams/{team_slug}/repos/{owner}/{repo}：撤销团队对该仓的权限。 */
fun GithubApi.removeTeamRepo(org: String, teamSlug: String, owner: String, repo: String) {
    deleteJson("${orgBase(org)}/teams/${enc(teamSlug)}/repos/${enc(owner)}/${enc(repo)}")
}

// ---------------------------------------------------------------- 团队成员资格角色

/** GET /orgs/{org}/teams/{team_slug}/memberships/{username}：role/state，非成员 404 -> null。 */
fun GithubApi.teamMembershipOf(org: String, teamSlug: String, username: String): Json.Obj? = try {
    val (j, _) = getJson(
        "${orgBase(org)}/teams/${enc(teamSlug)}/memberships/${enc(username.trim().removePrefix("@"))}"
    )
    j as? Json.Obj
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/**
 * PUT /orgs/{org}/teams/{team_slug}/memberships/{username} 带 role（member/maintainer）：
 * 添加成员并定角色，或改现有成员角色。SocialApi.addTeamMember 为无 role 的旧形态。
 */
fun GithubApi.setTeamMembership(org: String, teamSlug: String, username: String, role: String): Json.Obj {
    require(role in listOf("member", "maintainer")) { "团队角色取值非法：$role" }
    val j = putJson(
        "${orgBase(org)}/teams/${enc(teamSlug)}/memberships/${enc(username.trim().removePrefix("@"))}",
        Json.objOf("role" to role),
    )
    return j as? Json.Obj ?: Json.objOf()
}

// ---------------------------------------------------------------- 组织级 Secrets

data class OrgSecretInfo(
    val name: String,
    val visibility: String?,
    val createdAt: String?,
    val updatedAt: String?,
)

data class OrgVariableInfo(
    val name: String,
    val value: String,
    val visibility: String?,
    val createdAt: String?,
    val updatedAt: String?,
)

private fun parseOrgSecret(o: Json.Obj): OrgSecretInfo? {
    val n = o.str("name") ?: return null
    return OrgSecretInfo(n, o.str("visibility"), o.str("created_at"), o.str("updated_at"))
}

private fun parseOrgVariable(o: Json.Obj): OrgVariableInfo? {
    val n = o.str("name") ?: return null
    return OrgVariableInfo(
        n, o.str("value") ?: "", o.str("visibility"), o.str("created_at"), o.str("updated_at"),
    )
}

/** GET /orgs/{org}/actions/secrets：组织 Secrets 列表（值不可读回）。需管理员。 */
fun GithubApi.listOrgSecrets(org: String): List<OrgSecretInfo> {
    val out = mutableListOf<OrgSecretInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("${orgBase(org)}/actions/secrets?per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr("secrets").mapNotNull { (it as? Json.Obj)?.let(::parseOrgSecret) }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

/** GET /orgs/{org}/actions/secrets/{name}：单个组织 Secret 元信息，不存在 404 -> null。 */
fun GithubApi.orgSecret(org: String, name: String): OrgSecretInfo? = try {
    val (j, _) = getJson("${orgBase(org)}/actions/secrets/${enc(name)}")
    (j as? Json.Obj)?.let(::parseOrgSecret)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** CharArray -> UTF-8 字节，不经 String；编码器内部缓冲一并清零（同 SecretsApi 纪律）。 */
private fun CharArray.toUtf8BytesOrg(): ByteArray {
    val buf = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(this))
    val out = ByteArray(buf.remaining())
    buf.get(out)
    if (buf.hasArray()) buf.array().fill(0)
    return out
}

/**
 * PUT /orgs/{org}/actions/secrets/{name}：取组织公钥 -> sealed box 加密 -> 写入。
 * visibility: all/private/selected；selected 时 selectedRepoIds 必填。
 * [value] 由调用方清零；本函数内的明文字节副本用后清零，不入日志不落盘。
 */
fun GithubApi.putOrgSecret(
    org: String,
    name: String,
    value: CharArray,
    visibility: String,
    selectedRepoIds: List<Long>,
) {
    SecretNames.validate(name)?.let { throw IllegalArgumentException(it) }
    OrgLogic.validateVisibility(visibility, selectedRepoIds)?.let {
        throw IllegalArgumentException(it)
    }
    val (j, _) = getJson("${orgBase(org)}/actions/secrets/public-key")
    val o = j as? Json.Obj ?: throw ApiException(0, "公钥响应异常")
    val keyId = o.str("key_id") ?: throw ApiException(0, "公钥响应缺 key_id")
    val keyB64 = o.str("key") ?: throw ApiException(0, "公钥响应缺 key")
    val pub = Base64.getDecoder().decode(keyB64)
    val plain = value.toUtf8BytesOrg()
    try {
        val sealed = SealedBox.seal(plain, pub)
        putJson(
            "${orgBase(org)}/actions/secrets/${enc(name)}",
            Json.objOf(
                "encrypted_value" to Base64.getEncoder().encodeToString(sealed),
                "key_id" to keyId,
                "visibility" to visibility,
                "selected_repository_ids" to selectedRepoIds.takeIf { visibility == "selected" },
            ),
        )
    } finally {
        plain.fill(0)
    }
}

/** DELETE /orgs/{org}/actions/secrets/{name}。 */
fun GithubApi.deleteOrgSecret(org: String, name: String) {
    deleteJson("${orgBase(org)}/actions/secrets/${enc(name)}")
}

/** GET /orgs/{org}/actions/secrets/{name}/repositories：selected 可见仓列表。 */
fun GithubApi.orgSecretRepos(org: String, name: String): List<Repo> {
    val (j, _) = getJson("${orgBase(org)}/actions/secrets/${enc(name)}/repositories?per_page=100")
    val o = j as? Json.Obj ?: return emptyList()
    return o.arr("repositories").mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
}

/** PUT /orgs/{org}/actions/secrets/{name}/repositories：整表替换可见仓。 */
fun GithubApi.setOrgSecretRepos(org: String, name: String, repoIds: List<Long>) {
    putJson(
        "${orgBase(org)}/actions/secrets/${enc(name)}/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT /orgs/{org}/actions/secrets/{name}/repositories/{repository_id}：追加一个可见仓。 */
fun GithubApi.addOrgSecretRepo(org: String, name: String, repoId: Long) {
    putJson("${orgBase(org)}/actions/secrets/${enc(name)}/repositories/$repoId", null)
}

/** DELETE /orgs/{org}/actions/secrets/{name}/repositories/{repository_id}：移除一个可见仓。 */
fun GithubApi.removeOrgSecretRepo(org: String, name: String, repoId: Long) {
    deleteJson("${orgBase(org)}/actions/secrets/${enc(name)}/repositories/$repoId")
}

// ---------------------------------------------------------------- 组织级 Variables

/** GET /orgs/{org}/actions/variables：组织 Variables 列表（非保密，值可读回）。 */
fun GithubApi.listOrgVariables(org: String): List<OrgVariableInfo> {
    val out = mutableListOf<OrgVariableInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("${orgBase(org)}/actions/variables?per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr("variables").mapNotNull { (it as? Json.Obj)?.let(::parseOrgVariable) }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

/** GET /orgs/{org}/actions/variables/{name}：单个组织 Variable，不存在 404 -> null。 */
fun GithubApi.orgVariable(org: String, name: String): OrgVariableInfo? = try {
    val (j, _) = getJson("${orgBase(org)}/actions/variables/${enc(name)}")
    (j as? Json.Obj)?.let(::parseOrgVariable)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** POST /orgs/{org}/actions/variables：新建组织 Variable。 */
fun GithubApi.createOrgVariable(
    org: String, name: String, value: String, visibility: String, selectedRepoIds: List<Long>,
) {
    SecretNames.validate(name)?.let { throw IllegalArgumentException(it) }
    OrgLogic.validateVisibility(visibility, selectedRepoIds)?.let {
        throw IllegalArgumentException(it)
    }
    postJson(
        "${orgBase(org)}/actions/variables",
        Json.objOf(
            "name" to name,
            "value" to value,
            "visibility" to visibility,
            "selected_repository_ids" to selectedRepoIds.takeIf { visibility == "selected" },
        ),
    )
}

/** PATCH /orgs/{org}/actions/variables/{name}：更新值与可见性（selected 时带可见仓整表）。 */
fun GithubApi.updateOrgVariable(
    org: String, name: String, value: String, visibility: String, selectedRepoIds: List<Long>,
) {
    SecretNames.validate(name)?.let { throw IllegalArgumentException(it) }
    OrgLogic.validateVisibility(visibility, selectedRepoIds)?.let {
        throw IllegalArgumentException(it)
    }
    patchJson(
        "${orgBase(org)}/actions/variables/${enc(name)}",
        Json.objOf(
            "name" to name,
            "value" to value,
            "visibility" to visibility,
            "selected_repository_ids" to selectedRepoIds.takeIf { visibility == "selected" },
        ),
    )
}

/** DELETE /orgs/{org}/actions/variables/{name}。 */
fun GithubApi.deleteOrgVariable(org: String, name: String) {
    deleteJson("${orgBase(org)}/actions/variables/${enc(name)}")
}

/** GET /orgs/{org}/actions/variables/{name}/repositories：selected 可见仓列表。 */
fun GithubApi.orgVariableRepos(org: String, name: String): List<Repo> {
    val (j, _) = getJson("${orgBase(org)}/actions/variables/${enc(name)}/repositories?per_page=100")
    val o = j as? Json.Obj ?: return emptyList()
    return o.arr("repositories").mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
}

/** PUT /orgs/{org}/actions/variables/{name}/repositories：整表替换可见仓。 */
fun GithubApi.setOrgVariableRepos(org: String, name: String, repoIds: List<Long>) {
    putJson(
        "${orgBase(org)}/actions/variables/${enc(name)}/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT /orgs/{org}/actions/variables/{name}/repositories/{repository_id}：追加一个可见仓。 */
fun GithubApi.addOrgVariableRepo(org: String, name: String, repoId: Long) {
    putJson("${orgBase(org)}/actions/variables/${enc(name)}/repositories/$repoId", null)
}

/** DELETE /orgs/{org}/actions/variables/{name}/repositories/{repository_id}：移除一个可见仓。 */
fun GithubApi.removeOrgVariableRepo(org: String, name: String, repoId: Long) {
    deleteJson("${orgBase(org)}/actions/variables/${enc(name)}/repositories/$repoId")
}

// ---------------------------------------------------------------- 审计日志（只读）

/**
 * GET /orgs/{org}/audit-log：组织审计日志，只读。需组织管理员权限；
 * 无权限服务端回 403/404，上层如实标注「无权限或未开启」，不编造条目。
 * 走 requestRaw 不进页面缓存（审计内容敏感，不落缓存）。
 * phrase 为官方搜索语法（如 action:repo.create actor:alice），可空。
 */
fun GithubApi.orgAuditLog(org: String, phrase: String? = null, page: Int = 1): List<Json.Obj> {
    val q = StringBuilder("${orgBase(org)}/audit-log?per_page=50&page=$page&include=all")
    if (!phrase.isNullOrBlank()) q.append("&phrase=").append(enc(phrase.trim()))
    val resp = requestRaw("GET", q.toString())
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

// ---------------------------------------------------------------- 组织互动限制

/** GET /orgs/{org}/interaction-limits。无限制回空对象 -> null；有限制回 {limit, expires_at}。 */
fun GithubApi.orgInteractionLimit(org: String): Json.Obj? {
    val (j, _) = getJson("${orgBase(org)}/interaction-limits")
    val o = j as? Json.Obj ?: return null
    return if (o.map.isEmpty()) null else o
}

/** PUT /orgs/{org}/interaction-limits。limit/expiry 取值见 OrgLogic 常量。 */
fun GithubApi.setOrgInteractionLimit(org: String, limit: String, expiry: String) {
    require(limit in OrgLogic.interactionLimits) { "互动限制范围取值非法：$limit" }
    require(expiry in OrgLogic.interactionExpiries) { "互动限制时长取值非法：$expiry" }
    putJson(
        "${orgBase(org)}/interaction-limits",
        Json.objOf("limit" to limit, "expiry" to expiry),
    )
}

/** DELETE /orgs/{org}/interaction-limits：解除组织互动限制。 */
fun GithubApi.removeOrgInteractionLimit(org: String) {
    deleteJson("${orgBase(org)}/interaction-limits")
}
