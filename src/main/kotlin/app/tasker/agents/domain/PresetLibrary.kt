package app.tasker.agents.domain

import app.tasker.shared.kernel.PresetId

/**
 * Aggregate: the user's agent presets, one list for all projects. The Shell preset is always there and cannot be
 * deleted, so every project's default preset resolves to something.
 */
data class PresetLibrary(val presets: List<AgentPreset>) {
    init {
        require(presets.any { it.id == SHELL }) { "The Shell preset must be in the library" }
        require(presets.distinctBy { it.id }.size == presets.size) { "Preset ids must be unique" }
    }

    val shell: AgentPreset get() = presets.first { it.id == SHELL }

    fun find(id: PresetId): AgentPreset? = presets.firstOrNull { it.id == id }

    /** The preset [id] names, or Shell when it is unset or was deleted. */
    fun resolve(id: PresetId?): AgentPreset = id?.let(::find) ?: shell

    /** Adds [preset] at the end; a blank name falls back to the command (or "Agent"). */
    fun add(preset: AgentPreset): PresetLibrary {
        require(find(preset.id) == null) { "Preset ${preset.id.value} already exists" }
        return copy(presets = presets + preset.cleaned())
    }

    /** Replaces the preset with the same id; unknown ids change nothing. */
    fun update(preset: AgentPreset): PresetLibrary =
        copy(presets = presets.map { if (it.id == preset.id) preset.cleaned() else it })

    fun canRemove(id: PresetId): Boolean = id != SHELL && find(id) != null

    fun remove(id: PresetId): PresetLibrary = if (!canRemove(id)) this else copy(presets = presets.filterNot { it.id == id })

    /**
     * The preset that runs [command] (an old project "default command"): blank is Shell, an existing preset with the
     * same command and no environment is reused, anything else becomes a new custom preset named after the command.
     */
    fun forCommand(command: String, newId: () -> PresetId = PresetId::new): Pair<PresetLibrary, PresetId> {
        val line = command.trim()
        if (line.isEmpty()) return this to SHELL
        presets.firstOrNull { it.command == line && it.environment.isEmpty() }?.let { return this to it.id }
        val id = newId()
        return add(AgentPreset(id, line, line)) to id
    }

    private fun AgentPreset.cleaned() = copy(
        name = name.trim().ifEmpty { command.trim().ifEmpty { "Agent" } },
        command = command.trim(),
    )

    companion object {
        val CLAUDE_CODE = PresetId("ps_claude")
        val CODEX = PresetId("ps_codex")
        val SHELL = PresetId("ps_shell")

        /** What a fresh install starts with. */
        fun builtIn() = PresetLibrary(
            listOf(
                AgentPreset(CLAUDE_CODE, "Claude Code", "claude", taskInput = TaskInput.LastArgument),
                AgentPreset(CODEX, "Codex", "codex", taskInput = TaskInput.LastArgument),
                AgentPreset(SHELL, "Shell", ""),
            ),
        )
    }
}
