package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.core.UserSocialLogic
import com.prism.githubclient.net.ApiException
import java.util.Base64

/**
 * 用户与社交长尾（v0.19.0）：封锁 / 邮箱 / 社交账号 / SSH·GPG·签名密钥 /
 * 仓库邀请 / Packages / 账单用量 / 通知标完成与线程订阅 / 订阅列表 /
 * Gist 评论改删与提交历史 / 全站事件与 Feed / 自定义 Lists /
 * Discussions 搜索 / 赞助只读 / 撤销应用授权 / 趋势近似。
 *
 * 敏感口径（邮箱、密钥、账单、Feed、邀请）：
 * - 读取走 requestRaw，不进页面缓存、不落盘；缓存遍抛 CacheMiss 由 SWR 兜底。
 * - 模型只带必要字段：密钥只带指纹/标题/时间，不带 raw_key 全文；
 *   GPG 不带 raw_key 与邮箱明细；Feed 不带含令牌的私有订阅 URL。
 * - 写入由 UI 二次确认；明文只在内存发送，不打日志。
 * 权限不足时服务端回 403/404，原样上抛，UI 如实标注，不吞错。
 */

// ---------------------------------------------------------------- 封锁

/** GET /user/blocks。 */
fun GithubApi.blockedUsers(page: Int = 1): List<User> {
    val (j, _) = getJson("https://api.github.com/user/blocks?per_page=50&page=$page")
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::user) }
        ?: emptyList()
}

/** GET /user/blocks/{username}：已封锁 204、未封锁 404。 */
fun GithubApi.isBlocked(username: String): Boolean = try {
    requestRaw("GET", "https://api.github.com/user/blocks/${enc(username)}")
    true
} catch (e: ApiException) {
    if (e.status == 404) false else throw e
}

/** PUT /user/blocks/{username}。 */
fun GithubApi.blockUser(username: String) {
    putJson("https://api.github.com/user/blocks/${enc(username)}", null)
}

/** DELETE /user/blocks/{username}。 */
fun GithubApi.unblockUser(username: String) {
    deleteJson("https://api.github.com/user/blocks/${enc(username)}")
}

// ---------------------------------------------------------------- 邮箱（敏感：不进缓存）

data class UserEmail(
    val email: String,
    val primary: Boolean,
    val verified: Boolean,
    val visibility: String?,
)

private fun parseEmails(j: Json): List<UserEmail> =
    (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            UserEmail(
                email = o.str("email") ?: return@let null,
                primary = o.bool("primary") ?: false,
                verified = o.bool("verified") ?: false,
                visibility = o.str("visibility"),
            )
        }
    } ?: emptyList()

/** GET /user/emails（不进页面缓存）。需 user:email 权限。 */
fun GithubApi.myEmails(): List<UserEmail> {
    val resp = requestRaw("GET", "https://api.github.com/user/emails?per_page=100")
    return parseEmails(Json.parse(resp.bodyText()))
}

/** POST /user/emails，添加后服务端发验证邮件。 */
fun GithubApi.addEmails(emails: List<String>): List<UserEmail> {
    val j = postJson(
        "https://api.github.com/user/emails",
        Json.objOf("emails" to emails),
    )
    return parseEmails(j)
}

/** DELETE /user/emails（body 带 emails 数组）。主邮箱/已验证邮箱服务端可能拒绝。 */
fun GithubApi.deleteEmails(emails: List<String>) {
    deleteJson(
        "https://api.github.com/user/emails",
        Json.objOf("emails" to emails),
    )
}

/**
 * PATCH /user/email/visibility：visibility 取 public / private，
 * 控制主邮箱是否公开显示。返回更新后的邮箱列表。
 */
fun GithubApi.setEmailVisibility(visibility: String): List<UserEmail> {
    require(visibility == "public" || visibility == "private") { "visibility 须为 public/private" }
    val j = patchJson(
        "https://api.github.com/user/email/visibility",
        Json.objOf("visibility" to visibility),
    )
    return parseEmails(j)
}

// ---------------------------------------------------------------- 社交账号链接

data class SocialAccount(val provider: String, val url: String)

private fun parseSocialAccounts(j: Json): List<SocialAccount> =
    (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            SocialAccount(
                provider = o.str("provider") ?: "generic",
                url = o.str("url") ?: return@let null,
            )
        }
    } ?: emptyList()

/** GET /user/social_accounts。 */
fun GithubApi.mySocialAccounts(): List<SocialAccount> {
    val (j, _) = getJson("https://api.github.com/user/social_accounts?per_page=100")
    return parseSocialAccounts(j)
}

/** GET /users/{username}/social_accounts（他人公开社交链接）。 */
fun GithubApi.socialAccountsOf(username: String): List<SocialAccount> {
    val (j, _) = getJson(
        "https://api.github.com/users/${enc(username)}/social_accounts?per_page=100"
    )
    return parseSocialAccounts(j)
}

/** POST /user/social_accounts（account_urls 数组，一次可加多条）。 */
fun GithubApi.addSocialAccounts(urls: List<String>): List<SocialAccount> {
    val j = postJson(
        "https://api.github.com/user/social_accounts",
        Json.objOf("account_urls" to urls),
    )
    return parseSocialAccounts(j)
}

/** DELETE /user/social_accounts（body 带 account_urls 数组）。 */
fun GithubApi.deleteSocialAccounts(urls: List<String>) {
    deleteJson(
        "https://api.github.com/user/social_accounts",
        Json.objOf("account_urls" to urls),
    )
}

// ---------------------------------------------------------------- SSH 认证密钥（敏感：只带指纹）

data class SshKeyInfo(
    val id: Long,
    val title: String,
    val fingerprint: String?,
    val createdAt: String?,
    val lastUsed: String?,
    val readOnly: Boolean?,
)

private fun parseSshKey(o: Json.Obj) = SshKeyInfo(
    id = o.long("id") ?: 0,
    title = o.str("title") ?: "",
    // 服务端不回指纹时由 key 字段本地算；全文不进模型、不展示
    fingerprint = o.str("key")?.let { UserSocialLogic.sshFingerprint(it) },
    createdAt = o.str("created_at"),
    lastUsed = o.str("last_used"),
    readOnly = o.bool("read_only"),
)

/** GET /user/keys（不进页面缓存）。 */
fun GithubApi.mySshKeys(): List<SshKeyInfo> {
    val resp = requestRaw("GET", "https://api.github.com/user/keys?per_page=100")
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseSshKey) }
        ?: emptyList()
}

/** GET /user/keys/{key_id}（不进页面缓存）。 */
fun GithubApi.mySshKey(keyId: Long): SshKeyInfo {
    val resp = requestRaw("GET", "https://api.github.com/user/keys/$keyId")
    return parseSshKey(Json.parse(resp.bodyText()) as Json.Obj)
}

/** POST /user/keys。公钥明文只发送一次，不落盘。 */
fun GithubApi.addSshKey(title: String, key: String): SshKeyInfo {
    val j = postJson(
        "https://api.github.com/user/keys",
        Json.objOf("title" to title, "key" to key.trim()),
    )
    return parseSshKey(j as Json.Obj)
}

/** DELETE /user/keys/{key_id}。 */
fun GithubApi.deleteSshKey(keyId: Long) {
    deleteJson("https://api.github.com/user/keys/$keyId")
}

// ---------------------------------------------------------------- GPG 密钥（敏感：不带 raw_key/邮箱明细）

data class GpgKeyInfo(
    val id: Long,
    val name: String?,
    val keyId: String?,
    val fingerprint: String?,
    val canSign: Boolean,
    val canEncryptComms: Boolean,
    val canEncryptStorage: Boolean,
    val canCertify: Boolean,
    val createdAt: String?,
    val expiresAt: String?,
    val emailCount: Int,
)

private fun parseGpgKey(o: Json.Obj) = GpgKeyInfo(
    id = o.long("id") ?: 0,
    name = o.str("name"),
    keyId = o.str("key_id"),
    fingerprint = o.str("fingerprint") ?: o.obj("primary_key")?.str("fingerprint"),
    canSign = o.bool("can_sign") ?: false,
    canEncryptComms = o.bool("can_encrypt_comms") ?: false,
    canEncryptStorage = o.bool("can_encrypt_storage") ?: false,
    canCertify = o.bool("can_certify") ?: false,
    createdAt = o.str("created_at"),
    expiresAt = o.str("expires_at"),
    // 邮箱明细不进模型，只记个数
    emailCount = o.arr("emails").size,
)

/** GET /user/gpg_keys（不进页面缓存）。 */
fun GithubApi.myGpgKeys(): List<GpgKeyInfo> {
    val resp = requestRaw("GET", "https://api.github.com/user/gpg_keys?per_page=100")
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseGpgKey) }
        ?: emptyList()
}

/** GET /user/gpg_keys/{gpg_key_id}（不进页面缓存）。 */
fun GithubApi.myGpgKey(gpgKeyId: Long): GpgKeyInfo {
    val resp = requestRaw("GET", "https://api.github.com/user/gpg_keys/$gpgKeyId")
    return parseGpgKey(Json.parse(resp.bodyText()) as Json.Obj)
}

/** POST /user/gpg_keys。公钥块明文只发送一次，不落盘。 */
fun GithubApi.addGpgKey(name: String?, armoredPublicKey: String): GpgKeyInfo {
    val j = postJson(
        "https://api.github.com/user/gpg_keys",
        Json.objOf(
            "name" to name?.takeIf { it.isNotBlank() },
            "armored_public_key" to armoredPublicKey.trim(),
        ),
    )
    return parseGpgKey(j as Json.Obj)
}

/** DELETE /user/gpg_keys/{gpg_key_id}。 */
fun GithubApi.deleteGpgKey(gpgKeyId: Long) {
    deleteJson("https://api.github.com/user/gpg_keys/$gpgKeyId")
}

// ---------------------------------------------------------------- SSH 签名密钥（敏感：只带指纹）

/** GET /user/ssh_signing_keys（不进页面缓存）。模型复用 [SshKeyInfo]。 */
fun GithubApi.mySshSigningKeys(): List<SshKeyInfo> {
    val resp = requestRaw("GET", "https://api.github.com/user/ssh_signing_keys?per_page=100")
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(::parseSshKey) }
        ?: emptyList()
}

/** GET /user/ssh_signing_keys/{ssh_signing_key_id}（不进页面缓存）。 */
fun GithubApi.mySshSigningKey(keyId: Long): SshKeyInfo {
    val resp = requestRaw("GET", "https://api.github.com/user/ssh_signing_keys/$keyId")
    return parseSshKey(Json.parse(resp.bodyText()) as Json.Obj)
}

/** POST /user/ssh_signing_keys。公钥明文只发送一次，不落盘。 */
fun GithubApi.addSshSigningKey(title: String, key: String): SshKeyInfo {
    val j = postJson(
        "https://api.github.com/user/ssh_signing_keys",
        Json.objOf("title" to title, "key" to key.trim()),
    )
    return parseSshKey(j as Json.Obj)
}

/** DELETE /user/ssh_signing_keys/{ssh_signing_key_id}。 */
fun GithubApi.deleteSshSigningKey(keyId: Long) {
    deleteJson("https://api.github.com/user/ssh_signing_keys/$keyId")
}

// ---------------------------------------------------------------- 仓库邀请（被邀请方）

data class RepoInvitation(
    val id: Long,
    val repoFullName: String,
    val inviter: String,
    val permission: String?,
    val createdAt: String?,
    val expired: Boolean,
)

/** GET /user/repository_invitations（不进页面缓存，含邀请关系）。 */
fun GithubApi.myRepoInvitations(): List<RepoInvitation> {
    val resp = requestRaw(
        "GET", "https://api.github.com/user/repository_invitations?per_page=100"
    )
    val j = Json.parse(resp.bodyText())
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            RepoInvitation(
                id = o.long("id") ?: 0,
                repoFullName = o.obj("repository")?.str("full_name") ?: "",
                inviter = o.obj("inviter")?.str("login") ?: "",
                permission = o.str("permissions") ?: o.str("permission"),
                createdAt = o.str("created_at"),
                expired = o.bool("expired") ?: false,
            )
        }
    } ?: emptyList()
}

/** PATCH /user/repository_invitations/{invitation_id}，接受邀请。 */
fun GithubApi.acceptRepoInvitation(invitationId: Long) {
    patchJson(
        "https://api.github.com/user/repository_invitations/$invitationId",
        Json.objOf(),
    )
}

/** DELETE /user/repository_invitations/{invitation_id}，拒绝邀请。 */
fun GithubApi.declineRepoInvitation(invitationId: Long) {
    deleteJson("https://api.github.com/user/repository_invitations/$invitationId")
}

// ---------------------------------------------------------------- 我的 Packages

data class PackageInfo(
    val id: Long,
    val name: String,
    val packageType: String,
    val visibility: String?,
    val versionCount: Long?,
    val createdAt: String?,
    val updatedAt: String?,
    val repoFullName: String?,
)

/**
 * GET /user/packages?package_type=...。类型必填（npm/maven/rubygems/
 * docker/nuget/container），visibility 可选 public/private。
 */
fun GithubApi.myPackages(packageType: String, visibility: String? = null): List<PackageInfo> {
    val vis = visibility?.let { "&visibility=${enc(it)}" } ?: ""
    val (j, _) = getJson(
        "https://api.github.com/user/packages?package_type=${enc(packageType)}$vis&per_page=100"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            PackageInfo(
                id = o.long("id") ?: 0,
                name = o.str("name") ?: "",
                packageType = o.str("package_type") ?: packageType,
                visibility = o.str("visibility"),
                versionCount = o.long("version_count"),
                createdAt = o.str("created_at"),
                updatedAt = o.str("updated_at"),
                repoFullName = o.obj("repository")?.str("full_name"),
            )
        }
    } ?: emptyList()
}

// ---------------------------------------------------------------- 账单用量只读（敏感：不进缓存）

/**
 * GET /users/{username}/settings/billing/{kind}，kind 取
 * actions / packages / shared-storage / usage。
 * 只读用量；付款方式/套餐变更无公开 API（跳网页）。
 * 返回原始对象由 UI 按字段展示（未知字段原样，不编造）。
 */
fun GithubApi.userBilling(username: String, kind: String): Json.Obj {
    require(kind in listOf("actions", "packages", "shared-storage", "usage")) {
        "未知账单类型：$kind"
    }
    val resp = requestRaw(
        "GET",
        "https://api.github.com/users/${enc(username)}/settings/billing/$kind",
    )
    return Json.parse(resp.bodyText()) as? Json.Obj ?: Json.objOf()
}

// ---------------------------------------------------------------- 通知标完成 / 线程订阅

/** DELETE /notifications/threads/{thread_id}，标为完成（done，从收件箱移除）。 */
fun GithubApi.markNotificationDone(threadId: String) {
    deleteJson("https://api.github.com/notifications/threads/${enc(threadId)}")
}

data class ThreadSubscription(val subscribed: Boolean, val ignored: Boolean, val reason: String?)

/** GET /notifications/threads/{thread_id}/subscription；无订阅记录回 null。 */
fun GithubApi.threadSubscription(threadId: String): ThreadSubscription? = try {
    val (j, _) = getJson(
        "https://api.github.com/notifications/threads/${enc(threadId)}/subscription"
    )
    (j as? Json.Obj)?.let { o ->
        ThreadSubscription(
            subscribed = o.bool("subscribed") ?: false,
            ignored = o.bool("ignored") ?: false,
            reason = o.str("reason"),
        )
    }
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /notifications/threads/{thread_id}/subscription，ignored=true 静音。 */
fun GithubApi.setThreadSubscription(threadId: String, ignored: Boolean) {
    putJson(
        "https://api.github.com/notifications/threads/${enc(threadId)}/subscription",
        Json.objOf("ignored" to ignored),
    )
}

/** DELETE /notifications/threads/{thread_id}/subscription，取消线程订阅。 */
fun GithubApi.deleteThreadSubscription(threadId: String) {
    deleteJson(
        "https://api.github.com/notifications/threads/${enc(threadId)}/subscription"
    )
}

// ---------------------------------------------------------------- 订阅仓库列表

/** GET /user/subscriptions（我订阅/watch 的仓库）。 */
fun GithubApi.mySubscriptions(page: Int = 1): List<Repo> {
    val (j, _) = getJson(
        "https://api.github.com/user/subscriptions?per_page=50&page=$page"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: emptyList()
}

/** GET /user/subscriptions/{owner}/{repo}：已订阅回对象，未订阅 null。 */
fun GithubApi.mySubscriptionOf(owner: String, name: String): ThreadSubscription? = try {
    val (j, _) = getJson(
        "https://api.github.com/user/subscriptions/${enc(owner)}/${enc(name)}"
    )
    (j as? Json.Obj)?.let { o ->
        ThreadSubscription(
            subscribed = o.bool("subscribed") ?: false,
            ignored = o.bool("ignored") ?: false,
            reason = o.str("reason"),
        )
    }
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** PUT /user/subscriptions/{owner}/{repo}，订阅（ignored=true 静音）。 */
fun GithubApi.setMySubscription(owner: String, name: String, ignored: Boolean) {
    putJson(
        "https://api.github.com/user/subscriptions/${enc(owner)}/${enc(name)}",
        Json.objOf("ignored" to ignored),
    )
}

/** DELETE /user/subscriptions/{owner}/{repo}，取消订阅。 */
fun GithubApi.deleteMySubscription(owner: String, name: String) {
    deleteJson("https://api.github.com/user/subscriptions/${enc(owner)}/${enc(name)}")
}

// ---------------------------------------------------------------- Gist 评论改删 / 提交历史

/** PATCH /gists/{gist_id}/comments/{comment_id}（只能改自己的）。 */
fun GithubApi.updateGistComment(gistId: String, commentId: Long, body: String): Comment {
    val j = patchJson(
        "https://api.github.com/gists/${enc(gistId)}/comments/$commentId",
        Json.objOf("body" to body),
    )
    return Parse.comment(j as Json.Obj)
}

/** DELETE /gists/{gist_id}/comments/{comment_id}（只能删自己的）。 */
fun GithubApi.deleteGistComment(gistId: String, commentId: Long) {
    deleteJson("https://api.github.com/gists/${enc(gistId)}/comments/$commentId")
}

data class GistCommit(
    val version: String,
    val committedAt: String?,
    val additions: Long,
    val deletions: Long,
    val author: String,
)

/** GET /gists/{gist_id}/commits，提交历史（版本/增删行）。 */
fun GithubApi.gistCommits(gistId: String): List<GistCommit> {
    val (j, _) = getJson("https://api.github.com/gists/${enc(gistId)}/commits?per_page=100")
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        (item as? Json.Obj)?.let { o ->
            val cs = o.obj("change_status")
            GistCommit(
                version = o.str("version") ?: "",
                committedAt = o.str("committed_at"),
                additions = cs?.long("additions") ?: 0,
                deletions = cs?.long("deletions") ?: 0,
                author = o.obj("user")?.str("login") ?: "",
            )
        }
    } ?: emptyList()
}

// ---------------------------------------------------------------- 全站事件 / Feed

/** GET /events，全站公开事件（限流严格，只取一页）。 */
fun GithubApi.publicEvents(page: Int = 1): List<EventItem> {
    val (j, _) = getJson("https://api.github.com/events?per_page=50&page=$page")
    return parseEvents(j)
}

/**
 * GET /feeds。响应含带令牌的私有订阅 URL——绝不展示/缓存/落盘，
 * 只回可用的 Feed 类型名列表（键名去 _url 后缀）。
 */
fun GithubApi.feedKinds(): List<String> {
    val resp = requestRaw("GET", "https://api.github.com/feeds")
    val o = Json.parse(resp.bodyText()) as? Json.Obj ?: return emptyList()
    return o.map.keys
        .filter { it.endsWith("_url") }
        .map { it.removeSuffix("_url") }
        .sorted()
}

// ---------------------------------------------------------------- 自定义 Lists（GraphQL）

data class UserListItem(val id: String, val label: String, val isRepo: Boolean)

data class UserListInfo(
    val id: String,
    val name: String,
    val description: String?,
    val isPrivate: Boolean,
    val itemCount: Long,
    val items: List<UserListItem>,
)

object UserListParse {
    fun list(o: Json.Obj): UserListInfo {
        val itemsObj = o.obj("items")
        val nodes = itemsObj?.arr("nodes") ?: emptyList()
        val items = mutableListOf<UserListItem>()
        for (n in nodes) {
            val node = n as? Json.Obj ?: continue
            val id = node.str("id") ?: continue
            val repo = node.str("nameWithOwner")
            val label = repo ?: node.str("login")?.let { "@$it" } ?: continue
            items.add(UserListItem(id, label, repo != null))
        }
        return UserListInfo(
            id = o.str("id") ?: "",
            name = o.str("name") ?: "",
            description = o.str("description"),
            isPrivate = o.bool("isPrivate") ?: false,
            itemCount = itemsObj?.long("totalCount") ?: items.size.toLong(),
            items = items,
        )
    }

    fun lists(data: Json.Obj): List<UserListInfo> =
        data.obj("viewer")?.obj("lists")?.arr("nodes")
            ?.mapNotNull { (it as? Json.Obj)?.let(::list) } ?: emptyList()
}

private const val USER_LIST_FIELDS =
    "id name description isPrivate items(first: 50) { totalCount nodes { " +
        "... on Repository { id nameWithOwner } ... on User { id login } } }"

/** GraphQL viewer.lists：我的自定义列表（含条目，前 50）。 */
fun GithubApi.myUserLists(): List<UserListInfo> {
    val data = graphql(
        """
        query {
          viewer { lists(first: 100) { nodes { $USER_LIST_FIELDS } } }
          ${com.prism.githubclient.core.GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent()
    )
    return UserListParse.lists(data)
}

/** GraphQL createUserList。 */
fun GithubApi.createUserList(name: String, description: String?, isPrivate: Boolean): String {
    val data = graphql(
        """
        mutation(${'$'}input: CreateUserListInput!) {
          createUserList(input: ${'$'}input) { list { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "name" to name,
            "description" to description?.takeIf { it.isNotBlank() },
            "isPrivate" to isPrivate,
        )),
    )
    return data.obj("createUserList")?.obj("list")?.str("id") ?: ""
}

/** GraphQL updateUserList。 */
fun GithubApi.updateUserList(
    listId: String, name: String, description: String?, isPrivate: Boolean,
) {
    graphql(
        """
        mutation(${'$'}input: UpdateUserListInput!) {
          updateUserList(input: ${'$'}input) { list { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "listId" to listId,
            "name" to name,
            "description" to description?.takeIf { it.isNotBlank() },
            "isPrivate" to isPrivate,
        )),
    )
}

/** GraphQL deleteUserList。 */
fun GithubApi.deleteUserList(listId: String) {
    graphql(
        """
        mutation(${'$'}input: DeleteUserListInput!) {
          deleteUserList(input: ${'$'}input) { clientMutationId }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf("listId" to listId)),
    )
}

/** GraphQL repository 节点 ID（Lists 增删条目需要）。 */
fun GithubApi.repoNodeId(owner: String, name: String): String {
    val data = graphql(
        """
        query(${'$'}owner: String!, ${'$'}name: String!) {
          repository(owner: ${'$'}owner, name: ${'$'}name) { id }
        }
        """.trimIndent(),
        Json.objOf("owner" to owner, "name" to name),
    )
    return data.obj("repository")?.str("id")
        ?: throw ApiException(404, "仓库 $owner/$name 不存在或无权访问")
}

/**
 * GraphQL updateUserListsForItem（整表替换）：把条目归属设为 [listIds] 全集。
 * 调用方须先算全集（见 UserSocialLogic.listsAfterToggle），防误清其他归属。
 */
fun GithubApi.setListsForItem(itemId: String, listIds: List<String>) {
    graphql(
        """
        mutation(${'$'}input: UpdateUserListsForItemInput!) {
          updateUserListsForItem(input: ${'$'}input) { lists { id } }
        }
        """.trimIndent(),
        Json.objOf("input" to Json.objOf(
            "itemId" to itemId,
            "listIds" to listIds,
        )),
    )
}

// ---------------------------------------------------------------- Discussions 搜索（GraphQL）

data class DiscussionHit(
    val number: Long,
    val title: String,
    val repoFullName: String,
    val author: String,
    val category: String?,
    val comments: Long,
    val createdAt: String?,
)

/** GraphQL search(type: DISCUSSION)。 */
fun GithubApi.searchDiscussions(query: String): List<DiscussionHit> {
    val data = graphql(
        """
        query(${'$'}q: String!) {
          search(query: ${'$'}q, type: DISCUSSION, first: 30) {
            nodes {
              ... on Discussion {
                number title createdAt
                author { login }
                category { name }
                comments { totalCount }
                repository { nameWithOwner }
              }
            }
          }
          ${com.prism.githubclient.core.GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("q" to query),
    )
    return data.obj("search")?.arr("nodes")?.mapNotNull { n ->
        (n as? Json.Obj)?.let { o ->
            if (o.str("title") == null) return@let null
            DiscussionHit(
                number = o.long("number") ?: 0,
                title = o.str("title") ?: "",
                repoFullName = o.obj("repository")?.str("nameWithOwner") ?: "",
                author = o.obj("author")?.str("login") ?: "",
                category = o.obj("category")?.str("name"),
                comments = o.obj("comments")?.long("totalCount") ?: 0,
                createdAt = o.str("createdAt"),
            )
        }
    } ?: emptyList()
}

// ---------------------------------------------------------------- 赞助只读（GraphQL）

data class SponsorTier(val name: String, val monthlyDollars: Long?, val oneTime: Boolean)

data class SponsorInfo(
    val login: String,
    val isSponsorable: Boolean,
    val viewerIsSponsoring: Boolean,
    val sponsorCount: Long?,
    val maintainerCount: Long?,
    val listingSlug: String?,
    val goalTitle: String?,
    val goalPercent: Long?,
    val tiers: List<SponsorTier>,
)

object SponsorParse {
    fun info(data: Json.Obj): SponsorInfo? {
        val u = data.obj("user") ?: return null
        val listing = u.obj("sponsorsListing")
        val goal = listing?.obj("activeGoal")
        return SponsorInfo(
            login = u.str("login") ?: "",
            isSponsorable = u.bool("isSponsorable") ?: false,
            viewerIsSponsoring = u.bool("viewerIsSponsoring") ?: false,
            sponsorCount = u.obj("sponsors")?.long("totalCount"),
            maintainerCount = u.obj("sponsorshipsAsMaintainer")?.long("totalCount"),
            listingSlug = listing?.str("slug"),
            goalTitle = goal?.str("title"),
            goalPercent = goal?.long("percentComplete"),
            tiers = listing?.obj("tiers")?.arr("nodes")?.mapNotNull { n ->
                (n as? Json.Obj)?.let { t ->
                    SponsorTier(
                        name = t.str("name") ?: "",
                        monthlyDollars = t.long("monthlyPriceInDollars"),
                        oneTime = t.bool("isOneTime") ?: false,
                    )
                }
            } ?: emptyList(),
        )
    }
}

/**
 * GraphQL 赞助只读：是否可赞助/我在赞助/赞助人数/目标/档位。
 * 成就（achievements）公开 GraphQL 无此字段，应用内不编造，跳网页看。
 */
fun GithubApi.sponsorInfo(login: String): SponsorInfo? {
    val data = graphql(
        """
        query(${'$'}login: String!) {
          user(login: ${'$'}login) {
            login isSponsorable viewerIsSponsoring
            sponsors { totalCount }
            sponsorshipsAsMaintainer { totalCount }
            sponsorsListing {
              slug
              activeGoal { title percentComplete }
              tiers(first: 20) { nodes { name monthlyPriceInDollars isOneTime } }
            }
          }
          ${com.prism.githubclient.core.GraphQL.RATE_LIMIT_FRAGMENT}
        }
        """.trimIndent(),
        Json.objOf("login" to login),
    )
    return SponsorParse.info(data)
}

// ---------------------------------------------------------------- 撤销应用授权

/**
 * DELETE /applications/{client_id}/token（撤销单个 OAuth token）或
 * /grant（撤销整个授权）。官方要求以 OAuth App 的 client_id:client_secret
 * 做 Basic 认证——client_secret 绝不能内置进应用，只能由 App 所有者
 * 当场输入、内存使用一次、不落盘不入日志。PAT 无此面（跳网页删）。
 */
fun GithubApi.revokeAppAuthorization(
    clientId: String,
    clientSecret: String,
    accessToken: String,
    wholeGrant: Boolean,
) {
    if (fetchMode == GithubApi.FetchMode.CACHE_ONLY) {
        throw CacheMissException("revoke-app-authorization")
    }
    val suffix = if (wholeGrant) "grant" else "token"
    val url = "https://api.github.com/applications/${enc(clientId)}/$suffix"
    val basic = Base64.getEncoder()
        .encodeToString("$clientId:$clientSecret".toByteArray(Charsets.UTF_8))
    val resp = http.request(
        "DELETE", url,
        body = Json.objOf("access_token" to accessToken).render()
            .toByteArray(Charsets.UTF_8),
        contentType = "application/json",
        extraHeaders = mapOf("Authorization" to "Basic $basic"),
    )
    ensureOk(resp.status, resp.bodyText(), resp.headers)
    invalidateAfterWrite(url)
}

// ---------------------------------------------------------------- 趋势近似

/**
 * 趋势近似：search/repositories 按创建时间+星数（非官方 Trending 口径）。
 * [days] 取 1/7/30，[language] 可空。
 */
fun GithubApi.trendingRepos(days: Int, language: String?, page: Int = 1): List<Repo> {
    val q = UserSocialLogic.trendingQuery(days, language)
    val (j, _) = getJson(
        "https://api.github.com/search/repositories?q=${enc(q)}" +
            "&sort=stars&order=desc&per_page=30&page=$page"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: (j as? Json.Obj)?.arr("items")
            ?.mapNotNull { (it as? Json.Obj)?.let(Parse::repo) }
        ?: emptyList()
}
