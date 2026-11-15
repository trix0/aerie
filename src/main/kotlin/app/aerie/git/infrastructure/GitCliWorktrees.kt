package app.aerie.git.infrastructure

import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.Checkout
import app.aerie.git.domain.WorkAtRisk
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Adapter: runs the `git` command line. Works with any git version that has `git worktree` (2.17+). */
class GitCliWorktrees(
    private val git: String = findGit(),
    private val timeoutSeconds: Long = 60,
) : GitWorktrees {

    override fun repoRoot(path: String): String? {
        if (!File(path).isDirectory) return null
        val result = run(path, "rev-parse", "--show-toplevel")
        return if (result.ok) canonical(result.out.trim()) else null
    }

    override fun defaultBranch(repo: String): String? {
        val remoteHead = run(repo, "symbolic-ref", "--quiet", "--short", "refs/remotes/origin/HEAD")
        if (remoteHead.ok && remoteHead.out.isNotBlank()) return remoteHead.out.trim().removePrefix("origin/")
        val current = run(repo, "branch", "--show-current")
        // A repository without commits has a current branch name but nothing to branch from.
        if (current.ok && current.out.isNotBlank() && hasCommit(repo, current.out.trim())) return current.out.trim()
        return localBranches(repo).firstOrNull()
    }

    override fun localBranches(repo: String): List<String> =
        check(run(repo, "for-each-ref", "--format=%(refname:short)", "refs/heads")).lines().filter { it.isNotBlank() }

    override fun checkout(path: String): Checkout? {
        val root = repoRoot(path) ?: return null
        val branch = run(root, "symbolic-ref", "--quiet", "--short", "HEAD").takeIf { it.ok }?.out?.trim()?.takeIf { it.isNotEmpty() }
        // The first worktree listed is always the main one.
        val main = check(run(root, "worktree", "list", "--porcelain")).lineSequence()
            .firstOrNull { it.startsWith("worktree ") }?.removePrefix("worktree ")?.let(::canonical) ?: root
        return Checkout(root, branch, main)
    }

    override fun addWorktree(repo: String, worktreePath: String, branch: String, base: String) {
        val start = when {
            hasCommit(repo, "refs/heads/$base") -> base
            hasCommit(repo, "refs/remotes/origin/$base") -> "origin/$base" // only on the remote so far
            hasCommit(repo, base) -> base // e.g. "origin/main", a tag or a commit id
            else -> throw GitException("Branch '$base' does not exist in ${File(repo).name}.")
        }
        prune(repo)
        check(run(repo, "worktree", "add", "--no-track", "-b", branch, worktreePath, start))
    }

    override fun checkoutWorktree(repo: String, worktreePath: String, branch: String) {
        prune(repo)
        when {
            hasCommit(repo, "refs/heads/$branch") -> check(run(repo, "worktree", "add", worktreePath, branch))
            // Only on the remote (e.g. a fresh clone on another computer): continue it as a local branch.
            hasCommit(repo, "refs/remotes/origin/$branch") ->
                check(run(repo, "worktree", "add", "--track", "-b", branch, worktreePath, "origin/$branch"))
            else -> throw GitException("Branch '$branch' does not exist in ${File(repo).name}.")
        }
    }

    override fun originUrl(repo: String): String? =
        run(repo, "remote", "get-url", "origin").takeIf { it.ok }?.out?.trim()?.ifEmpty { null }

    override fun onOrigin(repo: String, branch: String): Boolean = hasCommit(repo, "refs/remotes/origin/$branch")

    override fun clone(url: String, path: String) {
        val target = File(path)
        if (target.exists() && target.list()?.isNotEmpty() == true) throw GitException("${target.path} already exists and is not empty.")
        val parent = target.absoluteFile.parentFile ?: throw GitException("${target.path} is not a full path.")
        if (!parent.isDirectory && !parent.mkdirs()) throw GitException("Could not make the folder ${parent.path}.")
        check(run(parent.path, "clone", "--quiet", url, target.absolutePath, timeout = CLONE_TIMEOUT_SECONDS))
    }

    override fun workAtRisk(repo: String, worktreePath: String, branch: String): WorkAtRisk {
        // A folder without files is what is left of a worktree whose removal was cut short: nothing to lose there.
        val uncommitted = if (File(worktreePath).isDirectory && !holdsNoFiles(File(worktreePath))) {
            check(run(worktreePath, "status", "--porcelain", "--untracked-files=all")).lines().filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        val ref = "refs/heads/$branch"
        val unsaved = if (hasCommit(repo, ref)) {
            // Commits reachable only from this branch: on no other local branch, no tag and no remote.
            // (--exclude takes the short name: with --branches, patterns must not start with refs/heads/.)
            check(run(repo, "log", "--format=%h %s", ref, "--not", "--exclude=$branch", "--branches", "--tags", "--remotes", "--"))
                .lines().filter { it.isNotBlank() }
        } else {
            emptyList()
        }
        return WorkAtRisk(uncommitted, unsaved)
    }

    override fun removeWorktree(repo: String, worktreePath: String) {
        val dir = File(worktreePath)
        var failed: Result? = null
        var attempts = 0
        // A terminal stopped a moment ago may still hold files open (Windows), so try a few times.
        while (dir.exists() && attempts < REMOVE_ATTEMPTS) {
            if (attempts > 0) Thread.sleep(REMOVE_RETRY_MILLIS)
            // git may have deleted the files and forgotten the worktree but not the folder, which was still in use.
            // git no longer takes that folder as a worktree, so an empty one is deleted directly.
            if (holdsNoFiles(dir)) dir.deleteRecursively() else failed = run(repo, "worktree", "remove", "--force", "--force", worktreePath).takeIf { !it.ok }
            attempts++
        }
        if (dir.exists()) {
            throw GitException(failed?.err?.trim()?.takeIf { it.isNotEmpty() } ?: "Could not delete $worktreePath: a program may still be using it.")
        }
        prune(repo)
    }

    private fun holdsNoFiles(dir: File) = dir.walk().none { it.isFile }

    /** Forgets worktrees whose folders were deleted by hand, so their branches and paths can be used again. */
    private fun prune(repo: String) {
        check(run(repo, "worktree", "prune"))
    }

    override fun deleteBranch(repo: String, branch: String) {
        if (hasCommit(repo, "refs/heads/$branch")) check(run(repo, "branch", "-D", branch))
    }

    private fun hasCommit(repo: String, ref: String) = run(repo, "rev-parse", "--verify", "--quiet", "$ref^{commit}").ok

    private class Result(val code: Int, val out: String, val err: String) {
        val ok get() = code == 0
    }

    private fun check(result: Result): String {
        if (!result.ok) throw GitException(result.err.trim().ifEmpty { "git failed (exit ${result.code})" })
        return result.out
    }

    private fun run(dir: String, vararg args: String, timeout: Long = timeoutSeconds): Result {
        val process = try {
            ProcessBuilder(listOf(git, "-C", dir, "-c", "core.quotepath=false") + args)
                .redirectInput(ProcessBuilder.Redirect.from(File(if (isWindows) "NUL" else "/dev/null")))
                .apply {
                    environment()["GIT_TERMINAL_PROMPT"] = "0" // never wait for a password
                    environment()["GIT_OPTIONAL_LOCKS"] = "0" // status must not block a running agent's git
                    environment()["LC_ALL"] = "C" // messages in English, as shown to the user
                }
                .start()
        } catch (e: java.io.IOException) {
            throw GitException("Git is not installed or could not be started (${e.message}).")
        }
        val err = StringBuilder()
        val errReader = thread(isDaemon = true) { err.append(process.errorStream.bufferedReader().readText()) }
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw GitException("git ${args.firstOrNull().orEmpty()} took longer than $timeout s and was stopped.")
        }
        errReader.join()
        return Result(process.exitValue(), out, err.toString())
    }

    private fun canonical(path: String) = File(path).canonicalPath

    companion object {
        private val isWindows = System.getProperty("os.name").lowercase().contains("win")
        private const val REMOVE_ATTEMPTS = 4
        private const val REMOVE_RETRY_MILLIS = 400L
        private const val CLONE_TIMEOUT_SECONDS = 30 * 60L

        /** Git on PATH, else the usual install places (apps started from Finder get a minimal PATH). */
        fun findGit(): String {
            val name = if (isWindows) "git.exe" else "git"
            val onPath = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar)
                .map { File(it, name) }.firstOrNull { it.canExecute() }
            val known = if (isWindows) {
                listOf("C:\\Program Files\\Git\\cmd\\git.exe", "C:\\Program Files (x86)\\Git\\cmd\\git.exe")
            } else {
                listOf("/opt/homebrew/bin/git", "/usr/local/bin/git", "/usr/bin/git")
            }
            return onPath?.path ?: known.firstOrNull { File(it).canExecute() } ?: name
        }
    }
}
