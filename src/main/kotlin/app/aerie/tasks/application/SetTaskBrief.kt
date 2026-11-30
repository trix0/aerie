package app.aerie.tasks.application

import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.ProjectId
import app.aerie.tasks.domain.Task
import app.aerie.tasks.domain.TaskException
import java.security.MessageDigest

/** A task's brief as it is now. [editedByHand]: it differs from what a tool last wrote (or no tool ever wrote it). */
data class BriefState(val text: String?, val editedByHand: Boolean, val path: String) {
    val exists: Boolean get() = text != null
}

/**
 * Use case: write a task's brief (the markdown handoff an agent starts from). Briefs are edited by hand after they are
 * written, so a tool never writes over one blindly: replacing a brief needs [replace], and replacing one edited by
 * hand since a tool last wrote it needs [replaceEdited] as well. The user's own edits ([byHand], from Aerie's editor)
 * are always saved and stay "edited by hand".
 */
class SetTaskBrief(private val boards: TaskBoards, private val briefs: TaskBriefs) {

    fun state(ref: TaskBoardRef, task: Task): BriefState {
        val id = ref.idOf(task)
        val text = briefs.read(ref.project.id, ref.board.id, id)
        val edited = text != null && hashOf(text) != task.briefHash
        return BriefState(text, edited, briefs.pathOf(ref.project.id, ref.board.id, id))
    }

    fun state(board: BoardId, number: Int, project: ProjectId? = null): BriefState {
        val ref = boards.ref(board, project)
        return state(ref, boards.task(ref, number))
    }

    operator fun invoke(
        board: BoardId,
        number: Int,
        text: String,
        replace: Boolean = false,
        replaceEdited: Boolean = false,
        byHand: Boolean = false,
        project: ProjectId? = null,
    ): BriefState {
        val ref = boards.ref(board, project)
        val task = boards.task(ref, number)
        val id = ref.idOf(task)
        val now = state(ref, task)
        if (!byHand && now.exists) {
            if (now.editedByHand && !replaceEdited) {
                throw TaskException("The brief of $id was edited by hand since it was written; it is not replaced (pass replace_edited to replace it anyway).")
            }
            if (!replace && !replaceEdited) throw TaskException("$id has a brief already; it is not replaced (pass replace to replace it).")
        }
        briefs.write(ref.project.id, ref.board.id, id, text)
        if (!byHand) boards.update(ref) { it.setBriefHash(number, hashOf(text)) }
        return state(ref, boards.task(ref, number))
    }

    companion object {
        fun hashOf(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8)).take(12).joinToString("") { "%02x".format(it) }
    }
}
