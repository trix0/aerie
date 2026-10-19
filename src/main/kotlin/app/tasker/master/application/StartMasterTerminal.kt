package app.tasker.master.application

import app.tasker.agents.application.PresetStore
import app.tasker.agents.domain.ShellSyntax
import app.tasker.agents.domain.claudeStyle
import app.tasker.master.domain.MasterTerminal
import app.tasker.projects.application.ProjectStore
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.StartSession
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: show a project's master terminal, starting it if it is not running yet (or, with `restart`, starting it
 * again). It runs the project's master preset in the repository, with Tasker's own MCP server and its brief.
 */
class StartMasterTerminal(
    private val projects: ProjectStore,
    private val presets: PresetStore,
    private val sessions: SessionRegistry,
    private val startSession: StartSession,
    private val shell: ShellSyntax,
    private val briefs: MasterBriefs,
    /** The project's master MCP config file; null: none. */
    private val mcpConfigOf: (ProjectId) -> String? = { null },
) {
    /** The master's id, or null when the project does not exist. A master that has exited stays as it is unless [restart]. */
    operator fun invoke(project: ProjectId, restart: Boolean = false): TerminalId? {
        val p = projects.projects.value.find(project) ?: return null
        val id = MasterTerminal.idOf(project)
        if (!restart && sessions[id] != null) return id
        val preset = MasterTerminal.presetFor(p, presets.library.value)
        val command = MasterTerminal.commandLine(preset, shell, mcpConfigOf(project), briefs.write(project, MasterTerminal.brief(p)), MasterTerminal.conversationOf(project))
        startSession(id, command, MasterTerminal.workingDirectory(p), preset.environment, keepOutput = !preset.claudeStyle)
        return id
    }

    /** Whether the project's master is running (or has run and exited) in this run of Tasker. */
    fun isStarted(project: ProjectId): Boolean = sessions[MasterTerminal.idOf(project)] != null
}
