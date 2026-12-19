package com.prism.githubclient.api

import com.prism.githubclient.core.Json
import com.prism.githubclient.crypto.SealedBox
import com.prism.githubclient.net.ApiException
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Actions Secrets / Variables（仓库级）。
 *
 * 明文纪律：Secret 值以 CharArray 进出，函数内转 UTF-8 字节后立即 sealed box 加密，
 * 明文字节数组用后清零；不经 String、不入日志、不落盘。CharArray 本身由调用方清零，
 * 本文件不持有副本。Variables 非保密，值以 String 传递（服务端明文可见）。
 */

data class SecretInfo(val name: String, val createdAt: String?, val updatedAt: String?)

data class VariableInfo(val name: String, val value: String, val createdAt: String?, val updatedAt: String?)

/** 批量逐项回执：repo 为 "owner/repo"，失败时 error 为可读原因。 */
data class BatchResult(val repo: String, val ok: Boolean, val error: String?)

/** Secret / Variable 名称校验（GitHub 规则，纯逻辑）。返回错误文案，合法返回 null。 */
object SecretNames {
    fun validate(name: String): String? {
        if (name.isEmpty()) return "名称不能为空"
        if (name.length > 100) return "名称不能超过 100 个字符"
        if (name.first() in '0'..'9') return "名称不能以数字开头"
        if (name.startsWith("GITHUB_", ignoreCase = true)) {
            return "名称不能以 GITHUB_ 开头（GitHub 保留前缀）"
        }
        val bad = name.firstOrNull {
            !(it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '_')
        }
        if (bad != null) return "名称只能包含字母、数字和下划线（非法字符：$bad）"
        return null
    }
}

private fun requireValidName(name: String) {
    SecretNames.validate(name)?.let { throw IllegalArgumentException(it) }
}

/** CharArray → UTF-8 字节，不经 String；编码器内部缓冲一并清零。 */
private fun CharArray.toUtf8Bytes(): ByteArray {
    val buf = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(this))
    val out = ByteArray(buf.remaining())
    buf.get(out)
    if (buf.hasArray()) buf.array().fill(0)
    return out
}

// ---- Secrets ----

fun GithubApi.listSecrets(owner: String, name: String): List<SecretInfo> {
    val out = mutableListOf<SecretInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/secrets?per_page=100&page=$page"
        )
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

/**
 * 新建或更新 Secret：取仓库公钥 → sealed box 加密 → PUT。
 * [value] 由调用方清零；本函数内的明文字节副本用后清零。
 */
fun GithubApi.putSecret(owner: String, name: String, secretName: String, value: CharArray) {
    requireValidName(secretName)
    val (j, _) = getJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/secrets/public-key"
    )
    val o = j as? Json.Obj ?: throw ApiException(0, "公钥响应异常")
    val keyId = o.str("key_id") ?: throw ApiException(0, "公钥响应缺 key_id")
    val keyB64 = o.str("key") ?: throw ApiException(0, "公钥响应缺 key")
    val pub = Base64.getDecoder().decode(keyB64)
    val plain = value.toUtf8Bytes()
    try {
        val sealed = SealedBox.seal(plain, pub)
        putJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/secrets/${enc(secretName)}",
            Json.objOf(
                "encrypted_value" to Base64.getEncoder().encodeToString(sealed),
                "key_id" to keyId,
            ),
        )
    } finally {
        plain.fill(0)
    }
}

fun GithubApi.deleteSecret(owner: String, name: String, secretName: String) {
    deleteJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/secrets/${enc(secretName)}"
    )
}

// ---- Variables（非保密）----

fun GithubApi.listVariables(owner: String, name: String): List<VariableInfo> {
    val out = mutableListOf<VariableInfo>()
    var page = 1
    while (page <= 20) {
        val (j, _) = getJson(
            "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/variables?per_page=100&page=$page"
        )
        val o = j as? Json.Obj ?: break
        val items = o.arr("variables").mapNotNull { v ->
            (v as? Json.Obj)?.let {
                val n = it.str("name") ?: return@let null
                VariableInfo(n, it.str("value") ?: "", it.str("created_at"), it.str("updated_at"))
            }
        }
        out.addAll(items)
        val total = o.long("total_count") ?: out.size.toLong()
        if (items.isEmpty() || out.size >= total) break
        page++
    }
    return out
}

fun GithubApi.createVariable(owner: String, name: String, varName: String, value: String) {
    requireValidName(varName)
    postJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/variables",
        Json.objOf("name" to varName, "value" to value),
    )
}

fun GithubApi.updateVariable(owner: String, name: String, varName: String, value: String) {
    requireValidName(varName)
    patchJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/variables/${enc(varName)}",
        Json.objOf("name" to varName, "value" to value),
    )
}

fun GithubApi.deleteVariable(owner: String, name: String, varName: String) {
    deleteJson(
        "https://api.github.com/repos/${enc(owner)}/${enc(name)}/actions/variables/${enc(varName)}"
    )
}

// ---- 批量同步 ----

/**
 * 把同一 Secret 同步到多个仓库：逐仓 try/catch、逐项回调回执、单仓失败不中断后续。
 * [onProgress] 在调用线程（应为后台线程）同步触发，UI 侧自行切主线程。
 * [value] 由调用方清零；每仓内部的明文字节副本各自清零。
 */
fun GithubApi.putSecretBatch(
    repos: List<Pair<String, String>>,
    secretName: String,
    value: CharArray,
    onProgress: (BatchResult) -> Unit,
): List<BatchResult> {
    requireValidName(secretName)
    val results = mutableListOf<BatchResult>()
    for ((owner, name) in repos) {
        val r = try {
            putSecret(owner, name, secretName, value)
            BatchResult("$owner/$name", true, null)
        } catch (e: Exception) {
            BatchResult("$owner/$name", false, e.message ?: e.javaClass.simpleName)
        }
        results.add(r)
        onProgress(r)
    }
    return results
}

/**
 * 把同一 Variable 同步到多个仓库：先 update，404（不存在）再 create；
 * 逐仓 try/catch、逐项回调回执、单仓失败不中断后续。
 * [onProgress] 在调用线程（应为后台线程）同步触发，UI 侧自行切主线程。
 */
fun GithubApi.putVariableBatch(
    repos: List<Pair<String, String>>,
    varName: String,
    value: String,
    onProgress: (BatchResult) -> Unit,
): List<BatchResult> {
    requireValidName(varName)
    val results = mutableListOf<BatchResult>()
    for ((owner, name) in repos) {
        val r = try {
            try {
                updateVariable(owner, name, varName, value)
            } catch (e: ApiException) {
                if (e.status == 404) createVariable(owner, name, varName, value) else throw e
            }
            BatchResult("$owner/$name", true, null)
        } catch (e: Exception) {
            BatchResult("$owner/$name", false, e.message ?: e.javaClass.simpleName)
        }
        results.add(r)
        onProgress(r)
    }
    return results
}
