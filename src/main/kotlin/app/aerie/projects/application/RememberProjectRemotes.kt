package app.aerie.projects.application

import app.aerie.git.application.GitException
import app.aerie.git.application.GitWorktrees
import java.io.File

/**
 * Use case: note where each project's repository is cloned from (git's `origin`), so the projects carry it to another
 * computer in a sync and it can be cloned there again. Projects whose folder is not on this computer keep what they
 * have. Runs git, so call it off the UI thread.
 */
class RememberProjectRemotes(private val store: ProjectStore, private val git: GitWorktrees) {
    operator fun invoke() {
        store.projects.value.projects.forEach { project ->
            val repo = project.repoPath?.takeIf { File(it).isDirectory } ?: return@forEach
            val url = try { git.originUrl(repo) } catch (_: GitException) { null } ?: return@forEach
            if (url != project.remoteUrl) store.change(null) { it.setRemoteUrl(project.id, url) }
        }
    }
}
