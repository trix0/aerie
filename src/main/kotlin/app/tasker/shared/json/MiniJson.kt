package app.tasker.shared.json

/**
 * Minimal JSON reader/writer used by the canvas file and the automation API (objects, arrays, strings, numbers, booleans, null).
 * Kept dependency-free on purpose; swap for kotlinx.serialization when the schema grows.
 */
object MiniJson {

    fun write(value: Any?): String = StringBuilder().also { write(value, it, 0) }.toString()

    private fun write(value: Any?, out: StringBuilder, indent: Int) {
        when (value) {
            null -> out.append("null")
            is String -> writeString(value, out)
            is Boolean -> out.append(value)
            is Float -> out.append(if (value % 1f == 0f) value.toLong().toString() else value.toString())
            is Double -> out.append(if (value % 1.0 == 0.0) value.toLong().toString() else value.toString())
            is Number -> out.append(value.toString())
            is Map<*, *> -> {
                if (value.isEmpty()) { out.append("{}"); return }
                out.append("{\n")
                value.entries.forEachIndexed { i, (k, v) ->
                    out.append("  ".repeat(indent + 1)); writeString(k.toString(), out); out.append(": ")
                    write(v, out, indent + 1)
                    if (i < value.size - 1) out.append(',')
                    out.append('\n')
                }
                out.append("  ".repeat(indent)).append('}')
            }
            is List<*> -> {
                if (value.isEmpty()) { out.append("[]"); return }
                out.append("[\n")
                value.forEachIndexed { i, v ->
                    out.append("  ".repeat(indent + 1)); write(v, out, indent + 1)
                    if (i < value.size - 1) out.append(',')
                    out.append('\n')
                }
                out.append("  ".repeat(indent)).append(']')
            }
            else -> error("Unsupported JSON value: ${value::class}")
        }
    }

    private fun writeString(s: String, out: StringBuilder) {
        out.append('"')
        for (c in s) when (c) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            else -> if (c < ' ') out.append("\\u%04x".format(c.code)) else out.append(c)
        }
        out.append('"')
    }

    fun parse(text: String): Any? = Parser(text).run { val v = value(); skipWs(); require(pos == text.length) { "Trailing data at $pos" }; v }

    private class Parser(val s: String) {
        var pos = 0

        fun value(): Any? {
            skipWs()
            return when (val c = s[pos]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) num() else error("Unexpected '$c' at $pos")
            }
        }

        private fun obj(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (s[pos] == '}') { pos++; return map }
            while (true) {
                skipWs(); val key = str(); skipWs(); expect(':')
                map[key] = value(); skipWs()
                if (s[pos] == ',') { pos++; continue }
                expect('}'); return map
            }
        }

        private fun arr(): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWs()
            if (s[pos] == ']') { pos++; return list }
            while (true) {
                list += value(); skipWs()
                if (s[pos] == ',') { pos++; continue }
                expect(']'); return list
            }
        }

        private fun str(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                val c = s[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> when (val e = s[pos++]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r'); 't' -> sb.append('\t')
                        'b' -> sb.append('\b'); 'f' -> sb.append('\u000c')
                        'u' -> { sb.append(s.substring(pos, pos + 4).toInt(16).toChar()); pos += 4 }
                        else -> sb.append(e)
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): Double {
            val start = pos
            while (pos < s.length && (s[pos].isDigit() || s[pos] in "+-.eE")) pos++
            return s.substring(start, pos).toDouble()
        }

        private fun literal(word: String, v: Any?): Any? {
            require(s.startsWith(word, pos)) { "Expected $word at $pos" }
            pos += word.length
            return v
        }

        private fun expect(c: Char) {
            require(pos < s.length && s[pos] == c) { "Expected '$c' at $pos" }
            pos++
        }

        fun skipWs() { while (pos < s.length && s[pos].isWhitespace()) pos++ }
    }
}
