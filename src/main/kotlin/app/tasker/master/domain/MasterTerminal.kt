package app.tasker.master.domain

import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.Conversations
import app.tasker.agents.domain.baseCommandLine
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.ShellQuoting
import app.tasker.agents.domain.ShellSyntax
import app.tasker.projects.domain.Project
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

/**
 * A project's master terminal: one orchestrating agent per project, docked at the side of the window, that runs the
 * project's work through Tasker's own MCP tools. It is not on the canvas; its id comes from the project's, so it
 * needs no saved state.
 */
object MasterTerminal {
    private const val PREFIX = "m_"

    fun idOf(project: ProjectId): TerminalId = TerminalId(PREFIX + project.value)

    /** The project whose master terminal [id] is; null for a workspace's terminal. */
    fun projectOf(id: TerminalId): ProjectId? = id.value.takeIf { it.startsWith(PREFIX) }?.let { ProjectId(it.removePrefix(PREFIX)) }

    /** The preset it runs: the project's master preset, else the built-in Claude Code (Shell if that was deleted). */
    fun presetFor(project: Project, library: PresetLibrary): AgentPreset =
        library.resolve(project.masterPresetId ?: PresetLibrary.CLAUDE_CODE)

    /** Where it runs: the repository, or the home folder for a plain project. */
    fun workingDirectory(project: Project): String = project.repoPath ?: "~"

    /** What the master agent is told about its job (added to its system prompt). */
    fun brief(project: Project): String =
        "You are the master terminal of the Tasker project ${project.name} (project id ${project.id.value})" +
            (project.repoPath?.let { ", repository $it" } ?: "") + ". " +
            "The user talks to you to plan and run work; the work itself is done by agents in workspaces. " +
            "Use Tasker's MCP tools (server tasker) and always pass project ${project.id.value}. " +
            "For each task: create_workspace with a clear task (in a git project it gets its own branch and worktree), " +
            "then follow it with wait_for_terminal and read_terminal, and answer its questions with send_input when the " +
            "answer is clear; otherwise ask the user. Keep the checklists on the notes up to date (get_canvas shows them) " +
            "and link items to their workspaces. When a workspace is finished, have its agent commit and push or merge " +
            "its branch, then close_workspace. Never pass discard_work without asking the user. " +
            "list_leftovers finds old tasker branches and worktree folders that no workspace uses; remove them only after " +
            "telling the user. Keep your answers short."

    /**
     * The line typed into the shell to start the master with [preset]. A preset that takes MCP servers is Claude Code
     * style: it gets the file holding its brief (`--append-system-prompt-file`; the brief itself would fill the screen
     * as the shell echoes the line) and the master's config file (`--mcp-config`, last, as it takes several values).
     * It also keeps one [conversation], continued on every start (see [baseCommandLine]). Other presets start as they are.
     */
    fun commandLine(preset: AgentPreset, syntax: ShellSyntax, mcpConfig: String?, briefFile: String?, conversation: String? = null): String {
        val cmd = preset.command.trim()
        if (preset.mcpInput != McpInput.ClaudeConfigFile || cmd.isEmpty()) return cmd
        val prompt = briefFile?.let { " --append-system-prompt-file " + ShellQuoting.quote(it, syntax) }.orEmpty()
        return preset.copy(command = cmd + prompt).baseCommandLine(syntax, mcpConfig, conversation)
    }

    /** The id of the master's conversation in [project]. */
    fun conversationOf(project: ProjectId): String = Conversations.idFor("master:" + project.value)
}
