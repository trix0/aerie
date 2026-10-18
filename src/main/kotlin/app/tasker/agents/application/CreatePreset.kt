package app.tasker.agents.application

import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.kernel.PresetId

/** Use case: add an agent preset to the list every project picks from. Returns it as saved (name and command trimmed). */
class CreatePreset(private val store: PresetStore) {
    operator fun invoke(
        name: String,
        command: String,
        environment: Map<String, String> = emptyMap(),
        taskInput: TaskInput = TaskInput.None,
        mcpInput: McpInput = McpInput.None,
    ): AgentPreset {
        val id = PresetId.new()
        return store.change { it.add(AgentPreset(id, name, command, environment, taskInput, mcpInput)) }.find(id)!!
    }
}
