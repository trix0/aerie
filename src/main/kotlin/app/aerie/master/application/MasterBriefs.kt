package app.aerie.master.application

import app.aerie.shared.kernel.ProjectId

/** Port: where a project's master terminal finds its brief (a file its agent reads at start). */
interface MasterBriefs {
    /** Saves [brief] for [project] and returns the file's path. */
    fun write(project: ProjectId, brief: String): String
}
