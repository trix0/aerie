package app.tasker.projects

import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.projects.infrastructure.JsonProjectRepository
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JsonProjectRepositoryTest {
    private val dir = Files.createTempDirectory("tasker-projects").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    /** A save from before projects: schema 1, keys `areas` and `terminals`. */
    private val schema1 = """
        {
          "schemaVersion": 1,
          "viewport": { "x": 10, "y": 20, "zoom": 1.5 },
          "areas": [
            {
              "id": "a_1", "title": "Running", "rect": { "x": 0, "y": 0, "w": 800, "h": 600 },
              "defaultCwd": "~/work", "defaultCommand": "claude", "layout": "Grid", "tint": null,
              "terminals": [
                {
                  "id": "t_1", "title": "fix login", "rect": { "x": 24, "y": 64, "w": 480, "h": 320 },
                  "command": "claude", "cwd": "~/work", "env": { "A": "1" }, "tint": null, "collapsed": false
                }
              ]
            }
          ]
        }
    """.trimIndent()

    @Test fun `a fresh install has nothing to load`() {
        assertNull(JsonProjectRepository(dir).load())
    }

    @Test fun `an old single canvas becomes the Default project and is kept as a backup`() {
        val old = File(dir, "boards/default.json").apply { parentFile.mkdirs(); writeText(schema1) }

        val repo = JsonProjectRepository(dir)
        val projects = repo.load()!!

        assertEquals(listOf("Default"), projects.projects.map { it.name })
        assertNull(projects.active.repoPath)
        assertFalse(old.exists())
        assertEquals(schema1, File(dir, "boards/default.v1.bak").readText())
        assertTrue(File(dir, "projects/index.json").isFile)

        val canvas = repo.canvasOf(projects.activeId).load()!!
        assertEquals(1.5f, canvas.viewport.zoom)
        val board = canvas.boards.single()
        assertEquals("Running", board.title)
        val workspace = board.workspaces.single()
        assertEquals(TerminalId("t_1"), workspace.id)
        assertEquals("fix login", workspace.title)
        assertEquals(mapOf("A" to "1"), workspace.config.environment)
        assertNull(workspace.code)

        // Loading again reads the index, it does not migrate twice.
        assertEquals(projects, JsonProjectRepository(dir).load())
    }

    @Test fun `canvases are saved with the schema 2 keys and read back`() {
        File(dir, "boards/default.json").apply { parentFile.mkdirs(); writeText(schema1) }
        val repo = JsonProjectRepository(dir)
        val id = repo.load()!!.activeId
        val canvas = repo.canvasOf(id).load()!!

        repo.canvasOf(id).save(canvas)

        val text = File(dir, "projects/${id.value}/canvas.json").readText()
        assertTrue("\"boards\"" in text && "\"workspaces\"" in text && "\"schemaVersion\": 2" in text, text)
        assertFalse("\"areas\"" in text || "\"terminals\"" in text, text)
        assertEquals(canvas, repo.canvasOf(id).load())
    }

    @Test fun `the project list round-trips`() {
        val a = ProjectId("p_a")
        val b = ProjectId("p_b")
        val list = ProjectList(listOf(Project(a, "Default"), Project(b, "shop", "C:/code/shop", "trunk", "claude", PresetId("ps_claude"))), b)
        val repo = JsonProjectRepository(dir)
        repo.save(list)
        assertEquals(list, JsonProjectRepository(dir).load())
    }
}
