package app.tasker.agents

import app.tasker.agents.application.MigrateDefaultCommands
import app.tasker.agents.application.PresetRepository
import app.tasker.agents.application.PresetStore
import app.tasker.agents.domain.PresetLibrary
import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.domain.Canvas
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MigrateDefaultCommandsTest {
    private class MemoryProjects(var saved: ProjectList?) : ProjectRepository {
        override fun load() = saved
        override fun save(projects: ProjectList) { saved = projects }
        override fun canvasOf(id: ProjectId) = object : CanvasRepository {
            override fun load(): Canvas? = null
            override fun save(canvas: Canvas) {}
        }
    }

    private class MemoryPresets : PresetRepository {
        var saved: PresetLibrary? = null
        override fun load() = saved
        override fun save(library: PresetLibrary) { saved = library }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)

    @AfterTest fun cleanUp() = scope.cancel()

    private val plain = ProjectId("p_plain")
    private val claude = ProjectId("p_claude")
    private val custom = ProjectId("p_custom")
    private val again = ProjectId("p_again")
    private val done = ProjectId("p_done")

    @Test fun `old default commands become default presets`() {
        val projects = MemoryProjects(
            ProjectList(
                listOf(
                    Project(plain, "Plain"),
                    Project(claude, "Shop", defaultCommand = "claude"),
                    Project(custom, "Api", defaultCommand = "claude --model opus"),
                    Project(again, "Web", defaultCommand = " claude --model opus "),
                    Project(done, "Done", defaultCommand = "codex", defaultPresetId = PresetLibrary.SHELL),
                ),
                plain,
            ),
        )
        val presets = MemoryPresets()
        val projectStore = ProjectStore(projects, EventBus(), scope)
        val presetStore = PresetStore(presets)

        MigrateDefaultCommands(projectStore, presetStore)()

        val list = projects.saved!!
        assertNull(list.find(plain)!!.defaultPresetId)
        assertEquals(PresetLibrary.CLAUDE_CODE, list.find(claude)!!.defaultPresetId)
        assertEquals("", list.find(claude)!!.defaultCommand)

        val library = presets.saved!!
        assertEquals(4, library.presets.size)
        val opus: PresetId = list.find(custom)!!.defaultPresetId!!
        assertEquals("claude --model opus", library.find(opus)!!.command)
        assertEquals(opus, list.find(again)!!.defaultPresetId)

        // Projects that already have a preset are left as they are.
        assertEquals(Project(done, "Done", defaultCommand = "codex", defaultPresetId = PresetLibrary.SHELL), list.find(done))
        assertEquals(list, projectStore.projects.value)
        assertEquals(library, presetStore.library.value)
    }
}
