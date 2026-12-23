package com.sukoon.dhikr.domain.logic

/**
 * Minimal, dependency-free JSON reader/writer for SUKOON backups and
 * persistence-agnostic interchange. Supports the full JSON grammar:
 * objects, arrays, strings (with escapes incl. \uXXXX), numbers, booleans, null.
 */
sealed class JsonValue {
    data class Obj(val fields: Map<String, JsonValue>) : JsonValue()
    data class Arr(val items: List<JsonValue>) : JsonValue()
    data class Str(val value: String) : JsonValue()
    data class Num(val value: Double) : JsonValue()
    data class Bool(val value: Boolean) : JsonValue()
    object Nul : JsonValue()

    fun asObjOrNull(): Obj? = this as? Obj
    fun asArrOrNull(): Arr? = this as? Arr
    fun asStrOrNull(): Str? = this as? Str
    fun asLongOrNull(): Long? = (this as? Num)?.value?.toLong()
    fun asIntOrNull(): Int? = (this as? Num)?.value?.toInt()
    fun asDoubleOrNull(): Double? = (this as? Num)?.value
    fun asBoolOrNull(): Boolean? = (this as? Bool)?.value

    /** Compact JSON text. */
    fun write(): String {
        val sb = StringBuilder()
        write(sb)
        return sb.toString()
    }

    private fun write(sb: StringBuilder) {
        when (this) {
            is Obj -> {
                sb.append('{')
                var first = true
                for ((k, v) in fields) {
                    if (!first) sb.append(',')
                    first = false
                    writeString(sb, k)
                    sb.append(':')
                    v.write(sb)
                }
                sb.append('}')
            }
            is Arr -> {
                sb.append('[')
                items.forEachIndexed { i, v ->
                    if (i > 0) sb.append(',')
                    v.write(sb)
                }
                sb.append(']')
            }
            is Str -> writeString(sb, value)
            is Num -> {
                val asLong = value.toLong()
                if (asLong.toDouble() == value) sb.append(asLong) else sb.append(value)
            }
            is Bool -> sb.append(if (value) "true" else "false")
            Nul -> sb.append("null")
        }
    }

    companion object {
        private fun writeString(sb: StringBuilder, s: String) {
            sb.append('"')
            for (c in s) {
                when {
                    c == '"' -> sb.append("\\\"")
                    c == '\\' -> sb.append("\\\\")
                    c == '\n' -> sb.append("\\n")
                    c == '\r' -> sb.append("\\r")
                    c == '\t' -> sb.append("\\t")
                    c == '\b' -> sb.append("\\b")
                    c == '\u000C' -> sb.append("\\f")
                    c.code < 0x20 -> sb.append("\\u").append(String.format("%04x", c.code))
                    else -> sb.append(c)
                }
            }
            sb.append('"')
        }

        fun parse(text: String): JsonValue = Parser(text).parseDocument()

        private class Parser(private val s: String) {
            private var i = 0

            fun parseDocument(): JsonValue {
                val v = parseValue()
                skipWs()
                require(i >= s.length) { "Trailing content at $i" }
                return v
            }

            private fun parseValue(): JsonValue {
                skipWs()
                require(i < s.length) { "Unexpected end of input" }
                return when (val c = s[i]) {
                    '{' -> parseObj()
                    '[' -> parseArr()
                    '"' -> JsonValue.Str(parseString())
                    't' -> parseKeyword("true", JsonValue.Bool(true))
                    'f' -> parseKeyword("false", JsonValue.Bool(false))
                    'n' -> parseKeyword("null", JsonValue.Nul)
                    else -> {
                        require(c == '-' || c in '0'..'9') { "Unexpected char '$c' at $i" }
                        parseNum()
                    }
                }
            }

            private fun parseObj(): JsonValue.Obj {
                expect('{')
                val fields = LinkedHashMap<String, JsonValue>()
                skipWs()
                if (peek() == '}') { i++; return JsonValue.Obj(fields) }
                while (true) {
                    skipWs()
                    val key = parseString()
                    skipWs()
                    expect(':')
                    fields[key] = parseValue()
                    skipWs()
                    when (peek()) {
                        ',' -> i++
                        '}' -> { i++; return JsonValue.Obj(fields) }
                        else -> throw IllegalArgumentException("Expected ',' or '}' at $i")
                    }
                }
            }

            private fun parseArr(): JsonValue.Arr {
                expect('[')
                val items = ArrayList<JsonValue>()
                skipWs()
                if (peek() == ']') { i++; return JsonValue.Arr(items) }
                while (true) {
                    items.add(parseValue())
                    skipWs()
                    when (peek()) {
                        ',' -> i++
                        ']' -> { i++; return JsonValue.Arr(items) }
                        else -> throw IllegalArgumentException("Expected ',' or ']' at $i")
                    }
                }
            }

            private fun parseString(): String {
                expect('"')
                val sb = StringBuilder()
                while (true) {
                    require(i < s.length) { "Unterminated string" }
                    when (val c = s[i++]) {
                        '"' -> return sb.toString()
                        '\\' -> {
                            require(i < s.length) { "Unterminated escape" }
                            when (val e = s[i++]) {
                                '"' -> sb.append('"')
                                '\\' -> sb.append('\\')
                                '/' -> sb.append('/')
                                'n' -> sb.append('\n')
                                'r' -> sb.append('\r')
                                't' -> sb.append('\t')
                                'b' -> sb.append('\b')
                                'f' -> sb.append('\u000C')
                                'u' -> {
                                    require(i + 4 <= s.length) { "Bad \\u escape" }
                                    val hex = s.substring(i, i + 4)
                                    sb.append(hex.toInt(16).toChar())
                                    i += 4
                                }
                                else -> throw IllegalArgumentException("Bad escape '\\$e'")
                            }
                        }
                        else -> sb.append(c)
                    }
                }
            }

            private fun parseNum(): JsonValue.Num {
                val start = i
                if (peek() == '-') i++
                while (i < s.length && (s[i] in '0'..'9' || s[i] == '.' || s[i] == 'e' || s[i] == 'E' ||
                        s[i] == '+' || s[i] == '-')) i++
                val text = s.substring(start, i)
                return JsonValue.Num(text.toDouble())
            }

            private fun parseKeyword(word: String, value: JsonValue): JsonValue {
                require(s.startsWith(word, i)) { "Expected $word at $i" }
                i += word.length
                return value
            }

            private fun expect(c: Char) {
                skipWs()
                require(i < s.length && s[i] == c) { "Expected '$c' at $i" }
                i++
            }

            private fun peek(): Char {
                skipWs()
                require(i < s.length) { "Unexpected end of input" }
                return s[i]
            }

            private fun skipWs() {
                while (i < s.length && s[i] in " \t\n\r") i++
            }
        }
    }
}

/** Small helpers for building JSON values from Kotlin primitives. */
object Json {
    fun obj(vararg pairs: Pair<String, JsonValue>): JsonValue.Obj = JsonValue.Obj(linkedMapOf(*pairs))
    fun arr(items: List<JsonValue>): JsonValue.Arr = JsonValue.Arr(items)
    fun str(v: String): JsonValue.Str = JsonValue.Str(v)
    fun num(v: Long): JsonValue.Num = JsonValue.Num(v.toDouble())
    fun num(v: Int): JsonValue.Num = JsonValue.Num(v.toDouble())
    fun num(v: Double): JsonValue.Num = JsonValue.Num(v)
    fun bool(v: Boolean): JsonValue.Bool = JsonValue.Bool(v)
    val nul: JsonValue = JsonValue.Nul
}
