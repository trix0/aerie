package app.aerie.sharing

import app.aerie.agents.application.PresetRepository
import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.PresetLibrary
import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.canvas.domain.Tint
import app.aerie.canvas.infrastructure.FileBackgroundPictures
import app.aerie.git.application.GitWorktrees
import app.aerie.git.domain.WorkAtRisk
import app.aerie.projects.application.AddProject
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.application.ProjectStore
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.ProjectEvent
import app.aerie.projects.domain.ProjectList
import app.aerie.projects.domain.TerminalAction
import app.aerie.projects.infrastructure.FileActionFiles
import app.aerie.settings.application.SettingsRepository
import app.aerie.settings.application.SettingsStore
import app.aerie.settings.application.UpdateSettings
import app.aerie.settings.domain.AppSettings
import app.aerie.sharing.application.ExportSetup
import app.aerie.sharing.application.ImportSetup
import app.aerie.sharing.application.SetupException
import app.aerie.sharing.domain.ProjectPart
import app.aerie.sharing.domain.RemoteAddress
import app.aerie.sharing.domain.SecretSlot
import app.aerie.sharing.domain.Secrets
import app.aerie.sharing.domain.SharedProject
import app.aerie.sharing.domain.SharedSetup
import app.aerie.sharing.infrastructure.ZipSetupFiles
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class SharingTest {
    // ------------------------------------------------------------------ domain

    @Test fun `repository addresses match across ssh and https`() {
        assertTrue(RemoteAddress.same("git@github.com:Me/App.git", "https://github.com/me/app"))
        assertTrue(RemoteAddress.same("ssh://git@github.com/me/app.git", "https://github.com/me/app/"))
        assertFalse(RemoteAddress.same("https://github.com/me/app", "https://github.com/me/apps"))
        assertFalse(RemoteAddress.same(null, "https://github.com/me/app"))
        assertEquals("app", RemoteAddress.name("git@github.com:me/app.git"))
    }

    @Test fun `secrets are found by name or by how the value looks, and only those are blanked`() {
        assertTrue(Secrets.looksSecret("GITHUB_TOKEN", "abc"))
        assertTrue(Secrets.looksSecret("Authorization", "Bearer x"))
        assertTrue(Secrets.looksSecret("X", "ghp_123"))
        assertFalse(Secrets.looksSecret("CLAUDE_CODE_MAX_OUTPUT_TOKENS", "32000"))
        assertFalse(Secrets.looksSecret("API_KEY", ""))

        val setup = SharedSetup(
            presets = listOf(AgentPreset(PresetId("ps_x"), "X", "x", environment = mapOf("OPENAI_API_KEY" to "sk-1", "MODE" to "fast"))),
            projects = listOf(SharedProject("Shop", mcpServers = listOf(McpServer.Http("jira", "https://j", mapOf("Authorization" to "Bearer t", "Accept" to "json"))))),
        )
        val out = Secrets.leftOut(setup)
        assertEquals(mapOf("OPENAI_API_KEY" to "", "MODE" to "fast"), out.presets.single().environment)
        assertEquals(mapOf("Authorization" to "", "Accept" to "json"), (out.projects.single().mcpServers!!.single() as McpServer.Http).headers)
        assertEquals(listOf("X" to "OPENAI_API_KEY", "jira (Shop)" to "Authorization"), Secrets.found(setup))

        // The importer is asked for exactly the blanks, and what they type goes in.
        val slots = out.missingSecrets
        assertEquals(listOf("OPENAI_API_KEY", "Authorization"), slots.map { it.key })
        val filled = out.withSecrets(mapOf(slots[1] to " Bearer mine "))
        assertEquals("Bearer mine", (filled.projects.single().mcpServers!!.single() as McpServer.Http).headers["Authorization"])
        assertEquals("", filled.presets.single().environment["OPENAI_API_KEY"])
    }

    @Test fun `a shared project merges into the user's own by name and keeps the rest`() {
        val own = Project(
            ProjectId("p_own"), "Shop", "/code/shop",
            mcpServers = listOf(McpServer.Stdio("github", "old"), McpServer.Stdio("mine", "m")),
            linkRules = listOf(LinkRule("INT-{number}", "https://old/")),
            terminalActions = listOf(TerminalAction("Build", text = "old"), TerminalAction("Mine", text = "m")),
            copyIntoWorktrees = listOf(".env"),
        )
        val shared = SharedProject(
            "Shop", baseBranch = "develop", defaultPresetId = PresetId("ps_team"), masterPresetId = PresetId("ps_gone"),
            mcpServers = listOf(McpServer.Stdio("GitHub", "new"), McpServer.Http("jira", "https://j")),
            linkRules = listOf(LinkRule("INT-{number}", "https://new/")),
            terminalActions = listOf(TerminalAction("build", text = "new")),
            workspaceScripts = ExternalWorkspaces("../ws", create = "./s new {slug}"),
            copyIntoWorktrees = listOf(".env", "local.json"),
        )
        val all = shared.applyTo(own, knownPresets = setOf(PresetId("ps_team")))
        assertEquals(listOf("new", "m", null), all.mcpServers.map { (it as? McpServer.Stdio)?.command })
        assertEquals(listOf("https://new/"), all.linkRules.map { it.url })
        assertEquals(listOf("new", "m"), all.terminalActions.map { it.text })
        assertEquals("../ws", all.externalWorkspaces?.folder)
        assertEquals(listOf(".env", "local.json"), all.copyIntoWorktrees)
        assertEquals("develop", all.baseBranch)
        assertEquals(PresetId("ps_team"), all.defaultPresetId)
        assertEquals(null, all.masterPresetId) // not a preset the importer has

        val some = shared.applyTo(own, setOf(ProjectPart.LinkRules))
        assertEquals(own.mcpServers, some.mcpServers)
        assertEquals(own.terminalActions, some.terminalActions)
        assertEquals(listOf("https://new/"), some.linkRules.map { it.url })
    }

    // ------------------------------------------------------------------ export → file → import

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val dirs = mutableListOf<File>()
    @AfterTest fun cleanUp() { scope.cancel(); dirs.forEach { it.deleteRecursively() } }

    private fun dir(): File = Files.createTempDirectory("aerie-sharing-test").toFile().also { dirs += it }

    private class Memory : ProjectRepository {
        var saved: ProjectList? = null
        val canvases = HashMap<ProjectId, Canvas>()
        override fun load() = saved
        override fun save(projects: ProjectList) { saved = projects }
        override fun canvasOf(id: ProjectId) = object : CanvasRepository {
            override fun load() = canvases[id]
            override fun save(canvas: Canvas) { canvases[id] = canvas }
        }
    }

    private class MemoryPresets : PresetRepository {
        var saved: PresetLibrary? = null
        override fun load() = saved
        override fun save(library: PresetLibrary) { saved = library }
    }

    private class MemorySettings(var saved: AppSettings? = null) : SettingsRepository {
        override fun load() = saved
        override fun save(settings: AppSettings) { saved = settings }
    }

    /** Every folder holding a `.git` folder is a repository. */
    private object FolderGit : GitWorktrees {
        override fun repoRoot(path: String) = generateSequence(File(path).absoluteFile) { it.parentFile }.firstOrNull { File(it, ".git").isDirectory }?.path
        override fun defaultBranch(repo: String) = "main"
        override fun localBranches(repo: String) = listOf("main")
        override fun checkout(path: String) = error("not used")
        override fun addWorktree(repo: String, worktreePath: String, branch: String, base: String) = error("not used")
        override fun checkoutWorktree(repo: String, worktreePath: String, branch: String) = error("not used")
        override fun workAtRisk(repo: String, worktreePath: String, branch: String) = WorkAtRisk(emptyList(), emptyList())
        override fun removeWorktree(repo: String, worktreePath: String) = error("not used")
        override fun deleteBranch(repo: String, branch: String) = error("not used")
    }

    /** One computer's Aerie, in [appData]. */
    private inner class Computer(home: String, initial: AppSettings? = null) {
        val appData = dir()
        val projects = ProjectStore(Memory(), EventBus(), scope)
        val presets = PresetStore(MemoryPresets())
        val settingsRepo = MemorySettings(initial)
        val settings = SettingsStore(settingsRepo)
        val actions = FileActionFiles(File(appData, "actions"))
        val pictures = FileBackgroundPictures(File(appData, "backgrounds"))
        var clones = 0
        val export = ExportSetup(projects, presets, settings, actions, pictures, ZipSetupFiles(), Clock { 42 }, home to '/')
        val import = ImportSetup(projects, presets, UpdateSettings(settings), AddProject(projects, FolderGit), actions, pictures, ZipSetupFiles({ dir() }), home to '/') { clones++ }
    }

    private fun picture(): File = File(dir(), "p.png").also { ImageIO.write(BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), "png", it) }

    @Test fun `a colleague gets settings, presets and a project with its buttons, scripts and background`() {
        val ana = Computer("/home/ana", AppSettings(theme = AppSettings.Theme.Light, terminalFontSize = 16, showGetStarted = false))
        val team = AgentPreset(PresetId("ps_team"), "Team Claude", "claude --model opus", environment = mapOf("ANTHROPIC_API_KEY" to "sk-ana", "MODE" to "x"))
        ana.presets.change { it.add(team) }
        val shopId = ProjectId.new()
        val icon = ana.actions.importIcon(picture().path)!!
        val script = ana.actions.importScript(File(dir(), "build.sh").apply { writeText("echo hi") }.path)!!
        val bg = ana.pictures.import(picture().path)!!
        ana.projects.change(ProjectEvent.ProjectAdded(shopId)) {
            it.add(
                Project(
                    shopId, "Shop", "/home/ana/dev/shop", "main", PresetId("ps_team"), remoteUrl = "git@github.com:team/shop.git",
                    mcpServers = listOf(McpServer.Stdio("github", "npx", listOf("server"), mapOf("GITHUB_TOKEN" to "ghp_ana"))),
                    linkRules = listOf(LinkRule("INT-{number}", "https://jira/browse/")),
                    terminalActions = listOf(
                        TerminalAction("Build", icon = icon, kind = TerminalAction.Kind.Script, script = script, text = "--fast"),
                        TerminalAction("Open", kind = TerminalAction.Kind.Run, text = "/home/ana/tools/open {folder}"),
                    ),
                    externalWorkspaces = ExternalWorkspaces("../shop-ws", ".ws", "app", "./session new {slug}", "./session launch {slug} -- {command}", "./session rm {slug}"),
                    copyIntoWorktrees = listOf(".env"),
                ),
            )
        }
        ana.projects.canvasOf(shopId)!!.change { it.setBackground(CanvasBackground(CanvasBackground.Pattern.Grid, Tint.Teal, bg)) }

        val choice = ExportSetup.Choice(
            settings = true,
            presets = ana.export.suggestedPresets(),
            projects = mapOf(shopId to ProjectPart.entries.toSet()),
        )
        assertEquals(setOf(PresetId("ps_team")), choice.presets)
        val saved = assertIs<ExportSetup.Result.Saved>(ana.export(File(dir(), "team"), choice))
        assertTrue(saved.file.name.endsWith(".aerie-setup"))
        assertEquals(setOf("ANTHROPIC_API_KEY", "GITHUB_TOKEN"), saved.leftOut.map { it.second }.toSet())

        // Ben already has the shop repository, under his own address style; and an own server that stays.
        val ben = Computer("/home/ben")
        val benShop = ProjectId.new()
        ben.projects.change(ProjectEvent.ProjectAdded(benShop)) {
            it.add(Project(benShop, "shop", "/home/ben/code/shop", remoteUrl = "https://github.com/team/shop", mcpServers = listOf(McpServer.Stdio("mine", "m"))))
        }
        val opened = ben.import.open(saved.file)
        val everything = ben.import.everything(opened)
        assertEquals(ImportSetup.Target.Existing(benShop), everything.projects.single().target)
        // Paths under Ana's home moved to Ben's.
        assertEquals("/home/ben/tools/open {folder}", opened.setup.projects.single().terminalActions!![1].text)

        val slots = opened.setup.missingSecrets
        val result = ben.import(opened, everything.copy(secrets = mapOf(slots.first { it.key == "GITHUB_TOKEN" } to "ghp_ben")))
        assertEquals(emptyList(), result.problems)

        assertEquals(AppSettings.Theme.Light, ben.settings.settings.value.theme)
        assertEquals(16, ben.settings.settings.value.terminalFontSize)
        assertTrue(ben.settings.settings.value.showGetStarted) // his own
        val benTeam = assertNotNull(ben.presets.library.value.find(PresetId("ps_team")))
        assertEquals(mapOf("ANTHROPIC_API_KEY" to "", "MODE" to "x"), benTeam.environment)

        val shop = ben.projects.projects.value.find(benShop)!!
        assertEquals("/home/ben/code/shop", shop.repoPath)
        assertEquals(PresetId("ps_team"), shop.defaultPresetId)
        assertEquals(listOf("mine", "github"), shop.mcpServers.map { it.name })
        assertEquals("ghp_ben", (shop.mcpServers[1] as McpServer.Stdio).environment["GITHUB_TOKEN"])
        assertEquals("./session new {slug}", shop.externalWorkspaces?.create)
        assertEquals("./session rm {slug}", shop.externalWorkspaces?.remove)
        assertEquals(listOf(".env"), shop.copyIntoWorktrees)
        val build = shop.terminalActions.first()
        assertEquals("build.sh", build.scriptName)
        assertEquals("echo hi", ben.actions.file(build.script)!!.readText())
        assertNotNull(ben.actions.file(build.icon))
        val background = ben.projects.canvasOf(benShop)!!.canvas.value.background
        assertEquals(Tint.Teal, background.tint)
        assertNotNull(ben.pictures.file(background.picture!!))
        assertEquals(0, ben.clones)
    }

    @Test fun `a project not on this computer is added for a folder, to be cloned there`() {
        val ana = Computer("/home/ana")
        val id = ProjectId.new()
        ana.projects.change(ProjectEvent.ProjectAdded(id)) { it.add(Project(id, "Shop", "/home/ana/shop", "main", remoteUrl = "https://github.com/team/shop.git")) }
        val saved = assertIs<ExportSetup.Result.Saved>(ana.export(File(dir(), "s.aerie-setup"), ExportSetup.Choice(false, emptySet(), mapOf(id to emptySet()))))

        val ben = Computer("/home/ben")
        val opened = ben.import.open(saved.file)
        val target = File(dir(), "shop")
        val result = ben.import(opened, ImportSetup.Choice(false, emptySet(), listOf(ImportSetup.ProjectChoice(0, emptySet(), ImportSetup.Target.Folder(target.path)))))
        assertEquals(1, result.cloning.size)
        assertEquals(1, ben.clones)
        val shop = ben.projects.projects.value.projects.single { it.name == "Shop" }
        assertEquals(target.absolutePath, shop.repoPath)
        assertEquals("https://github.com/team/shop.git", shop.remoteUrl)
        assertEquals("main", shop.baseBranch)

        // A folder with a repository is added as it is.
        val repo = File(dir(), "other").apply { File(this, ".git").mkdirs() }
        val again = ben.import(opened, ImportSetup.Choice(false, emptySet(), listOf(ImportSetup.ProjectChoice(0, emptySet(), ImportSetup.Target.Folder(repo.path)))))
        assertEquals(emptyList(), again.cloning)
        assertTrue(ben.projects.projects.value.projects.any { it.repoPath == repo.absolutePath })
    }

    @Test fun `files that are not setups, or reach outside, are refused or skipped`() {
        val files = ZipSetupFiles({ dir() })
        val junk = File(dir(), "junk.aerie-setup").apply { writeText("not a zip") }
        assertFailsWith<SetupException> { files.read(junk) }

        val sneaky = File(dir(), "sneaky.aerie-setup")
        ZipOutputStream(sneaky.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("setup.json")); zip.write("""{"format":"aerie-setup","version":1}""".toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("files/../../evil.sh")); zip.write("x".toByteArray()); zip.closeEntry()
        }
        assertEquals(emptyMap(), files.read(sneaky).attachments)

        val newer = File(dir(), "newer.aerie-setup")
        ZipOutputStream(newer.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("setup.json")); zip.write("""{"format":"aerie-setup","version":99}""".toByteArray()); zip.closeEntry()
        }
        assertFailsWith<SetupException> { files.read(newer) }
    }

    @Test fun `nothing chosen writes nothing`() {
        val ana = Computer("/home/ana")
        assertIs<ExportSetup.Result.NothingChosen>(ana.export(File(dir(), "x"), ExportSetup.Choice(false, emptySet(), emptyMap())))
    }
}
