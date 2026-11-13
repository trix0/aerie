package app.aerie.projects.infrastructure

import app.aerie.projects.application.ActionFiles
import app.aerie.shared.files.AppData
import java.io.File
import java.util.UUID
import javax.imageio.ImageIO

/**
 * Adapter: terminal buttons' pictures and scripts, copied into `actions/` in the app-data folder under names Aerie makes
 * up (`icon_1a2b3c4d.png`, `script_1a2b3c4d_build.ps1`: the script keeps its own name, which says how to run it).
 */
class FileActionFiles(dir: File = File(AppData.dir, "actions")) : ActionFiles {
    private val folder = dir

    override fun importIcon(path: String): String? {
        val source = File(path.trim())
        if (!source.isFile || source.length() > MAX_ICON_BYTES) return null
        val extension = source.extension.lowercase()
        if (extension !in ICON_EXTENSIONS) return null
        // Read it once: a file with a picture's name that is not a picture is refused.
        val readable = try { ImageIO.read(source) != null } catch (_: Exception) { false }
        if (!readable) return null
        return keep(source, "icon_${id()}.$extension")
    }

    override fun importScript(path: String): String? {
        val source = File(path.trim())
        if (!source.isFile || source.length() > MAX_SCRIPT_BYTES) return null
        val own = source.name.replace(UNSAFE, "_").take(MAX_NAME).ifEmpty { "script" }
        return keep(source, "script_${id()}_$own")?.also { File(folder, it).setExecutable(true) }
    }

    override fun file(name: String): File? {
        if (!isOurs(name)) return null
        val file = File(folder, name).takeIf { it.isFile } ?: return null
        // A restored snapshot does not keep the executable bit (macOS: scripts run by themselves need it).
        if (name.startsWith("script_") && !file.canExecute()) file.setExecutable(true)
        return file
    }

    override fun keepOnly(used: Set<String>) {
        folder.listFiles()?.filter { it.isFile && isOurs(it.name) && it.name !in used }?.forEach { it.delete() }
    }

    private fun keep(source: File, name: String): String? = try {
        folder.mkdirs()
        source.copyTo(File(folder, name), overwrite = true)
        name
    } catch (_: Exception) {
        null
    }

    private fun id() = UUID.randomUUID().toString().replace("-", "").take(8)

    /** Only names Aerie made: a hand-edited project file cannot point it at other files. */
    private fun isOurs(name: String) = ICON_NAME.matches(name) || SCRIPT_NAME.matches(name)

    private companion object {
        val ICON_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "bmp")
        val ICON_NAME = Regex("icon_[0-9a-f]{8}\\.(png|jpg|jpeg|gif|bmp)")
        val SCRIPT_NAME = Regex("script_[0-9a-f]{8}_[A-Za-z0-9._-]+")
        val UNSAFE = Regex("[^A-Za-z0-9._-]")
        const val MAX_NAME = 80
        const val MAX_ICON_BYTES = 2L * 1024 * 1024
        const val MAX_SCRIPT_BYTES = 2L * 1024 * 1024
    }
}
