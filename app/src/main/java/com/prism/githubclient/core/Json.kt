package com.prism.githubclient.core

/**
 * 严格 JSON 解析/生成（零第三方）。上限：输入大小、嵌套深度、重复键拒绝。
 * ID 类字段用 Long 精确保存（整数不走 Double）。
 */
sealed class Json {
    data class Obj(val map: LinkedHashMap<String, Json>) : Json() {
        operator fun get(key: String): Json? = map[key]
        fun str(key: String): String? = (map[key] as? Str)?.value
        fun long(key: String): Long? = (map[key] as? Num)?.longValue
        fun bool(key: String): Boolean? = (map[key] as? Bool)?.value
        fun obj(key: String): Obj? = map[key] as? Obj
        fun arr(key: String): List<Json> = (map[key] as? Arr)?.items ?: emptyList()
    }
    data class Arr(val items: List<Json>) : Json()
    data class Str(val value: String) : Json()
    data class Num(val raw: String, val longValue: Long?, val doubleValue: Double) : Json()
    data class Bool(val value: Boolean) : Json()
    object Null : Json()

    fun render(): String {
        val sb = StringBuilder()
        writeTo(sb)
        return sb.toString()
    }

    private fun writeTo(sb: StringBuilder) {
        when (this) {
            is Obj -> {
                sb.append('{')
                var first = true
                for ((k, v) in map) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k); sb.append(':'); v.writeTo(sb)
                }
                sb.append('}')
            }
            is Arr -> {
                sb.append('[')
                items.forEachIndexed { i, v -> if (i > 0) sb.append(','); v.writeTo(sb) }
                sb.append(']')
            }
            is Str -> writeString(sb, value)
            is Num -> sb.append(raw)
            is Bool -> sb.append(if (value) "true" else "false")
            Null -> sb.append("null")
        }
    }

    companion object {
        const val MAX_INPUT = 8 * 1024 * 1024
        const val MAX_DEPTH = 64

        fun parse(text: String): Json {
            require(text.length <= MAX_INPUT) { "JSON 过大" }
            val p = Parser(text)
            p.skipWs()
            val v = p.value(0)
            p.skipWs()
            require(p.atEnd()) { "JSON 尾部多余内容" }
            return v
        }

        fun objOf(vararg pairs: Pair<String, Any?>): Obj {
            val m = LinkedHashMap<String, Json>()
            for ((k, v) in pairs) if (v != null) m[k] = of(v)
            return Obj(m)
        }

        fun of(v: Any?): Json = when (v) {
            null -> Null
            is Json -> v
            is String -> Str(v)
            is Boolean -> Bool(v)
            is Int -> Num(v.toString(), v.toLong(), v.toDouble())
            is Long -> Num(v.toString(), v, v.toDouble())
            is Double -> Num(v.toString(), null, v)
            is List<*> -> Arr(v.map { of(it) })
            is Map<*, *> -> Obj(LinkedHashMap(v.entries.associate { it.key.toString() to of(it.value) }))
            else -> Str(v.toString())
        }

        private fun writeString(sb: StringBuilder, s: String) {
            sb.append('"')
            for (c in s) {
                when (c) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    '\b' -> sb.append("\\b")
                    '' -> sb.append("\\f")
                    else -> if (c.code < 0x20) sb.append("\\u%04x".format(c.code)) else sb.append(c)
                }
            }
            sb.append('"')
        }
    }

    private class Parser(private val s: String) {
        private var i = 0
        fun atEnd() = i >= s.length
        fun skipWs() { while (i < s.length && s[i] in " \t\n\r") i++ }
        private fun peek(): Char { require(i < s.length) { "JSON 意外结束" }; return s[i] }

        fun value(depth: Int): Json {
            require(depth <= MAX_DEPTH) { "JSON 嵌套过深" }
            return when (peek()) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> Str(string())
                't' -> { literal("true"); Bool(true) }
                'f' -> { literal("false"); Bool(false) }
                'n' -> { literal("null"); Null }
                else -> number()
            }
        }

        private fun literal(word: String) {
            require(s.startsWith(word, i)) { "JSON 字面量错误" }
            i += word.length
        }

        private fun obj(depth: Int): Obj {
            i++; skipWs()
            val map = LinkedHashMap<String, Json>()
            if (peek() == '}') { i++; return Obj(map) }
            while (true) {
                skipWs()
                val key = string()
                require(!map.containsKey(key)) { "JSON 重复键: $key" }
                skipWs(); require(peek() == ':') { "JSON 缺冒号" }; i++; skipWs()
                map[key] = value(depth + 1)
                skipWs()
                when (peek()) {
                    ',' -> i++
                    '}' -> { i++; return Obj(map) }
                    else -> throw IllegalArgumentException("JSON 对象分隔错误")
                }
            }
        }

        private fun arr(depth: Int): Arr {
            i++; skipWs()
            val items = mutableListOf<Json>()
            if (peek() == ']') { i++; return Arr(items) }
            while (true) {
                skipWs()
                items.add(value(depth + 1))
                skipWs()
                when (peek()) {
                    ',' -> i++
                    ']' -> { i++; return Arr(items) }
                    else -> throw IllegalArgumentException("JSON 数组分隔错误")
                }
            }
        }

        private fun string(): String {
            require(peek() == '"') { "JSON 字符串缺引号" }
            i++
            val sb = StringBuilder()
            while (true) {
                require(i < s.length) { "JSON 字符串未闭合" }
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        require(i < s.length) { "JSON 转义未闭合" }
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val hi = hex4()
                                if (hi in 0xD800..0xDBFF && i + 1 < s.length && s[i] == '\\' && s[i + 1] == 'u') {
                                    i += 2
                                    val lo = hex4()
                                    sb.append(hi.toChar()); sb.append(lo.toChar())
                                } else sb.append(hi.toChar())
                            }
                            else -> throw IllegalArgumentException("JSON 非法转义: $e")
                        }
                    }
                    else -> {
                        require(c.code >= 0x20) { "JSON 字符串含控制字符" }
                        sb.append(c)
                    }
                }
            }
        }

        private fun hex4(): Int {
            require(i + 4 <= s.length) { "JSON \\u 转义不完整" }
            val v = s.substring(i, i + 4).toIntOrNull(16)
                ?: throw IllegalArgumentException("JSON \\u 转义非法")
            i += 4
            return v
        }

        private fun number(): Num {
            val start = i
            if (peek() == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val raw = s.substring(start, i)
            require(raw.isNotEmpty() && raw != "-") { "JSON 数字错误" }
            val isInt = raw.none { it in ".eE" }
            val lv = if (isInt) raw.toLongOrNull() else null
            val dv = raw.toDoubleOrNull() ?: throw IllegalArgumentException("JSON 数字错误: $raw")
            return Num(raw, lv, dv)
        }
    }
}
