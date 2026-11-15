package app.aerie.workspaces

import app.aerie.agents.application.PresetRepository
import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.ScriptLanguage
import app.aerie.agents.domain.ShellBridge
import app.aerie.agents.domain.ShellSyntax
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.infrastructure.GitCliWorktrees
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.workspaces.application.RetryWorkspaceSetup
import app.aerie.workspaces.application.SetUpThisComputer
import app.aerie.workspaces.application.TerminalCommands
import app.aerie.workspaces.application.WorktreeSetup
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.io.File
import java.nio.file.Files
import java.util.Base64
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A sync between a Mac and a Windows PC: commands, scripts and repositories made to work on each, back and forth. */
class ThisComputerTest {
    private class MemoryRepository : ProjectRepository {
        var saved: ProjectList? = null
        val canvases = HashMap<ProjectId, Canvas>()
        override fun load() = saved
        override fun save(projects: ProjectList) { saved = projects }
        override fun canvasOf(id: ProjectId) = object : CanvasRepository {
            override fun load() = canvases[id]
            override fun save(canvas: Canvas) { canvases[id] = canvas }
        }
    }

    private val root = Files.createTempDirectory("aerie-this-computer").toFile().canonicalFile
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = ProjectStore(MemoryRepository(), EventBus(), scope)
    private val presets = PresetStore(object : PresetRepository {
        override fun load() = PresetLibrary.builtIn()
        override fun save(library: PresetLibrary) = Unit
    })
    private val bash = "C:\\Program Files\\Git\\bin\\bash.exe"
    private val mac = TerminalCommands(presets, ShellSyntax.Posix, null) { "/Users/ana/Library/Application Support/Aerie/projects/${it.value}/mcp.json" }
    private val windows = TerminalCommands(presets, ShellSyntax.PowerShell, bash) { "C:\\Users\\ana\\AppData\\Roaming\\Aerie\\projects\\${it.value}\\mcp.json" }

    @AfterTest fun cleanUp() {
        scope.cancel()
        root.deleteRecursively()
    }

    /** The bash line a Git Bash bridge runs, decoded. */
    private fun bridged(command: String): String {
        val b64 = Regex("echo ([A-Za-z0-9+/=]+) \\| base64 -d").find(command)!!.groupValues[1]
        return Base64.getDecoder().decode(b64).decodeToString()
    }

    @Test fun `scripts are read as bash unless they read like PowerShell`() {
        assertEquals(ShellSyntax.Posix, ScriptLanguage.of("{ set -a; . {repo}/../ws/{slug}/.workspace-env; set +a; {command}; }"))
        assertEquals(ShellSyntax.Posix, ScriptLanguage.of("{repo}/session new {slug} --no-launch"))
        assertEquals(ShellSyntax.PowerShell, ScriptLanguage.of("\$env:WS = '{slug}'; {command}"))
        assertEquals(ShellSyntax.PowerShell, ScriptLanguage.of("& {repo}/session.ps1 new {slug}"))
        assertEquals(ShellSyntax.PowerShell, ScriptLanguage.of("New-Item -ItemType Directory {slug}"))
    }

    @Test fun `a bash line runs from PowerShell through Git Bash, unchanged`() {
        val line = "{ set -a; . 'C:/r'/../ws/a/.env; set +a; claude --resume x \"quoted \$HOME\" || claude; }"
        val command = ShellBridge.run(line, ShellSyntax.Posix, ShellSyntax.PowerShell, bash)!!
        assertTrue(command.contains("& 'C:\\Program Files\\Git\\bin\\bash.exe' -lc"))
        assertTrue('"' !in command) // nothing PowerShell 5.1 could mangle
        assertEquals(line, bridged(command))
        assertEquals(line, ShellBridge.run(line, ShellSyntax.Posix, ShellSyntax.Posix, null))
        assertNull(ShellBridge.run(line, ShellSyntax.Posix, ShellSyntax.PowerShell, null)) // no Git Bash
    }

    private fun shopProject(): Project {
        val id = ProjectId.new()
        val project = Project(
            id, "shop", repoPath = "/Users/ana/code/shop", defaultPresetId = PresetLibrary.CLAUDE_CODE,
            externalWorkspaces = ExternalWorkspaces("../ws", "", "shop", "{repo}/session new {slug}", "{ set -a; . {repo}/../ws/{slug}/.env; set +a; {command}; }", ""),
        )
        store.change(null) { it.add(project) }
        return project
    }

    @Test fun `commands made on a Mac are made again on Windows and back, so neither computer breaks the other`() {
        val project = shopProject()
        val id = TerminalId.new()
        val onMac = mac.lines(project, id, PresetLibrary.CLAUDE_CODE, slug = "fix-login", repo = "/Users/ana/code/shop")
        assertTrue(onMac.command.startsWith("{ set -a; . '/Users/ana/code/shop'/../ws/fix-login/.env; set +a; claude --resume "))
        assertEquals("posix", onMac.recipe.shell)

        val board = BoardId.new()
        store.canvasOf(project.id)!!.change { it.createBoard(board, "Running", WorldPoint(0f, 0f)) }
        val code = WorkspaceCode("/Users/ana/code/shop", "ws/fix-login", "", "/Users/ana/code/ws/fix-login/shop", owner = app.aerie.canvas.domain.CodeOwner.External, slug = "fix-login")
        store.canvasOf(project.id)!!.change {
            it.addWorkspace(board, id, "Fix login", TerminalConfig(onMac.command, "~", resumesConversation = true, recipe = onMac.recipe), code = code)
        }
        val workspace = store.findWorkspace(id)!!.second

        // On Windows: through Git Bash, with the launch command's line in bash and Windows' MCP config file.
        val onWindows = assertNotNull(windows.adapted(project, workspace))
        assertEquals("powershell", onWindows.recipe.shell)
        val inner = bridged(onWindows.command)
        assertTrue(inner.startsWith("{ set -a; . '/Users/ana/code/shop'/../ws/fix-login/.env; set +a; claude --resume "))
        assertTrue(inner.contains("--mcp-config 'C:\\Users\\ana\\AppData\\Roaming\\Aerie\\projects\\"))
        assertNull(mac.adapted(project, workspace)) // right as it is on the Mac

        // Pushed from Windows and opened on the Mac again: the Mac's own lines come back.
        store.canvasOf(project.id)!!.change { it.setTerminalCommands(id, onWindows.command, onWindows.recipe) }
        val back = assertNotNull(mac.adapted(project, store.findWorkspace(id)!!.second))
        assertEquals(onMac.command, back.command)
    }

    @Test fun `a workspace saved before recipes were kept counts as Claude Code when it continues a conversation`() {
        val project = shopProject()
        val board = BoardId.new()
        val id = TerminalId.new()
        store.canvasOf(project.id)!!.change { it.createBoard(board, "Running", WorldPoint(0f, 0f)) }
        store.canvasOf(project.id)!!.change {
            it.addWorkspace(board, id, "Old", TerminalConfig("claude --resume x || claude --session-id x", "~", resumesConversation = true))
        }
        val adapted = assertNotNull(windows.adapted(project, store.findWorkspace(id)!!.second))
        assertTrue(adapted.command.contains("\$LASTEXITCODE")) // PowerShell's way of "||"
        assertEquals(PresetLibrary.CLAUDE_CODE, adapted.recipe.preset)
        // A shell (no conversation) or a hand-typed command stays as it is.
        val plain = TerminalId.new()
        store.canvasOf(project.id)!!.change { it.addWorkspace(board, plain, "Shell", TerminalConfig("htop", "~")) }
        assertNull(windows.adapted(project, store.findWorkspace(plain)!!.second))
    }

    @Test fun `on a new computer a missing repository is cloned and its workspaces are made again on their branches`() {
        val gitPath = GitCliWorktrees.findGit()
        if (runCatching { ProcessBuilder(gitPath, "--version").start().waitFor() }.getOrNull() != 0) return
        fun sh(dir: File, vararg args: String) {
            val p = ProcessBuilder(listOf(gitPath, "-C", dir.path) + args).redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().readText()
            check(p.waitFor() == 0) { "git ${args.joinToString(" ")}: $out" }
        }
        // The other computer's repository, with the workspace's branch pushed.
        val origin = File(root, "origin").apply { mkdirs() }
        sh(origin, "init", "-q", "-b", "trunk")
        File(origin, "README.md").writeText("shop\n")
        sh(origin, "add", "-A")
        sh(origin, "-c", "user.name=T", "-c", "user.email=t@example.com", "commit", "-q", "-m", "First")
        sh(origin, "branch", "aerie/fix")

        val git = GitCliWorktrees()
        val repo = File(root, "home/code/shop").path
        val project = Project(ProjectId.new(), "shop", repoPath = repo, baseBranch = "trunk", remoteUrl = origin.path)
        val other = Project(ProjectId.new(), "notes", repoPath = File(root, "home/code/notes").path)
        store.change(null) { it.add(project).add(other) }
        val board = BoardId.new()
        val id = TerminalId.new()
        val worktree = File(root, "home/code/shop.aerie-worktrees/fix").path
        store.canvasOf(project.id)!!.change { it.createBoard(board, "Running", WorldPoint(0f, 0f)) }
        store.canvasOf(project.id)!!.change {
            val added = it.addWorkspace(board, id, "Fix", TerminalConfig("", "~"), code = WorkspaceCode(repo, "aerie/fix", "trunk", worktree)).canvas
            added.markWorkspaceReady(id).canvas.markWorkspaceMissing(id)
        }
        assertEquals(WorkspaceSetup.Missing, store.findWorkspace(id)!!.second.setup)

        val setup = WorktreeSetup(git, scope, Dispatchers.Unconfined)
        val thisComputer = SetUpThisComputer(
            store, git, windows, RetryWorkspaceSetup(store, setup), ShellSyntax.PowerShell, bash,
            knownRemotes = { listOf("https://github.com/ana/aerie-state.git") },
        )
        thisComputer.run(afterRestore = true)

        assertTrue(File(repo, "README.md").isFile)
        assertEquals("aerie/fix", git.checkout(worktree)!!.branch) // the pushed branch, not a new one
        assertEquals(WorkspaceSetup.Ready, store.findWorkspace(id)!!.second.setup)
        val findings = thisComputer.findings.value
        assertIs<SetUpThisComputer.Finding.Cloned>(findings.single { it.project == project.id }).let { assertEquals(1, it.recreating) }
        // No address for the other one: the user is asked, with a likely guess.
        val needs = assertIs<SetUpThisComputer.Finding.NeedsAddress>(findings.single { it.project == other.id })
        assertEquals("https://github.com/ana/notes.git", needs.suggestion)
    }
}
