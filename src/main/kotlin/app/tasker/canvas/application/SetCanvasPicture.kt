package app.tasker.canvas.application

import app.tasker.shared.kernel.ProjectId

/**
 * Use case: a picture behind a project's canvas (a copy is kept), or none. The picture it replaces is deleted.
 * [project] null means the active one.
 */
class SetCanvasPicture(private val canvases: Canvases, private val pictures: BackgroundPictures) {
    sealed interface Result {
        data object Set : Result
        data object NotAPicture : Result
        data object ProjectNotFound : Result
    }

    /** [path] is the picture's file; null removes the picture. */
    operator fun invoke(path: String?, project: ProjectId? = null): Result {
        val store = canvases.of(project) ?: return Result.ProjectNotFound
        val name = path?.let { pictures.import(it) ?: return Result.NotAPicture }
        val old = store.canvas.value.background.picture
        store.change { it.setBackground(it.background.copy(picture = name)) }
        if (old != null && old != name) pictures.delete(old)
        return Result.Set
    }
}
