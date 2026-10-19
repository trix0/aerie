package app.tasker.projects

import app.tasker.projects.application.TaskerServer
import app.tasker.projects.domain.McpServer
import app.tasker.projects.domain.Project
import app.tasker.projects.infrastructure.JsonMcpConfigFiles
import app.tasker.shared.json.MiniJson
import app.tasker.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class McpConfigFilesTest {
    private val dir = Files.createTempDirectory("tasker-mcp-config").toFile()
    private val files = JsonMcpConfigFiles(dir)
    private val id = ProjectId("p_a")
    private val tasker = TaskerServer("http://127.0.0.1:7357/mcp", "secret")
    private val project = Project(
        id, "A",
        mcpServers = listOf(
            McpServer.Stdio("files", "npx", listOf("-y", "server-files"), mapOf("DEBUG" to "1")),
            McpServer.Http("docs", "https://docs.example.com/mcp", mapOf("X-Key" to "k")),
        ),
    )

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun servers(): Map<*, *> = (MiniJson.parse(File(files.pathOf(id)).readText()) as Map<*, *>)["mcpServers"] as Map<*, *>

    @Test fun `servers are written in Claude Code's format`() {
        files.write(project, tasker)
        val s = servers()
        assertEquals(listOf("files", "docs"), s.keys.toList())
        assertEquals(mapOf("type" to "stdio", "command" to "npx", "args" to listOf("-y", "server-files"), "env" to mapOf("DEBUG" to "1")), s["files"])
        assertEquals(mapOf("type" to "http", "url" to "https://docs.example.com/mcp", "headers" to mapOf("X-Key" to "k")), s["docs"])
    }

    @Test fun `Tasker's own server is added only when the project shares it`() {
        files.write(project.copy(shareTasker = true), tasker)
        val entry = servers()["tasker"] as Map<*, *>
        assertEquals("http://127.0.0.1:7357/mcp", entry["url"])
        assertEquals(mapOf("Authorization" to "Bearer secret"), entry["headers"])
        files.write(project.copy(shareTasker = true), null)
        assertFalse("tasker" in servers().keys)
    }

    @Test fun `the master always gets Tasker's own server, in place of a project server with its name`() {
        files.write(project.copy(mcpServers = project.mcpServers + McpServer.Http("tasker", "https://other.example.com/mcp")), tasker)
        val master = (MiniJson.parse(File(files.masterPathOf(id)).readText()) as Map<*, *>)["mcpServers"] as Map<*, *>
        assertEquals(listOf("tasker", "files", "docs"), master.keys.toList())
        assertEquals("http://127.0.0.1:7357/mcp", (master["tasker"] as Map<*, *>)["url"])
        assertEquals("https://other.example.com/mcp", (servers()["tasker"] as Map<*, *>)["url"], "the agents keep the project's own")
        files.delete(id)
        assertFalse(File(files.masterPathOf(id)).exists())
    }

    @Test fun `a project without servers gets an empty file, and delete removes it`() {
        files.write(Project(id, "A"), tasker)
        assertEquals(emptyMap<Any, Any>(), servers())
        files.delete(id)
        assertFalse(File(files.pathOf(id)).exists())
    }
}
