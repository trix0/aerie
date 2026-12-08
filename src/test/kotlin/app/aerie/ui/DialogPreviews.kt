package app.aerie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size

import app.aerie.agents.domain.PresetLibrary
import app.aerie.canvas.domain.*
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.TerminalAction
import app.aerie.settings.domain.AppSettings
import app.aerie.shared.kernel.*
import app.aerie.ui.agents.PresetsDialog
import app.aerie.ui.canvas.CloseWorkspaceDialog
import app.aerie.ui.canvas.DeleteBoardDialog
import app.aerie.ui.canvas.NewWorkspaceDialog
import app.aerie.ui.canvas.TaskDetailsDialog
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.AerieTheme
import app.aerie.ui.common.UiPalette
import app.aerie.ui.help.ShortcutsDialog
import app.aerie.ui.settings.SettingsDialog
import app.aerie.ui.sidebar.McpServersDialog
import app.aerie.ui.sidebar.ProjectSettingsDialog
import app.aerie.workspaces.application.DeleteBoard
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ListBranches
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test

/**
 * Draws every dialog off-screen into `build/dialog-previews/` (dark and light), to look at the design without
 * running Aerie. Only when AERIE_PREVIEWS is set: `AERIE_PREVIEWS=1 gradlew test --tests app.aerie.ui.DialogPreviews`.
 */
class DialogPreviews {
    private val out = File("build/dialog-previews")
    private val presets = PresetLibrary.builtIn()
    private val project = Project(
        ProjectId("p_1"), "shop", repoPath = "C:\\Users\\ana\\dev\\shop", baseBranch = "main",
        mcpServers = listOf(McpServer.Stdio("postgres", "npx", listOf("-y", "@modelcontextprotocol/server-postgres"), emptyMap()), McpServer.Http("linear", "https://mcp.linear.app/mcp", emptyMap())),
        linkRules = listOf(LinkRule("INT-{number}", "https://jira.example.com/browse/")),
        terminalActions = listOf(TerminalAction("Run tests", "", TerminalAction.Kind.Type, "Run the tests and fix what fails")),
    )
    private val workspace = Workspace(
        TerminalId("t_1"), "Fix checkout bug", WorldPoint(0f, 0f), WorldSize(400f, 300f), TerminalConfig("claude", "~"),
        code = WorkspaceCode("C:\\Users\\ana\\dev\\shop", "aerie/fix-checkout-bug", "main", "C:\\Users\\ana\\dev\\shop-fix"),
    )
    private val board = Board(BoardId("b_1"), "Running", WorldRect(0f, 0f, 900f, 600f), listOf(workspace))
    private val risk = WorkAtRisk(listOf(" M src/Checkout.kt", "?? src/CheckoutTest.kt"), listOf("a1b2c3d Fix rounding in totals"))

    @Test fun `draw every dialog`() {
        if (System.getenv("AERIE_PREVIEWS") == null) return
        out.mkdirs()
        for (dark in listOf(true, false)) {
            AerieColors.palette = if (dark) UiPalette.Dark else UiPalette.Light
            val theme = if (dark) "dark" else "light"
            shot("settings-$theme") { SettingsDialog(AppSettings(), {}, {}, claudeCommand = "claude mcp add …") }
            shot("presets-$theme") { PresetsDialog(presets, { it.id ?: PresetLibrary.SHELL }, {}, {}) }
            shot("mcp-$theme") { McpServersDialog(project, { _, _ -> null }, {}, {}, {}) }
            shot("new-workspace-$theme") {
                NewWorkspaceDialog(board, project, presets, { ListBranches.Result.Branches(listOf("main", "develop"), "main") },
                    { FindExternalWorkspaces.Result.NotSet }, {}, {}, task = "Fix the rounding bug in checkout totals")
            }
            shot("task-$theme") { TaskDetailsDialog(ChecklistItem(NoteItemId("i_1"), "Fix checkout bug", description = "Totals round wrong.", url = "https://jira.example.com/browse/INT-14074"), {}, {}, {}) }
            shot("close-$theme") { CloseWorkspaceDialog(workspace, { risk }, null, {}, {}, {}) }
            shot("delete-board-$theme") { DeleteBoardDialog(board, { listOf(DeleteBoard.Risk(workspace, risk)) }, {}, {}) }
            shot("shortcuts-$theme") { ShortcutsDialog {} }
            shot("buttons-$theme") {
                val actions = listOf(
                    TerminalAction("Run tests", "", TerminalAction.Kind.Type, "Run the tests and fix what fails"),
                    TerminalAction("Open in Studio", "", TerminalAction.Kind.Run, "studio64 {folder}"),
                    TerminalAction("Deploy", "", TerminalAction.Kind.Run, "./deploy.sh"),
                )
                androidx.compose.runtime.CompositionLocalProvider(
                    app.aerie.ui.terminal.LocalTerminalActions provides app.aerie.ui.terminal.TerminalActions(actions, setOf(app.aerie.workspaces.application.RunTerminalAction.Running(TerminalId("t_1"), "Deploy"))) { _, _ -> },
                ) {
                    androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.padding(40.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(24.dp)) {
                        app.aerie.ui.terminal.TerminalActionBar(TerminalId("t_1"))
                    }
                }
                // Many buttons in a narrow terminal wrap onto more lines.
                val many = (1..24).map { TerminalAction("Button $it", "", TerminalAction.Kind.Run, "echo $it") }
                androidx.compose.runtime.CompositionLocalProvider(
                    app.aerie.ui.terminal.LocalTerminalActions provides app.aerie.ui.terminal.TerminalActions(many, emptySet()) { _, _ -> },
                ) {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.padding(start = 40.dp, top = 120.dp).width(360.dp)) {
                        app.aerie.ui.terminal.TerminalActionBar(TerminalId("t_1"))
                    }
                }
            }
            shot("summary-$theme") {
                val summary = app.aerie.summaries.domain.Summary(
                    listOf(
                        app.aerie.summaries.domain.SummaryPoint("Asked to fix rounding in checkout totals: they were rounded per line, not once at the end.", listOf("u1#0", "a3#0")),
                        app.aerie.summaries.domain.SummaryPoint("Fixed CartTotals.kt and added a test; the first test run failed, the second passed.", listOf("a4#0", "a6#0", "a8#0")),
                        app.aerie.summaries.domain.SummaryPoint("Tax is now rounded on the total too, as you chose, and committed.", listOf("a10#0", "a12#0")),
                    ),
                    coveredUpTo = "a13#0", madeAtMillis = System.currentTimeMillis() - 4 * 60_000, keep = true,
                    focus = "Why were checkout totals off by a cent?",
                )
                app.aerie.ui.summaries.SummarySplit(
                    "t_1", { sampleConversation }, androidx.compose.ui.Modifier.padding(20.dp),
                    claude = app.aerie.ui.summaries.ClaudeSummary(app.aerie.summaries.application.SummaryState(summary), true, {}, {}),
                )
            }
            shot("summary-ask-$theme") {
                app.aerie.ui.summaries.SummarySplit(
                    "t_1", { sampleConversation }, androidx.compose.ui.Modifier.padding(20.dp),
                    claude = app.aerie.ui.summaries.ClaudeSummary(app.aerie.summaries.application.SummaryState(), true, {}, {}),
                )
            }
            shot("summary-search-$theme") {
                app.aerie.ui.summaries.SummarySplit("t_1", { sampleConversation }, androidx.compose.ui.Modifier.padding(20.dp), initialQuery = "rounded")
            }
            shot("search-$theme") {
                val target = app.aerie.summaries.application.SearchConversations.Target(TerminalId("t_1"), "Fix checkout bug", "shop")
                app.aerie.ui.summaries.ConversationSearchDialog(
                    "shop",
                    search = { q, _ ->
                        val hits = sampleConversation.entries.filter(q::matches).map { app.aerie.summaries.application.SearchConversations.Hit(target, it) }
                        app.aerie.summaries.application.SearchConversations.Found(hits, hits.size)
                    },
                    onOpen = {}, onClose = {},
                    initialText = "gradlew",
                )
            }
            taskShots(theme)
            val (export, import) = sharing
            shot("export-setup-$theme") { app.aerie.ui.sharing.ExportSetupDialog(export) {} }
            shot("import-setup-$theme") { app.aerie.ui.sharing.ImportSetupDialog(sharedFile, import, emptyList()) {} }
            shot("project-$theme") {
                ProjectSettingsDialog(project, presets, true, { ListBranches.Result.Branches(listOf("main"), "main") },
                    { _, _, _, _, _, _, _, _, _ -> null }, {}, {}, {})
            }
        }
    }

    /** Export and import over in-memory stores holding [project] (with an address and a token) and a team preset. */
    private val sharing by lazy {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        val temp = java.nio.file.Files.createTempDirectory("aerie-previews").toFile()
        val projects = app.aerie.projects.application.ProjectStore(object : app.aerie.projects.application.ProjectRepository {
            var saved: app.aerie.projects.domain.ProjectList? = null
            override fun load() = saved
            override fun save(projects: app.aerie.projects.domain.ProjectList) { saved = projects }
            override fun canvasOf(id: ProjectId) = object : app.aerie.canvas.application.CanvasRepository {
                override fun load(): app.aerie.canvas.domain.Canvas? = null
                override fun save(canvas: app.aerie.canvas.domain.Canvas) {}
            }
        }, app.aerie.shared.events.EventBus(), scope)
        val shop = project.copy(
            remoteUrl = "git@github.com:team/shop.git",
            mcpServers = project.mcpServers + McpServer.Http("jira", "https://jira.example.com/mcp", mapOf("Authorization" to "Bearer abc")),
            externalWorkspaces = app.aerie.projects.domain.ExternalWorkspaces("../shop-ws", ".ws", "", "./session new {slug}", "", "./session rm {slug}"),
            copyIntoWorktrees = listOf(".env"),
        )
        projects.change(null) { it.add(shop) }
        val presetStore = app.aerie.agents.application.PresetStore(object : app.aerie.agents.application.PresetRepository {
            var saved: PresetLibrary? = null
            override fun load() = saved
            override fun save(library: PresetLibrary) { saved = library }
        })
        presetStore.change { it.add(app.aerie.agents.domain.AgentPreset(app.aerie.shared.kernel.PresetId("ps_team"), "Team Claude", "claude --model opus", mapOf("ANTHROPIC_API_KEY" to "sk-1"))) }
        val settings = app.aerie.settings.application.SettingsStore(object : app.aerie.settings.application.SettingsRepository {
            override fun load(): AppSettings? = null
            override fun save(settings: AppSettings) {}
        })
        val actions = app.aerie.projects.infrastructure.FileActionFiles(File(temp, "actions"))
        val pictures = app.aerie.canvas.infrastructure.FileBackgroundPictures(File(temp, "bg"))
        val files = app.aerie.sharing.infrastructure.ZipSetupFiles()
        val export = app.aerie.sharing.application.ExportSetup(projects, presetStore, settings, actions, pictures, files, app.aerie.shared.kernel.Clock.System, "C:\\Users\\ana" to '\\')
        val import = app.aerie.sharing.application.ImportSetup(projects, presetStore, app.aerie.settings.application.UpdateSettings(settings),
            app.aerie.projects.application.AddProject(projects, app.aerie.git.infrastructure.GitCliWorktrees()), actions, pictures, files, "C:\\Users\\ben" to '\\')
        export to import
    }

    /** A setup file made by [sharing]'s export, opened as a colleague would (their own projects: none matching). */
    private val sharedFile by lazy {
        val (export, import) = sharing
        val (draft, ids) = export.draft()
        val file = File(out, "team.aerie-setup")
        export(file, app.aerie.sharing.application.ExportSetup.Choice(true, export.suggestedPresets(), draft.projects.zip(ids).associate { (p, id) -> id to p.parts }))
        import.open(file).let { it.copy(setup = it.setup.copy(projects = it.setup.projects.map { p -> p.copy(remoteUrl = "git@github.com:team/shop-api.git") })) }
    }

    /** A made-up Claude conversation in Claude Code's file format. */
    private val sampleConversation by lazy {
        fun user(uuid: String, content: String) = """{"type":"user","uuid":"$uuid","message":{"role":"user","content":$content}}"""
        fun assistant(uuid: String, content: String) = """{"type":"assistant","uuid":"$uuid","message":{"role":"assistant","content":$content}}"""
        fun tool(id: String, name: String, input: String) = """[{"type":"tool_use","id":"$id","name":"$name","input":$input}]"""
        fun text(t: String) = """[{"type":"text","text":"$t"}]"""
        fun result(id: String, t: String, error: Boolean = false) = """[{"type":"tool_result","tool_use_id":"$id","content":"$t","is_error":$error}]"""
        val lines = listOf(
            user("u1", "\"Fix the rounding bug in checkout totals\""),
            assistant("a1", text("I'll look at how totals are computed.")),
            assistant("a2", tool("r1", "Read", """{"file_path":"/shop/src/CartTotals.kt"}""")),
            user("u2", result("r1", "class CartTotals …")),
            assistant("a3", text("Totals are rounded per line instead of once at the end. Fixing that.")),
            assistant("a4", tool("e1", "Edit", """{"file_path":"/shop/src/CartTotals.kt"}""")),
            user("u3", result("e1", "ok")),
            assistant("a5", tool("e2", "Write", """{"file_path":"/shop/src/CartTotalsTest.kt"}""")),
            user("u4", result("e2", "ok")),
            assistant("a6", tool("b1", "Bash", """{"command":"./gradlew test"}""")),
            user("u5", result("b1", "CartTotalsTest > rounds once FAILED\\n2 tests completed, 1 failed", error = true)),
            assistant("a7", tool("e3", "Edit", """{"file_path":"/shop/src/CartTotals.kt"}""")),
            user("u6", result("e3", "ok")),
            assistant("a8", tool("b2", "Bash", """{"command":"./gradlew test"}""")),
            user("u7", result("b2", "BUILD SUCCESSFUL")),
            assistant("a9", text("Fixed: totals now round once at the end. Should I also change how tax is rounded?")),
            user("u8", "\"yes, tax too\""),
            assistant("a10", tool("q1", "AskUserQuestion", """{"questions":[{"question":"Round tax per line or on the total?"}]}""")),
            user("u9", result("q1", "On the total")),
            assistant("a11", tool("e4", "Edit", """{"file_path":"/shop/src/Tax.kt"}""")),
            user("u10", result("e4", "ok")),
            assistant("a12", tool("b3", "Bash", """{"command":"git commit -am \"Round tax on the total\""}""")),
            user("u11", result("b3", "[aerie/fix 1a2b3c] Round tax on the total")),
            assistant("a13", text("Done: tax is rounded on the total and committed.")),
        )
        app.aerie.summaries.domain.Transcript() + lines.flatMap { app.aerie.summaries.domain.ClaudeTranscriptFormat.parseLine(it) }
    }

    /** A task board with text, open, done and parked tasks, and its dialogs. */
    private fun taskShots(theme: String) {
        val day = 24L * 60 * 60 * 1000
        val now = System.currentTimeMillis()
        var list = app.aerie.tasks.domain.TaskList().addText("x_1", "This week: checkout and the refund API.\nAsk Petra about the rollout date.")
        fun add(title: String, edit: app.aerie.tasks.domain.TaskEdit = app.aerie.tasks.domain.TaskEdit(), origin: app.aerie.tasks.domain.TaskOrigin = app.aerie.tasks.domain.TaskOrigin.MANUAL) {
            list = list.add(title, now - 3 * day, origin = origin, edit = edit).first
        }
        add("Fix rounding in checkout totals", app.aerie.tasks.domain.TaskEdit(verdict = "Rounded per line, not once on the total", links = listOf("https://jira.example.com/browse/INT-14074")))
        add("Refund API returns 500 on partial refunds", origin = app.aerie.tasks.domain.TaskOrigin("weekly-minutes", "row-12"))
        add("Look into flaky login test")
        add("Upgrade the payment SDK")
        list = list.addText("x_2", "Waiting on others")
        add("Get the staging certificate renewed")
        list = list.close(3, app.aerie.tasks.domain.TaskState.Done, "Was a timing issue in the fixture; fixed and left the retry out on purpose.", now - day)
            .close(4, app.aerie.tasks.domain.TaskState.Parked, "Payments team took it over.", now - day)
            .setSlug(1, "int-14074")
        val taskBoard = Board(BoardId("b_t"), "Working tasks", WorldRect(0f, 0f, 680f, 520f), tasks = app.aerie.canvas.domain.TaskBoardSpec("T"))
        val running = TaskWorkspaceSample.running(board, workspace)
        shot("task-board-$theme") {
            Box(Modifier.padding(40.dp).size(680.dp, 520.dp)) {
                app.aerie.ui.canvas.TaskBoardView(
                    taskBoard, list, null,
                    workspaceOf = { t -> if (t.number == 1) running else null },
                    now = now, startEditing = false,
                    actions = app.aerie.ui.canvas.TaskBoardActions(
                        {}, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {}, { null }, {}, { _, _ -> }, {}, {}, {}, {}, {}, {}, {}, { _, _ -> },
                    ),
                )
            }
        }
        shot("new-task-board-$theme") { app.aerie.ui.canvas.NewTaskBoardDialog(null, { _, _ -> }, {}) }
        shot("task-board-settings-$theme") { app.aerie.ui.canvas.TaskBoardSettingsDialog(taskBoard, listOf(board), canChangePrefix = false, error = null, onSave = { _, _, _ -> }, onCancel = {}, otherPrimary = board) }
        shot("close-task-$theme") { app.aerie.ui.canvas.CloseTaskDialog("T-2", list.task(2)!!, { _, _ -> }, {}) }
        shot("task-details-$theme") {
            app.aerie.ui.canvas.TaskDialog(
                "T-3", list.reopen(3).close(3, app.aerie.tasks.domain.TaskState.Done, "Fixed the fixture's clock.", now).task(3)!!,
                app.aerie.tasks.application.BriefState("# T-3 Look into flaky login test\n\n## Open questions\n", editedByHand = true, path = "…/tasks/b_t/T-3.md"),
                { _, _ -> }, {}, {}, {},
            )
        }
        shot("open-task-$theme") {
            app.aerie.ui.canvas.OpenTaskDialog(
                "T-1", list.task(1)!!, app.aerie.ui.canvas.OpenStep.Name("int-14074"), listOf(board), null, false,
                { _, _, _ -> }, {}, {}, { _, _ -> }, {}, {},
            )
        }
    }

    private object TaskWorkspaceSample {
        fun running(board: Board, workspace: Workspace) =
            app.aerie.tasks.application.TaskWorkspace.OnCanvas(board, workspace, app.aerie.monitoring.domain.SessionStatus.Working, live = true)
    }

    private fun shot(name: String, content: @Composable () -> Unit) {
        ImageComposeScene(1400, 900, Density(1f)) {
            AerieTheme { Box(Modifier.fillMaxSize().background(AerieColors.canvas)) { content() } }
        }.let { scene ->
            try {
                scene.render(0)
                Thread.sleep(300) // let effects (branches, risks) load
                scene.render(500_000_000)
                val image = scene.render(1_000_000_000)
                File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
            } finally {
                scene.close()
            }
        }
    }
}
