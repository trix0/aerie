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
 * Adapter: `projects/<id>/mcp.json` (for the workspaces' agents) and `projects/<id>/master-mcp.json` (for the master
 * terminal) in the app-data folder, in Claude Code's `--mcp-config` format (`{"mcpServers": {"<name>": {...}}}`).
 * They hold the servers' secrets, so only the user may read them.
 */
class JsonMcpConfigFiles(private val dir: File = AppData.dir) : McpConfigFiles {
    override fun pathOf(project: ProjectId): String = file(project).absolutePath

    override fun masterPathOf(project: ProjectId): String = masterFile(project).absolutePath

    override fun write(project: Project, tasker: TaskerServer?) {
        // A server of the project named "tasker" wins for its agents; the master always gets Tasker's own.
        val shared = project.shareTasker && project.mcpServer(TASKER) == null
        write(file(project.id), servers(project, tasker.takeIf { shared }))
        write(masterFile(project.id), servers(project, tasker))
    }

    private fun servers(project: Project, tasker: TaskerServer?): Map<String, Any?> {
        val servers = LinkedHashMap<String, Any?>()
        project.mcpServers.forEach { servers[it.name] = entry(it) }
        if (tasker != null) {
            servers.keys.firstOrNull { it.equals(TASKER, ignoreCase = true) }?.let(servers::remove)
            return linkedMapOf<String, Any?>(TASKER to taskerEntry(tasker)) + servers
        }
        return servers
    }

    private fun write(file: File, servers: Map<String, Any?>) {
        file.parentFile.mkdirs()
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
        masterFile(project).delete()
    }

    private fun taskerEntry(tasker: TaskerServer): Map<String, Any?> =
        mapOf("type" to "http", "url" to tasker.url, "headers" to mapOf("Authorization" to "Bearer ${tasker.token}"))

    private fun entry(server: McpServer): Map<String, Any?> = when (server) {
        is McpServer.Stdio -> mapOf("type" to "stdio", "command" to server.command, "args" to server.args, "env" to server.environment)
        is McpServer.Http -> mapOf("type" to "http", "url" to server.url, "headers" to server.headers)
    }

    private fun file(project: ProjectId) = File(dir, "projects/${project.value}/mcp.json")

    private fun masterFile(project: ProjectId) = File(dir, "projects/${project.value}/master-mcp.json")

    companion object {
        /** The name Tasker's own server gets; for the workspaces' agents, a server of the project with that name wins. */
        const val TASKER = "tasker"
    }
}
