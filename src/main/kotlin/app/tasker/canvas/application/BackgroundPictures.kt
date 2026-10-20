package app.tasker.canvas.application

import java.io.File

/** Port: pictures used as canvas backgrounds, kept by Tasker so moving or deleting the original does not matter. */
interface BackgroundPictures {
    /** Keeps a copy of the picture at [path] and returns its name; null when it is not a picture Tasker can show. */
    fun import(path: String): String?

    /** The kept file of picture [name], or null when it is gone. */
    fun file(name: String): File?

    fun delete(name: String)
}
