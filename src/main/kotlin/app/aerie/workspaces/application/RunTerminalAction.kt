package app.aerie.workspaces.application

import app.aerie.agents.domain.ShellSyntax
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.TerminalAction
import app.aerie.sessions.application.SendInput
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Use case: press one of the project's terminal actions on a workspace. A [TerminalAction.Kind.Type] action writes into
 * its terminal; a [TerminalAction.Kind.Run] action runs its command in the workspace's folder and waits for it, so call
 * this off the UI thread.
 */
class RunTerminalAction(
    private val projects: ProjectStore,
    private val sendInput: SendInput,
    private val script: WorkspaceScript,
    private val syntax: ShellSyntax,
    /** Where a workspace really is: `~` and blanks expanded (as its terminal starts there). */
    private val resolveFolder: (String) -> String = { it },
    /** The kept scripts of [TerminalAction.Kind.Script] buttons. */
    private val files: app.aerie.projects.application.ActionFiles? = null,
    /** Whether a terminal's screen shows Claude Code now (also when the user started it in a Shell workspace). */
    private val showsClaude: (TerminalId) -> Boolean = { false },
) {
    sealed interface Result {
        data object Typed : Result
        data class Ran(val output: String) : Result
        data object NotFound : Result
        data class Failed(val reason: String) : Result
    }

    /** A running command: which workspace, which action. */
    data class Running(val workspace: TerminalId, val action: String)

    private val runningNow = MutableStateFlow(emptySet<Running>())

    /** Commands still running, so their buttons can say so. */
    val running: StateFlow<Set<Running>> = runningNow.asStateFlow()

    operator fun invoke(id: TerminalId, actionName: String): Result {
        val (project, workspace) = projects.findWorkspace(id) ?: return Result.NotFound
        val action = project.terminalActions.firstOrNull { it.name.equals(actionName.trim(), ignoreCase = true) } ?: return Result.NotFound
        val folder = resolveFolder(workspace.config.workingDirectory)
        return when (action.kind) {
            TerminalAction.Kind.Type -> {
                type(id, action.typed(folder))
                Result.Typed
            }
            TerminalAction.Kind.Run -> runInBackground(id, action, action.commandLine(folder, syntax), folder)
            TerminalAction.Kind.Script -> {
                val file = files?.file(action.script)
                    ?: return Result.Failed("The script of “${action.name}” is missing: choose it again in Project settings.")
                // Typed into the terminal, so its output shows there. In Claude Code the line would be a prompt, so
                // (unless the button says otherwise) it goes in as a ! shell command, run in Claude's Bash-style shell.
                val claude = workspace.config.resumesConversation || showsClaude(id)
                val line = action.scriptCommandLine(
                    file.absolutePath, folder, if (claude) ShellSyntax.Posix else syntax, windows = syntax == ShellSyntax.PowerShell,
                )
                if (claude && action.shellInClaude) {
                    sendInput(id, "!")
                    Thread.sleep(ENTER_DELAY_MS) // Claude switches to its shell mode on the !
                }
                type(id, "$line\r")
                Result.Typed
            }
        }
    }

    /** Types [typed] into terminal [id]; a final Enter goes apart (TUIs such as Claude Code take a burst ending in Enter as pasted text). */
    private fun type(id: TerminalId, typed: String) {
        val text = typed.removeSuffix("\r")
        sendInput(id, text)
        if (typed.endsWith("\r")) {
            if (text.isNotEmpty()) Thread.sleep(ENTER_DELAY_MS)
            sendInput(id, "\r")
        }
    }

    private fun runInBackground(id: TerminalId, action: TerminalAction, line: String, folder: String): Result {
        val key = Running(id, action.name)
        if (key in runningNow.value) return Result.Failed("“${action.name}” is still running.")
        runningNow.update { it + key }
        return try {
            val outcome = script.run(line, folder)
            if (outcome.ok) Result.Ran(outcome.output) else Result.Failed(outcome.failure(line))
        } finally {
            runningNow.update { it - key }
        }
    }

    private companion object {
        const val ENTER_DELAY_MS = 60L
    }
}
