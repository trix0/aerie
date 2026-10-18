package app.tasker.projects

import app.tasker.projects.domain.McpServer
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.projects.infrastructure.JsonProjectRepository
import app.tasker.shared.kernel.ProjectId
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class McpServerTest {
    private val a = ProjectId("p_a")
    private val list = ProjectList(listOf(Project(a, "A")), a)
    private val github = McpServer.Http("github", "https://api.example.com/mcp", mapOf("Authorization" to "Bearer x"))
    private val files = McpServer.Stdio("files", "npx", listOf("-y", "server-files", "/repo"), mapOf("DEBUG" to "1"))

    @Test fun `servers are added in order, cleaned`() {
        val added = list.putMcpServer(a, McpServer.Stdio(" files ", " npx ", listOf("-y", " ", "server-files", "/repo"), mapOf("DEBUG" to "1", " " to "x")))
            .putMcpServer(a, github)
        assertEquals(listOf(files, github), added.find(a)!!.mcpServers)
    }

    @Test fun `names are checked and unique per project, ignoring case`() {
        val withFiles = list.putMcpServer(a, files)
        assertNotNull(withFiles.mcpServerProblem(a, files.copy(name = "FILES")))
        assertNotNull(withFiles.mcpServerProblem(a, files.copy(name = "my files")))
        assertNotNull(withFiles.mcpServerProblem(a, McpServer.Stdio("x", " ")))
        assertNotNull(withFiles.mcpServerProblem(a, McpServer.Http("x", "ftp://host")))
        assertNull(withFiles.mcpServerProblem(a, github))
        assertFailsWith<IllegalArgumentException> { withFiles.putMcpServer(a, files) }
    }

    @Test fun `a server is replaced in place and may be renamed`() {
        val two = list.putMcpServer(a, files).putMcpServer(a, github)
        val renamed = files.copy(name = "fs", args = listOf("/other"))
        assertNull(two.mcpServerProblem(a, files.copy(args = emptyList()), replacing = "files"))
        assertEquals(listOf(renamed, github), two.putMcpServer(a, renamed, replacing = "Files").find(a)!!.mcpServers)
        assertNotNull(two.mcpServerProblem(a, renamed.copy(name = "github"), replacing = "files"))
        assertNotNull(two.mcpServerProblem(a, renamed, replacing = "gone"))
    }

    @Test fun `removing a server and sharing Tasker`() {
        val two = list.putMcpServer(a, files).putMcpServer(a, github)
        assertEquals(listOf(github), two.removeMcpServer(a, "FILES").find(a)!!.mcpServers)
        assertTrue(two.update(a, shareTasker = true).find(a)!!.shareTasker)
    }

    @Test fun `servers and the Tasker setting are saved`() {
        val dir = Files.createTempDirectory("tasker-mcp").toFile().also { it.deleteOnExit() }
        val saved = list.putMcpServer(a, files).putMcpServer(a, github).update(a, shareTasker = true)
        JsonProjectRepository(dir).save(saved)
        assertEquals(saved, JsonProjectRepository(dir).load())
        dir.deleteRecursively()
    }
}
