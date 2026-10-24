package app.aerie.projects

import app.aerie.canvas.domain.Canvas
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.ProjectList
import app.aerie.projects.infrastructure.JsonProjectRepository
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonProjectRepositoryTest {
    private val dir = Files.createTempDirectory("aerie-projects").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun `a fresh install has nothing to load`() {
        assertNull(JsonProjectRepository(dir).load())
    }

    @Test fun `the project list round-trips`() {
        val a = ProjectId("p_a")
        val b = ProjectId("p_b")
        val list = ProjectList(listOf(Project(a, "Default"), Project(b, "shop", "C:/code/shop", "trunk", PresetId("ps_claude"), masterPresetId = PresetId("ps_codex"), copyIntoWorktrees = listOf(".env", "certs"), externalWorkspaces = ExternalWorkspaces("../sessions", ".marker", "app", "./session new {slug}", "{repo}/session launch {slug} -- {command}", "./session remove {slug}"))), b)
        val repo = JsonProjectRepository(dir)
        repo.save(list)
        assertEquals(list, JsonProjectRepository(dir).load())
    }

    @Test fun `each project's canvas is saved in its own folder`() {
        val id = ProjectId("p_a")
        val repo = JsonProjectRepository(dir)
        repo.canvasOf(id).save(Canvas())

        val text = File(dir, "projects/p_a/canvas.json").readText()
        assertTrue("\"boards\"" in text && "\"schemaVersion\": 2" in text, text)
        assertEquals(Canvas(), repo.canvasOf(id).load())
    }
}
