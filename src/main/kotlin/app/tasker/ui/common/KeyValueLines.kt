package app.tasker.ui.common

/** Text fields that hold one `name<separator>value` pair per line, e.g. environment variables or HTTP headers. */
object KeyValueLines {
    /** Blank lines and lines without a name or separator are skipped; the value keeps its spaces. */
    fun parse(text: String, separator: Char = '='): Map<String, String> =
        text.lines().mapNotNull { line ->
            val name = line.substringBefore(separator).trim()
            if (name.isEmpty() || separator !in line) null else name to line.substringAfter(separator).let { if (separator == ':') it.trim() else it }
        }.toMap()

    fun format(values: Map<String, String>, separator: String = "="): String =
        values.entries.joinToString("\n") { "${it.key}$separator${it.value}" }
}
