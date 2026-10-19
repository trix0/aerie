package app.tasker.master

import app.tasker.agents.application.PresetRepository
import app.tasker.agents.application.PresetStore
import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.ShellSyntax
import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.domain.Canvas
import app.tasker.master.application.MasterBriefs
import app.tasker.master.application.MasterReactsToProjects
import app.tasker.master.application.StartMasterTerminal
import app.tasker.master.domain.MasterTerminal
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.application.RemoveProject
import app.tasker.projects.application.UpdateProjectSettings
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.sessions.application.RunningTerminal
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.StartSession
import app.tasker.sessions.application.StopSession
import app.tasker.sessions.application.TerminalListener
import app.tasker.sessions.application.TerminalRuntime
import app.tasker.sessions.domain.LaunchSpec
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.sessions.domain.TerminalSize
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MasterTerminalTest {
    private val shop = Project(ProjectId("p_shop"), "Shop", repoPath = "/code/shop")
    private val claude = PresetLibrary.builtIn().find(PresetLibrary.CLAUDE_CODE)!!

    @Test fun `the master's id comes from its project's and leads back to it`() {
        val id = MasterTerminal.idOf(shop.id)
        assertEquals(shop.id, MasterTerminal.projectOf(id))
        assertNull(MasterTerminal.projectOf(TerminalId("t_1234abcd")))
    }

    @Test fun `a Claude style preset gets the brief file and the master's MCP config, quoted for the shell`() {
        val line = MasterTerminal.commandLine(claude, ShellSyntax.Posix, "/data/master-mcp.json", "/data/Bob's/master-brief.md")
        assertEquals("claude --append-system-prompt-file '/data/Bob'\\''s/master-brief.md' --mcp-config '/data/master-mcp.json'", line)
        val ps = MasterTerminal.commandLine(claude, ShellSyntax.PowerShell, "C:\\data\\master-mcp.json", "C:\\Bob's\\brief.md")
        assertEquals("claude --append-system-prompt-file 'C:\\Bob''s\\brief.md' --mcp-config 'C:\\data\\master-mcp.json'", ps)
    }

    @Test fun `other presets start as they are`() {
        val codex = AgentPreset(PresetId("ps_x"), "Codex", "codex --full-auto")
        assertEquals("codex --full-auto", MasterTerminal.commandLine(codex, ShellSyntax.Posix, "/m.json", "brief"))
        assertEquals("", MasterTerminal.commandLine(PresetLibrary.builtIn().shell.copy(mcpInput = McpInput.ClaudeConfigFile), ShellSyntax.Posix, "/m.json", "b"))
    }

    @Test fun `the brief names the project, its id and repository`() {
        val brief = MasterTerminal.brief(shop)
        assertTrue("Shop" in brief && "p_shop" in brief && "/code/shop" in brief)
    }

    @Test fun `the master runs Claude Code unless the project picks another preset, Shell if it is gone`() {
        val library = PresetLibrary.builtIn()
        assertEquals(PresetLibrary.CLAUDE_CODE, MasterTerminal.presetFor(shop, library).id)
        assertEquals(PresetLibrary.CODEX, MasterTerminal.presetFor(shop.copy(masterPresetId = PresetLibrary.CODEX), library).id)
        assertEquals(PresetLibrary.SHELL, MasterTerminal.presetFor(shop, library.remove(PresetLibrary.CLAUDE_CODE)).id)
    }

    // ------------------------------------------------------------------ use cases

    private class FakeRuntime : TerminalRuntime {
        val started = mutableListOf<LaunchSpec>()
        val stopped = mutableListOf<TerminalId>()
        override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener): RunningTerminal {
            started += spec
            return object : RunningTerminal {
                override fun write(text: String) = Unit
                override fun resize(size: TerminalSize) = Unit
                override fun snapshot() = ScreenSnapshot.empty()
                override fun stop() { stopped += id }
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val events = EventBus()
    private val runtime = FakeRuntime()
    private val store = ProjectStore(
        object : ProjectRepository {
            override fun load() = ProjectList(listOf(Project(ProjectId("p_default"), "Default"), shop), shop.id)
            override fun save(projects: ProjectList) = Unit
            override fun canvasOf(id: ProjectId) = object : CanvasRepository {
                override fun load(): Canvas? = null
                override fun save(canvas: Canvas) = Unit
            }
        },
        events, scope,
    )
    private val sessions = SessionRegistry(runtime, events, Clock.System, scope)
    private val presets = PresetStore(object : PresetRepository {
        override fun load() = PresetLibrary.builtIn()
        override fun save(library: PresetLibrary) = Unit
    })
    private val start = StartMasterTerminal(
        store, presets, sessions, StartSession(sessions), ShellSyntax.Posix,
        briefs = object : MasterBriefs {
            override fun write(project: ProjectId, brief: String) = "/data/${project.value}/master-brief.md".also { briefs[project] = brief }
        },
    ) { "/data/${it.value}/master-mcp.json" }
    private val briefs = HashMap<ProjectId, String>()

    @AfterTest fun cleanUp() = scope.cancel()

    @Test fun `showing the master starts it once, in the repository, and restart starts it again`() {
        val id = start(shop.id)
        assertEquals(MasterTerminal.idOf(shop.id), id)
        assertEquals(1, runtime.started.size)
        assertEquals("/code/shop", runtime.started[0].workingDirectory)
        assertTrue(runtime.started[0].command.startsWith("claude --append-system-prompt-file '/data/p_shop/master-brief.md' "))
        assertEquals(MasterTerminal.brief(shop), briefs[shop.id])
        assertTrue(runtime.started[0].command.endsWith(" --mcp-config '/data/p_shop/master-mcp.json'"))

        start(shop.id)
        assertEquals(1, runtime.started.size, "already running")
        start(shop.id, restart = true)
        assertEquals(2, runtime.started.size)
        assertNull(start(ProjectId("p_gone")))
    }

    @Test fun `the master runs the project's master preset`() {
        UpdateProjectSettings(store)(shop.id, masterPreset = PresetLibrary.CODEX)
        start(shop.id)
        assertEquals("codex", runtime.started.single().command)
    }

    @Test fun `removing a project stops its master`() {
        MasterReactsToProjects(events, StopSession(sessions)).attach(scope)
        start(shop.id)
        RemoveProject(store)(shop.id)
        assertEquals(listOf(MasterTerminal.idOf(shop.id)), runtime.stopped)
        assertFalse(start.isStarted(shop.id))
    }
}
