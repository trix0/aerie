package app.tasker.projects.domain

/**
 * Files git does not track that new worktrees need anyway, e.g. `.env`: paths relative to the repository's root,
 * copied into each new workspace's worktree. `*` and `?` may stand in the last part (e.g. `*.local.json` in a `config` folder); a folder
 * is copied with its contents.
 */
object WorktreeCopies {
    /**
     * [entries] cleaned up: trimmed, `\` written as `/`, blanks and repeats dropped. Entries that would reach outside
     * the repository (absolute, `..`) or use wildcards before the last part are refused, with the reason.
     */
    fun clean(entries: List<String>): Result {
        val kept = LinkedHashSet<String>()
        for (raw in entries) {
            val entry = raw.trim().replace('\\', '/')
            if (entry.isEmpty()) continue
            if (entry.startsWith("/") || DRIVE.containsMatchIn(entry)) {
                return Result.Refused("“${raw.trim()}” is not inside the repository: write it relative to the repository's folder.")
            }
            val parts = entry.split('/').filter { it.isNotEmpty() && it != "." }
            if (parts.isEmpty()) continue
            if (parts.any { it == ".." }) return Result.Refused("“${raw.trim()}” reaches outside the repository (..).")
            if (parts.dropLast(1).any { '*' in it || '?' in it }) {
                return Result.Refused("“${raw.trim()}”: wildcards (* and ?) only work in the last part of the path.")
            }
            kept += parts.joinToString("/")
        }
        return Result.Cleaned(kept.toList())
    }

    private val DRIVE = Regex("^[A-Za-z]:")

    sealed interface Result {
        data class Cleaned(val entries: List<String>) : Result
        data class Refused(val reason: String) : Result
    }

    /** Whether file or folder [name] matches [pattern], the last part of an entry (`*` any text, `?` one character). */
    fun matches(pattern: String, name: String): Boolean {
        val regex = buildString {
            for (c in pattern) when (c) {
                '*' -> append(".*")
                '?' -> append('.')
                else -> append(Regex.escape(c.toString()))
            }
        }
        return Regex(regex).matches(name)
    }
}
