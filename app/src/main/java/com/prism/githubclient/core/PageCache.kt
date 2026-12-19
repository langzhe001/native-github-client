package com.prism.githubclient.core

import java.security.MessageDigest

/**
 * 页面数据缓存（纯逻辑，可单测）：内存 LRU + 磁盘后端（加密由后端负责）。
 * 只缓存 GET JSON 响应体 + ETag + Link 头；账号隔离由后端目录划分，
 * 本类实例只服务一个账号，换账号即换实例。
 */
data class CacheEntry(
    val url: String,
    val etag: String?,
    val link: String?,
    val body: String,
    val storedAtMs: Long,
) {
    fun encode(): ByteArray = Json.objOf(
        "url" to url, "etag" to etag, "link" to link,
        "body" to body, "ts" to storedAtMs,
    ).render().toByteArray(Charsets.UTF_8)

    companion object {
        fun decode(raw: ByteArray): CacheEntry? = try {
            val o = Json.parse(raw.toString(Charsets.UTF_8)) as? Json.Obj ?: return null
            val url = o.str("url") ?: return null
            val body = o.str("body") ?: return null
            CacheEntry(url, o.str("etag"), o.str("link"), body, o.long("ts") ?: 0L)
        } catch (_: Exception) { null }
    }
}

/** 磁盘后端：key 为不透明哈希名，value 为已加密字节（加密在实现层）。 */
interface CacheBackend {
    fun load(key: String): ByteArray?
    fun save(key: String, data: ByteArray)
    fun delete(key: String)
    fun keys(): List<String>
    fun clear()
    fun totalBytes(): Long
}

class PageCache(
    private val backend: CacheBackend,
    private val maxDiskBytes: Long = 20L * 1024 * 1024,
    private val maxEntries: Int = 300,
    private val maxMemoryEntries: Int = 100,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    // 内存层：access-order LRU，本次会话打开过的页面零等待
    private val memory = object : LinkedHashMap<String, CacheEntry>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>) =
            size > maxMemoryEntries
    }
    private val lock = Any()

    fun keyOf(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun get(url: String): CacheEntry? = synchronized(lock) {
        memory[url]?.let { return it }
        val raw = backend.load(keyOf(url)) ?: return null
        val entry = CacheEntry.decode(raw) ?: run { backend.delete(keyOf(url)); return null }
        if (entry.url != url) return null // 哈希碰撞/串号防护
        memory[url] = entry
        entry
    }

    fun put(entry: CacheEntry) = synchronized(lock) {
        memory[entry.url] = entry
        backend.save(keyOf(entry.url), entry.encode())
        evictIfNeeded()
    }

    /** 304 沿用缓存：只更新时间戳。 */
    fun touch(url: String) = synchronized(lock) {
        val e = get(url) ?: return
        put(e.copy(storedAtMs = clock()))
    }

    /** 按 URL 前缀失效（写操作后调用）；返回删除条数。 */
    fun invalidatePrefixes(prefixes: List<String>): Int {
        if (prefixes.isEmpty()) return 0
        var removed = 0
        synchronized(lock) {
            val memHit = memory.keys.filter { url -> prefixes.any { url.startsWith(it) } }
            memHit.forEach { memory.remove(it) }
            removed += memHit.size
            for (key in backend.keys()) {
                val raw = backend.load(key) ?: continue
                val e = CacheEntry.decode(raw) ?: continue
                if (prefixes.any { e.url.startsWith(it) }) {
                    backend.delete(key)
                    if (e.url !in memHit) removed++
                }
            }
        }
        return removed
    }

    fun clear() = synchronized(lock) {
        memory.clear()
        backend.clear()
    }

    fun stats(): Pair<Int, Long> = synchronized(lock) {
        backend.keys().size to backend.totalBytes()
    }

    /** 超上限按最旧淘汰（先内存后磁盘元数据扫描，条数 ≤ 数百，后台线程可接受）。 */
    private fun evictIfNeeded() {
        val keys = backend.keys()
        if (keys.size <= maxEntries && backend.totalBytes() <= maxDiskBytes) return
        val metas = keys.mapNotNull { key ->
            val raw = backend.load(key) ?: return@mapNotNull null
            val e = CacheEntry.decode(raw) ?: return@mapNotNull null
            Triple(key, e, raw.size.toLong())
        }.sortedBy { it.second.storedAtMs }
        var count = keys.size
        var bytes = backend.totalBytes()
        for ((key, e, size) in metas) {
            if (count <= maxEntries && bytes <= maxDiskBytes) break
            backend.delete(key)
            memory.remove(e.url)
            count--; bytes -= size
        }
    }

    companion object {
        /**
         * 写操作 URL → 需失效的缓存前缀。
         * 仓库内任何写 → 该仓库全部页面；Gist/通知/用户/组织同理收敛到其域。
         */
        fun invalidatePrefixesFor(writeUrl: String): List<String> {
            val path = writeUrl.substringAfter("://").substringAfter('/', "")
            val seg = path.split('/').filter { it.isNotEmpty() }
            val base = "https://api.github.com"
            return when {
                seg.size >= 3 && seg[0] == "repos" -> listOf(
                    // 末项无尾缀覆盖仓库本体 URL；同名前缀仓被连带失效仅多一次请求，无害
                    "$base/repos/${seg[1]}/${seg[2]}",
                    "$base/user/repos",
                    "$base/notifications",
                )
                seg.firstOrNull() == "gists" -> listOf("$base/gists")
                seg.firstOrNull() == "notifications" -> listOf("$base/notifications")
                seg.firstOrNull() == "user" -> listOf("$base/user")
                seg.size >= 2 && seg[0] == "orgs" -> listOf("$base/orgs/${seg[1]}", "$base/user/orgs")
                seg.firstOrNull() == "search" -> emptyList()
                else -> listOf("$base/${seg.firstOrNull() ?: ""}")
            }
        }

        fun ageLabel(storedAtMs: Long, nowMs: Long): String {
            val diff = (nowMs - storedAtMs).coerceAtLeast(0)
            val min = diff / 60_000
            return when {
                min < 1 -> "缓存 · 刚刚"
                min < 60 -> "缓存 · ${min}分钟前"
                min < 60 * 24 -> "缓存 · ${min / 60}小时前"
                else -> "缓存 · ${min / (60 * 24)}天前"
            }
        }
    }
}
