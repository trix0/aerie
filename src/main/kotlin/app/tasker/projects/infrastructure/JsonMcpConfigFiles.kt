package app.tasker.projects.infrastructure

import app.tasker.projects.application.McpConfigFiles
import app.tasker.projects.application.TaskerServer
import app.tasker.projects.domain.McpServer
import app.tasker.projects.domain.Project
import app.tasker.shared.files.AppData
import app.tasker.shared.json.MiniJson
import app.tasker.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Adapter: `projects/<id>/mcp.json` in the app-data folder, in Claude Code's `--mcp-config` format
 * (`{"mcpServers": {"<name>": {...}}}`). It holds the servers' secrets, so only the user may read it.
 */
class JsonMcpConfigFiles(private val dir: File = AppData.dir) : McpConfigFiles {
    override fun pathOf(project: ProjectId): String = file(project).absolutePath

    override fun write(project: Project, tasker: TaskerServer?) {
        val file = file(project.id)
        file.parentFile.mkdirs()
        val servers = LinkedHashMap<String, Any?>()
        if (project.shareTasker && tasker != null && project.mcpServer(TASKER) == null) {
            servers[TASKER] = mapOf("type" to "http", "url" to tasker.url, "headers" to mapOf("Authorization" to "Bearer ${tasker.token}"))
        }
        project.mcpServers.forEach { servers[it.name] = entry(it) }
        val text = MiniJson.write(mapOf("mcpServers" to servers))
        if (file.isFile && file.readText() == text) return
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        temp.setReadable(false, false)
        temp.setReadable(true, true)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun delete(project: ProjectId) {
        file(project).delete()
    }

    private fun entry(server: McpServer): Map<String, Any?> = when (server) {
        is McpServer.Stdio -> mapOf("type" to "stdio", "command" to server.command, "args" to server.args, "env" to server.environment)
        is McpServer.Http -> mapOf("type" to "http", "url" to server.url, "headers" to server.headers)
    }

    private fun file(project: ProjectId) = File(dir, "projects/${project.value}/mcp.json")

    companion object {
        /** The name Tasker's own server gets; a server of the project with that name wins. */
        const val TASKER = "tasker"
    }
}
