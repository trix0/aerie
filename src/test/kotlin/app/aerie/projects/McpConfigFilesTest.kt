package app.aerie.projects

import app.aerie.projects.application.AerieServer
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.infrastructure.JsonMcpConfigFiles
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class McpConfigFilesTest {
    private val dir = Files.createTempDirectory("aerie-mcp-config").toFile()
    private val files = JsonMcpConfigFiles(dir)
    private val id = ProjectId("p_a")
    private val aerie = AerieServer("http://127.0.0.1:7357/mcp", "secret")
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
        files.write(project, aerie)
        val s = servers()
        assertEquals(listOf("files", "docs"), s.keys.toList())
        assertEquals(mapOf("type" to "stdio", "command" to "npx", "args" to listOf("-y", "server-files"), "env" to mapOf("DEBUG" to "1")), s["files"])
        assertEquals(mapOf("type" to "http", "url" to "https://docs.example.com/mcp", "headers" to mapOf("X-Key" to "k")), s["docs"])
    }

    @Test fun `Aerie's own server is added only when the project shares it`() {
        files.write(project.copy(shareAerie = true), aerie)
        val entry = servers()["aerie"] as Map<*, *>
        assertEquals("http://127.0.0.1:7357/mcp", entry["url"])
        // The agents also say which terminal they run in (for report_progress), expanded from their environment.
        assertEquals(mapOf("Authorization" to "Bearer secret", "X-Aerie-Terminal" to "\${AERIE_TERMINAL_ID}"), entry["headers"])
        val master = (MiniJson.parse(File(files.masterPathOf(id)).readText()) as Map<*, *>)["mcpServers"] as Map<*, *>
        assertEquals(mapOf("Authorization" to "Bearer secret"), (master["aerie"] as Map<*, *>)["headers"])
        files.write(project.copy(shareAerie = true), null)
        assertFalse("aerie" in servers().keys)
    }

    @Test fun `the master always gets Aerie's own server, in place of a project server with its name`() {
        files.write(project.copy(mcpServers = project.mcpServers + McpServer.Http("aerie", "https://other.example.com/mcp")), aerie)
        val master = (MiniJson.parse(File(files.masterPathOf(id)).readText()) as Map<*, *>)["mcpServers"] as Map<*, *>
        assertEquals(listOf("aerie", "files", "docs"), master.keys.toList())
        assertEquals("http://127.0.0.1:7357/mcp", (master["aerie"] as Map<*, *>)["url"])
        assertEquals("https://other.example.com/mcp", (servers()["aerie"] as Map<*, *>)["url"], "the agents keep the project's own")
        files.delete(id)
        assertFalse(File(files.masterPathOf(id)).exists())
    }

    @Test fun `a project without servers gets an empty file, and delete removes it`() {
        files.write(Project(id, "A"), aerie)
        assertEquals(emptyMap<Any, Any>(), servers())
        files.delete(id)
        assertFalse(File(files.pathOf(id)).exists())
    }
}
