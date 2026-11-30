package app.aerie.projects.domain

import app.aerie.agents.domain.ShellQuoting
import app.aerie.agents.domain.ShellSyntax

/**
 * A project's own command run when one of its workspaces is force-deleted (after its terminal stopped and it left
 * the canvas), e.g. `./session remove {slug} --force` or `rm -rf {folder}`. It may use `{slug}` (the workspace's name:
 * the script's slug, else its folder's name), `{branch}`, `{folder}` (the workspace's folder) and `{repo}` (the
 * repository folder); every value but `{slug}` is quoted for the shell. It runs in the repository, or in the
 * workspace's folder in a project without one.
 */
object ForceDeleteCommand {
    const val SLUG = "{slug}"
    const val BRANCH = "{branch}"
    const val FOLDER = "{folder}"
    const val REPO = "{repo}"

    fun line(template: String, slug: String, branch: String, folder: String, repo: String, syntax: ShellSyntax): String {
        fun quoted(path: String) = ShellQuoting.quote(if (syntax == ShellSyntax.Posix) path.replace('\\', '/') else path, syntax)
        return template.trim()
            .replace(SLUG, slug)
            .replace(BRANCH, ShellQuoting.quote(branch, syntax))
            .replace(FOLDER, quoted(folder))
            .replace(REPO, quoted(repo))
    }
}
