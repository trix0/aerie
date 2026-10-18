package app.tasker.agents.application

import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.kernel.PresetId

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
