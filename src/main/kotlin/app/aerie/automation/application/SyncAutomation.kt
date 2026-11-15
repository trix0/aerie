package app.aerie.automation.application

import app.aerie.shared.kernel.Clock
import app.aerie.sync.application.ListSyncBranches
import app.aerie.workspaces.application.SetUpThisComputer
import app.aerie.sync.application.OpenSyncRepository
import app.aerie.sync.application.PushState
import app.aerie.sync.application.SyncException
import app.aerie.sync.application.SyncStore
import app.aerie.sync.application.UpdateSyncSettings
import app.aerie.sync.domain.SyncPart

/**
 * Sync for outside callers: status, the repository, the parts and a push. Connecting and restoring need the password,
 * and that is typed by the user in Settings › Sync only: it never passes through the API.
 */
class SyncAutomation(
    private val store: SyncStore,
    private val update: UpdateSyncSettings,
    private val push: PushState,
    private val listBranches: ListSyncBranches,
    private val open: OpenSyncRepository,
    private val clock: Clock,
    private val thisComputer: SetUpThisComputer? = null,
    /** Checks this computer again (blocks while git runs). */
    private val checkThisComputer: () -> Unit = {},
    /** The project named or with id [ref]; null when there is none. */
    private val projectOf: (String) -> app.aerie.projects.domain.Project? = { null },
    /** What the Claude conversations weigh here (null: not available). */
    private val conversationsFound: (() -> app.aerie.sync.application.ConversationSync.Found)? = null,
) {
    /** What the check of this computer found and did (see [SetUpThisComputer]); runs it again first when [again]. */
    fun thisComputer(again: Boolean): Map<String, Any?> {
        val setUp = thisComputer ?: throw AutomationException("Not available.")
        if (again) checkThisComputer()
        return mapOf("findings" to setUp.findings.value.map(::findingMap), "ok" to setUp.findings.value.none { it.needsUser })
    }

    /** Clones project [ref]'s missing repository from [url] and makes its workspaces again. Blocks while git runs. */
    fun cloneProject(ref: String, url: String): Map<String, Any?> {
        val setUp = thisComputer ?: throw AutomationException("Not available.")
        val project = projectOf(ref) ?: throw AutomationException("No project '$ref'.")
        if (project.repoPath == null) throw AutomationException("${project.name} is not a git project.")
        setUp.clone(project.id, url)
        return thisComputer(again = false)
    }

    private val SetUpThisComputer.Finding.needsUser: Boolean
        get() = this is SetUpThisComputer.Finding.NeedsAddress || this is SetUpThisComputer.Finding.CloneFailed || this is SetUpThisComputer.Finding.NeedsGitBash

    private fun findingMap(f: SetUpThisComputer.Finding): Map<String, Any?> = when (f) {
        is SetUpThisComputer.Finding.NeedsAddress -> mapOf("kind" to "needs_address", "project" to f.name, "path" to f.path, "suggestion" to f.suggestion,
            "fix" to "clone_project with the repository's address")
        is SetUpThisComputer.Finding.Cloning -> mapOf("kind" to "cloning", "project" to f.name, "url" to f.url, "path" to f.path)
        is SetUpThisComputer.Finding.CloneFailed -> mapOf("kind" to "clone_failed", "project" to f.name, "url" to f.url, "reason" to f.reason)
        is SetUpThisComputer.Finding.Cloned -> mapOf("kind" to "cloned", "project" to f.name, "path" to f.path, "workspacesRecreating" to f.recreating)
        is SetUpThisComputer.Finding.NeedsGitBash -> mapOf("kind" to "needs_git_bash", "project" to f.name, "fix" to "Install Git for Windows, then check again")
        is SetUpThisComputer.Finding.CommandsAdapted -> mapOf("kind" to "commands_adapted", "count" to f.count)
    }

    fun status(): Map<String, Any?> {
        val s = store.settings.value
        return mapOf(
            "repository" to s.repoUrl,
            "branch" to (s.branch ?: "(the repository's default branch)"),
            "connected" to s.connected,
            "parts" to SyncPart.entries.associate { it.name.lowercase() to (it in s.parts) },
            "conversations" to if (SyncPart.Conversations in s.parts) conversationsFound?.let { found -> runCatching { found() }.getOrNull()?.let { mapOf("onThisComputer" to it.count, "bytes" to it.bytes) } } else null,
            "lastPushSecondsAgo" to s.lastPushMillis?.let { (clock.nowMillis() - it) / 1000 },
            "pushing" to push.pushing.value,
            "note" to if (s.connected) null else "The user connects with a password in Settings › Sync (Ctrl+, / ⌘,).",
        )
    }

    fun setRepository(url: String?): Map<String, Any?> {
        update.setRepo(url)
        return status()
    }

    /** Blank: the repository's default branch. */
    fun setBranch(name: String?): Map<String, Any?> = try {
        update.setBranch(name)
        status()
    } catch (e: SyncException) {
        throw AutomationException(e.message ?: "Not a valid branch name.")
    }

    fun branches(): Map<String, Any?> = try {
        val url = store.settings.value.repoUrl ?: throw AutomationException("No sync repository yet: set one with set_sync.")
        val found = listBranches(url)
        mapOf("branches" to found.names, "default" to found.default, "current" to store.settings.value.branch)
    } catch (e: SyncException) {
        throw AutomationException(e.message ?: "Could not list the branches.")
    }

    /** Reaches the repository (default: the chosen one) and tells what its snapshot is, without the password. */
    fun check(url: String?, branch: String?): Map<String, Any?> = try {
        val s = store.settings.value
        val repo = url?.ifBlank { null } ?: s.repoUrl ?: throw AutomationException("No sync repository yet: give repository, or set one with set_sync.")
        val opened = open(repo, if (url.isNullOrBlank()) branch ?: s.branch else branch)
        mapOf(
            "repository" to opened.url,
            "reachable" to true,
            "branch" to opened.branch,
            "branches" to opened.branches.names,
            "default" to opened.branches.default,
            "snapshot" to opened.snapshot?.let { snap ->
                mapOf(
                    "pushedFrom" to snap.machine,
                    "pushedSecondsAgo" to snap.pushedAtMillis?.let { (clock.nowMillis() - it) / 1000 },
                    "bytes" to snap.sealed.size,
                )
            },
            "note" to "Restoring or connecting needs the password: the user types it in Settings › Sync.",
        )
    } catch (e: SyncException) {
        throw AutomationException(e.message ?: "Could not reach the repository.")
    }

    fun setParts(parts: Map<String, Boolean>): Map<String, Any?> {
        parts.forEach { (name, on) ->
            val part = SyncPart.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
                ?: throw AutomationException("Unknown part '$name'. Use: ${SyncPart.entries.joinToString { it.name.lowercase() }}")
            update.setPart(part, on)
        }
        return status()
    }

    fun pushNow(): Map<String, Any?> = try {
        val pushed = push()
        status() + mapOf("pushedFiles" to pushed.files, "pushedBytes" to pushed.bytes, "pushedConversations" to pushed.conversations, "pushedConversationBytes" to pushed.conversationBytes)
    } catch (e: SyncException) {
        throw AutomationException(e.message ?: "Sync failed")
    }
}
