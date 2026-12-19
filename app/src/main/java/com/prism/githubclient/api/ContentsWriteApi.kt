package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.core.Paths
import com.prism.githubclient.net.ApiException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipInputStream

/**
 * 文件写面（1b 第一批）：Contents API 单文件写 + Git Data 原子多文件提交。
 *
 * 安全口径：
 * - 所有仓库内路径先过 [Paths.validateRepoPath]，非法直接抛错、不发请求；
 * - 只拼 api.github.com 官方路径，不跟随服务端返回 URL；
 * - 本文件不打日志，文件内容与令牌不入任何输出。
 */

/** 待上传文件：[path] 为仓库内相对路径，[bytes] 为原始字节。 */
data class UploadFile(val path: String, val bytes: ByteArray) {
    override fun equals(other: Any?): Boolean =
        other is UploadFile && path == other.path && bytes.contentEquals(other.bytes)

    override fun hashCode(): Int = 31 * path.hashCode() + bytes.contentHashCode()
}

private fun checkedPath(raw: String): String = when (val r = Paths.validateRepoPath(raw)) {
    is Paths.Result.Ok -> r.normalized
    is Paths.Result.Bad -> throw ApiException(0, "路径非法：$raw（${r.reason}）")
}

private fun contentsUrl(api: GithubApi, owner: String, name: String, path: String): String =
    "https://api.github.com/repos/${api.enc(owner)}/${api.enc(name)}/contents/${api.encPath(path)}"

private fun gitUrl(api: GithubApi, owner: String, name: String, suffix: String): String =
    "https://api.github.com/repos/${api.enc(owner)}/${api.enc(name)}/git/$suffix"

/**
 * 新建或更新单个文件（PUT contents）。
 * [sha] 非空时带上做乐观锁（编辑防冲突，远端已改会 409/422）；新建传 null，
 * 若文件已存在 GitHub 会报错，调用方如实回显。
 * [branch] 为空表示默认分支。
 */
fun GithubApi.createOrUpdateFile(
    owner: String,
    name: String,
    path: String,
    bytes: ByteArray,
    message: String,
    branch: String?,
    sha: String?,
) {
    val clean = checkedPath(path)
    val payload = Json.objOf(
        "message" to message,
        "content" to Base64.getEncoder().encodeToString(bytes),
        "branch" to branch?.takeIf { it.isNotBlank() },
        "sha" to sha?.takeIf { it.isNotBlank() },
    )
    putJson(contentsUrl(this, owner, name, clean), payload)
}

/** 删除单个文件（DELETE contents 带 body）。[sha] 为文件当前 blob sha。 */
fun GithubApi.deleteFile(
    owner: String,
    name: String,
    path: String,
    sha: String,
    message: String,
    branch: String?,
) {
    val clean = checkedPath(path)
    val payload = Json.objOf(
        "message" to message,
        "sha" to sha,
        "branch" to branch?.takeIf { it.isNotBlank() },
    )
    deleteJson(contentsUrl(this, owner, name, clean), payload)
}

/** 取文件当前 blob sha；文件不存在（404）返回 null，其余错误照常抛。 */
fun GithubApi.fileSha(owner: String, name: String, path: String, ref: String?): String? {
    val clean = checkedPath(path)
    val refQ = if (ref.isNullOrBlank()) "" else "?ref=${enc(ref)}"
    val resp = http.request("GET", contentsUrl(this, owner, name, clean) + refQ)
    if (resp.status == 404) return null
    ensureOk(resp.status, resp.bodyText(), resp.headers)
    val o = Json.parse(resp.bodyText()) as? Json.Obj
        ?: throw ApiException(0, "不是文件：$clean")
    return o.str("sha")
}

/**
 * 原子多文件提交（Git Data API），返回新 commit sha。
 *
 * 流程：取分支 ref -> 取基线 tree -> 逐文件建 blob -> 建 tree
 * （[deletePaths] 用 sha=null 条目删除）-> 建 commit -> 更新 ref（force=false）。
 * 分支 ref 404 视为新仓库的空仓初始化：tree 无 base_tree、commit 无 parents、
 * 最后 POST git/refs 建分支。
 * 更新 ref 时 409/422 说明远端已被他人推进，抛 [ApiException] 提示重试，
 * 绝不 force 覆盖。
 */
fun GithubApi.atomicCommit(
    owner: String,
    name: String,
    branch: String,
    files: List<UploadFile>,
    message: String,
    deletePaths: List<String> = emptyList(),
): String {
    require(branch.isNotBlank()) { "分支为空" }
    require(files.isNotEmpty() || deletePaths.isNotEmpty()) { "没有要提交的变更" }

    val uploads = files.map { UploadFile(checkedPath(it.path), it.bytes) }
    val deletes = deletePaths.map { checkedPath(it) }
    val dupUpload = uploads.groupBy { it.path }.filterValues { it.size > 1 }.keys
    if (dupUpload.isNotEmpty()) {
        throw ApiException(0, "待上传路径重复：${dupUpload.joinToString("、")}")
    }
    val overlap = uploads.map { it.path }.toSet() intersect deletes.toSet()
    if (overlap.isNotEmpty()) {
        throw ApiException(0, "同一路径既上传又删除：${overlap.joinToString("、")}")
    }
    if (deletes.size != deletes.toSet().size) {
        throw ApiException(0, "待删除路径重复")
    }

    // 1) 分支 ref；404 = 空仓初始化
    val refResp = http.request(
        "GET", gitUrl(this, owner, name, "refs/heads/${encPath(branch)}"),
    )
    val emptyRepo = refResp.status == 404
    if (emptyRepo && deletes.isNotEmpty()) {
        throw ApiException(0, "仓库为空，没有可删除的文件")
    }
    val parentSha: String?
    val baseTreeSha: String?
    if (emptyRepo) {
        parentSha = null
        baseTreeSha = null
    } else {
        ensureOk(refResp.status, refResp.bodyText(), refResp.headers)
        val refObj = Json.parse(refResp.bodyText()) as? Json.Obj
            ?: throw ApiException(0, "分支引用响应异常")
        parentSha = refObj.obj("object")?.str("sha")
            ?: throw ApiException(0, "分支引用缺少 commit sha")
        // 2) 基线 commit -> tree sha
        val (commitJson, _) = getJson(gitUrl(this, owner, name, "commits/${enc(parentSha)}"))
        baseTreeSha = (commitJson as? Json.Obj)?.obj("tree")?.str("sha")
            ?: throw ApiException(0, "基线提交缺少 tree sha")
    }

    // 3) 逐文件建 blob
    val treeEntries = mutableListOf<Json>()
    for (file in uploads) {
        val blob = postJson(
            gitUrl(this, owner, name, "blobs"),
            Json.objOf(
                "content" to Base64.getEncoder().encodeToString(file.bytes),
                "encoding" to "base64",
            ),
        ) as? Json.Obj ?: throw ApiException(0, "创建 blob 响应异常：${file.path}")
        val blobSha = blob.str("sha")
            ?: throw ApiException(0, "创建 blob 缺少 sha：${file.path}")
        treeEntries.add(
            Json.objOf(
                "path" to file.path,
                "mode" to "100644",
                "type" to "blob",
                "sha" to blobSha,
            )
        )
    }
    // 删除条目 sha 必须显式为 null；Json.objOf 会丢弃 null 值，故手工构造。
    for (path in deletes) {
        treeEntries.add(
            Json.Obj(
                linkedMapOf(
                    "path" to Json.Str(path),
                    "mode" to Json.Str("100644"),
                    "type" to Json.Str("blob"),
                    "sha" to Json.Null,
                )
            )
        )
    }

    // 4) 建 tree（空仓无 base_tree）
    val treePayload = Json.objOf(
        "base_tree" to baseTreeSha,
        "tree" to treeEntries,
    )
    val tree = postJson(gitUrl(this, owner, name, "trees"), treePayload) as? Json.Obj
        ?: throw ApiException(0, "创建 tree 响应异常")
    val treeSha = tree.str("sha") ?: throw ApiException(0, "创建 tree 缺少 sha")

    // 5) 建 commit（空仓无 parents）
    val commit = postJson(
        gitUrl(this, owner, name, "commits"),
        Json.objOf(
            "message" to message,
            "tree" to treeSha,
            "parents" to listOfNotNull(parentSha),
        ),
    ) as? Json.Obj ?: throw ApiException(0, "创建 commit 响应异常")
    val commitSha = commit.str("sha") ?: throw ApiException(0, "创建 commit 缺少 sha")

    // 6) 更新 / 创建分支 ref；冲突不 force，提示重试
    try {
        if (emptyRepo) {
            postJson(
                gitUrl(this, owner, name, "refs"),
                Json.objOf("ref" to "refs/heads/$branch", "sha" to commitSha),
            )
        } else {
            patchJson(
                gitUrl(this, owner, name, "refs/heads/${encPath(branch)}"),
                Json.objOf("sha" to commitSha, "force" to false),
            )
        }
    } catch (e: ApiException) {
        if (e.status == 409 || e.status == 422) {
            throw ApiException(
                e.status,
                "远端分支已更新，提交未落地，请刷新后重试（HTTP ${e.status}：${e.message}）",
                rateLimited = e.rateLimited,
            )
        }
        throw e
    }
    return commitSha
}

/**
 * 重命名文件：读旧文件字节后一次原子提交（新路径写入 + 旧路径删除）。
 * 走 contents API 读内容，单文件上限 1MB，超限报错不做半截搬运。
 * 返回新 commit sha。
 */
fun GithubApi.renameFile(
    owner: String,
    name: String,
    oldPath: String,
    newPath: String,
    message: String,
    branch: String?,
): String {
    val oldClean = checkedPath(oldPath)
    val newClean = checkedPath(newPath)
    if (oldClean == newClean) throw ApiException(0, "新旧路径相同，无需重命名")
    val refQ = if (branch.isNullOrBlank()) "" else "?ref=${enc(branch)}"
    val (j, _) = getJson(contentsUrl(this, owner, name, oldClean) + refQ)
    val o = j as? Json.Obj ?: throw ApiException(0, "不是文件：$oldClean")
    if ((o.str("type") ?: "file") != "file") throw ApiException(0, "不是普通文件：$oldClean")
    val size = o.long("size") ?: 0
    if (size > 1024 * 1024) {
        throw ApiException(0, "文件过大（${size / 1024}KB），应用内重命名上限 1MB")
    }
    val b64 = (o.str("content") ?: "").replace("\n", "")
    if (b64.isEmpty() && size > 0) {
        throw ApiException(0, "无法读取文件内容（可能为大文件或子模块），重命名中止")
    }
    val bytes = Base64.getMimeDecoder().decode(b64)
    val targetBranch = branch?.takeIf { it.isNotBlank() }
        ?: repo(owner, name).defaultBranch
    return atomicCommit(
        owner, name, targetBranch,
        files = listOf(UploadFile(newClean, bytes)),
        message = message,
        deletePaths = listOf(oldClean),
    )
}

/**
 * 压缩包解包（纯逻辑，供单测）。
 *
 * 防 zip-slip：每条文件路径必须过 [Paths.validateRepoPath]
 * （拒绝绝对路径、.. 穿越段、反斜杠、.git 等），非法整包抛错、不部分返回。
 * 跳过目录项；条数与解压总大小超限抛错（防 zip 炸弹，边读边计数不预分配）。
 * 同名条目后者覆盖前者。
 */
object ZipExtract {
    data class Entry(val path: String, val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean =
            other is Entry && path == other.path && bytes.contentEquals(other.bytes)

        override fun hashCode(): Int = 31 * path.hashCode() + bytes.contentHashCode()
    }

    fun extract(
        zipBytes: ByteArray,
        maxEntries: Int = 2000,
        maxTotalBytes: Long = 100L * 1024 * 1024,
    ): List<Entry> {
        require(maxEntries > 0) { "maxEntries 必须为正" }
        require(maxTotalBytes > 0) { "maxTotalBytes 必须为正" }
        val byPath = LinkedHashMap<String, Entry>()
        var fileCount = 0
        var totalBytes = 0L
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                try {
                    if (entry.isDirectory || entry.name.endsWith("/")) continue
                    // 容忍常见的 ./ 前缀，剥掉后仍走完整校验
                    var raw = entry.name
                    while (raw.startsWith("./")) raw = raw.substring(2)
                    val normalized = when (val r = Paths.validateRepoPath(raw)) {
                        is Paths.Result.Ok -> r.normalized
                        is Paths.Result.Bad ->
                            throw IllegalArgumentException("压缩包含非法路径：${entry.name}（${r.reason}）")
                    }
                    fileCount++
                    if (fileCount > maxEntries) {
                        throw IllegalArgumentException("压缩包文件数超过上限 $maxEntries")
                    }
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        totalBytes += n
                        if (totalBytes > maxTotalBytes) {
                            throw IllegalArgumentException(
                                "压缩包解压总大小超过上限 ${if (maxTotalBytes >= 1024 * 1024) "${maxTotalBytes / 1024 / 1024}MB" else "${maxTotalBytes} 字节"}"
                            )
                        }
                        out.write(buf, 0, n)
                    }
                    byPath[normalized] = Entry(normalized, out.toByteArray())
                } finally {
                    zip.closeEntry()
                }
            }
        }
        return byPath.values.toList()
    }
}
