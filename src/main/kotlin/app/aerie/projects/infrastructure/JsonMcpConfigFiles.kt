package app.aerie.projects.infrastructure

import app.aerie.projects.application.McpConfigFiles
import app.aerie.projects.application.AerieServer
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.ProjectId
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

    override fun write(project: Project, aerie: AerieServer?) {
        // A server of the project named "aerie" wins for its agents; the master always gets Aerie's own.
        val shared = project.shareAerie && project.mcpServer(AERIE) == null
        write(file(project.id), servers(project, aerie.takeIf { shared }, sayCaller = true))
        write(masterFile(project.id), servers(project, aerie))
    }

    /** [sayCaller]: workspaces' agents tell Aerie which terminal they run in (for report_progress). */
    private fun servers(project: Project, aerie: AerieServer?, sayCaller: Boolean = false): Map<String, Any?> {
        val servers = LinkedHashMap<String, Any?>()
        project.mcpServers.forEach { servers[it.name] = entry(it) }
        if (aerie != null) {
            servers.keys.firstOrNull { it.equals(AERIE, ignoreCase = true) }?.let(servers::remove)
            return linkedMapOf<String, Any?>(AERIE to aerieEntry(aerie, sayCaller)) + servers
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

    private fun aerieEntry(aerie: AerieServer, sayCaller: Boolean): Map<String, Any?> {
        val headers = linkedMapOf("Authorization" to "Bearer ${aerie.token}")
        if (sayCaller) headers[AerieServer.CALLER_HEADER] = AerieServer.CALLER_VALUE
        return mapOf("type" to "http", "url" to aerie.url, "headers" to headers)
    }

    private fun entry(server: McpServer): Map<String, Any?> = when (server) {
        is McpServer.Stdio -> mapOf("type" to "stdio", "command" to server.command, "args" to server.args, "env" to server.environment)
        is McpServer.Http -> mapOf("type" to "http", "url" to server.url, "headers" to server.headers)
    }

    private fun file(project: ProjectId) = File(dir, "projects/${project.value}/mcp.json")

    private fun masterFile(project: ProjectId) = File(dir, "projects/${project.value}/master-mcp.json")

    companion object {
        /** The name Aerie's own server gets; for the workspaces' agents, a server of the project with that name wins. */
        const val AERIE = "aerie"
    }
}
