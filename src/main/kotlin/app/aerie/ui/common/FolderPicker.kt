package app.aerie.ui.common

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager
import javax.swing.filechooser.FileNameExtensionFilter

/**
 * Shows the system's folder picker and returns the chosen folder, or null if cancelled. Blocks until the user
 * answers (a modal dialog), so call it from a click handler. macOS gets the native Finder sheet; elsewhere a
 * Swing chooser in the system look.
 */
fun pickFolder(title: String): String? {
    if (isMac) {
        System.setProperty("apple.awt.fileDialogForDirectories", "true")
        try {
            val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
            dialog.isVisible = true
            val name = dialog.file ?: return null
            return File(dialog.directory, name).absolutePath
        } finally {
            System.setProperty("apple.awt.fileDialogForDirectories", "false")
        }
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
        isAcceptAllFileFilterUsed = false
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath else null
}

/** Shows the system's file picker for a picture (PNG, JPEG, GIF, BMP); returns its path, or null if cancelled. */
fun pickPicture(title: String): String? {
    val extensions = listOf("png", "jpg", "jpeg", "gif", "bmp")
    if (isMac) {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in extensions }
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory, name).absolutePath
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileFilter = FileNameExtensionFilter("Pictures (PNG, JPEG, GIF, BMP)", *extensions.toTypedArray())
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath else null
}

/** Shows the system's file picker for any file (e.g. a script); returns its path, or null if cancelled. */
fun pickFile(title: String): String? {
    if (isMac) {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory, name).absolutePath
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply { dialogTitle = title }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath else null
}

/** Shows the system's file picker for a file ending in `.[extension]`; returns its path, or null if cancelled. */
fun pickFileOfType(title: String, extension: String, description: String): String? {
    if (isMac) {
        val dialog = FileDialog(null as Frame?, title, FileDialog.LOAD)
        dialog.setFilenameFilter { _, name -> name.endsWith(".$extension", ignoreCase = true) }
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return File(dialog.directory, name).absolutePath
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileFilter = FileNameExtensionFilter(description, extension)
    }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath else null
}

/**
 * Shows the system's "Save as" picker, starting with [suggested] (a file name) in the home folder; returns the chosen
 * path (with `.[extension]` added if the user left it off), or null if cancelled.
 */
fun pickSaveFile(title: String, suggested: String, extension: String, description: String): String? {
    fun withExtension(path: String) = if (path.endsWith(".$extension", ignoreCase = true)) path else "$path.$extension"
    if (isMac) {
        val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE)
        dialog.file = suggested
        dialog.isVisible = true
        val name = dialog.file ?: return null
        return withExtension(File(dialog.directory, name).absolutePath)
    }
    runCatching { UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName()) }
    val chooser = JFileChooser().apply {
        dialogTitle = title
        fileFilter = FileNameExtensionFilter(description, extension)
        selectedFile = File(System.getProperty("user.home"), suggested)
    }
    return if (chooser.showSaveDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFile?.absolutePath?.let(::withExtension) else null
}
