package com.prism.githubclient.api

import com.prism.githubclient.core.FinalTailLogic
import com.prism.githubclient.core.Json
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.net.ApiException
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Codespaces 与 Codespaces/Dependabot Secrets（v0.20.0 长尾第 5 批）。
 *
 * - Codespaces 实例：用户级列表/详情/启停/删除/导出、仓库级列表/创建/机器类型、
 *   组织级列表。编辑器本身不在应用内，跳 github.com 官方页打开。
 * - Secrets 三个作用域：用户 Codespaces、组织 Codespaces、仓库/组织 Dependabot。
 *   明文纪律同 SecretsApi：CharArray 进、sealed box 加密、明文字节用后清零、
 *   不入日志不落盘；列表只回名称与时间，值不可读回。
 * - 权限：Codespaces 需 codespace 权限，组织面需组织管理员；无权限服务端
 *   403/404 原样上抛，UI 如实标注。
 */

// ---------------------------------------------------------------- Codespaces 实例

data class Codespace(
    val name: String,
    val displayName: String?,
    val state: String?,
    val repoFullName: String?,
    val branch: String?,
    val machine: String?,
    val location: String?,
    val createdAt: String?,
    val lastUsedAt: String?,
    val idleTimeoutMinutes: Long?,
    val retentionExpiresAt: String?,
    val webUrl: String?,
)

internal fun parseCodespace(o: Json.Obj): Codespace = Codespace(
    name = o.str("name") ?: "",
    displayName = o.str("display_name"),
    state = o.str("state"),
    repoFullName = o.obj("repository")?.str("full_name"),
    branch = o.obj("git_status")?.str("ref"),
    machine = o.obj("machine")?.str("display_name") ?: o.obj("machine")?.str("name"),
    location = o.str("location"),
    createdAt = o.str("created_at"),
    lastUsedAt = o.str("last_used_at"),
    idleTimeoutMinutes = o.long("idle_timeout_minutes"),
    retentionExpiresAt = o.str("retention_expires_at"),
    webUrl = o.str("web_url"),
)

private fun parseCodespaces(j: Json): List<Codespace> =
    (j as? Json.Obj)?.arr("codespaces")
        ?.mapNotNull { (it as? Json.Obj)?.let(::parseCodespace) } ?: emptyList()

/** GET /user/codespaces，我的全部 Codespaces。 */
fun GithubApi.myCodespaces(): List<Codespace> {
    val (j, _) = getJson("https://api.github.com/user/codespaces?per_page=100")
    return parseCodespaces(j)
}

/** GET /user/codespaces/{codespace_name}，单个详情。 */
fun GithubApi.codespace(name: String): Codespace {
    val (j, _) = getJson("https://api.github.com/user/codespaces/${enc(name)}")
    return parseCodespace(j as Json.Obj)
}

/** POST /user/codespaces/{codespace_name}/start，启动已停止的实例。 */
fun GithubApi.startCodespace(name: String): Codespace {
    val j = postJson(
        "https://api.github.com/user/codespaces/${enc(name)}/start", Json.objOf(),
    )
    return parseCodespace(j as Json.Obj)
}

/** POST /user/codespaces/{codespace_name}/stop，停止运行中的实例。 */
fun GithubApi.stopCodespace(name: String): Codespace {
    val j = postJson(
        "https://api.github.com/user/codespaces/${enc(name)}/stop", Json.objOf(),
    )
    return parseCodespace(j as Json.Obj)
}

/** DELETE /user/codespaces/{codespace_name}，删除实例（未提交改动一并丢失）。 */
fun GithubApi.deleteCodespace(name: String) {
    deleteJson("https://api.github.com/user/codespaces/${enc(name)}")
}

/** POST /user/codespaces/{codespace_name}/exports，导出未提交改动为分支，返回导出 id。 */
fun GithubApi.exportCodespace(name: String): Long {
    val j = postJson(
        "https://api.github.com/user/codespaces/${enc(name)}/exports", Json.objOf(),
    )
    return (j as? Json.Obj)?.long("id") ?: throw ApiException(0, "导出响应缺 id")
}

/** GET /user/codespaces/{codespace_name}/exports/{export_id}，导出状态。 */
fun GithubApi.codespaceExport(name: String, exportId: Long): Json.Obj {
    val (j, _) = getJson(
        "https://api.github.com/user/codespaces/${enc(name)}/exports/$exportId"
    )
    return j as Json.Obj
}

/** GET /repos/{o}/{r}/codespaces，本仓库的 Codespaces（需仓库写权限看全部）。 */
fun GithubApi.repoCodespaces(owner: String, name: String): List<Codespace> {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/codespaces?per_page=100"
    )
    return parseCodespaces(j)
}

data class CodespaceMachine(
    val name: String,
    val displayName: String?,
    val os: String?,
    val storageGb: Long?,
    val memoryGb: Long?,
    val cpus: Long?,
    val prebuildAvailability: String?,
)

/** GET /repos/{o}/{r}/codespaces/machines，该仓库可用的机器类型。 */
fun GithubApi.repoCodespaceMachines(owner: String, name: String): List<CodespaceMachine> {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/codespaces/machines"
    )
    return (j as? Json.Obj)?.arr("machines")?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            CodespaceMachine(
                name = o.str("name") ?: return@let null,
                displayName = o.str("display_name"),
                os = o.str("operating_system"),
                storageGb = o.long("storage_in_bytes")?.let { it / (1024L * 1024 * 1024) },
                memoryGb = o.long("memory_in_bytes")?.let { it / (1024L * 1024 * 1024) },
                cpus = o.long("cpus"),
                prebuildAvailability = o.str("prebuild_availability"),
            )
        }
    } ?: emptyList()
}

/**
 * POST /repos/{o}/{r}/codespaces，在仓库创建 Codespace。
 * [ref] 分支/标签/sha（空=默认分支），[machine] 机器名（空=默认），
 * [location] 区域（空=自动），[devcontainerPath] devcontainer 配置路径。
 */
fun GithubApi.createRepoCodespace(
    owner: String, name: String,
    ref: String? = null,
    machine: String? = null,
    location: String? = null,
    displayName: String? = null,
    devcontainerPath: String? = null,
    idleTimeoutMinutes: Int? = null,
    retentionPeriodMinutes: Int? = null,
): Codespace {
    FinalTailLogic.validateCodespaceCreate(ref, idleTimeoutMinutes, retentionPeriodMinutes)
        ?.let { throw IllegalArgumentException(it) }
    val j = postJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/codespaces",
        Json.objOf(
            "ref" to ref?.takeIf { it.isNotBlank() },
            "machine" to machine?.takeIf { it.isNotBlank() },
            "location" to location?.takeIf { it.isNotBlank() },
            "display_name" to displayName?.takeIf { it.isNotBlank() },
            "devcontainer_path" to devcontainerPath?.takeIf { it.isNotBlank() },
            "idle_timeout_minutes" to idleTimeoutMinutes,
            "retention_period_minutes" to retentionPeriodMinutes,
        ),
    )
    return parseCodespace(j as Json.Obj)
}

/** GET /orgs/{org}/codespaces，组织内全部 Codespaces（需组织管理员）。 */
fun GithubApi.orgCodespaces(org: String): List<Codespace> {
    val (j, _) = getJson(
        "https://api.github.com/orgs/${enc(org)}/codespaces?per_page=100"
    )
    return parseCodespaces(j)
}

// ---------------------------------------------------------------- Secrets 通用（sealed box）

/** CharArray → UTF-8 字节，不经 String；编码器内部缓冲一并清零。 */
internal fun CharArray.toUtf8BytesFinal(): ByteArray {
    val buf = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(this))
    val out = ByteArray(buf.remaining())
    buf.get(out)
    if (buf.hasArray()) buf.array().fill(0)
    return out
}

/**
 * 通用作用域 Secret 写入：GET {base}/public-key → sealed box → PUT {base}/{name}。
 * [extra] 为附加字段（visibility/selected_repository_ids 等），null 值不传。
 * [value] 由调用方清零；本函数明文字节副本用后清零。
 */
internal fun GithubApi.putScopedSecret(
    base: String, secretName: String, value: CharArray,
    extra: Map<String, Any?> = emptyMap(),
) {
    SecretNames.validate(secretName)?.let { throw IllegalArgumentException(it) }
    val (j, _) = getJson("$base/public-key")
    val o = j as? Json.Obj ?: throw ApiException(0, "公钥响应异常")
    val keyId = o.str("key_id") ?: throw ApiException(0, "公钥响应缺 key_id")
    val keyB64 = o.str("key") ?: throw ApiException(0, "公钥响应缺 key")
    val pub = Base64.getDecoder().decode(keyB64)
    val plain = value.toUtf8BytesFinal()
    try {
        val sealed = SealedBox.seal(plain, pub)
        val fields = LinkedHashMap<String, Any?>()
        fields["encrypted_value"] = Base64.getEncoder().encodeToString(sealed)
        fields["key_id"] = keyId
        fields.putAll(extra)
        putJson(
            "$base/${enc(secretName)}",
            Json.Obj(LinkedHashMap(fields.filterValues { it != null }
                .mapValues { Json.of(it.value) })),
        )
    } finally {
        plain.fill(0)
    }
}

/** 通用作用域 Secrets 列表：{total_count, secrets} 分页拉全。 */
internal fun GithubApi.listScopedSecrets(base: String): List<SecretInfo> {
    val out = mutableListOf<SecretInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("$base?per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr("secrets").mapNotNull { s ->
            (s as? Json.Obj)?.let {
                val n = it.str("name") ?: return@let null
                SecretInfo(n, it.str("created_at"), it.str("updated_at"))
            }
        }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

data class OrgScopedSecret(
    val name: String,
    val visibility: String?,
    val createdAt: String?,
    val updatedAt: String?,
)

internal fun parseOrgScopedSecret(o: Json.Obj): OrgScopedSecret? {
    val n = o.str("name") ?: return null
    return OrgScopedSecret(n, o.str("visibility"), o.str("created_at"), o.str("updated_at"))
}

/** 组织作用域 Secrets 列表（带 visibility）。 */
internal fun GithubApi.listOrgScopedSecrets(base: String): List<OrgScopedSecret> {
    val out = mutableListOf<OrgScopedSecret>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson("$base?per_page=100&page=$page")
        val o = j as? Json.Obj ?: break
        val items = o.arr("secrets").mapNotNull {
            (it as? Json.Obj)?.let(::parseOrgScopedSecret)
        }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

// ---------------------------------------------------------------- 用户 Codespaces Secrets

private const val USER_CS_SECRETS = "https://api.github.com/user/codespaces/secrets"

/** GET /user/codespaces/secrets，我的 Codespaces Secrets（只回名称与时间）。 */
fun GithubApi.userCodespaceSecrets(): List<SecretInfo> = listScopedSecrets(USER_CS_SECRETS)

/** GET /user/codespaces/secrets/{name}，单个详情；不存在 404 -> null。 */
fun GithubApi.userCodespaceSecret(name: String): SecretInfo? = try {
    val (j, _) = getJson("$USER_CS_SECRETS/${enc(name)}")
    (j as? Json.Obj)?.let {
        SecretInfo(it.str("name") ?: name, it.str("created_at"), it.str("updated_at"))
    }
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/**
 * PUT /user/codespaces/secrets/{name}。
 * [selectedRepoIds] 为该 Secret 可见的仓库 ID（空=全部仓库可用）。
 */
fun GithubApi.putUserCodespaceSecret(
    name: String, value: CharArray, selectedRepoIds: List<Long> = emptyList(),
) {
    if (selectedRepoIds.any { it <= 0 }) throw IllegalArgumentException("仓库 ID 须为正数")
    putScopedSecret(
        USER_CS_SECRETS, name, value,
        mapOf("selected_repository_ids" to selectedRepoIds.takeIf { it.isNotEmpty() }),
    )
}

/** DELETE /user/codespaces/secrets/{name}。 */
fun GithubApi.deleteUserCodespaceSecret(name: String) {
    deleteJson("$USER_CS_SECRETS/${enc(name)}")
}

// ---------------------------------------------------------------- 组织 Codespaces Secrets

private fun GithubApi.orgCsSecretsBase(org: String): String =
    "https://api.github.com/orgs/${enc(org)}/codespaces/secrets"

/** GET /orgs/{org}/codespaces/secrets（需组织管理员）。 */
fun GithubApi.orgCodespaceSecrets(org: String): List<OrgScopedSecret> =
    listOrgScopedSecrets(orgCsSecretsBase(org))

/** GET /orgs/{org}/codespaces/secrets/{name}；不存在 404 -> null。 */
fun GithubApi.orgCodespaceSecret(org: String, name: String): OrgScopedSecret? = try {
    val (j, _) = getJson("${orgCsSecretsBase(org)}/${enc(name)}")
    (j as? Json.Obj)?.let(::parseOrgScopedSecret)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /orgs/{org}/codespaces/secrets/{name}，visibility all/private/selected。 */
fun GithubApi.putOrgCodespaceSecret(
    org: String, name: String, value: CharArray,
    visibility: String, selectedRepoIds: List<Long> = emptyList(),
) {
    FinalTailLogic.validateSecretVisibility(visibility, selectedRepoIds)
        ?.let { throw IllegalArgumentException(it) }
    putScopedSecret(
        orgCsSecretsBase(org), name, value,
        mapOf(
            "visibility" to visibility,
            "selected_repository_ids" to
                selectedRepoIds.takeIf { visibility == "selected" },
        ),
    )
}

/** DELETE /orgs/{org}/codespaces/secrets/{name}。 */
fun GithubApi.deleteOrgCodespaceSecret(org: String, name: String) {
    deleteJson("${orgCsSecretsBase(org)}/${enc(name)}")
}

/** GET /orgs/{org}/codespaces/secrets/{name}/repositories，selected 可见仓。 */
fun GithubApi.orgCodespaceSecretRepos(org: String, name: String): List<Repo> {
    val (j, _) = getJson("${orgCsSecretsBase(org)}/${enc(name)}/repositories?per_page=100")
    return (j as? Json.Obj)?.arr("repositories")
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) } ?: emptyList()
}

/** PUT /orgs/{org}/codespaces/secrets/{name}/repositories，整表替换可见仓。 */
fun GithubApi.setOrgCodespaceSecretRepos(org: String, name: String, repoIds: List<Long>) {
    putJson(
        "${orgCsSecretsBase(org)}/${enc(name)}/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT /orgs/{org}/codespaces/secrets/{name}/repositories/{repository_id}，追加可见仓。 */
fun GithubApi.addOrgCodespaceSecretRepo(org: String, name: String, repoId: Long) {
    putJson("${orgCsSecretsBase(org)}/${enc(name)}/repositories/$repoId", null)
}

/** DELETE /orgs/{org}/codespaces/secrets/{name}/repositories/{repository_id}，移除可见仓。 */
fun GithubApi.removeOrgCodespaceSecretRepo(org: String, name: String, repoId: Long) {
    deleteJson("${orgCsSecretsBase(org)}/${enc(name)}/repositories/$repoId")
}

// ---------------------------------------------------------------- Dependabot Secrets（仓库 + 组织）

private fun GithubApi.repoDependabotSecretsBase(owner: String, name: String): String =
    "https://api.github.com/repos/${enc(owner)}/${enc(name)}/dependabot/secrets"

/** GET /repos/{o}/{r}/dependabot/secrets。 */
fun GithubApi.repoDependabotSecrets(owner: String, name: String): List<SecretInfo> =
    listScopedSecrets(repoDependabotSecretsBase(owner, name))

/** GET /repos/{o}/{r}/dependabot/secrets/{name}；不存在 404 -> null。 */
fun GithubApi.repoDependabotSecret(owner: String, name: String, secretName: String): SecretInfo? =
    try {
        val (j, _) = getJson("${repoDependabotSecretsBase(owner, name)}/${enc(secretName)}")
        (j as? Json.Obj)?.let {
            SecretInfo(it.str("name") ?: secretName, it.str("created_at"), it.str("updated_at"))
        }
    } catch (e: ApiException) {
        if (e.status == 404) null else throw e
    }

/** PUT /repos/{o}/{r}/dependabot/secrets/{name}（sealed box 加密上传）。 */
fun GithubApi.putRepoDependabotSecret(
    owner: String, name: String, secretName: String, value: CharArray,
) {
    putScopedSecret(repoDependabotSecretsBase(owner, name), secretName, value)
}

/** DELETE /repos/{o}/{r}/dependabot/secrets/{name}。 */
fun GithubApi.deleteRepoDependabotSecret(owner: String, name: String, secretName: String) {
    deleteJson("${repoDependabotSecretsBase(owner, name)}/${enc(secretName)}")
}

private fun GithubApi.orgDependabotSecretsBase(org: String): String =
    "https://api.github.com/orgs/${enc(org)}/dependabot/secrets"

/** GET /orgs/{org}/dependabot/secrets（需组织管理员）。 */
fun GithubApi.orgDependabotSecrets(org: String): List<OrgScopedSecret> =
    listOrgScopedSecrets(orgDependabotSecretsBase(org))

/** GET /orgs/{org}/dependabot/secrets/{name}；不存在 404 -> null。 */
fun GithubApi.orgDependabotSecret(org: String, name: String): OrgScopedSecret? = try {
    val (j, _) = getJson("${orgDependabotSecretsBase(org)}/${enc(name)}")
    (j as? Json.Obj)?.let(::parseOrgScopedSecret)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /orgs/{org}/dependabot/secrets/{name}，visibility all/private/selected。 */
fun GithubApi.putOrgDependabotSecret(
    org: String, name: String, value: CharArray,
    visibility: String, selectedRepoIds: List<Long> = emptyList(),
) {
    FinalTailLogic.validateSecretVisibility(visibility, selectedRepoIds)
        ?.let { throw IllegalArgumentException(it) }
    putScopedSecret(
        orgDependabotSecretsBase(org), name, value,
        mapOf(
            "visibility" to visibility,
            "selected_repository_ids" to
                selectedRepoIds.takeIf { visibility == "selected" },
        ),
    )
}

/** DELETE /orgs/{org}/dependabot/secrets/{name}。 */
fun GithubApi.deleteOrgDependabotSecret(org: String, name: String) {
    deleteJson("${orgDependabotSecretsBase(org)}/${enc(name)}")
}

/** GET /orgs/{org}/dependabot/secrets/{name}/repositories，selected 可见仓。 */
fun GithubApi.orgDependabotSecretRepos(org: String, name: String): List<Repo> {
    val (j, _) = getJson("${orgDependabotSecretsBase(org)}/${enc(name)}/repositories?per_page=100")
    return (j as? Json.Obj)?.arr("repositories")
        ?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) } ?: emptyList()
}

/** PUT /orgs/{org}/dependabot/secrets/{name}/repositories，整表替换可见仓。 */
fun GithubApi.setOrgDependabotSecretRepos(org: String, name: String, repoIds: List<Long>) {
    putJson(
        "${orgDependabotSecretsBase(org)}/${enc(name)}/repositories",
        Json.objOf("selected_repository_ids" to repoIds),
    )
}

/** PUT /orgs/{org}/dependabot/secrets/{name}/repositories/{repository_id}，追加可见仓。 */
fun GithubApi.addOrgDependabotSecretRepo(org: String, name: String, repoId: Long) {
    putJson("${orgDependabotSecretsBase(org)}/${enc(name)}/repositories/$repoId", null)
}

/** DELETE /orgs/{org}/dependabot/secrets/{name}/repositories/{repository_id}，移除可见仓。 */
fun GithubApi.removeOrgDependabotSecretRepo(org: String, name: String, repoId: Long) {
    deleteJson("${orgDependabotSecretsBase(org)}/${enc(name)}/repositories/$repoId")
}
