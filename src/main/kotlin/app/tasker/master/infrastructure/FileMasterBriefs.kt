package app.tasker.master.infrastructure

import app.tasker.master.application.MasterBriefs
import app.tasker.shared.files.AppData
import app.tasker.shared.kernel.ProjectId
import java.io.File

/** Adapter: `projects/<id>/master-brief.md` in the app-data folder, next to the project's MCP config files. */
class FileMasterBriefs(private val dir: File = AppData.dir) : MasterBriefs {
    override fun write(project: ProjectId, brief: String): String {
        val file = File(dir, "projects/${project.value}/master-brief.md")
        file.parentFile.mkdirs()
        if (!file.isFile || file.readText() != brief) file.writeText(brief)
        return file.absolutePath
    }
}
