package app.aerie.agents.domain

/** The shell a workspace's terminal runs, which decides how text is quoted on its command line. */
enum class ShellSyntax {
    /** Windows PowerShell 5.1 or PowerShell 7 (`pwsh`). */
    PowerShell,

    /** sh, bash or zsh. */
    Posix,
}

/**
 * The line that starts [this] preset without a task (restarts, and relaunches of Aerie, run this one). When the preset
 * takes MCP servers ([McpInput.ClaudeConfigFile]) and [mcpConfig] names the project's config file, `--mcp-config
 * <file>` is added. A Claude Code style preset given a [conversation] id continues that conversation (`--resume`), or
 * starts it under that id if it does not exist yet (Claude was closed before the first message). [wrap] puts each
 * command that is tried in a launcher (e.g. a repository's own script that loads the workspace's environment first).
 */
fun AgentPreset.baseCommandLine(
    syntax: ShellSyntax,
    mcpConfig: String? = null,
    conversation: String? = null,
    wrap: (String) -> String = { it },
): String {
    if (!claudeStyle || conversation == null) return wrap(line(syntax, mcpConfig, session = ""))
    val resume = wrap(line(syntax, mcpConfig, " --resume $conversation"))
    val fresh = wrap(line(syntax, mcpConfig, " --session-id $conversation"))
    return when (syntax) {
        ShellSyntax.Posix -> "$resume || $fresh"
        ShellSyntax.PowerShell -> "$resume; if (\$LASTEXITCODE) { $fresh }"
    }
}

/**
 * The line typed into the shell to start [this] preset the first time, with [task]. The task is added only when the
 * preset takes one ([TaskInput.LastArgument]) and it is not blank; it is quoted so the shell passes it as one argument,
 * word for word. A Claude Code style preset given a [conversation] id starts that conversation (`--session-id`), so
 * later starts can continue it. After options (`--mcp-config` takes several values) a `--` comes before the task.
 * [wrap] as in [baseCommandLine].
 */
fun AgentPreset.commandLine(
    task: String,
    syntax: ShellSyntax,
    mcpConfig: String? = null,
    conversation: String? = null,
    wrap: (String) -> String = { it },
): String {
    val first = line(syntax, mcpConfig, conversation?.takeIf { claudeStyle }?.let { " --session-id $it" }.orEmpty())
    val text = ShellQuoting.oneLine(task)
    if (taskInput == TaskInput.None || text.isEmpty() || command.isBlank()) {
        return if (claudeStyle && conversation != null) wrap(first) else baseCommandLine(syntax, mcpConfig, wrap = wrap)
    }
    val separator = if (first != command.trim()) " -- " else " "
    return wrap(first + separator + ShellQuoting.quote(text, syntax))
}

/** Claude Code style: a preset that takes MCP servers the way Claude Code does also takes its session options. */
val AgentPreset.claudeStyle: Boolean get() = mcpInput == McpInput.ClaudeConfigFile && command.isNotBlank()

/** The command with [session] options, then `--mcp-config <file>` (last before a task: it takes several values). */
private fun AgentPreset.line(syntax: ShellSyntax, mcpConfig: String?, session: String): String {
    val cmd = command.trim()
    if (cmd.isEmpty()) return cmd
    val config = if (mcpInput == McpInput.None || mcpConfig == null) "" else " --mcp-config " + ShellQuoting.quote(mcpConfig, syntax)
    return cmd + session + config
}

/** Ids of agent conversations, derived from what they belong to so nothing has to be saved. */
object Conversations {
    /**
     * A stable UUID for [key] (e.g. a workspace's terminal id), as Claude Code wants for `--session-id`.
     * The seed keeps the old working name: changing it would stop existing workspaces from resuming their conversation.
     */
    fun idFor(key: String): String = java.util.UUID.nameUUIDFromBytes("tasker-conversation:$key".toByteArray()).toString()
}

/** Quoting for text typed into an interactive shell as part of a single line. */
object ShellQuoting {
    /**
     * [text] on one line: line breaks and tabs become spaces (a typed line break would run the command early) and
     * other control characters are dropped. Runs of spaces are kept, outer ones trimmed.
     */
    fun oneLine(text: String): String =
        text.replace("\r\n", " ")
            .map { if (it == '\n' || it == '\r' || it == '\t') ' ' else it }
            .filterNot { it.isISOControl() }
            .joinToString("")
            .trim()

    /** [text] as one literal argument: no variables, globs or other characters the shell would expand. */
    fun quote(text: String, syntax: ShellSyntax): String = when (syntax) {
        ShellSyntax.Posix -> "'" + text.replace("'", "'\\''") + "'"
        ShellSyntax.PowerShell -> "'" + forPowerShell(text) + "'"
    }

    /**
     * Inside PowerShell single quotes only quote characters are special, and PowerShell counts the typographic
     * single quotes as quotes too: each is doubled. Plain double quotes become typographic ones, because PowerShell
     * 5.1 (and 7 for `.cmd` shims like npm's `claude.cmd`) passes them to programs unescaped, which splits the
     * argument. A trailing backslash would escape the closing quote PowerShell adds, so a space follows it.
     */
    private fun forPowerShell(text: String): String {
        val out = StringBuilder()
        var open = true
        for (c in text) {
            when (c) {
                '\'', '‘', '’', '‚', '‛' -> out.append(c).append(c)
                '"' -> { out.append(if (open) '“' else '”'); open = !open }
                else -> out.append(c)
            }
        }
        if (out.endsWith("\\")) out.append(' ')
        return out.toString()
    }
}
