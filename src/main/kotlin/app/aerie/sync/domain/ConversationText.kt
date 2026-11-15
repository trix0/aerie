package app.aerie.sync.domain

/**
 * Claude Code's conversation files: JSON Lines (one JSON object per line, UTF-8), each entry noting the folder Claude
 * ran in (`"cwd"`). Read as text without a full JSON parser: everything but the strings changed stays byte for byte.
 */
object ConversationText {
    private const val NEWLINE = '\n'.code.toByte()

    /** [bytes] up to its last complete line: a file read while Claude writes may end in half an entry. */
    fun complete(bytes: ByteArray): ByteArray {
        val end = bytes.lastIndexOf(NEWLINE)
        return if (end == bytes.size - 1) bytes else bytes.copyOf(end + 1)
    }

    /** How many complete entries (lines) [bytes] holds. */
    fun entries(bytes: ByteArray): Int = bytes.count { it == NEWLINE }

    /** The folder Claude Code ran this conversation in: the first entry's `"cwd"`, or null when none says. */
    fun workingDirectory(bytes: ByteArray): String? {
        val text = bytes.decodeToString()
        var from = 0
        while (true) {
            val at = text.indexOf("\"cwd\"", from)
            if (at < 0) return null
            from = at + 5
            if (at > 0 && text[at - 1] == '\\') continue // inside a string: an escaped quote
            var i = from
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length || text[i] != ':') continue
            i++
            while (i < text.length && text[i].isWhitespace()) i++
            if (i >= text.length || text[i] != '"') continue
            val end = stringEnd(text, i) ?: return null
            return decode(text.substring(i + 1, end)).takeIf { it.isNotBlank() }
        }
    }

    /**
     * [bytes] with [rewrite] applied to every JSON string in it (keys too), e.g. [HomeRewrite.rewrite] to move paths
     * to another computer's home. Strings it leaves alone keep their exact bytes.
     */
    fun rewritePaths(bytes: ByteArray, rewrite: (String) -> String): ByteArray {
        val text = bytes.decodeToString()
        val out = StringBuilder(text.length + 1024)
        var i = 0
        while (i < text.length) {
            val quote = text.indexOf('"', i)
            if (quote < 0) break
            out.append(text, i, quote)
            val end = stringEnd(text, quote)
            if (end == null) { // cut short: keep the rest as it is
                i = quote
                break
            }
            val raw = text.substring(quote + 1, end)
            // Only a string with a separator can hold a path.
            val replaced = if ('/' in raw || '\\' in raw) decode(raw).let { s -> rewrite(s).takeIf { it != s } } else null
            out.append('"').append(if (replaced == null) raw else encode(replaced)).append('"')
            i = end + 1
        }
        out.append(text, i, text.length)
        return out.toString().encodeToByteArray()
    }

    /**
     * The folder Claude Code keeps the conversations of [workingDirectory] in, under its `projects` folder: every
     * character but a letter or digit becomes '-' (`C:\Users\ana\dev\app` is `C--Users-ana-dev-app`).
     */
    fun folderName(workingDirectory: String): String =
        workingDirectory.map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9') it else '-' }.joinToString("")

    /** The index of the quote closing the string opened at [open], or null when it is not closed. */
    private fun stringEnd(text: String, open: Int): Int? {
        var i = open + 1
        while (i < text.length) {
            when (text[i]) {
                '\\' -> i += 2
                '"' -> return i
                else -> i++
            }
        }
        return null
    }

    private fun decode(raw: String): String {
        if ('\\' !in raw) return raw
        val out = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c != '\\' || i + 1 >= raw.length) {
                out.append(c)
                i++
                continue
            }
            when (val e = raw[i + 1]) {
                'n' -> out.append('\n')
                'r' -> out.append('\r')
                't' -> out.append('\t')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> {
                    val code = raw.substring(i + 2, minOf(i + 6, raw.length)).toIntOrNull(16)
                    if (code == null || i + 6 > raw.length) {
                        out.append(raw, i, minOf(i + 6, raw.length))
                    } else {
                        out.append(code.toChar())
                    }
                    i += 6
                    continue
                }
                else -> out.append(e) // \" \\ \/
            }
            i += 2
        }
        return out.toString()
    }

    private fun encode(s: String): String {
        val out = StringBuilder(s.length + 16)
        for (c in s) {
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> out.append("\\u%04x".format(c.code))
                else -> out.append(c)
            }
        }
        return out.toString()
    }
}
