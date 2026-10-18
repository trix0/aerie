package app.tasker.agents.domain

/** The shell a workspace's terminal runs, which decides how text is quoted on its command line. */
enum class ShellSyntax {
    /** Windows PowerShell 5.1 or PowerShell 7 (`pwsh`). */
    PowerShell,

    /** sh, bash or zsh. */
    Posix,
}

/**
 * The line that starts [this] preset without a task (restarts run this one). When the preset takes MCP servers
 * ([McpInput.ClaudeConfigFile]) and [mcpConfig] names the project's config file, `--mcp-config <file>` is added.
 */
fun AgentPreset.baseCommandLine(syntax: ShellSyntax, mcpConfig: String? = null): String {
    val cmd = command.trim()
    if (mcpInput == McpInput.None || mcpConfig == null || cmd.isEmpty()) return cmd
    return "$cmd --mcp-config " + ShellQuoting.quote(mcpConfig, syntax)
}

/**
 * The line typed into the shell to start [this] preset with [task]. The task is added only when the preset takes one
 * ([TaskInput.LastArgument]) and it is not blank; it is quoted so the shell passes it as one argument, word for word.
 * After `--mcp-config` (which takes several values) a `--` comes first, so the task is not read as another file.
 */
fun AgentPreset.commandLine(task: String, syntax: ShellSyntax, mcpConfig: String? = null): String {
    val base = baseCommandLine(syntax, mcpConfig)
    val text = ShellQuoting.oneLine(task)
    if (taskInput == TaskInput.None || text.isEmpty() || command.isBlank()) return base
    val separator = if (base != command.trim()) " -- " else " "
    return base + separator + ShellQuoting.quote(text, syntax)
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
