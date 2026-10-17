package app.tasker.agents

import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.kernel.PresetId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class PresetLibraryTest {
    private val builtIn = PresetLibrary.builtIn()
    private val custom = PresetId("ps_custom")

    @Test fun `a fresh install has Claude Code, Codex and Shell`() {
        assertEquals(listOf("Claude Code", "Codex", "Shell"), builtIn.presets.map { it.name })
        assertEquals("claude", builtIn.find(PresetLibrary.CLAUDE_CODE)!!.command)
        assertEquals(TaskInput.LastArgument, builtIn.find(PresetLibrary.CODEX)!!.taskInput)
        assertEquals("", builtIn.shell.command)
        assertEquals(TaskInput.None, builtIn.shell.taskInput)
    }

    @Test fun `the Shell preset is required and cannot be removed`() {
        assertFailsWith<IllegalArgumentException> { PresetLibrary(builtIn.presets.filterNot { it.id == PresetLibrary.SHELL }) }
        assertFalse(builtIn.canRemove(PresetLibrary.SHELL))
        assertSame(builtIn, builtIn.remove(PresetLibrary.SHELL))
    }

    @Test fun `other presets can be removed, unknown ids change nothing`() {
        val list = builtIn.remove(PresetLibrary.CODEX)
        assertEquals(listOf("Claude Code", "Shell"), list.presets.map { it.name })
        assertSame(builtIn, builtIn.remove(PresetId("ps_nope")))
    }

    @Test fun `resolve falls back to Shell for unset or deleted presets`() {
        assertEquals(PresetLibrary.SHELL, builtIn.resolve(null).id)
        assertEquals(PresetLibrary.SHELL, builtIn.remove(PresetLibrary.CODEX).resolve(PresetLibrary.CODEX).id)
        assertEquals(PresetLibrary.CLAUDE_CODE, builtIn.resolve(PresetLibrary.CLAUDE_CODE).id)
    }

    @Test fun `add and update trim the command and fall back to it for a blank name`() {
        val list = builtIn.add(AgentPreset(custom, "  ", " aider --yes ", mapOf("A" to "1")))
        assertEquals(AgentPreset(custom, "aider --yes", "aider --yes", mapOf("A" to "1")), list.find(custom))
        assertFailsWith<IllegalArgumentException> { list.add(AgentPreset(custom, "again", "x")) }

        val updated = list.update(AgentPreset(custom, " Aider ", "aider", taskInput = TaskInput.LastArgument))
        assertEquals(AgentPreset(custom, "Aider", "aider", taskInput = TaskInput.LastArgument), updated.find(custom))
        assertEquals("Agent", builtIn.add(AgentPreset(custom, "", "")).find(custom)!!.name)
    }

    @Test fun `forCommand maps an old default command to a preset`() {
        assertEquals(builtIn to PresetLibrary.SHELL, builtIn.forCommand("  "))
        assertEquals(builtIn to PresetLibrary.CLAUDE_CODE, builtIn.forCommand(" claude "))

        val (list, id) = builtIn.forCommand("claude --model opus") { custom }
        assertEquals(custom, id)
        assertEquals(AgentPreset(custom, "claude --model opus", "claude --model opus"), list.find(custom))
        // The same command again reuses the new preset.
        assertSame(list, list.forCommand("claude --model opus") { error("no new preset expected") }.first)
    }

    @Test fun `forCommand does not reuse a preset that sets environment variables`() {
        val withEnv = PresetLibrary.builtIn().update(builtIn.find(PresetLibrary.CODEX)!!.copy(environment = mapOf("K" to "v")))
        val (list, id) = withEnv.forCommand("codex") { custom }
        assertEquals(custom, id)
        assertTrue(list.find(custom)!!.environment.isEmpty())
    }
}
