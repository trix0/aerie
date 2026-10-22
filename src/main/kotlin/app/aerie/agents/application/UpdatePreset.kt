package app.aerie.agents.application

import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.McpInput
import app.aerie.agents.domain.TaskInput
import app.aerie.shared.kernel.PresetId

/** Use case: change an agent preset; null leaves a value as is. Returns it as saved, or null when [id] is unknown. */
class UpdatePreset(private val store: PresetStore) {
    operator fun invoke(
        id: PresetId,
        name: String? = null,
        command: String? = null,
        environment: Map<String, String>? = null,
        taskInput: TaskInput? = null,
        mcpInput: McpInput? = null,
    ): AgentPreset? {
        val old = store.library.value.find(id) ?: return null
        val new = old.copy(
            name = name ?: old.name,
            command = command ?: old.command,
            environment = environment ?: old.environment,
            taskInput = taskInput ?: old.taskInput,
            mcpInput = mcpInput ?: old.mcpInput,
        )
        return store.change { it.update(new) }.find(id)
    }
}
