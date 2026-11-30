package app.aerie.workspaces

import app.aerie.agents.application.PresetRepository
import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.Conversations
import app.aerie.agents.domain.PresetLibrary
import app.aerie.agents.domain.ShellSyntax
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.application.CreateBoard
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CanvasEvent
import app.aerie.canvas.domain.CodeOwner
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.git.application.DeletionLog
import app.aerie.git.application.GitException
import app.aerie.git.domain.Checkout
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.application.SwitchProject
import app.aerie.projects.application.UpdateProjectSettings
import app.aerie.projects.domain.ProjectList
import app.aerie.sessions.application.RunningTerminal
import app.aerie.sessions.application.SessionRegistry
import app.aerie.sessions.application.StartSession
import app.aerie.sessions.application.StopSession
import app.aerie.sessions.application.TerminalListener
import app.aerie.sessions.application.TerminalRuntime
import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.TerminalSize
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.DomainEvent
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.workspaces.application.CheckWorkspacesOnLaunch
import app.aerie.workspaces.application.CloseWorkspace
import app.aerie.workspaces.application.CreateWorkspace
import app.aerie.workspaces.application.DeleteBoard
import app.aerie.workspaces.application.FindExternalWorkspaces
import app.aerie.workspaces.application.ImportExternalWorkspaces
import app.aerie.projects.application.SetExternalWorkspaces
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.workspaces.application.ListBranches
import app.aerie.workspaces.application.ListLeftovers
import app.aerie.workspaces.application.RemoveLeftover
import app.aerie.git.domain.Leftover
import app.aerie.workspaces.application.RetryWorkspaceSetup
import app.aerie.workspaces.application.WorktreeSetup
import app.aerie.workspaces.application.WorkspaceScript
import app.aerie.workspaces.application.RunTerminalAction
import app.aerie.projects.application.SetTerminalActions
import app.aerie.projects.domain.TerminalAction
import app.aerie.sessions.application.SendInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkspaceUseCasesTest {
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

    /** A repository at [repo] whose main branch is "trunk". Worktrees are plain folders on disk. */
    private class FakeGit(val repo: File) : GitWorktrees {
        val branches = mutableSetOf("trunk")
        val worktrees = mutableSetOf<String>()
        var risk = WorkAtRisk()
        var failAdd: String? = null
        var failRemove: String? = null
        var failDeleteBranch: String? = null
        val calls = mutableListOf<String>()

        override fun repoRoot(path: String): String? {
            val p = File(path).canonicalPath
            return when {
                p in worktrees -> p
                p.startsWith(repo.canonicalPath) -> repo.canonicalPath
                else -> null
            }
        }
        /** The branch checked out in a folder of [worktrees] added by hand (made outside Aerie); default "trunk". */
        val checkedOut = mutableMapOf<String, String?>()
        override fun checkout(path: String): Checkout? {
            val root = repoRoot(path) ?: return null
            return Checkout(root, if (root in checkedOut) checkedOut[root] else "trunk", repo.canonicalPath)
        }
        override fun defaultBranch(repo: String) = "trunk"
        override fun localBranches(repo: String) = branches.toList()
        override fun addWorktree(repo: String, worktreePath: String, branch: String, base: String) {
            calls += "add $branch from $base"
            failAdd?.let { throw GitException(it) }
            if (branch in branches) throw GitException("a branch named '$branch' already exists")
            branches += branch
            create(worktreePath)
        }
        override fun checkoutWorktree(repo: String, worktreePath: String, branch: String) {
            calls += "checkout $branch"
            create(worktreePath)
        }
        override fun workAtRisk(repo: String, worktreePath: String, branch: String) = risk
        override fun removeWorktree(repo: String, worktreePath: String) {
            calls += "remove ${File(worktreePath).name}"
            failRemove?.let { throw GitException(it) }
            File(worktreePath).deleteRecursively()
            worktrees -= File(worktreePath).canonicalPath
        }
        override fun deleteBranch(repo: String, branch: String) {
            calls += "delete $branch"
            failDeleteBranch?.let { throw GitException(it) }
            branches -= branch
        }

        private fun create(path: String) {
            File(path).mkdirs()
            worktrees += File(path).canonicalPath
        }
    }

    private class FakeRuntime : TerminalRuntime {
        val stopped = mutableListOf<TerminalId>()
        val written = java.util.Collections.synchronizedList(mutableListOf<String>())
        override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener) = object : RunningTerminal {
            override fun write(text: String) { written += text }
            override fun resize(size: TerminalSize) = Unit
            override fun snapshot() = ScreenSnapshot.empty()
            override fun stop() { stopped += id }
        }
    }

    private val root = Files.createTempDirectory("aerie-workspaces").toFile().canonicalFile
    private val repoDir = File(root, "shop").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = EventBus()
    private val published = mutableListOf<DomainEvent>()
    private val repository = MemoryRepository()
    private val git = FakeGit(repoDir)
    private val runtime = FakeRuntime()

    init {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { events.stream.collect { published += it } }
    }

    private val store = ProjectStore(repository, events, scope)
    private val sessions = SessionRegistry(runtime, events, Clock.System, sessionScope)
    private val setup = WorktreeSetup(git, scope, Dispatchers.Unconfined)
    private val presets = PresetStore(object : PresetRepository {
        override fun load() = PresetLibrary.builtIn()
        override fun save(library: PresetLibrary) = Unit
    })
    private val create = CreateWorkspace(store, presets, git, setup, ShellSyntax.Posix)
    private val close = CloseWorkspace(store, git, StopSession(sessions))
    private val retry = RetryWorkspaceSetup(store, setup)
    private val deleteBoard = DeleteBoard(store, close)

    private val plainProject = store.projects.value.activeId
    private val plainBoard = CreateBoard(store)(WorldPoint(0f, 0f), "Scratch")
    private val shop = (AddProject(store, git)(repoDir.path) as AddProject.Result.Added).id
    private val board = CreateBoard(store)(WorldPoint(0f, 0f), "Running")

    @AfterTest fun cleanUp() {
        scope.cancel()
        sessionScope.cancel()
        root.deleteRecursively()
    }

    private fun workspace(id: TerminalId): Workspace = store.findWorkspace(id)!!.second

    private fun created(title: String, input: (CreateWorkspace.Input) -> CreateWorkspace.Input = { it }): TerminalId =
        assertIs<CreateWorkspace.Result.Created>(create(input(CreateWorkspace.Input(board, title, PresetLibrary.CLAUDE_CODE)))).id

    private val worktrees = File(root, "shop.aerie-worktrees")

    @Test fun `a new workspace gets its own branch and worktree next to the repository`() {
        val id = created("Refund API")

        val workspace = workspace(id)
        val code = assertNotNull(workspace.code)
        assertEquals("aerie/refund-api", code.branch)
        assertEquals("trunk", code.baseBranch)
        assertEquals(File(worktrees, "refund-api").path, code.worktreePath)
        assertEquals(code.worktreePath, workspace.config.workingDirectory)
        assertEquals(WorkspaceSetup.Ready, workspace.setup)
        assertTrue(File(code.worktreePath).isDirectory)
        assertTrue(published.any { it is CanvasEvent.WorkspaceReady && it.workspace.id == id }, "the terminal can start")
    }

    @Test fun `names already taken by branches, folders or other workspaces get a number`() {
        git.branches += "aerie/refund-api"
        File(worktrees, "refund-api-2").mkdirs()
        val third = created("Refund API")
        assertEquals("aerie/refund-api-3", workspace(third).code!!.branch)
        assertEquals("aerie/refund-api-4", workspace(created("refund api")).code!!.branch)
    }

    @Test fun `the base branch comes from the input, else the project`() {
        UpdateProjectSettings(store)(shop, baseBranch = "develop")
        assertEquals("develop", workspace(created("a")).code!!.baseBranch)
        assertEquals("release", workspace(created("b") { it.copy(baseBranch = "release") }).code!!.baseBranch)
        assertEquals("aerie/my-name", workspace(created("c") { it.copy(name = "My name") }).code!!.branch)
    }

    @Test fun `a worktree that cannot be created leaves a failed workspace that can be retried`() {
        git.failAdd = "fatal: invalid reference: develop"
        val id = created("Refund API")
        assertEquals(WorkspaceSetup.Failed("fatal: invalid reference: develop"), workspace(id).setup)

        git.failAdd = null
        assertTrue(retry(id))
        assertEquals(WorkspaceSetup.Ready, workspace(id).setup)
        assertFalse(retry(id), "a ready workspace has nothing to retry")
    }

    @Test fun `a missing worktree is recreated on its existing branch`() {
        val id = created("Refund API")
        val path = workspace(id).code!!.worktreePath
        File(path).deleteRecursively()
        CheckWorkspacesOnLaunch(store, setup).invoke {}
        assertEquals(WorkspaceSetup.Missing, workspace(id).setup)

        assertTrue(retry(id))
        assertEquals(WorkspaceSetup.Ready, workspace(id).setup)
        assertEquals("checkout aerie/refund-api", git.calls.last())
    }

    @Test fun `plain projects create plain workspaces`() {
        SwitchProject(store)(plainProject)
        val result = create(CreateWorkspace.Input(plainBoard, "Shell", workingDirectory = "~/notes"))
        val workspace = workspace(assertIs<CreateWorkspace.Result.Created>(result).id)
        assertNull(workspace.code)
        assertEquals("~/notes", workspace.config.workingDirectory)
        assertTrue(git.calls.isEmpty())
    }

    @Test fun `a workspace can be created in a project that is not on screen`() {
        SwitchProject(store)(plainProject)
        val id = created("Refund API") { it.copy(project = shop) }
        assertEquals(shop, store.findWorkspace(id)!!.first.id)
        assertEquals("aerie/refund-api", workspace(id).code!!.branch)
        assertEquals(plainProject, store.projects.value.activeId, "the screen stays on the plain project")
    }

    @Test fun `an unknown board is refused`() {
        assertEquals(CreateWorkspace.Result.BoardNotFound, create(CreateWorkspace.Input(BoardId("a_nope"), "x")))
    }

    @Test fun `an unknown project is refused`() {
        assertEquals(CreateWorkspace.Result.ProjectNotFound, create(CreateWorkspace.Input(board, "x", project = ProjectId("p_nope"))))
    }

    @Test fun `the preset's command runs, with the task on the first start only, and later starts continue the conversation`() {
        val id = created("Fix login") { it.copy(task = "fix the login, don't break it") }
        val config = workspace(id).config
        val conversation = Conversations.idFor(id.value)
        assertEquals("claude --session-id $conversation -- 'fix the login, don'\\''t break it'", config.firstCommand)
        assertEquals("claude --resume $conversation || claude --session-id $conversation", config.commandFor(firstStart = false))
    }

    @Test fun `without a preset the project's default runs, Shell when it has none`() {
        assertEquals("", workspace(created("a") { it.copy(preset = null, task = "ignored") }).config.command)
        UpdateProjectSettings(store)(shop, defaultPreset = PresetLibrary.CODEX)
        val config = workspace(created("b") { it.copy(preset = null, task = "go") }).config
        assertEquals("codex", config.command)
        assertEquals("codex 'go'", config.firstCommand)
    }

    @Test fun `a deleted preset falls back to Shell and a shell gets no task`() {
        val config = workspace(created("a") { it.copy(preset = PresetId("ps_gone"), task = "do it") }).config
        assertEquals("", config.command)
        assertNull(config.firstCommand)
    }

    @Test fun `the command and environment can be adjusted per workspace`() {
        presets.change { it.add(AgentPreset(PresetId("ps_dev"), "Dev", "claude", mapOf("A" to "1", "B" to "1"))) }
        val config = workspace(
            created("a") { it.copy(preset = PresetId("ps_dev"), command = " claude --model opus ", environment = mapOf("B" to "2")) },
        ).config
        assertEquals("claude --model opus", config.command)
        assertEquals(mapOf("A" to "1", "B" to "2"), config.environment)
    }

    @Test fun `a blank title comes from the task, else the preset`() {
        assertEquals("Fix the failing tests", workspace(created(" ") { it.copy(task = "Fix the failing\ntests") }).title)
        assertEquals("aerie/add-a-test", workspace(created("") { it.copy(task = "Add a test") }).code!!.branch)
        assertEquals("Claude Code", workspace(created("")).title)
        assertEquals(
            "Make the checkout page load faster on…",
            CreateWorkspace.titleFrom("Make the checkout page load faster on slow phones please"),
        )
    }

    @Test fun `closing stops the terminal, deletes worktree and branch, then removes the workspace`() {
        val id = created("Refund API")
        StartSession(sessions)(id, "claude", workspace(id).config.workingDirectory)
        git.risk = WorkAtRisk(listOf(" M README.md"), listOf("abc1234 Add refund"))
        assertEquals(git.risk, close.workAtRisk(id))

        assertEquals(CloseWorkspace.Result.Closed(), close(id))
        assertEquals(listOf(id), runtime.stopped)
        assertEquals(listOf("remove refund-api", "delete aerie/refund-api"), git.calls.takeLast(2))
        assertNull(store.findWorkspace(id))
        assertFalse(File(worktrees, "refund-api").exists())
    }

    @Test fun `every deletion closing makes is logged with its reason`() {
        val logged = mutableListOf<String>()
        val logging = CloseWorkspace(store, git, StopSession(sessions), deletions = DeletionLog { what, reason -> logged += "$what ($reason)" })
        val id = created("Refund API")
        val path = workspace(id).code!!.worktreePath
        assertIs<CloseWorkspace.Result.Closed>(logging(id))
        assertEquals(
            listOf("worktree $path of ${repoDir.path} (closed workspace “Refund API”)", "branch aerie/refund-api in ${repoDir.path} (closed workspace “Refund API”)"),
            logged,
        )
    }

    /** A workspace on [branch] in [folder], made outside Aerie and adopted (as a repository's own setup script would). */
    private fun external(folder: File, branch: String = "ws/refund"): TerminalId {
        val id = TerminalId.new()
        val code = WorkspaceCode(repoDir.path, branch, "trunk", folder.path, owner = CodeOwner.External)
        val canvas = store.canvasOf(shop)!!
        canvas.change { it.addWorkspace(board, id, "Theirs", TerminalConfig("claude", "~"), code = code) }
        setup.prepareInBackground(canvas, id)
        return id
    }

    /** A checkout at [path] made outside Aerie, on [branch]. */
    private fun madeElsewhere(path: String, branch: String? = "ws/refund"): File {
        val folder = File(root, path).apply { mkdirs() }
        git.worktrees += folder.canonicalPath
        git.checkedOut[folder.canonicalPath] = branch
        return folder
    }

    @Test fun `an existing checkout can be adopted as an external workspace, in git and plain projects`() {
        val folder = madeElsewhere("workspaces/refund/app")
        val id = created("") { it.copy(existingFolder = folder.path) }
        val adopted = workspace(id)
        assertEquals("ws/refund", adopted.title)
        assertEquals(WorkspaceCode(repoDir.canonicalPath, "ws/refund", "trunk", folder.canonicalPath, owner = CodeOwner.External), adopted.code)
        assertEquals(folder.canonicalPath, adopted.config.workingDirectory)
        assertEquals(WorkspaceSetup.Ready, adopted.setup)
        assertTrue(git.calls.none { it.startsWith("add") || it.startsWith("checkout") }, "git calls: ${git.calls}")

        val detached = madeElsewhere("workspaces/old/app", branch = null)
        val inPlain = assertIs<CreateWorkspace.Result.Created>(
            create(CreateWorkspace.Input(plainBoard, "Old", PresetLibrary.SHELL, project = plainProject, existingFolder = detached.path)),
        ).id
        assertEquals(CreateWorkspace.DETACHED, workspace(inPlain).code!!.branch)
        assertEquals(CodeOwner.External, workspace(inPlain).code!!.owner)
    }

    @Test fun `adopting refuses folders that are missing, not checkouts, relative or already a workspace`() {
        val folder = madeElsewhere("workspaces/refund/app")
        created("First") { it.copy(existingFolder = folder.path) }
        File(root, "plain").mkdirs()
        val reasons = listOf(folder.path, File(root, "nope").path, File(root, "plain").path, "relative/app").map { path ->
            assertIs<CreateWorkspace.Result.Failed>(create(CreateWorkspace.Input(board, "", PresetLibrary.SHELL, existingFolder = path))).reason
        }
        assertTrue("already is the workspace “First”" in reasons[0], reasons[0])
        assertTrue("no folder" in reasons[1], reasons[1])
        assertTrue("not a git checkout" in reasons[2], reasons[2])
        assertTrue("not a full path" in reasons[3], reasons[3])
    }

    private val find = FindExternalWorkspaces(store, git)
    private val import = ImportExternalWorkspaces(find, create)

    @Test fun `external workspaces are found by their marker file and imported once`() {
        assertEquals(FindExternalWorkspaces.Result.NotSet, find(shop))
        assertEquals(SetExternalWorkspaces.Result.Updated, SetExternalWorkspaces(store)(shop, ExternalWorkspaces("..\\sessions\\", ".marker", "app/")))
        for (name in listOf("refund", "old", "broken")) File(root, "sessions/$name/.marker").apply { parentFile.mkdirs() }.writeText("")
        val refund = madeElsewhere("sessions/refund/app")
        File(root, "sessions/old/app").mkdirs()
        File(root, "sessions/stray/app").mkdirs()

        val listed = assertIs<FindExternalWorkspaces.Result.Listed>(find(shop))
        assertEquals(listOf("broken", "old", "refund"), listed.workspaces.map { it.name })
        val (broken, old, found) = listed.workspaces
        assertTrue("no folder app" in broken.problem!!, broken.problem)
        assertTrue("not a git checkout" in old.problem!!, old.problem)
        assertEquals(refund.canonicalPath, found.checkout)
        assertEquals("ws/refund", found.branch)
        assertTrue(found.importable)

        val imported = assertIs<ImportExternalWorkspaces.Result.Imported>(import(shop, board))
        val (title, id) = imported.workspaces.single()
        assertEquals("refund", title)
        assertEquals("refund", workspace(id).title)
        assertEquals(CodeOwner.External, workspace(id).code!!.owner)
        assertEquals(setOf("broken", "old"), imported.skipped.keys)

        assertEquals("refund", assertIs<FindExternalWorkspaces.Result.Listed>(find(shop)).workspaces.last().onCanvas)
        val again = assertIs<ImportExternalWorkspaces.Result.Imported>(import(shop, board, listOf("Refund", "ghost")))
        assertTrue(again.workspaces.isEmpty())
        assertEquals(listOf("refund", "ghost"), again.skipped.keys.toList())
    }

    /** Runs nothing: answers with [answer] and records what it was asked to run, and where. */
    private class FakeScript(val answer: (String) -> WorkspaceScript.Outcome) : WorkspaceScript {
        val ran = mutableListOf<Pair<String, String>>()
        override fun run(command: String, workingDirectory: String, language: app.aerie.agents.domain.ShellSyntax?): WorkspaceScript.Outcome {
            ran += command to workingDirectory
            return answer(command)
        }
    }

    private val sessionScript = ExternalWorkspaces(
        "../sessions", ".marker", "app",
        create = "./session new {slug} --no-launch", launch = "{repo}/session launch {slug} -- {command}", remove = "./session remove {slug}",
    )

    /** A script like a repository's `./session`: `new` makes `sessions/<slug>/app` on `ws/<slug>`, `remove` deletes it. */
    private val script = FakeScript { line ->
        val slug = line.split(' ')[2]
        when (line.split(' ')[1]) {
            "new" -> madeElsewhere("sessions/$slug/app", "ws/$slug")
            "remove" -> File(root, "sessions/$slug").deleteRecursively()
        }
        WorkspaceScript.Outcome(0, "done")
    }

    private fun scripted(by: WorkspaceScript = script): CreateWorkspace {
        val setup = WorktreeSetup(
            git, scope, Dispatchers.Unconfined,
            scriptOf = { repo -> store.projects.value.projects.first { it.repoPath == repo }.externalWorkspaces }, script = by,
        )
        return CreateWorkspace(store, presets, git, setup, ShellSyntax.Posix)
    }

    @Test fun `the project's script makes new workspaces and the agent starts through its launch command`() {
        SetExternalWorkspaces(store)(shop, sessionScript)
        val id = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Refund API", PresetLibrary.CLAUDE_CODE, task = "fix it"))).id

        val made = workspace(id)
        assertEquals(listOf("./session new refund-api --no-launch" to repoDir.path), script.ran)
        assertEquals(WorkspaceSetup.Ready, made.setup)
        assertEquals(WorkspaceCode(repoDir.path, "ws/refund-api", "", File(root, "sessions/refund-api/app").path, CodeOwner.External, slug = "refund-api"), made.code)
        val launch = "'${repoDir.path.replace('\\', '/')}'/session launch refund-api -- " // bash reads C:/… paths
        assertTrue(made.config.command.startsWith(launch) && " || $launch" in made.config.command, made.config.command)
        assertTrue(made.config.firstCommand!!.startsWith(launch) && made.config.firstCommand!!.endsWith(" 'fix it'"), made.config.firstCommand)

        val second = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Refund API", PresetLibrary.SHELL))).id
        assertEquals("refund-api-2", workspace(second).code!!.slug)
        assertEquals("", workspace(second).config.command, "a plain shell needs no launcher")
        val own = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Mine", PresetLibrary.SHELL, byScript = false))).id
        assertEquals("aerie/mine", workspace(own).code!!.branch)
        assertIs<CreateWorkspace.Result.Failed>(scripted()(CreateWorkspace.Input(plainBoard, "X", PresetLibrary.SHELL, project = plainProject, byScript = true)))
    }

    @Test fun `when the script fails the workspace shows why and Retry runs it again`() {
        SetExternalWorkspaces(store)(shop, sessionScript)
        var fail = true
        val flaky = FakeScript { line -> if (fail) WorkspaceScript.Outcome(2, "Setting up…\nfatal: no branch ws-base\n") else script.answer(line) }
        val creating = scripted(flaky)
        val id = assertIs<CreateWorkspace.Result.Created>(creating(CreateWorkspace.Input(board, "Refund", PresetLibrary.SHELL))).id
        val failed = assertIs<WorkspaceSetup.Failed>(workspace(id).setup)
        assertTrue("(exit 2)" in failed.reason && "fatal: no branch ws-base" in failed.reason, failed.reason)

        fail = false
        val retrying = WorktreeSetup(
            git, scope, Dispatchers.Unconfined,
            scriptOf = { repo -> store.projects.value.projects.first { it.repoPath == repo }.externalWorkspaces }, script = flaky,
        )
        assertTrue(RetryWorkspaceSetup(store, retrying)(id))
        assertEquals(WorkspaceSetup.Ready, workspace(id).setup)
        assertEquals("ws/refund", workspace(id).code!!.branch)
    }

    @Test fun `closing can remove a workspace with the project's script, otherwise its folders stay`() {
        SetExternalWorkspaces(store)(shop, sessionScript)
        val closing = CloseWorkspace(store, git, StopSession(sessions), script = script)
        val kept = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Kept", PresetLibrary.SHELL))).id
        val removed = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Gone", PresetLibrary.SHELL))).id
        val adopted = external(madeElsewhere("elsewhere/app"))

        assertEquals("./session remove gone", closing.removeCommand(removed))
        assertNull(closing.removeCommand(adopted))
        assertIs<CloseWorkspace.Result.Failed>(closing(adopted, removeWithScript = true))

        assertEquals(CloseWorkspace.Result.Closed(), closing(kept))
        assertTrue(File(root, "sessions/kept/app").isDirectory)
        assertEquals(CloseWorkspace.Result.Closed(), closing(removed, removeWithScript = true))
        assertEquals("./session remove gone" to repoDir.path, script.ran.last())
        assertFalse(File(root, "sessions/gone").exists())
        assertNull(store.findWorkspace(removed))
    }

    @Test fun `terminal actions type into the terminal or run a command in the workspace folder`() {
        val set = SetTerminalActions(store)
        assertIs<SetTerminalActions.Result.Refused>(set(shop, listOf(TerminalAction("Tests"))))
        assertIs<SetTerminalActions.Result.Refused>(set(shop, listOf(TerminalAction("A", text = "x"), TerminalAction("a", text = "y"))))
        assertEquals(
            SetTerminalActions.Result.Updated,
            set(shop, listOf(
                TerminalAction(" Tests ", "🧪", TerminalAction.Kind.Type, "run the tests"),
                TerminalAction("Studio", "🤖", TerminalAction.Kind.Run, "studio64 {folder}"),
                TerminalAction("", "", TerminalAction.Kind.Type, " "),
            )),
        )
        assertEquals(listOf("Tests", "Studio"), store.projects.value.find(shop)!!.terminalActions.map { it.name })

        val id = created("Fix login")
        StartSession(sessions)(id, "claude", workspace(id).config.workingDirectory)
        val ran = FakeScript { WorkspaceScript.Outcome(0, "opened") }
        val run = RunTerminalAction(store, SendInput(sessions, Clock.System), ran, ShellSyntax.Posix)

        assertEquals(RunTerminalAction.Result.Typed, run(id, "tests"))
        assertEquals(listOf("run the tests", "\r"), runtime.written.toList())
        assertEquals(RunTerminalAction.Result.Ran("opened"), run(id, "Studio"))
        val folder = workspace(id).config.workingDirectory
        assertEquals("studio64 '$folder'" to folder, ran.ran.single())
        assertTrue(run.running.value.isEmpty())
        assertEquals(RunTerminalAction.Result.NotFound, run(id, "Deploy"))

        val failing = RunTerminalAction(store, SendInput(sessions, Clock.System), FakeScript { WorkspaceScript.Outcome(9, "not found") }, ShellSyntax.Posix)
        assertTrue("not found" in assertIs<RunTerminalAction.Result.Failed>(failing(id, "Studio")).reason)
    }

    @Test fun `a script button types the command for its kept script into the terminal, and unused kept files go`() {
        val kept = mutableMapOf("script_1a2b3c4d_build.ps1" to File(root, "kept/script_1a2b3c4d_build.ps1"), "icon_1a2b3c4d.png" to File(root, "kept/icon.png"))
        var keptOnly: Set<String>? = null
        val files = object : app.aerie.projects.application.ActionFiles {
            override fun importIcon(path: String) = null
            override fun importScript(path: String) = null
            override fun file(name: String) = kept[name]
            override fun keepOnly(used: Set<String>) { keptOnly = used }
        }
        val set = SetTerminalActions(store, files)
        assertIs<SetTerminalActions.Result.Refused>(set(shop, listOf(TerminalAction("Build", kind = TerminalAction.Kind.Script))))
        assertEquals(
            SetTerminalActions.Result.Updated,
            set(shop, listOf(TerminalAction("Build", "icon_1a2b3c4d.png", TerminalAction.Kind.Script, " --release {folder} ", script = "script_1a2b3c4d_build.ps1"))),
        )
        assertEquals(setOf("icon_1a2b3c4d.png", "script_1a2b3c4d_build.ps1"), keptOnly)

        val ran = FakeScript { WorkspaceScript.Outcome(0, "") }
        val run = RunTerminalAction(store, SendInput(sessions, Clock.System), ran, ShellSyntax.PowerShell, files = files)
        val script = kept.getValue("script_1a2b3c4d_build.ps1").absolutePath

        // A shell workspace: the line goes into its shell, so the output shows in the terminal.
        val shell = created("Shell") { it.copy(preset = PresetLibrary.SHELL) }
        StartSession(sessions)(shell, "", workspace(shell).config.workingDirectory)
        assertEquals(RunTerminalAction.Result.Typed, run(shell, "build"))
        val shellFolder = workspace(shell).config.workingDirectory
        assertEquals(
            listOf("powershell -NoProfile -ExecutionPolicy Bypass -File '$script' --release '$shellFolder'", "\r"),
            runtime.written.toList(),
        )
        assertTrue(ran.ran.isEmpty(), "nothing runs in the background")

        // Claude Code: a ! shell command (Bash-style quoting), not a prompt.
        runtime.written.clear()
        val id = created("Fix login")
        StartSession(sessions)(id, "claude", workspace(id).config.workingDirectory)
        assertEquals(RunTerminalAction.Result.Typed, run(id, "Build"))
        val folder = workspace(id).config.workingDirectory
        assertEquals(listOf("!", "powershell -NoProfile -ExecutionPolicy Bypass -File '$script' --release '$folder'", "\r"), runtime.written.toList())

        // The button can send it to Claude as a message instead.
        set(shop, listOf(TerminalAction("Build", kind = TerminalAction.Kind.Script, script = "script_1a2b3c4d_build.ps1", shellInClaude = false)))
        runtime.written.clear()
        assertEquals(RunTerminalAction.Result.Typed, run(id, "Build"))
        assertEquals(listOf("powershell -NoProfile -ExecutionPolicy Bypass -File '$script'", "\r"), runtime.written.toList())

        kept.clear()
        assertTrue("missing" in assertIs<RunTerminalAction.Result.Failed>(run(id, "Build")).reason)
    }

    @Test fun `scripts run through the program their kind of file needs`() {
        val a = TerminalAction("X", kind = TerminalAction.Kind.Script, script = "script_1a2b3c4d_x")
        assertEquals("sh '/k/a.sh'", a.scriptCommandLine("/k/a.sh", "/w", ShellSyntax.Posix))
        assertEquals("python3 '/k/a.py' '/w'", a.copy(text = "{folder}").scriptCommandLine("/k/a.py", "/w", ShellSyntax.Posix))
        assertEquals("'/k/tool'", a.scriptCommandLine("/k/tool", "/w", ShellSyntax.Posix))
        assertEquals("& 'C:\\k\\tool.exe'", a.scriptCommandLine("C:\\k\\tool.exe", "C:\\w", ShellSyntax.PowerShell))
        assertEquals("cmd /c 'C:\\k\\go.bat'", a.scriptCommandLine("C:\\k\\go.bat", "C:\\w", ShellSyntax.PowerShell))
        assertEquals("x", a.copy(script = "script_1a2b3c4d_x").scriptName)
    }

    @Test fun `kept button files - pictures must be pictures, scripts keep their name, unused ones go`() {
        val dir = File(root, "actions")
        val files = app.aerie.projects.infrastructure.FileActionFiles(dir)
        val notPicture = File(root, "fake.png").apply { writeText("not a picture") }
        assertNull(files.importIcon(notPicture.path))
        val picture = File(root, "dot.png")
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(2, 2, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", picture)
        val icon = assertNotNull(files.importIcon(picture.path))
        val source = File(root, "my build.ps1").apply { writeText("Write-Output hi") }
        val script = assertNotNull(files.importScript(source.path))
        assertTrue(script.endsWith("_my_build.ps1"), script)
        assertEquals("Write-Output hi", files.file(script)!!.readText())
        assertNull(files.file("../secret.txt"))

        files.keepOnly(setOf(script))
        assertNull(files.file(icon))
        assertNotNull(files.file(script))
    }

    @Test fun `a remove script that refuses keeps the workspace and logs no deletion, even when it exits 0`() {
        SetExternalWorkspaces(store)(shop, sessionScript)
        val logged = mutableListOf<String>()
        val refusing = FakeScript { line ->
            if (" remove " in line) WorkspaceScript.Outcome(0, "refusing: unshipped commits on ws/keep") else script.answer(line)
        }
        val closing = CloseWorkspace(store, git, StopSession(sessions), DeletionLog { what, _ -> logged += what }, refusing)
        val id = assertIs<CreateWorkspace.Result.Created>(scripted()(CreateWorkspace.Input(board, "Keep", PresetLibrary.SHELL))).id

        val failed = assertIs<CloseWorkspace.Result.Failed>(closing(id, removeWithScript = true))
        assertTrue("still there" in failed.reason && "refusing: unshipped commits" in failed.reason, failed.reason)
        assertTrue(File(root, "sessions/keep/app").isDirectory)
        assertNotNull(store.findWorkspace(id))
        assertTrue(logged.isEmpty(), logged.toString())

        val failing = CloseWorkspace(store, git, StopSession(sessions), DeletionLog { what, _ -> logged += what }, FakeScript { WorkspaceScript.Outcome(1, "no") })
        assertIs<CloseWorkspace.Result.Failed>(failing(id, removeWithScript = true))
        assertNotNull(store.findWorkspace(id))
        assertTrue(logged.isEmpty(), logged.toString())
    }

    @Test fun `external workspace settings are cleaned, or refused without changing anything`() {
        val set = SetExternalWorkspaces(store)
        set(shop, ExternalWorkspaces(" sessions ", " .marker ", "./app"))
        assertEquals(ExternalWorkspaces("sessions", ".marker", "app"), store.projects.value.find(shop)!!.externalWorkspaces)
        val refused = listOf(
            ExternalWorkspaces(" "), ExternalWorkspaces("s", "a/b"), ExternalWorkspaces("s", "", "../up"), ExternalWorkspaces("s", "", "C:/x"),
            ExternalWorkspaces("s", create = "./session new"), ExternalWorkspaces("s", remove = "./session rm"),
            ExternalWorkspaces("s", launch = "./session launch {slug}"),
        )
        for (bad in refused) {
            assertIs<SetExternalWorkspaces.Result.Refused>(set(shop, bad))
        }
        assertEquals(ExternalWorkspaces("sessions", ".marker", "app"), store.projects.value.find(shop)!!.externalWorkspaces)
        set(shop, null)
        assertNull(store.projects.value.find(shop)!!.externalWorkspaces)
        set(plainProject, ExternalWorkspaces("relative"))
        assertTrue("no repository" in assertIs<FindExternalWorkspaces.Result.Failed>(find(plainProject)).reason)
    }

    @Test fun `closing an external workspace removes it but never touches its folder or branch`() {
        val folder = File(root, "workspaces/refund/app").apply { mkdirs() }
        File(folder, ".task-brief.md").writeText("brief")
        git.worktrees += folder.canonicalPath
        git.branches += "ws/refund"
        git.risk = WorkAtRisk(listOf("?? .task-brief.md"))
        val id = external(folder)
        assertEquals(WorkspaceSetup.Ready, workspace(id).setup)
        assertEquals(WorkAtRisk(), close.workAtRisk(id), "nothing is deleted, so nothing is at risk")

        val logged = mutableListOf<String>()
        val logging = CloseWorkspace(store, git, StopSession(sessions), deletions = DeletionLog { what, _ -> logged += what })
        assertEquals(CloseWorkspace.Result.Closed(), logging(id))
        assertNull(store.findWorkspace(id))
        assertTrue(File(folder, ".task-brief.md").isFile)
        assertTrue("ws/refund" in git.branches)
        assertTrue(git.calls.none { it.startsWith("remove") || it.startsWith("delete") }, "git calls: ${git.calls}")
        assertTrue(logged.isEmpty())
    }

    @Test fun `an external workspace whose folder is gone is never recreated`() {
        val id = external(File(root, "workspaces/gone/app"))
        val setup = assertIs<WorkspaceSetup.Failed>(workspace(id).setup)
        assertTrue("does not recreate" in setup.reason, setup.reason)
        assertTrue(git.calls.none { it.startsWith("add") || it.startsWith("checkout") }, "git calls: ${git.calls}")
        assertFalse(File(root, "workspaces/gone/app").exists())

        assertTrue(retry(id))
        assertIs<WorkspaceSetup.Failed>(workspace(id).setup)
        assertFalse(File(root, "workspaces/gone/app").exists())
    }

    @Test fun `deleting a board leaves external workspaces' folders and branches alone`() {
        val folder = File(root, "workspaces/refund/app").apply { mkdirs() }
        git.worktrees += folder.canonicalPath
        git.branches += "ws/refund"
        val ours = created("Login")
        external(folder)
        assertEquals(listOf(ours), deleteBoard.workAtRisk(board, shop).map { it.workspace.id })

        assertEquals(DeleteBoard.Result.Deleted(), deleteBoard(board, shop))
        assertTrue(folder.isDirectory)
        assertTrue("ws/refund" in git.branches)
        assertTrue("remove login" in git.calls && "remove app" !in git.calls)
    }

    @Test fun `untracked files the same as the repository's own copy are not work at risk`() {
        File(repoDir, ".env").writeText("SECRET=1")
        File(repoDir, "notes.txt").writeText("repo")
        val id = created("Env")
        val worktree = File(workspace(id).code!!.worktreePath)
        File(worktree, ".env").writeText("SECRET=1")
        File(worktree, "notes.txt").writeText("changed")
        git.risk = WorkAtRisk(listOf("?? .env", "?? notes.txt", " M README.md"))
        assertEquals(listOf("?? notes.txt", " M README.md"), close.workAtRisk(id).uncommittedFiles)
    }

    @Test fun `a new worktree gets the project's files to copy`() {
        File(repoDir, ".env").writeText("SECRET=1")
        UpdateProjectSettings(store)(shop, copyIntoWorktrees = listOf(".env"))
        val copying = WorktreeSetup(git, scope, Dispatchers.Unconfined, copiesFor = { repo -> store.projects.value.projects.first { it.repoPath == repo }.copyIntoWorktrees })
        val id = assertIs<CreateWorkspace.Result.Created>(
            CreateWorkspace(store, presets, git, copying, ShellSyntax.Posix)(CreateWorkspace.Input(board, "Copies", PresetLibrary.SHELL)),
        ).id
        assertEquals("SECRET=1", File(workspace(id).code!!.worktreePath, ".env").readText())
    }

    @Test fun `closing keeps the workspace when the worktree cannot be removed`() {
        val id = created("Refund API")
        git.failRemove = "Permission denied"
        assertEquals(CloseWorkspace.Result.Failed("Permission denied"), close(id))
        assertNotNull(store.findWorkspace(id))
    }

    @Test fun `a close that fails starts the terminal again and keeps why, until dismissed or tried again`() {
        val id = created("Refund API")
        val start = StartSession(sessions)
        start(id, "claude", workspace(id).config.workingDirectory)
        val first = sessions[id]
        val closing = CloseWorkspace(store, git, StopSession(sessions), startSession = start)
        git.failRemove = "Permission denied"

        assertEquals(CloseWorkspace.Result.Failed("Permission denied"), closing(id))
        assertEquals(listOf(id), runtime.stopped)
        assertNotNull(sessions[id]).also { assertTrue(it !== first) }
        assertEquals(mapOf(id to "Permission denied"), closing.failures.value)
        closing.dismissFailure(id)
        assertEquals(emptyMap(), closing.failures.value)

        git.failRemove = null
        assertIs<CloseWorkspace.Result.Closed>(closing(id))
        assertEquals(emptyMap(), closing.failures.value)
        assertNull(sessions[id])
    }

    @Test fun `force delete removes the workspace even when the worktree cannot be removed, and says what was kept`() {
        val id = created("Refund API")
        StartSession(sessions)(id, "claude", workspace(id).config.workingDirectory)
        git.failRemove = "Permission denied"
        val force = app.aerie.workspaces.application.ForceCloseWorkspace(store, git, StopSession(sessions))
        val result = assertIs<app.aerie.workspaces.application.ForceCloseWorkspace.Result.Closed>(force(id))
        assertNull(store.findWorkspace(id))
        assertEquals(listOf(id), runtime.stopped)
        assertTrue("Permission denied" in result.warning!!)
        assertEquals(listOf("remove refund-api", "delete aerie/refund-api"), git.calls.takeLast(2))
        assertEquals(app.aerie.workspaces.application.ForceCloseWorkspace.Result.NotFound, force(id))
    }

    @Test fun `force delete runs the project's command with the workspace's values, and reports when it fails`() {
        val id = created("Refund API")
        app.aerie.projects.application.UpdateProjectSettings(store)(shop, forceDeleteCommand = "  ./nuke {slug} {branch} {folder}  ")
        val ran = FakeScript { WorkspaceScript.Outcome(3, "locked") }
        val force = app.aerie.workspaces.application.ForceCloseWorkspace(store, git, StopSession(sessions), script = ran)
        val folder = workspace(id).code!!.worktreePath.replace('\\', '/')
        assertEquals("./nuke refund-api 'aerie/refund-api' '$folder'", force.command(id))

        val result = assertIs<app.aerie.workspaces.application.ForceCloseWorkspace.Result.Closed>(force(id))
        assertEquals(listOf("./nuke refund-api 'aerie/refund-api' '$folder'" to repoDir.path), ran.ran.map { it.first to File(it.second).path })
        assertTrue("locked" in result.warning!!)
        assertNull(store.findWorkspace(id))
        assertFalse(File(folder).exists()) // Aerie still deleted its own worktree
    }

    @Test fun `closing still removes the workspace when only the branch is kept`() {
        val id = created("Refund API")
        git.failDeleteBranch = "branch is checked out"
        val result = assertIs<CloseWorkspace.Result.Closed>(close(id))
        assertTrue("aerie/refund-api" in result.warning!!)
        assertNull(store.findWorkspace(id))
    }

    @Test fun `deleting a board closes its git workspaces, listing their work at risk first`() {
        val first = created("Refund API")
        val second = created("Login")
        git.risk = WorkAtRisk(listOf(" M README.md"))
        val risks = deleteBoard.workAtRisk(board, shop)
        assertEquals(listOf(first, second), risks.map { it.workspace.id })
        assertTrue(risks.all { it.work == git.risk })

        assertEquals(DeleteBoard.Result.Deleted(), deleteBoard(board, shop))
        assertNull(store.canvasOf(shop)!!.canvas.value.board(board))
        assertTrue(listOf("remove refund-api", "delete aerie/refund-api", "remove login", "delete aerie/login").all { it in git.calls })
        assertFalse(File(worktrees, "login").exists())
    }

    @Test fun `deleting a board stops when a workspace cannot be closed and keeps the board`() {
        val id = created("Refund API")
        git.failRemove = "Permission denied"
        assertEquals(DeleteBoard.Result.Failed("Refund API", "Permission denied"), deleteBoard(board, shop))
        assertNotNull(store.canvasOf(shop)!!.canvas.value.board(board))
        assertNotNull(store.findWorkspace(id))
    }

    @Test fun `deleting a board collects warnings about kept branches`() {
        created("Refund API")
        git.failDeleteBranch = "branch is checked out"
        val result = assertIs<DeleteBoard.Result.Deleted>(deleteBoard(board, shop))
        assertTrue("aerie/refund-api" in result.warnings.single())
        assertEquals(DeleteBoard.Result.NotFound, deleteBoard(board, shop))
    }

    @Test fun `closing works in a project that is not on screen and for plain workspaces`() {
        val id = created("Refund API")
        SwitchProject(store)(plainProject)
        assertIs<CloseWorkspace.Result.Closed>(close(id))
        assertNull(store.findWorkspace(id))
        assertEquals(CloseWorkspace.Result.NotFound, close(id))
    }

    @Test fun `on launch missing folders are marked before terminals start and interrupted setups resume`() {
        val gone = created("Gone")
        File(workspace(gone).code!!.worktreePath).deleteRecursively()
        // A workspace left Preparing by a crash: on the canvas but its worktree was never made.
        git.failAdd = "crashed"
        val interrupted = created("Interrupted")
        git.failAdd = null
        store.canvasOf(shop)!!.change { it.prepareWorkspaceAgain(interrupted) }
        assertEquals(WorkspaceSetup.Preparing, workspace(interrupted).setup)

        var seenWhenStarting: Map<TerminalId, WorkspaceSetup>? = null
        CheckWorkspacesOnLaunch(store, setup).invoke {
            seenWhenStarting = mapOf(gone to workspace(gone).setup, interrupted to workspace(interrupted).setup)
        }

        assertEquals(mapOf(gone to WorkspaceSetup.Missing, interrupted to WorkspaceSetup.Preparing), seenWhenStarting)
        assertEquals(WorkspaceSetup.Missing, workspace(gone).setup)
        assertEquals(WorkspaceSetup.Ready, workspace(interrupted).setup)
    }

    @Test fun `branches to start from default to the project's base branch`() {
        git.branches += "develop"
        val listed = assertIs<ListBranches.Result.Branches>(ListBranches(store, git)(shop))
        assertEquals(setOf("trunk", "develop"), listed.branches.toSet())
        assertEquals("trunk", listed.default)

        UpdateProjectSettings(store)(shop, baseBranch = "develop")
        assertEquals("develop", assertIs<ListBranches.Result.Branches>(ListBranches(store, git)(shop)).default)
        assertEquals(ListBranches.Result.PlainProject, ListBranches(store, git)(plainProject))
    }

    @Test fun `leftovers are the unused aerie branches and worktree folders, removed only without losing work`() {
        created("Refund API")
        git.addWorktree(repoDir.path, File(worktrees, "old").path, "aerie/old", "trunk")
        git.branches += "aerie/gone"
        File(worktrees, "notes").mkdirs()
        File(worktrees, "notes/todo.txt").writeText("mine")
        val list = ListLeftovers(store, git)
        val remove = RemoveLeftover(list, git)

        val found = assertIs<ListLeftovers.Result.Found>(list(shop)).leftovers
        assertEquals(listOf(Leftover("gone", "aerie/gone", null), Leftover("notes", null, "notes"), Leftover("old", "aerie/old", "old")), found)

        git.risk = WorkAtRisk(uncommittedFiles = listOf(" M a.kt"))
        assertIs<RemoveLeftover.Result.WouldLoseWork>(remove(shop, "aerie/old", discardWork = false))
        assertTrue(File(worktrees, "old").isDirectory)
        assertIs<RemoveLeftover.Result.Removed>(remove(shop, "old", discardWork = true))
        assertFalse(File(worktrees, "old").exists())
        assertFalse("aerie/old" in git.branches)

        assertIs<RemoveLeftover.Result.NotAWorktree>(remove(shop, "notes", discardWork = true))
        assertTrue(File(worktrees, "notes/todo.txt").isFile, "a folder that is not a worktree is left alone")
        assertIs<RemoveLeftover.Result.NotALeftover>(remove(shop, "refund-api", discardWork = true))
        assertIs<RemoveLeftover.Result.NoRepository>(remove(plainProject, "x", discardWork = true))
    }
}
