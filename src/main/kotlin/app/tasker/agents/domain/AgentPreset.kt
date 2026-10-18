package app.tasker.agents.domain

import app.tasker.shared.kernel.PresetId

/** How a new workspace's task text reaches the agent. */
enum class TaskInput {
    /** The task is not passed; the user types it into the agent. */
    None,

    /** The task is appended, quoted, as the last argument: `claude "<task>"`. */
    LastArgument,
}

/** How the project's MCP servers reach the agent. */
enum class McpInput {
    /** Not at all. */
    None,

    /** Claude Code style: `--mcp-config <file>` naming the project's generated config file. */
    ClaudeConfigFile,
}

/**
 * A named way to start a workspace's terminal, e.g. Claude Code. [command] is the line typed into the shell,
 * program and fixed arguments together (`claude --model opus`); blank means just the shell.
 */
data class AgentPreset(
    val id: PresetId,
    val name: String,
    val command: String,
    val environment: Map<String, String> = emptyMap(),
    val taskInput: TaskInput = TaskInput.None,
    val mcpInput: McpInput = McpInput.None,
)
