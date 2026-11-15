package app.aerie.sync.infrastructure

import app.aerie.git.infrastructure.GitCliWorktrees
import app.aerie.shared.files.AppData
import app.aerie.sync.application.ConversationChange
import app.aerie.sync.application.RemoteBranches
import app.aerie.sync.application.RemoteSnapshot
import app.aerie.sync.application.SyncException
import app.aerie.sync.application.SyncRemote
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Adapter: the sync repository through the `git` command line, with the user's own git login (credential helper, SSH
 * agent). A shallow copy of it is kept in `sync/repo/` in the app-data folder. Only Aerie's files are written there: the
 * sealed snapshot ([SNAPSHOT]), the sealed Claude conversations ([CONVERSATIONS]) and a README saying what it is. Each
 * push is one commit; only the last [KEEP_PUSHES] stay in the history.
 */
class GitSyncRemote(
    private val dir: File = File(AppData.dir, "sync/repo"),
    private val git: String = GitCliWorktrees.findGit(),
    private val timeoutSeconds: Long = 180,
) : SyncRemote {

    @Synchronized
    override fun fetch(url: String, branch: String?): RemoteSnapshot? {
        prepare(url, branch)
        val file = File(dir, SNAPSHOT).takeIf { it.isFile } ?: return null
        val log = run("log", "-1", "--format=%ct%n%s", "--", SNAPSHOT).takeIf { it.ok }?.out?.lines()
        // Read now: the next fetch may check out another branch over them.
        val conversations = File(dir, CONVERSATIONS).listFiles { f -> f.isDirectory && SAFE_ID.matches(f.name) }.orEmpty()
            .associate { folder -> folder.name to pieces(folder).map { it.readBytes() } }
        return RemoteSnapshot(
            file.readBytes(), log?.getOrNull(0)?.trim()?.toLongOrNull()?.times(1000), log?.getOrNull(1)?.trim()?.ifEmpty { null },
            conversations,
        )
    }

    @Synchronized
    override fun branches(url: String): RemoteBranches {
        connect(url)
        return listRemote()
    }

    @Synchronized
    override fun push(url: String, branch: String?, sealed: ByteArray, conversations: List<ConversationChange>, message: String) {
        var attempt = 0
        while (true) {
            val target = prepare(url, branch)
            val fetched = run("rev-parse", "--verify", "--quiet", "HEAD").takeIf { it.ok }?.out?.trim()
            File(dir, SNAPSHOT).writeBytes(sealed)
            File(dir, "README.md").writeText(README)
            conversations.forEach { change ->
                require(SAFE_ID.matches(change.id)) { "not a conversation id: ${change.id}" }
                val folder = File(dir, "$CONVERSATIONS/${change.id}")
                when (change) {
                    is ConversationChange.Append -> File(folder.apply { mkdirs() }, pieceName(change.index)).writeBytes(change.sealed)
                    is ConversationChange.Replace -> {
                        folder.deleteRecursively()
                        File(folder.apply { mkdirs() }, pieceName(0)).writeBytes(change.sealed)
                    }
                    is ConversationChange.Remove -> folder.deleteRecursively()
                }
            }
            check(run("add", "-A"), "prepare the commit") // the local copy holds only Aerie's files
            check(run(*(identity() + listOf("commit", "--quiet", "--allow-empty", "-m", message)).toTypedArray()), "commit the snapshot")
            val trimmed = keepLast(KEEP_PUSHES)
            val pushed = when {
                fetched == null -> run("push", "--quiet", "origin", "HEAD:refs/heads/$target")
                // History rewritten: only if nobody pushed since it was fetched (then start again from theirs).
                trimmed -> run("push", "--quiet", "--force-with-lease=refs/heads/$target:$fetched", "origin", "HEAD:refs/heads/$target")
                else -> run("push", "--quiet", "origin", "HEAD:refs/heads/$target")
            }
            if (pushed.ok) return
            val raced = pushed.err.contains("rejected") || pushed.err.contains("stale")
            // The conversation changes were worked out from the commit fetched before: on top of another computer's
            // they could write a piece over one of its own. The user pushes again, and they are worked out anew.
            if (raced && conversations.isNotEmpty()) {
                throw SyncException("Another computer pushed to the repository at the same moment. Push again.")
            }
            // Another computer pushed in the meantime: start again from its commit (the newest state wins).
            if (++attempt >= 2 || !raced) throw failure("push to the repository", pushed)
        }
    }

    /** A conversation's pieces in order ("000000.bin", "000001.bin", …). */
    private fun pieces(folder: File): List<File> =
        folder.listFiles { f -> f.isFile && PIECE.matches(f.name) }.orEmpty().sortedBy { it.name }

    private fun pieceName(index: Int) = "%06d.bin".format(index)

    private fun identity() =
        if (run("config", "user.email").out.isBlank()) listOf("-c", "user.name=Aerie", "-c", "user.email=aerie@localhost") else emptyList()

    /**
     * Keeps only the newest [count] commits of HEAD: they are made again on top of each other with nothing before
     * them (same files, messages, authors and dates). Returns whether anything was dropped.
     */
    private fun keepLast(count: Int): Boolean {
        val all = run("rev-list", "--count", "HEAD").out.trim().toIntOrNull() ?: return false
        if (all <= count) return false
        val listed = run("rev-list", "--max-count=$count", "HEAD")
        check(listed, "read the history")
        val commits = listed.out.lines().map { it.trim() }.filter { it.isNotEmpty() }.reversed()
        var parent: String? = null
        for (commit in commits) {
            val info = run("log", "-1", "--format=%T%n%an%n%ae%n%aI%n%cn%n%ce%n%cI%n%s", commit).out.lines()
            val env = mapOf(
                "GIT_AUTHOR_NAME" to info[1], "GIT_AUTHOR_EMAIL" to info[2], "GIT_AUTHOR_DATE" to info[3],
                "GIT_COMMITTER_NAME" to info[4], "GIT_COMMITTER_EMAIL" to info[5], "GIT_COMMITTER_DATE" to info[6],
            )
            val args = listOf("commit-tree", info[0]) + (parent?.let { listOf("-p", it) } ?: emptyList()) + listOf("-m", info.getOrNull(7).orEmpty().ifEmpty { "Aerie state" })
            val made = run(*args.toTypedArray(), env = env)
            check(made, "trim the history")
            parent = made.out.trim()
        }
        check(run("update-ref", "HEAD", parent!!), "trim the history")
        return true
    }

    /**
     * Brings the local copy to the newest commit of [wanted] (null: the repository's default branch); returns the branch
     * to push to. A branch the repository does not have yet starts empty, and the first push creates it.
     */
    private fun prepare(url: String, wanted: String?): String {
        connect(url)
        val remote = listRemote()
        val branch = wanted ?: remote.default
        if (branch == null || branch !in remote.names) {
            val name = branch ?: DEFAULT_BRANCH
            // Nothing there yet: an unborn branch with an empty index, so the first commit holds only Aerie's files.
            run("update-ref", "-d", "refs/heads/$name")
            check(run("symbolic-ref", "HEAD", "refs/heads/$name"), "start the branch $name")
            run("read-tree", "--empty")
            File(dir, SNAPSHOT).delete()
            File(dir, CONVERSATIONS).deleteRecursively()
            return name
        }
        check(run("fetch", "--quiet", "--depth", KEEP_PUSHES.toString(), "origin", branch), "fetch from the repository")
        check(run("checkout", "--quiet", "-f", "-B", branch, "FETCH_HEAD"), "read the repository")
        return branch
    }

    /** Makes the local copy point at [url] (a fresh one when it pointed somewhere else). */
    private fun connect(url: String) {
        val remoteUrl = if (File(dir, ".git").isDirectory) run("config", "--get", "remote.origin.url").out.trim() else null
        if (remoteUrl != url) {
            dir.deleteRecursively()
            dir.mkdirs()
            check(run("init", "--quiet"), "set up the local copy")
            check(run("remote", "add", "origin", url), "set up the local copy")
        }
    }

    private fun listRemote(): RemoteBranches {
        val head = run("ls-remote", "--symref", "origin", "HEAD")
        if (!head.ok) throw failure("reach the repository", head)
        val heads = run("ls-remote", "--heads", "origin").out.lines()
            .mapNotNull { Regex("refs/heads/(\\S+)$").find(it.trim())?.groupValues?.get(1) }.sorted()
        // HEAD may point to a branch that does not exist (a new repository whose first push went to another one).
        val default = Regex("ref: refs/heads/(\\S+)\\s+HEAD").find(head.out)?.groupValues?.get(1)?.takeIf { it in heads }
            ?: listOf(DEFAULT_BRANCH, "master").firstOrNull { it in heads } ?: heads.firstOrNull()
        return RemoteBranches(heads, default)
    }

    private class Result(val code: Int, val out: String, val err: String) {
        val ok get() = code == 0
    }

    private fun check(result: Result, what: String) {
        if (!result.ok) throw failure(what, result)
    }

    private fun failure(what: String, result: Result): SyncException {
        val detail = (result.err.ifBlank { result.out }).lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("hint:") }
            .joinToString(" ").take(400)
        return SyncException("Could not $what${if (detail.isEmpty()) "." else ": $detail"}${hint(detail)}")
    }

    /** What to do about the usual login problems (git runs without a terminal here, so it cannot ask anything). */
    private fun hint(detail: String): String = when {
        detail.contains("Host key verification failed", ignoreCase = true) ->
            " — SSH has not met this server yet and cannot ask you to trust it here. Use the repository's HTTPS address " +
                "(https://…) instead, or run `ssh -T git@<host>` once in a terminal and answer yes."
        detail.contains("Permission denied (publickey)", ignoreCase = true) ->
            " — the server accepted no SSH key from this computer. Use the repository's HTTPS address (https://…) instead, " +
                "or add an SSH key of this computer to your account."
        detail.contains("could not read Username", ignoreCase = true) || detail.contains("terminal prompts disabled", ignoreCase = true) ->
            " — git has no login for this server yet. Sign in once in a terminal, e.g. `git ls-remote <address>`, then try again."
        else -> ""
    }

    private fun run(vararg args: String, env: Map<String, String> = emptyMap()): Result {
        val process = try {
            ProcessBuilder(listOf(git, "-C", dir.path) + args)
                .redirectInput(ProcessBuilder.Redirect.from(File(if (isWindows) "NUL" else "/dev/null")))
                .apply {
                    environment()["GIT_TERMINAL_PROMPT"] = "0" // never wait for a password nobody can type
                    environment()["LC_ALL"] = "C"
                    environment().putAll(env)
                }
                .start()
        } catch (e: java.io.IOException) {
            throw SyncException("Git is not installed or could not be started (${e.message}).")
        }
        val err = StringBuilder()
        val errReader = thread(isDaemon = true) { err.append(process.errorStream.bufferedReader().readText()) }
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw SyncException("git ${args.firstOrNull().orEmpty()} took longer than $timeoutSeconds s and was stopped.")
        }
        errReader.join()
        return Result(process.exitValue(), out, err.toString())
    }

    companion object {
        const val SNAPSHOT = "aerie-state.bin"
        /** A folder per Claude conversation, holding its sealed pieces in order (see [ConversationChange]). */
        const val CONVERSATIONS = "conversations"
        /** Pushes kept in the branch's history: older states are dropped, or the repository grows by a snapshot each time. */
        const val KEEP_PUSHES = 5
        private val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
        private val PIECE = Regex("[0-9]{6}[.]bin")
        private const val DEFAULT_BRANCH = "main"
        private val isWindows = System.getProperty("os.name").lowercase().contains("win")
        private val README = """
            # Aerie state

            This repository holds an encrypted snapshot of an Aerie setup (projects, canvases, notes and tasks, settings,
            presets, terminal scrollback; whatever was ticked in Settings › Sync). `$SNAPSHOT` is encrypted with
            AES-256-GCM using a key derived from a password (PBKDF2-HMAC-SHA256); without the password it cannot be read.
            `$CONVERSATIONS/` holds Claude Code conversations, if ticked: each push adds what was new, encrypted the same
            way, and the pieces in order give the conversation back. Only the last
            $KEEP_PUSHES pushes are kept in the history.

            To bring this state to another computer: Aerie › Settings › Sync › Restore from a repository.
        """.trimIndent() + "\n"
    }
}
