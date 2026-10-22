package app.aerie.agents

import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.TaskInput
import app.aerie.agents.infrastructure.JsonPresetRepository
import app.aerie.shared.kernel.PresetId
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonPresetRepositoryTest {
    private val dir = Files.createTempDirectory("aerie-presets").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun `a fresh install has nothing to load`() {
        assertNull(JsonPresetRepository(dir).load())
    }

    @Test fun `the library round-trips`() {
        val library = PresetLibrary.builtIn()
            .add(AgentPreset(PresetId("ps_a"), "Aider", "aider --yes", mapOf("OPENAI_API_KEY" to "k"), TaskInput.LastArgument))
        JsonPresetRepository(dir).save(library)
        assertEquals(library, JsonPresetRepository(dir).load())
    }

    @Test fun `a file without the Shell preset gets it back`() {
        File(dir, "presets.json").writeText(
            """{ "schemaVersion": 1, "presets": [ { "id": "ps_a", "name": "Aider", "command": "aider" } ] }""",
        )
        val library = JsonPresetRepository(dir).load()!!
        assertEquals(listOf("Aider", "Shell"), library.presets.map { it.name })
        assertEquals(TaskInput.None, library.find(PresetId("ps_a"))!!.taskInput)
    }

    @Test fun `an unreadable file is kept aside`() {
        File(dir, "presets.json").writeText("{ not json")
        assertNull(JsonPresetRepository(dir).load())
        assertTrue(File(dir, "presets.json.broken").isFile)
    }
}
