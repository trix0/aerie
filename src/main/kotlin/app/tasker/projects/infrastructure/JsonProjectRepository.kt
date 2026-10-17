package app.tasker.projects.infrastructure

import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.domain.Project
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.files.AppData
import app.tasker.shared.json.MiniJson
import app.tasker.shared.kernel.PresetId
import app.tasker.shared.kernel.ProjectId
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Adapter: `projects/index.json` (the list and the active project) and `projects/<id>/canvas.json` per project,
 * under the app-data folder. A save from before projects (`boards/default.json`) becomes the project "Default";
 * the old file is kept as `boards/default.v1.bak`.
 */
class JsonProjectRepository(private val dir: File = AppData.dir) : ProjectRepository {
    private val index = File(dir, "projects/index.json")
    private val oldCanvas = File(dir, "boards/default.json")

    override fun load(): ProjectList? {
        if (!index.isFile) return migrate()
        return try {
            fromMap(MiniJson.parse(index.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Tasker: could not read ${index.path}: ${e.message}. Starting with a fresh project list.")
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

    /** Moves the single canvas of an old install into a "Default" project. Null if there is nothing to move. */
    private fun migrate(): ProjectList? {
        if (!oldCanvas.isFile) return null
        val projects = ProjectList.initial()
        val target = canvasFile(projects.activeId)
        target.parentFile.mkdirs()
        oldCanvas.copyTo(target, overwrite = true)
        save(projects)
        Files.move(oldCanvas.toPath(), File(oldCanvas.parentFile, "default.v1.bak").toPath(), StandardCopyOption.REPLACE_EXISTING)
        return projects
    }

    private fun toMap(list: ProjectList): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "activeProject" to list.activeId.value,
        "projects" to list.projects.map { p ->
            mapOf(
                "id" to p.id.value,
                "name" to p.name,
                "repo" to p.repoPath,
                "baseBranch" to p.baseBranch,
                "defaultCommand" to p.defaultCommand,
                "defaultPreset" to p.defaultPresetId?.value,
            )
        },
    )

    private fun fromMap(m: Map<*, *>): ProjectList {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Project list is from a newer Tasker (schema $version)" }
        val projects = (m["projects"] as List<*>).map { it as Map<*, *> }.map { p ->
            Project(
                id = ProjectId(p["id"] as String),
                name = p["name"] as String,
                repoPath = p["repo"] as? String,
                baseBranch = p["baseBranch"] as? String,
                defaultCommand = p["defaultCommand"] as? String ?: "",
                defaultPresetId = (p["defaultPreset"] as? String)?.let(::PresetId),
            )
        }
        val active = ProjectId(m["activeProject"] as String).takeIf { id -> projects.any { it.id == id } } ?: projects.first().id
        return ProjectList(projects, active)
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
