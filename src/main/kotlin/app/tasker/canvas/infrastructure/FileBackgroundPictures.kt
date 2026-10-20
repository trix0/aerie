package app.tasker.canvas.infrastructure

import app.tasker.canvas.application.BackgroundPictures
import app.tasker.shared.files.AppData
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

/** Adapter: background pictures copied into `backgrounds/` in the app-data folder, under names Tasker makes up. */
class FileBackgroundPictures(dir: File = File(AppData.dir, "backgrounds")) : BackgroundPictures {
    private val folder = dir

    override fun import(path: String): String? {
        val source = File(path.trim())
        if (!source.isFile) return null
        val extension = source.extension.lowercase()
        if (extension !in EXTENSIONS) return null
        // Read it once: a file with a picture's name that is not a picture is refused.
        val readable = try { ImageIO.read(source) != null } catch (_: Exception) { false }
        if (!readable) return null
        folder.mkdirs()
        val name = "bg_" + UUID.randomUUID().toString().take(8) + "." + extension
        source.copyTo(File(folder, name))
        return name
    }

    override fun file(name: String): File? = File(folder, name).takeIf { isOurs(name) && it.isFile }

    override fun delete(name: String) {
        if (isOurs(name)) File(folder, name).delete()
    }

    /** Only names Tasker made: a hand-edited canvas file cannot point it at other files. */
    private fun isOurs(name: String) = NAME.matches(name)

    private companion object {
        val EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "bmp")
        val NAME = Regex("bg_[0-9a-f]{8}\\.(png|jpg|jpeg|gif|bmp)")
    }
}
