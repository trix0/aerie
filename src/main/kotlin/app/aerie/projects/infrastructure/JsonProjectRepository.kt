package app.aerie.projects.infrastructure

import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.infrastructure.JsonCanvasRepository
import app.aerie.projects.application.ProjectRepository
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.TerminalAction
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.Project
import app.aerie.projects.domain.ProjectList
import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Adapter: `projects/index.json` (the list and the active project) and `projects/<id>/canvas.json` per project,
 * under the app-data folder.
 */
class JsonProjectRepository(private val dir: File = AppData.dir) : ProjectRepository {
    private val index = File(dir, "projects/index.json")

    override fun load(): ProjectList? {
        if (!index.isFile) return null
        return try {
            fromMap(MiniJson.parse(index.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Aerie: could not read ${index.path}: ${e.message}. Starting with a fresh project list.")
            index.copyTo(File(index.path + ".broken"), overwrite = true)
            null
        }
    }

    override fun save(projects: ProjectList) {
        index.parentFile.mkdirs()
        val temp = File(index.parentFile, index.name + ".tmp")
        temp.writeText(MiniJson.write(toMap(projects)))
        Files.move(temp.toPath(), index.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    override fun canvasOf(id: ProjectId): CanvasRepository = JsonCanvasRepository(canvasFile(id))

    private fun canvasFile(id: ProjectId) = File(dir, "projects/${id.value}/canvas.json")

    private fun toMap(list: ProjectList): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "activeProject" to list.activeId.value,
        "projects" to list.projects.map { p ->
            mapOf(
                "id" to p.id.value,
                "name" to p.name,
                "repo" to p.repoPath,
                "remote" to p.remoteUrl,
                "baseBranch" to p.baseBranch,
                "defaultPreset" to p.defaultPresetId?.value,
                "mcpServers" to p.mcpServers.map(::serverMap),
                "shareAerie" to p.shareAerie,
                "masterPreset" to p.masterPresetId?.value,
                "copyIntoWorktrees" to p.copyIntoWorktrees,
                "forceDeleteCommand" to p.forceDeleteCommand.takeIf { it.isNotBlank() },
                "externalWorkspaces" to p.externalWorkspaces?.let {
                    mapOf(
                        "folder" to it.folder, "marker" to it.marker, "startIn" to it.startIn,
                        "create" to it.create, "launch" to it.launch, "remove" to it.remove,
                    )
                },
                "linkRules" to p.linkRules.map { mapOf("detect" to it.detect, "url" to it.url) },
                "terminalActions" to p.terminalActions.map {
                    mapOf("name" to it.name, "icon" to it.icon, "kind" to it.kind.name, "text" to it.text, "enter" to it.enter, "script" to it.script, "shellInClaude" to it.shellInClaude)
                },
            )
        },
    )

    private fun fromMap(m: Map<*, *>): ProjectList {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Project list is from a newer Aerie (schema $version)" }
        val projects = (m["projects"] as List<*>).map { it as Map<*, *> }.map { p ->
            Project(
                id = ProjectId(p["id"] as String),
                name = p["name"] as String,
                repoPath = p["repo"] as? String,
                remoteUrl = p["remote"] as? String,
                baseBranch = p["baseBranch"] as? String,
                defaultPresetId = (p["defaultPreset"] as? String)?.let(::PresetId),
                mcpServers = (p["mcpServers"] as? List<*>).orEmpty().map { serverOf(it as Map<*, *>) },
                shareAerie = p["shareAerie"] as? Boolean ?: false,
                masterPresetId = (p["masterPreset"] as? String)?.let(::PresetId),
                copyIntoWorktrees = (p["copyIntoWorktrees"] as? List<*>)?.map { it as String } ?: emptyList(),
                forceDeleteCommand = p["forceDeleteCommand"] as? String ?: "",
                externalWorkspaces = (p["externalWorkspaces"] as? Map<*, *>)?.let {
                    ExternalWorkspaces(
                        it["folder"] as String, it["marker"] as? String ?: "", it["startIn"] as? String ?: "",
                        it["create"] as? String ?: "", it["launch"] as? String ?: "", it["remove"] as? String ?: "",
                    )
                },
                linkRules = (p["linkRules"] as? List<*>).orEmpty().mapNotNull { r ->
                    (r as? Map<*, *>)?.let { LinkRule(it["detect"] as? String ?: "", it["url"] as? String ?: "") }
                },
                terminalActions = (p["terminalActions"] as? List<*>).orEmpty().mapNotNull { a ->
                    (a as? Map<*, *>)?.let {
                        TerminalAction(
                            it["name"] as? String ?: "", it["icon"] as? String ?: "",
                            TerminalAction.Kind.entries.firstOrNull { k -> k.name == it["kind"] } ?: TerminalAction.Kind.Type,
                            it["text"] as? String ?: "", it["enter"] as? Boolean ?: true, it["script"] as? String ?: "", it["shellInClaude"] as? Boolean ?: true,
                        )
                    }
                },
            )
        }
        val active = ProjectId(m["activeProject"] as String).takeIf { id -> projects.any { it.id == id } } ?: projects.first().id
        return ProjectList(projects, active)
    }

    private fun serverMap(s: McpServer): Map<String, Any?> = when (s) {
        is McpServer.Stdio -> mapOf("name" to s.name, "command" to s.command, "args" to s.args, "env" to s.environment)
        is McpServer.Http -> mapOf("name" to s.name, "url" to s.url, "headers" to s.headers)
    }

    private fun serverOf(m: Map<*, *>): McpServer {
        val name = m["name"] as String
        val url = m["url"] as? String
        return if (url != null) {
            McpServer.Http(name, url, strings(m["headers"]))
        } else {
            McpServer.Stdio(name, m["command"] as String, (m["args"] as? List<*>).orEmpty().map { it.toString() }, strings(m["env"]))
        }
    }

    private fun strings(value: Any?): Map<String, String> =
        (value as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v.toString() } ?: emptyMap()

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
