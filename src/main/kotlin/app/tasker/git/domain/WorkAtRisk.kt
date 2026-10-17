package app.tasker.git.domain

/** What would be lost by deleting a workspace's worktree and branch. Shown to the user before they confirm. */
data class WorkAtRisk(
    /** Changed or new files not yet committed, as `git status --porcelain` lines (e.g. " M src/App.kt"). */
    val uncommittedFiles: List<String> = emptyList(),
    /** Commits only this branch has (on no other branch and not pushed), newest first, as "abc1234 Subject". */
    val unsavedCommits: List<String> = emptyList(),
) {
    val isEmpty: Boolean get() = uncommittedFiles.isEmpty() && unsavedCommits.isEmpty()
}
