package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.net.ApiException
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * 仓库高级设置域（1b 第二批）：协作者/邀请、分支保护、Pages、Webhook、
 * Deploy Keys、环境及环境级 Secrets/Variables。
 *
 * 全部走 GithubApi 的 internal helpers 自拼路径，不跟随服务端返回 URL。
 * 明文纪律：环境 Secret 与 Webhook secret 不入日志、不落盘；环境 Secret
 * 以 CharArray 进出、明文字节用后清零（CharArray 由调用方清零）。
 * Webhook secret 按接口形态以 String 传入，调用方须即用即弃、不回显。
 */

data class Collaborator(val login: String, val permission: String)

data class Invitation(val id: Long, val invitee: String, val permission: String)

data class Webhook(
    val id: Long,
    val url: String,
    val events: List<String>,
    val active: Boolean,
    val contentType: String,
)

data class DeployKey(
    val id: Long,
    val title: String,
    val key: String,
    val readOnly: Boolean,
    val verified: Boolean,
)

data class Environment(val id: Long, val name: String)

private fun GithubApi.adminRepoPath(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}"

/** 数组型列表分页拉全（per_page=100，最多 20 页防失控）。[base] 不带 query。 */
private fun GithubApi.pagedArray(base: String): List<Json.Obj> {
    val out = mutableListOf<Json.Obj>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("$base?per_page=100&page=$page")
        val items = (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: break
        out.addAll(items)
        if (items.size < 100) break
        page++
    }
    return out
}

/** 对象包裹型列表分页拉全：{total_count, [key]: [...]}。 */
private fun GithubApi.pagedWrapped(base: String, key: String): List<Json.Obj> {
    val out = mutableListOf<Json.Obj>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("$base?per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr(key).mapNotNull { it as? Json.Obj }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

// ---- 协作者与邀请 ----

/**
 * GET /repos/{owner}/{repo}/collaborators。
 * permission 取 permissions 对象中最高一档（admin > maintain > push >
 * triage > pull）；permissions 缺失时回退 role_name，再缺失为 "none"。
 */
fun GithubApi.collaborators(owner: String, name: String): List<Collaborator> =
    pagedArray("${adminRepoPath(owner, name)}/collaborators").mapNotNull { o ->
        val login = o.str("login") ?: return@mapNotNull null
        val perms = o.obj("permissions")
        val highest = listOf("admin", "maintain", "push", "triage", "pull")
            .firstOrNull { perms?.bool(it) == true }
        Collaborator(login, highest ?: o.str("role_name") ?: "none")
    }

/**
 * PUT /repos/{owner}/{repo}/collaborators/{username}。
 * [permission] 取 pull/triage/push/maintain/admin（read/write 会归一化为
 * pull/push）。新邀请回 201、已是协作者改权限回 204，两者都算成功；
 * 对方接受邀请前不算协作者，调用方应同时刷新邀请列表。
 */
fun GithubApi.addCollaborator(owner: String, name: String, username: String, permission: String) {
    val normalized = when (permission.lowercase()) {
        "read" -> "pull"
        "write" -> "push"
        else -> permission.lowercase()
    }
    require(normalized in setOf("pull", "triage", "push", "maintain", "admin")) {
        "协作者权限须为 pull/triage/push/maintain/admin"
    }
    putJson(
        "${adminRepoPath(owner, name)}/collaborators/${enc(username)}",
        Json.objOf("permission" to normalized),
    )
}

/** DELETE /repos/{owner}/{repo}/collaborators/{username}，成功回 204。 */
fun GithubApi.removeCollaborator(owner: String, name: String, username: String) {
    deleteJson("${adminRepoPath(owner, name)}/collaborators/${enc(username)}")
}

/**
 * GET /repos/{owner}/{repo}/invitations（待接受邀请）。
 * permission 为服务端原值：read/triage/write/maintain/admin。
 */
fun GithubApi.invitations(owner: String, name: String): List<Invitation> =
    pagedArray("${adminRepoPath(owner, name)}/invitations").mapNotNull { o ->
        val id = o.long("id") ?: return@mapNotNull null
        Invitation(
            id = id,
            invitee = o.obj("invitee")?.str("login") ?: "",
            permission = o.str("permissions") ?: o.str("permission") ?: "read",
        )
    }

/**
 * PATCH /repos/{owner}/{repo}/invitations/{invitation_id}。
 * 注意请求键是复数 permissions，取值 read/triage/write/maintain/admin
 * （pull/push 会归一化为 read/write）。
 */
fun GithubApi.updateInvitation(owner: String, name: String, invitationId: Long, permission: String) {
    val normalized = when (permission.lowercase()) {
        "pull" -> "read"
        "push" -> "write"
        else -> permission.lowercase()
    }
    require(normalized in setOf("read", "triage", "write", "maintain", "admin")) {
        "邀请权限须为 read/triage/write/maintain/admin"
    }
    patchJson(
        "${adminRepoPath(owner, name)}/invitations/$invitationId",
        Json.objOf("permissions" to normalized),
    )
}

/** DELETE /repos/{owner}/{repo}/invitations/{invitation_id}，取消待接受邀请。 */
fun GithubApi.deleteInvitation(owner: String, name: String, invitationId: Long) {
    deleteJson("${adminRepoPath(owner, name)}/invitations/$invitationId")
}

// ---- 分支保护 ----

/**
 * GET /repos/{owner}/{repo}/branches/{branch}/protection。
 * 未启用保护回 404，返回 null；其余错误照常抛。
 * 分支名整体 URL 编码（含斜杠的分支名如 feature/x 编为 feature%2Fx）。
 */
fun GithubApi.branchProtection(owner: String, name: String, branch: String): Json.Obj? =
    try {
        val (j, _) = getJson(
            "${adminRepoPath(owner, name)}/branches/${enc(branch)}/protection"
        )
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

/**
 * PUT /repos/{owner}/{repo}/branches/{branch}/protection，整体覆盖。
 * 接口要求 required_status_checks / required_pull_request_reviews /
 * enforce_admins / restrictions 四键必传（可为 null，未开启的块传 null
 * 即移除该块）；调用方漏传时本函数补 null，避免 422。
 * 注意 enforce_admins 在 PUT 里是布尔（GET 里是 {enabled} 对象）。
 */
fun GithubApi.updateBranchProtection(owner: String, name: String, branch: String, payload: Json.Obj) {
    val fields = LinkedHashMap(payload.map)
    for (key in listOf(
        "required_status_checks", "required_pull_request_reviews",
        "enforce_admins", "restrictions",
    )) {
        if (key !in fields) fields[key] = Json.Null
    }
    putJson(
        "${adminRepoPath(owner, name)}/branches/${enc(branch)}/protection",
        Json.Obj(fields),
    )
}

/** DELETE /repos/{owner}/{repo}/branches/{branch}/protection，移除全部保护。 */
fun GithubApi.deleteBranchProtection(owner: String, name: String, branch: String) {
    deleteJson("${adminRepoPath(owner, name)}/branches/${enc(branch)}/protection")
}

// ---- GitHub Pages ----

/** GET /repos/{owner}/{repo}/pages。未启用回 404，返回 null。 */
fun GithubApi.pagesInfo(owner: String, name: String): Json.Obj? =
    try {
        val (j, _) = getJson("${adminRepoPath(owner, name)}/pages")
        j as? Json.Obj
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

/**
 * POST /repos/{owner}/{repo}/pages，启用 Pages。
 * [path] 只接受 "/" 或 "/docs"（GitHub 限定）。
 */
fun GithubApi.createPages(owner: String, name: String, branch: String, path: String) {
    postJson(
        "${adminRepoPath(owner, name)}/pages",
        Json.objOf("source" to Json.objOf("branch" to branch, "path" to path)),
    )
}

/**
 * PUT /repos/{owner}/{repo}/pages，更新发布源/自定义域名/强制 HTTPS。
 * [cname] 为 null 表示不改动，空串表示清除自定义域名（显式传 null，
 * objOf 会跳过 null，故手动构造）；[httpsEnforced] 为 null 表示不改动。
 */
fun GithubApi.updatePages(
    owner: String, name: String, branch: String, path: String,
    cname: String?, httpsEnforced: Boolean?,
) {
    val fields = linkedMapOf<String, Json>(
        "source" to Json.objOf("branch" to branch, "path" to path),
    )
    if (cname != null) {
        fields["cname"] = if (cname.isBlank()) Json.Null else Json.Str(cname.trim())
    }
    if (httpsEnforced != null) fields["https_enforced"] = Json.Bool(httpsEnforced)
    putJson("${adminRepoPath(owner, name)}/pages", Json.Obj(fields))
}

/** DELETE /repos/{owner}/{repo}/pages，停用 Pages（站点下线）。 */
fun GithubApi.deletePages(owner: String, name: String) {
    deleteJson("${adminRepoPath(owner, name)}/pages")
}

/** GET /repos/{owner}/{repo}/pages/builds，最近构建记录（原始对象列表）。 */
fun GithubApi.pagesBuilds(owner: String, name: String): List<Json.Obj> {
    val (j, _) = getJson("${adminRepoPath(owner, name)}/pages/builds?per_page=30")
    return (j as? Json.Arr)?.items?.mapNotNull { it as? Json.Obj } ?: emptyList()
}

// ---- Webhook ----

private fun parseWebhook(o: Json.Obj): Webhook {
    val config = o.obj("config")
    return Webhook(
        id = o.long("id") ?: 0,
        url = config?.str("url") ?: "",
        events = o.arr("events").mapNotNull { (it as? Json.Str)?.value },
        active = o.bool("active") ?: false,
        contentType = config?.str("content_type") ?: "json",
    )
}

/** GET /repos/{owner}/{repo}/hooks。config.secret 服务端不回显，解析也不取。 */
fun GithubApi.webhooks(owner: String, name: String): List<Webhook> =
    pagedArray("${adminRepoPath(owner, name)}/hooks").map(::parseWebhook)

/**
 * POST /repos/{owner}/{repo}/hooks。
 * [secret] 为空不传；insecure_ssl 固定 "0"（校验接收端 TLS 证书）。
 * [contentType] 取 json / form。
 */
fun GithubApi.createWebhook(
    owner: String, name: String, url: String, events: List<String>,
    secret: String?, contentType: String, active: Boolean,
): Webhook {
    val config = linkedMapOf<String, Json>(
        "url" to Json.Str(url),
        "content_type" to Json.Str(contentType),
        "insecure_ssl" to Json.Str("0"),
    )
    if (!secret.isNullOrEmpty()) config["secret"] = Json.Str(secret)
    val j = postJson(
        "${adminRepoPath(owner, name)}/hooks",
        Json.Obj(linkedMapOf(
            "name" to Json.Str("web"),
            "active" to Json.Bool(active),
            "events" to Json.Arr(events.map { Json.Str(it) }),
            "config" to Json.Obj(config),
        )),
    )
    return parseWebhook(j as Json.Obj)
}

/**
 * PATCH /repos/{owner}/{repo}/hooks/{hook_id}。
 * [secret] 为空不传该键（保持原 secret 不变）；要轮换 secret 填新值，
 * 接口不支持把 secret 清空（只能删了重建）。
 */
fun GithubApi.updateWebhook(
    owner: String, name: String, hookId: Long, url: String, events: List<String>,
    secret: String?, contentType: String, active: Boolean,
) {
    val config = linkedMapOf<String, Json>(
        "url" to Json.Str(url),
        "content_type" to Json.Str(contentType),
        "insecure_ssl" to Json.Str("0"),
    )
    if (!secret.isNullOrEmpty()) config["secret"] = Json.Str(secret)
    patchJson(
        "${adminRepoPath(owner, name)}/hooks/$hookId",
        Json.Obj(linkedMapOf(
            "active" to Json.Bool(active),
            "events" to Json.Arr(events.map { Json.Str(it) }),
            "config" to Json.Obj(config),
        )),
    )
}

/** DELETE /repos/{owner}/{repo}/hooks/{hook_id}。 */
fun GithubApi.deleteWebhook(owner: String, name: String, hookId: Long) {
    deleteJson("${adminRepoPath(owner, name)}/hooks/$hookId")
}

/** POST /repos/{owner}/{repo}/hooks/{hook_id}/pings，向接收端发 ping 测试事件。 */
fun GithubApi.pingWebhook(owner: String, name: String, hookId: Long) {
    postJson("${adminRepoPath(owner, name)}/hooks/$hookId/pings", Json.objOf())
}

// ---- Deploy Keys ----

private fun parseDeployKey(o: Json.Obj): DeployKey = DeployKey(
    id = o.long("id") ?: 0,
    title = o.str("title") ?: "",
    key = o.str("key") ?: "",
    readOnly = o.bool("read_only") ?: false,
    verified = o.bool("verified") ?: false,
)

/** GET /repos/{owner}/{repo}/keys。 */
fun GithubApi.deployKeys(owner: String, name: String): List<DeployKey> =
    pagedArray("${adminRepoPath(owner, name)}/keys").map(::parseDeployKey)

/**
 * POST /repos/{owner}/{repo}/keys。只收公钥；
 * 私钥（含 PRIVATE KEY 字样）直接拒绝，防止误把私钥上传。
 */
fun GithubApi.addDeployKey(
    owner: String, name: String, title: String, key: String, readOnly: Boolean,
): DeployKey {
    require(!key.contains("PRIVATE KEY", ignoreCase = true)) {
        "这是私钥，不能上传；Deploy Key 只填公钥（.pub 文件内容）"
    }
    val j = postJson(
        "${adminRepoPath(owner, name)}/keys",
        Json.objOf("title" to title, "key" to key.trim(), "read_only" to readOnly),
    )
    return parseDeployKey(j as Json.Obj)
}

/** DELETE /repos/{owner}/{repo}/keys/{key_id}，使用该钥匙的机器随即失去访问。 */
fun GithubApi.deleteDeployKey(owner: String, name: String, keyId: Long) {
    deleteJson("${adminRepoPath(owner, name)}/keys/$keyId")
}

// ---- 环境 ----

/** GET /repos/{owner}/{repo}/environments，{total_count, environments}。 */
fun GithubApi.environments(owner: String, name: String): List<Environment> =
    pagedWrapped("${adminRepoPath(owner, name)}/environments", "environments")
        .mapNotNull { o ->
            val envName = o.str("name") ?: return@mapNotNull null
            Environment(o.long("id") ?: 0, envName)
        }

/**
 * PUT /repos/{owner}/{repo}/environments/{env}，新建或更新环境。
 * [waitTimer] 单位分钟（0..43200），[preventSelfReview] 防自审；
 * 两者为 null 时不传该键（新建走服务端默认，更新保持原值）。
 * 评审人（reviewers）与部署分支策略不在本接口编辑范围。
 */
fun GithubApi.createOrUpdateEnvironment(
    owner: String, name: String, envName: String,
    waitTimer: Int?, preventSelfReview: Boolean?,
) {
    if (waitTimer != null) {
        require(waitTimer in 0..43200) { "等待时间须在 0..43200 分钟之间" }
    }
    putJson(
        "${adminRepoPath(owner, name)}/environments/${enc(envName)}",
        Json.objOf("wait_timer" to waitTimer, "prevent_self_review" to preventSelfReview),
    )
}

/** DELETE /repos/{owner}/{repo}/environments/{env}，环境级 Secrets/Variables 一并删除。 */
fun GithubApi.deleteEnvironment(owner: String, name: String, envName: String) {
    deleteJson("${adminRepoPath(owner, name)}/environments/${enc(envName)}")
}

// ---- 环境级 Secrets / Variables ----

private fun GithubApi.envPath(owner: String, name: String, env: String): String =
    "${adminRepoPath(owner, name)}/environments/${enc(env)}"

/** CharArray → UTF-8 字节，不经 String；编码器内部缓冲一并清零。 */
private fun CharArray.toUtf8BytesEnv(): ByteArray {
    val buf = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(this))
    val out = ByteArray(buf.remaining())
    buf.get(out)
    if (buf.hasArray()) buf.array().fill(0)
    return out
}

private fun requireValidEnvName(secretName: String) {
    SecretNames.validate(secretName)?.let { throw IllegalArgumentException(it) }
}

/** GET .../environments/{env}/secrets，{total_count, secrets}。 */
fun GithubApi.envSecrets(owner: String, name: String, env: String): List<SecretInfo> =
    pagedWrapped("${envPath(owner, name, env)}/secrets", "secrets").mapNotNull { o ->
        val n = o.str("name") ?: return@mapNotNull null
        SecretInfo(n, o.str("created_at"), o.str("updated_at"))
    }

/**
 * 新建或更新环境级 Secret：取环境公钥 → sealed box 加密 → PUT。
 * [value] 由调用方清零；本函数内的明文字节副本用后清零。
 */
fun GithubApi.putEnvSecret(
    owner: String, name: String, env: String, secretName: String, value: CharArray,
) {
    requireValidEnvName(secretName)
    val (j, _) = getJson("${envPath(owner, name, env)}/secrets/public-key")
    val o = j as? Json.Obj ?: throw ApiException(0, "公钥响应异常")
    val keyId = o.str("key_id") ?: throw ApiException(0, "公钥响应缺 key_id")
    val keyB64 = o.str("key") ?: throw ApiException(0, "公钥响应缺 key")
    val pub = Base64.getDecoder().decode(keyB64)
    val plain = value.toUtf8BytesEnv()
    try {
        val sealed = SealedBox.seal(plain, pub)
        putJson(
            "${envPath(owner, name, env)}/secrets/${enc(secretName)}",
            Json.objOf(
                "encrypted_value" to Base64.getEncoder().encodeToString(sealed),
                "key_id" to keyId,
            ),
        )
    } finally {
        plain.fill(0)
    }
}

/** DELETE .../environments/{env}/secrets/{secret_name}。 */
fun GithubApi.deleteEnvSecret(owner: String, name: String, env: String, secretName: String) {
    deleteJson("${envPath(owner, name, env)}/secrets/${enc(secretName)}")
}

/** GET .../environments/{env}/variables，{total_count, variables}（非保密）。 */
fun GithubApi.envVariables(owner: String, name: String, env: String): List<VariableInfo> =
    pagedWrapped("${envPath(owner, name, env)}/variables", "variables").mapNotNull { o ->
        val n = o.str("name") ?: return@mapNotNull null
        VariableInfo(n, o.str("value") ?: "", o.str("created_at"), o.str("updated_at"))
    }

/** POST .../environments/{env}/variables（非保密，值明文可见）。 */
fun GithubApi.createEnvVariable(
    owner: String, name: String, env: String, varName: String, value: String,
) {
    requireValidEnvName(varName)
    postJson(
        "${envPath(owner, name, env)}/variables",
        Json.objOf("name" to varName, "value" to value),
    )
}

/** PATCH .../environments/{env}/variables/{var_name}。 */
fun GithubApi.updateEnvVariable(
    owner: String, name: String, env: String, varName: String, value: String,
) {
    requireValidEnvName(varName)
    patchJson(
        "${envPath(owner, name, env)}/variables/${enc(varName)}",
        Json.objOf("name" to varName, "value" to value),
    )
}

/** DELETE .../environments/{env}/variables/{var_name}。 */
fun GithubApi.deleteEnvVariable(owner: String, name: String, env: String, varName: String) {
    deleteJson("${envPath(owner, name, env)}/variables/${enc(varName)}")
}
