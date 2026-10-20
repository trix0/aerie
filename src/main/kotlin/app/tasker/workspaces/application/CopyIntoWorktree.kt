package app.tasker.workspaces.application

import app.tasker.projects.domain.WorktreeCopies
import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Copies a project's untracked files (e.g. `.env`, see [WorktreeCopies]) from the repository into a new worktree.
 * Files already in the worktree are kept (git put them there, or the user changed them); missing sources are skipped.
 */
internal object CopyIntoWorktree {
    /** Returns the entries that could not be copied, with the reason; empty when all went well. */
    fun run(repo: File, worktree: File, entries: List<String>): List<String> {
        val problems = ArrayList<String>()
        for (entry in entries) {
            val folder = entry.substringBeforeLast('/', "")
            val last = entry.substringAfterLast('/')
            val sources = if ('*' in last || '?' in last) {
                File(repo, folder).listFiles().orEmpty().filter { WorktreeCopies.matches(last, it.name) }.sortedBy { it.name }
            } else {
                listOf(File(repo, entry)).filter { it.exists() }
            }
            for (source in sources) {
                val relative = source.relativeTo(repo).invariantSeparatorsPath
                // A pattern could match the .git folder or a worktree inside the repository: never copy those.
                if (relative == ".git" || relative.startsWith(".git/")) continue
                try {
                    copy(source, File(worktree, relative))
                } catch (e: IOException) {
                    problems += "$relative: ${e.message ?: e.javaClass.simpleName}"
                }
            }
        }
        return problems
    }

    private fun copy(source: File, target: File) {
        if (source.isDirectory) {
            source.walkTopDown().filter { it.isFile }.forEach { file -> copyFile(file, File(target, file.relativeTo(source).path)) }
        } else {
            copyFile(source, target)
        }
    }

    private fun copyFile(source: File, target: File) {
        if (target.exists()) return
        target.parentFile?.mkdirs()
        Files.copy(source.toPath(), target.toPath())
    }
}
