package app.aerie.workspaces.application

import app.aerie.agents.domain.ShellSyntax

/** Port: runs a project's own workspace script (create or remove a workspace) in the user's shell, and waits. */
interface WorkspaceScript {
    /**
     * Runs [command] in [workingDirectory], with the shell it is written in ([language]; null: the user's own shell).
     * Never throws: a program that cannot start is a failed [Outcome].
     */
    fun run(command: String, workingDirectory: String, language: ShellSyntax? = null): Outcome

    data class Outcome(val exitCode: Int, val output: String) {
        val ok: Boolean get() = exitCode == 0

        /** Why it failed, for the user: the end of its output (where scripts print errors), else the exit code. */
        fun failure(command: String): String = "“$command” failed (exit $exitCode)" + tail()

        /** Why a remove that exited 0 did not count: [folder] is still on disk, with the end of its output. */
        fun stillThere(command: String, folder: String): String = "“$command” finished but $folder is still there" + tail()

        private fun tail(): String {
            val tail = output.lines().map { it.trimEnd() }.filter { it.isNotEmpty() }.takeLast(TAIL_LINES).joinToString("\n")
            return if (tail.isEmpty()) "." else ":\n$tail"
        }
    }

    companion object {
        private const val TAIL_LINES = 12

        /** For projects without a script, and tests that do not need one. */
        val None = object : WorkspaceScript {
            override fun run(command: String, workingDirectory: String, language: ShellSyntax?) = Outcome(127, "No script runner.")
        }
    }
}
