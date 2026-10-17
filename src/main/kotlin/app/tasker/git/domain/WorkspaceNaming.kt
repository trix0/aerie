package app.tasker.git.domain

import java.text.Normalizer

/**
 * Turns a workspace title into the short name used for its branch (`tasker/<name>`) and its worktree folder.
 * Names stay short and plain ASCII so paths work on every OS (and stay under Windows' path limits).
 */
object WorkspaceNaming {
    const val BRANCH_PREFIX = "tasker/"
    private const val MAX_LENGTH = 40

    /** "Fix the Login bug!" -> "fix-the-login-bug". Never empty. */
    fun slug(title: String): String {
        val cleaned = Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "") // "Café" -> "Cafe"
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
        return cleaned.take(MAX_LENGTH).trimEnd('-').ifEmpty { "workspace" }
    }

    /**
     * A name for [title] whose branch and folder are both free: "refund-api", else "refund-api-2", "refund-api-3", …
     * [takenBranches] are full branch names; [takenFolders] are folder names next to the other worktrees.
     */
    fun pick(title: String, takenBranches: Set<String>, takenFolders: Set<String>): String {
        val base = slug(title)
        val folders = takenFolders.map { it.lowercase() }.toSet() // Windows and macOS folders ignore case
        return generateSequence(1) { it + 1 }
            .map { if (it == 1) base else "$base-$it" }
            .first { branchFor(it) !in takenBranches && it !in folders }
    }

    fun branchFor(name: String) = BRANCH_PREFIX + name
}
