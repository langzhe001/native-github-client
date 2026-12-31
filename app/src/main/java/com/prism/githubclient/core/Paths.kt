package com.prism.githubclient.core

/** 仓库内路径校验：防穿越、绝对路径、控制字符；workflow 路径单独标记红色确认。 */
object Paths {
    sealed class Result {
        data class Ok(val normalized: String, val isWorkflow: Boolean, val sensitiveName: Boolean) : Result()
        data class Bad(val reason: String) : Result()
    }

    private val SENSITIVE_NAMES = setOf(
        ".env", "id_rsa", "id_ed25519", "credentials", "credentials.json",
        "keystore", "release.keystore", ".keystore", "secrets.json",
    )
    private val SENSITIVE_SUFFIX = listOf(".pem", ".key", ".p12", ".jks", ".keystore", ".pfx")

    fun validateRepoPath(raw: String): Result {
        if (raw.isEmpty()) return Result.Bad("路径为空")
        if (raw.any { it.code < 0x20 || it.code == 0x7f }) return Result.Bad("路径含控制字符")
        if (raw.contains('\\')) return Result.Bad("路径不许反斜杠")
        val trimmed = raw.trim()
        if (trimmed.startsWith("/")) return Result.Bad("不许绝对路径")
        val segments = trimmed.split('/')
        val out = mutableListOf<String>()
        for (seg in segments) {
            when {
                seg.isEmpty() || seg == "." -> return Result.Bad("路径含空段或 . 段")
                seg == ".." -> return Result.Bad("路径含 .. 穿越段")
                seg.endsWith(".git") && out.isEmpty() -> return Result.Bad("不许写入 .git")
                else -> out.add(seg)
            }
        }
        if (out.isEmpty()) return Result.Bad("路径为空")
        val normalized = out.joinToString("/")
        val isWorkflow = normalized.startsWith(".github/workflows/") &&
            (normalized.endsWith(".yml") || normalized.endsWith(".yaml"))
        val base = out.last().lowercase()
        val sensitive = base in SENSITIVE_NAMES || SENSITIVE_SUFFIX.any { base.endsWith(it) } ||
            base.startsWith(".env.")
        return Result.Ok(normalized, isWorkflow, sensitive)
    }

    /** 下载落盘文件名净化：只取 basename，剥路径与危险字符。 */
    fun safeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.map { c ->
            if (c.code < 0x20 || c in "<>:\"|?*") '_' else c
        }.joinToString("")
        val named = when {
            cleaned.isEmpty() || cleaned == "." || cleaned == ".." -> "download.bin"
            cleaned.startsWith(".") -> "_" + cleaned
            else -> cleaned
        }
        // 按 UTF-8 字节截断（文件系统 255 字节上限，预留 id 前缀与 .part 后缀），
        // 长中文名按字符截断会超限导致下载落盘失败；尽量保留扩展名。
        val maxBytes = 180
        if (named.toByteArray(Charsets.UTF_8).size <= maxBytes) return named
        val dot = named.lastIndexOf('.')
        val ext = if (dot > 0 && named.length - dot <= 16) named.substring(dot) else ""
        val stem = if (ext.isEmpty()) named else named.dropLast(ext.length)
        val budget = maxBytes - ext.toByteArray(Charsets.UTF_8).size
        val sb = StringBuilder()
        var used = 0
        for (c in stem) {
            val n = c.toString().toByteArray(Charsets.UTF_8).size
            if (used + n > budget) break
            sb.append(c); used += n
        }
        return sb.toString().ifEmpty { "download" } + ext
    }

    /** Zip 条目解压目标校验（zip-slip）：规范化后必须仍在目标目录内。 */
    fun isInsideDir(dirCanonical: String, entryName: String): Boolean {
        if (entryName.startsWith("/") || entryName.contains('\\')) return false
        val parts = mutableListOf<String>()
        for (seg in entryName.split('/')) {
            when (seg) {
                "", "." -> Unit
                ".." -> if (parts.isEmpty()) return false else parts.removeAt(parts.lastIndex)
                else -> parts.add(seg)
            }
        }
        if (parts.isEmpty()) return false
        val target = dirCanonical.trimEnd('/') + "/" + parts.joinToString("/")
        return target.startsWith(dirCanonical.trimEnd('/') + "/")
    }
}
