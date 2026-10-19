package app.tasker.git.domain

/**
 * What a workspace left behind in a repository when it did not close cleanly (Tasker crashed, a removal was cut
 * short, a folder was copied by hand): a `tasker/<name>` branch and/or a `<name>` folder in the worktrees folder
 * that no workspace uses. The two are paired by name.
 */
data class Leftover(
    val name: String,
    /** The branch, e.g. `tasker/fix-login`; null when only the folder is left. */
    val branch: String?,
    /** The folder's name in the worktrees folder; null when only the branch is left. */
    val folder: String?,
) {
    companion object {
        /**
         * The leftovers among a repository's [branches] and the [folders] in its worktrees folder: Tasker's branches
         * and every folder, minus the ones workspaces use ([usedBranches], [usedFolders]). Sorted by name.
         */
        fun find(branches: Collection<String>, folders: Collection<String>, usedBranches: Set<String>, usedFolders: Set<String>): List<Leftover> {
            val names = branches.filter { it.startsWith(WorkspaceNaming.BRANCH_PREFIX) && it !in usedBranches }
                .map { it.removePrefix(WorkspaceNaming.BRANCH_PREFIX) }
            val freeFolders = folders.filter { it !in usedFolders }.toSet()
            return (names + freeFolders).distinct().sorted().mapNotNull { name ->
                val branch = WorkspaceNaming.branchFor(name).takeIf { name in names }
                val folder = name.takeIf { it in freeFolders }
                // A free folder named like a used branch (or the other way round) still belongs to that workspace.
                if (branch == null && WorkspaceNaming.branchFor(name) in usedBranches) return@mapNotNull null
                if (folder == null && name in usedFolders) return@mapNotNull null
                Leftover(name, branch, folder)
            }
        }
    }
}
