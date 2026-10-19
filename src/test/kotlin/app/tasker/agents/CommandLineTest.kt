package app.tasker.agents

import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.Conversations
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.ShellQuoting
import app.tasker.agents.domain.ShellSyntax
import app.tasker.agents.domain.TaskInput
import app.tasker.agents.domain.baseCommandLine
import app.tasker.agents.domain.commandLine
import app.tasker.shared.kernel.PresetId
import kotlin.test.Test
import kotlin.test.assertEquals

class CommandLineTest {
    private val claude = AgentPreset(PresetId("ps_claude"), "Claude Code", "claude --model opus", taskInput = TaskInput.LastArgument)
    private val shell = AgentPreset(PresetId("ps_shell"), "Shell", "")

    @Test fun `the task is appended quoted when the preset takes one`() {
        assertEquals("claude --model opus 'fix the login bug'", claude.commandLine("fix the login bug", ShellSyntax.Posix))
        assertEquals("claude --model opus 'fix the login bug'", claude.commandLine("fix the login bug", ShellSyntax.PowerShell))
    }

    @Test fun `no task, a blank task or a preset without task input gives just the command`() {
        assertEquals("claude --model opus", claude.commandLine("", ShellSyntax.Posix))
        assertEquals("claude --model opus", claude.commandLine(" \n ", ShellSyntax.PowerShell))
        assertEquals("claude --model opus", claude.copy(taskInput = TaskInput.None).commandLine("fix it", ShellSyntax.Posix))
        assertEquals("", shell.copy(taskInput = TaskInput.LastArgument).commandLine("fix it", ShellSyntax.Posix))
    }

    @Test fun `line breaks become spaces so the line is not run early`() {
        assertEquals("first line  second line", ShellQuoting.oneLine(" first line\r\n second\tline\u0007 "))
    }

    @Test fun `posix quoting keeps the text literal`() {
        val q = { s: String -> ShellQuoting.quote(s, ShellSyntax.Posix) }
        assertEquals("'it'\\''s \$HOME and `ls` and \"x\" and *.kt !'", q("it's \$HOME and `ls` and \"x\" and *.kt !"))
        assertEquals("'C:\\path\\'", q("C:\\path\\"))
    }

    @Test fun `powershell quoting doubles single quotes including typographic ones`() {
        val q = { s: String -> ShellQuoting.quote(s, ShellSyntax.PowerShell) }
        assertEquals("'it''s \$env:HOME and `n and \$(ls)'", q("it's \$env:HOME and `n and \$(ls)"))
        assertEquals("'don\u2019\u2019t \u2018\u2018x'", q("don\u2019t \u2018x"))
    }

    @Test fun `powershell quoting turns double quotes into typographic ones and guards a trailing backslash`() {
        val q = { s: String -> ShellQuoting.quote(s, ShellSyntax.PowerShell) }
        assertEquals("'rename \u201Cfoo\u201D to \u201Cbar\u201D'", q("rename \"foo\" to \"bar\""))
        assertEquals("'look in C:\\temp\\ '", q("look in C:\\temp\\"))
    }

    @Test fun `a preset taking MCP servers names the project's config file, and the task follows --`() {
        val withMcp = claude.copy(mcpInput = McpInput.ClaudeConfigFile)
        val winFile = """C:\Users\me\AppData\Tasker\projects\p_1\mcp.json"""
        assertEquals("claude --model opus --mcp-config '$winFile'", withMcp.baseCommandLine(ShellSyntax.PowerShell, winFile))
        assertEquals(
            "claude --model opus --mcp-config '$winFile' -- 'fix it'",
            withMcp.commandLine("fix it", ShellSyntax.PowerShell, winFile),
        )
        assertEquals(
            """claude --model opus --mcp-config '/home/me/it'\''s/mcp.json' -- 'fix it'""",
            withMcp.commandLine("fix it", ShellSyntax.Posix, "/home/me/it's/mcp.json"),
        )
    }

    @Test fun `no config file or a preset not taking MCP servers keeps the plain line`() {
        val withMcp = claude.copy(mcpInput = McpInput.ClaudeConfigFile)
        assertEquals("claude --model opus 'fix it'", withMcp.commandLine("fix it", ShellSyntax.Posix, null))
        assertEquals("claude --model opus 'fix it'", claude.commandLine("fix it", ShellSyntax.Posix, "/x/mcp.json"))
        assertEquals("", shell.copy(mcpInput = McpInput.ClaudeConfigFile).baseCommandLine(ShellSyntax.Posix, "/x/mcp.json"))
    }

    @Test fun `a Claude agent starts its conversation under its id, then continues it, or starts it if it is missing`() {
        val agent = claude.copy(mcpInput = McpInput.ClaudeConfigFile)
        val id = Conversations.idFor("t_1")
        assertEquals(
            "claude --model opus --session-id $id --mcp-config '/x/mcp.json' -- 'fix it'",
            agent.commandLine("fix it", ShellSyntax.Posix, "/x/mcp.json", id),
        )
        assertEquals("claude --model opus --session-id $id", agent.commandLine("", ShellSyntax.Posix, null, id))
        assertEquals(
            "claude --model opus --resume $id || claude --model opus --session-id $id",
            agent.baseCommandLine(ShellSyntax.Posix, null, id),
        )
        assertEquals(
            "claude --model opus --resume $id --mcp-config 'C:/m.json'; if (\$LASTEXITCODE) { claude --model opus --session-id $id --mcp-config 'C:/m.json' }",
            agent.baseCommandLine(ShellSyntax.PowerShell, "C:/m.json", id),
        )
        assertEquals("claude --model opus 'fix it'", claude.commandLine("fix it", ShellSyntax.Posix, null, id), "not Claude style: no session")
        assertEquals(id, Conversations.idFor("t_1"))
    }
}
