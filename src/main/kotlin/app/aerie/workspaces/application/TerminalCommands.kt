package app.aerie.workspaces.application

import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.Conversations
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.ScriptLanguage
import app.aerie.agents.domain.ShellBridge
import app.aerie.agents.domain.ShellSyntax
import app.aerie.agents.domain.baseCommandLine
import app.aerie.agents.domain.claudeStyle
import app.aerie.agents.domain.commandLine
import app.aerie.canvas.domain.CommandRecipe
import app.aerie.canvas.domain.Workspace
import app.aerie.projects.domain.Project
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.TerminalId

/**
 * Makes a workspace terminal's command lines for this computer's shell ([shell]) from what it runs: the agent preset,
 * the Claude conversation (one per workspace), the project's MCP config file here, and the project's launch command
 * for workspaces its script made. A launch command written for another shell (bash, on Windows) runs through it
 * ([ShellBridge]; Git Bash is [bash]). The same recipe gives the right lines on every computer, so a sync between a
 * Mac and a Windows PC never carries one computer's command lines to the other.
 */
class TerminalCommands(
    private val presets: PresetStore,
    private val shell: ShellSyntax,
    private val bash: String?,
    private val mcpConfigOf: (app.aerie.shared.kernel.ProjectId) -> String?,
) {
    class Lines(val command: String, val firstCommand: String?, val resumesConversation: Boolean, val recipe: CommandRecipe)

    /** The name this computer's shell is saved under in a [CommandRecipe]. */
    val shellName: String get() = ScriptLanguage.nameOf(shell)

    /**
     * The lines for workspace [id] of [project] running preset [presetId] (null: the project's default), with [override]
     * in place of the preset's program, [task] on the first start, and the launch command of script workspace [slug].
     */
    fun lines(project: Project, id: TerminalId, presetId: PresetId?, override: String? = null, task: String = "", slug: String? = null, repo: String? = null): Lines {
        val chosen = presets.library.value.resolve(presetId ?: project.defaultPresetId)
        val preset = override?.trim()?.takeIf { it.isNotEmpty() }?.let { chosen.copy(command = it) } ?: chosen
        val mcpConfig = mcpConfigOf(project.id)
        val conversation = Conversations.idFor(id.value)
        val script = slug?.let { project.externalWorkspaces }?.takeIf { it.launch.isNotBlank() }
        val recipe = CommandRecipe(chosen.id, override?.trim()?.takeIf { it.isNotEmpty() }, shellName)
        if (script == null || slug == null || repo == null) {
            val command = preset.baseCommandLine(shell, mcpConfig, conversation)
            val first = preset.commandLine(task, shell, mcpConfig, conversation)
            return Lines(command, first.takeIf { it != command }, preset.claudeStyle, recipe)
        }
        // Lines inside the launch command are written in its shell, then run from this computer's terminal.
        val language = script.language
        val wrap = { line: String -> script.launchLine(line, slug, repo, language) }
        fun here(line: String) = ShellBridge.run(line, language, shell, bash) ?: line
        val command = here(preset.baseCommandLine(language, mcpConfig, conversation, wrap))
        val first = here(preset.commandLine(task, language, mcpConfig, conversation, wrap))
        return Lines(command, first.takeIf { it != command }, preset.claudeStyle, recipe)
    }

    /**
     * The lines [workspace] should have on this computer, or null when they are right already or cannot be made again
     * (a command typed by hand). A workspace saved before recipes were kept counts as a Claude Code workspace when it
     * continues a conversation; the launch command and MCP config are the project's.
     */
    fun adapted(project: Project, workspace: Workspace): Lines? {
        val config = workspace.config
        val recipe = config.recipe ?: legacyRecipe(project, workspace) ?: return null
        val lines = lines(project, workspace.id, recipe.preset, recipe.command, slug = workspace.code?.slug, repo = workspace.code?.repoPath)
        return lines.takeIf { it.command != config.command || it.recipe != config.recipe }
    }

    private fun legacyRecipe(project: Project, workspace: Workspace): CommandRecipe? {
        if (!workspace.config.resumesConversation || workspace.config.command.isBlank()) return null
        val library = presets.library.value
        val preset = library.find(project.defaultPresetId ?: PresetLibrary.CLAUDE_CODE)?.takeIf { it.claudeStyle }
            ?: library.presets.firstOrNull { it.claudeStyle }
            ?: return null
        return CommandRecipe(preset.id, null, ScriptLanguage.nameOf(ScriptLanguage.of(workspace.config.command)))
    }
}
