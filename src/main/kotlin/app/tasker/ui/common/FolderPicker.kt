package app.tasker.ui.common

import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import javax.swing.JFileChooser
import javax.swing.UIManager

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
