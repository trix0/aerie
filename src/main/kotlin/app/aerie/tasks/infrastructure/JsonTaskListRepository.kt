package app.aerie.tasks.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId
import app.aerie.tasks.application.TaskBriefs
import app.aerie.tasks.application.TaskListRepository
import app.aerie.tasks.domain.Assignee
import app.aerie.tasks.domain.PastNote
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import app.aerie.tasks.domain.TaskList
import app.aerie.tasks.domain.TaskOrigin
import app.aerie.tasks.domain.TaskRow
import app.aerie.tasks.domain.TaskState
import app.aerie.tasks.domain.TaskText
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Adapter: each task board's tasks as plain JSON in `projects/<project>/tasks/<board>.json`, its briefs as markdown in
 * `projects/<project>/tasks/<board>/<id>.md`. Writes are atomic (temp file + rename). A deleted board's files move to
 * `projects/<project>/tasks/deleted/`. Synced as the "Tasks" part.
 */
class JsonTaskListRepository(private val root: File = AppData.dir) : TaskListRepository, TaskBriefs {

    override fun load(project: ProjectId, board: BoardId): TaskList? {
        val file = fileOf(project, board)
        if (!file.isFile) return null
        return try {
            fromMap(MiniJson.parse(file.readText()) as Map<*, *>)
        } catch (e: Exception) {
            // Never start a board over its saved tasks (numbers would be issued again): the store keeps it read-only.
            System.err.println("Aerie: could not read ${file.path}: ${e.message}.")
            throw TaskException("The tasks of this board could not be read (${file.path}: ${e.message}); nothing is changed until that file is fixed.")
        }
    }

    override fun save(project: ProjectId, board: BoardId, list: TaskList) =
        writeAtomically(fileOf(project, board), MiniJson.write(toMap(list)))

    override fun archive(board: BoardId) {
        val projects = File(root, "projects").listFiles().orEmpty()
        for (dir in projects) {
            val tasks = File(dir, "tasks")
            val file = File(tasks, "${board.value}.json")
            val briefs = File(tasks, board.value)
            if (!file.exists() && !briefs.exists()) continue
            val deleted = File(tasks, "deleted").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            if (file.exists()) Files.move(file.toPath(), File(deleted, "${board.value}-$stamp.json").toPath(), StandardCopyOption.REPLACE_EXISTING)
            if (briefs.exists()) Files.move(briefs.toPath(), File(deleted, "${board.value}-$stamp").toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    override fun read(project: ProjectId, board: BoardId, taskId: String): String? =
        briefFile(project, board, taskId).takeIf { it.isFile }?.readText()

    override fun write(project: ProjectId, board: BoardId, taskId: String, text: String) =
        writeAtomically(briefFile(project, board, taskId), text)

    override fun pathOf(project: ProjectId, board: BoardId, taskId: String): String = briefFile(project, board, taskId).path

    private fun fileOf(project: ProjectId, board: BoardId) = File(root, "projects/${project.value}/tasks/${board.value}.json")

    private fun briefFile(project: ProjectId, board: BoardId, taskId: String): File {
        require(Regex("^[A-Za-z0-9]+-\\d+$").matches(taskId)) { "Not a task id: $taskId" }
        return File(root, "projects/${project.value}/tasks/${board.value}/$taskId.md")
    }

    private fun writeAtomically(file: File, text: String) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(text)
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    companion object {
        const val SCHEMA_VERSION = 1

        fun toMap(list: TaskList): Map<String, Any?> = mapOf(
            "schemaVersion" to SCHEMA_VERSION,
            "next" to list.next,
            "reserved" to list.reserved.sorted(),
            "blocks" to list.blocks.map { b ->
                when (b) {
                    is TaskText -> mapOf("id" to b.id, "text" to b.text)
                    is TaskRow -> mapOf("task" to taskMap(b.task))
                }
            },
            "deleted" to list.deleted.map(::taskMap),
        )

        fun fromMap(m: Map<*, *>): TaskList {
            val version = (m["schemaVersion"] as Number).toInt()
            require(version <= SCHEMA_VERSION) { "Tasks file is from a newer Aerie (schema $version)" }
            return TaskList(
                next = (m["next"] as Number).toInt(),
                reserved = (m["reserved"] as? List<*>).orEmpty().map { (it as Number).toInt() }.toSet(),
                blocks = (m["blocks"] as List<*>).map { it as Map<*, *> }.map { b ->
                    val task = b["task"] as? Map<*, *>
                    if (task != null) TaskRow(taskOf(task)) else TaskText(b["id"] as String, b["text"] as? String ?: "")
                },
                deleted = (m["deleted"] as? List<*>).orEmpty().map { taskOf(it as Map<*, *>) },
            )
        }

        private fun taskMap(t: Task): Map<String, Any?> = mapOf(
            "number" to t.number,
            "title" to t.title,
            "state" to t.state.name.lowercase(),
            "note" to t.note,
            "noteHistory" to t.noteHistory.map { mapOf("state" to it.state.name.lowercase(), "note" to it.note, "at" to it.at) },
            "closedAt" to t.closedAt,
            "added" to t.added,
            "firstSeen" to t.firstSeen,
            "lastSeen" to t.lastSeen,
            "origin" to t.origin.source?.let { mapOf("source" to it, "ref" to t.origin.ref) },
            "aliases" to t.aliases,
            "verdict" to t.verdict,
            "links" to t.links,
            "assignee" to t.assignee.name.lowercase(),
            "investigated" to t.investigated,
            "workspace" to t.workspace?.value,
            "slug" to t.slug,
            "workedUnder" to t.workedUnder,
            "briefHash" to t.briefHash,
            "deletedAt" to t.deletedAt,
        )

        private fun taskOf(m: Map<*, *>): Task {
            val added = m.long("added") ?: 0L
            return Task(
                number = (m["number"] as Number).toInt(),
                title = m["title"] as? String ?: "",
                state = stateOf(m["state"]),
                note = m["note"] as? String ?: "",
                noteHistory = (m["noteHistory"] as? List<*>).orEmpty().map { it as Map<*, *> }.map {
                    PastNote(stateOf(it["state"]), it["note"] as? String ?: "", it.long("at"))
                },
                closedAt = m.long("closedAt"),
                added = added,
                firstSeen = m.long("firstSeen") ?: added,
                lastSeen = m.long("lastSeen") ?: added,
                origin = (m["origin"] as? Map<*, *>)?.let { TaskOrigin(it["source"] as? String, it["ref"] as? String) } ?: TaskOrigin.MANUAL,
                aliases = m.strings("aliases"),
                verdict = m["verdict"] as? String ?: "",
                links = m.strings("links"),
                assignee = Assignee.entries.firstOrNull { it.name.equals(m["assignee"] as? String, ignoreCase = true) } ?: Assignee.Mine,
                investigated = m["investigated"] as? Boolean ?: false,
                workspace = (m["workspace"] as? String)?.let(::TerminalId),
                slug = m["slug"] as? String,
                workedUnder = m.strings("workedUnder"),
                briefHash = m["briefHash"] as? String,
                deletedAt = m.long("deletedAt"),
            )
        }

        private fun stateOf(v: Any?): TaskState = TaskState.entries.firstOrNull { it.name.equals(v as? String, ignoreCase = true) } ?: TaskState.Open
        private fun Map<*, *>.long(key: String): Long? = (this[key] as? Number)?.toLong()
        private fun Map<*, *>.strings(key: String): List<String> = (this[key] as? List<*>).orEmpty().map { it.toString() }
    }
}
