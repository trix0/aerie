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
            shot("close-$theme") { CloseWorkspaceDialog(workspace, { risk }, null, {}, {}) }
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
                        app.aerie.ui.terminal.TerminalActionBar(TerminalId("t_1"), compact = false)
                        app.aerie.ui.terminal.TerminalActionBar(TerminalId("t_1"), compact = true)
                    }
                }
            }
            shot("project-$theme") {
                ProjectSettingsDialog(project, presets, true, { ListBranches.Result.Branches(listOf("main"), "main") },
                    { _, _, _, _, _, _, _, _ -> null }, {}, {}, {})
            }
        }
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
