package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.net.ApiException

/**
 * Releases 管理（第二批）：Release 增删改查、附件上传/下载/删除、标签管理、自动生成说明。
 *
 * 安全口径：
 * - 只拼 api.github.com / uploads.github.com 官方路径，不跟随服务端返回 URL；
 * - 附件下载走 api.github.com 的 octet-stream 端点，302 跳 release-assets
 *   由白名单下载窄例外处理（不带 Token）；
 * - 本文件不打日志，附件字节与令牌不入任何输出。
 */

private fun releasesUrl(api: GithubApi, owner: String, name: String): String =
    "https://api.github.com/repos/${api.enc(owner)}/${api.enc(name)}/releases"

/** 新建 Release（POST releases）。[targetCommitish] 为空表示默认分支；tag 不存在时 GitHub 会在该提交上建 tag。 */
fun GithubApi.createRelease(
    owner: String,
    name: String,
    tag: String,
    targetCommitish: String?,
    releaseName: String?,
    body: String?,
    draft: Boolean,
    prerelease: Boolean,
    generateNotes: Boolean,
): Release {
    val payload = Json.objOf(
        "tag_name" to tag,
        "target_commitish" to targetCommitish?.takeIf { it.isNotBlank() },
        "name" to releaseName,
        "body" to body,
        "draft" to draft,
        "prerelease" to prerelease,
        "generate_release_notes" to generateNotes,
    )
    return Parse.release(postJson(releasesUrl(this, owner, name), payload) as Json.Obj)
}

/**
 * 编辑 Release（PATCH releases/{id}）。null 字段不传、保持原值；
 * [draft]/[prerelease] 为 Boolean? 以区分「不传」与「传 false」，故手动构造 Obj。
 */
fun GithubApi.updateRelease(
    owner: String,
    name: String,
    releaseId: Long,
    tag: String?,
    targetCommitish: String?,
    releaseName: String?,
    body: String?,
    draft: Boolean?,
    prerelease: Boolean?,
): Release {
    val m = LinkedHashMap<String, Json>()
    if (tag != null) m["tag_name"] = Json.Str(tag)
    if (!targetCommitish.isNullOrBlank()) m["target_commitish"] = Json.Str(targetCommitish)
    if (releaseName != null) m["name"] = Json.Str(releaseName)
    if (body != null) m["body"] = Json.Str(body)
    if (draft != null) m["draft"] = Json.Bool(draft)
    if (prerelease != null) m["prerelease"] = Json.Bool(prerelease)
    val j = patchJson("${releasesUrl(this, owner, name)}/$releaseId", Json.Obj(m))
    return Parse.release(j as Json.Obj)
}

/** 删除 Release（不删对应 tag，删 tag 见 [deleteTag]）。 */
fun GithubApi.deleteRelease(owner: String, name: String, releaseId: Long) {
    deleteJson("${releasesUrl(this, owner, name)}/$releaseId")
}

/** 按 tag 取 Release；不存在返回 null。 */
fun GithubApi.releaseByTag(owner: String, name: String, tag: String): Release? = try {
    val (j, _) = getJson("${releasesUrl(this, owner, name)}/tags/${enc(tag)}")
    Parse.release(j as Json.Obj)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/** 最新正式 Release（不含草稿/预发布）；没有返回 null。 */
fun GithubApi.latestRelease(owner: String, name: String): Release? = try {
    val (j, _) = getJson("${releasesUrl(this, owner, name)}/latest")
    Parse.release(j as Json.Obj)
} catch (e: ApiException) {
    if (e.status == 404) null else throw e
}

/**
 * 上传附件：POST uploads.github.com 原始字节，文件名走 query。
 * 同名附件已存在时 GitHub 返回 422，调用方如实回显（需先删旧附件再传）。
 */
fun GithubApi.uploadReleaseAsset(
    owner: String,
    name: String,
    releaseId: Long,
    fileName: String,
    bytes: ByteArray,
    contentType: String,
): ReleaseAsset {
    val url = "https://uploads.github.com/repos/${enc(owner)}/${enc(name)}" +
        "/releases/$releaseId/assets?name=${enc(fileName)}"
    val resp = requestRaw("POST", url, body = bytes, contentType = contentType)
    val o = Json.parse(resp.bodyText()) as Json.Obj
    return ReleaseAsset(
        o.long("id") ?: 0, o.str("name") ?: fileName,
        o.long("size") ?: bytes.size.toLong(), o.long("download_count") ?: 0,
    )
}

/** 删除附件。 */
fun GithubApi.deleteReleaseAsset(owner: String, name: String, assetId: Long) {
    deleteJson("https://api.github.com/repos/${enc(owner)}/${enc(name)}/releases/assets/$assetId")
}

/**
 * 下载附件字节：GET releases/assets/{id} + octet-stream，302 跳 release-assets
 * 由白名单处理。上限 256MB（整包进内存，更大附件请用浏览器下载）。
 */
fun GithubApi.downloadReleaseAsset(owner: String, name: String, assetId: Long): ByteArray {
    val url = "https://api.github.com/repos/${enc(owner)}/${enc(name)}/releases/assets/$assetId"
    return requestRaw(
        "GET", url,
        accept = "application/octet-stream",
        maxBodyBytes = 256 * 1024 * 1024,
    ).body
}

/** 标签：名称 + 指向提交的 sha。 */
data class TagInfo(val name: String, val sha: String)

/** 标签列表（GET tags，每页 100）。 */
fun GithubApi.listTags(owner: String, name: String, page: Int = 1): List<TagInfo> {
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/tags?per_page=100&page=$page"
    )
    return (j as? Json.Arr)?.items?.mapNotNull { item ->
        val o = item as? Json.Obj ?: return@mapNotNull null
        TagInfo(o.str("name") ?: "", o.obj("commit")?.str("sha") ?: "")
    } ?: emptyList()
}

/** 删除 tag（DELETE git/refs/tags/{tag}）；对应 Release 不受影响（会变成无 tag 的草稿式条目需另行处理）。 */
fun GithubApi.deleteTag(owner: String, name: String, tag: String) {
    deleteJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/git/refs/tags/${encPath(tag)}"
    )
}

/** 自动生成发布说明预览（POST releases/generate-notes），返回生成的 Markdown 正文。 */
fun GithubApi.generateReleaseNotes(
    owner: String,
    name: String,
    tag: String,
    targetCommitish: String?,
    previousTag: String?,
): String {
    val payload = Json.objOf(
        "tag_name" to tag,
        "target_commitish" to targetCommitish?.takeIf { it.isNotBlank() },
        "previous_tag_name" to previousTag?.takeIf { it.isNotBlank() },
    )
    val j = postJson("${releasesUrl(this, owner, name)}/generate-notes", payload)
    return (j as? Json.Obj)?.str("body") ?: ""
}
