package app.tasker.agents

import app.tasker.agents.application.CreatePreset
import app.tasker.agents.application.DeletePreset
import app.tasker.agents.application.PresetRepository
import app.tasker.agents.application.PresetStore
import app.tasker.agents.application.UpdatePreset
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.kernel.PresetId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PresetUseCasesTest {
    private class MemoryRepository : PresetRepository {
        var saved: PresetLibrary? = null
        override fun load() = saved
        override fun save(library: PresetLibrary) { saved = library }
    }

    private val repository = MemoryRepository()
    private val store = PresetStore(repository)

    @Test fun `a fresh store saves the built-in presets`() {
        assertEquals(PresetLibrary.builtIn(), repository.saved)
    }

    @Test fun `created presets are cleaned, added at the end and saved`() {
        val preset = CreatePreset(store)(" Aider ", " aider --yes ", mapOf("X" to "1"), TaskInput.LastArgument)
        assertEquals("Aider", preset.name)
        assertEquals("aider --yes", preset.command)
        assertEquals(preset, repository.saved!!.presets.last())
    }

    @Test fun `updating changes only the given values`() {
        val updated = UpdatePreset(store)(PresetLibrary.CLAUDE_CODE, command = "claude --model opus")!!
        assertEquals("Claude Code", updated.name)
        assertEquals("claude --model opus", updated.command)
        assertEquals(TaskInput.LastArgument, updated.taskInput)
        assertEquals(updated, repository.saved!!.find(PresetLibrary.CLAUDE_CODE))
        assertNull(UpdatePreset(store)(PresetId("ps_nope"), name = "x"))
    }

    @Test fun `any preset but Shell can be deleted`() {
        assertTrue(DeletePreset(store)(PresetLibrary.CODEX))
        assertNull(repository.saved!!.find(PresetLibrary.CODEX))
        assertFalse(DeletePreset(store)(PresetLibrary.SHELL))
        assertFalse(DeletePreset(store)(PresetLibrary.CODEX))
    }
}
