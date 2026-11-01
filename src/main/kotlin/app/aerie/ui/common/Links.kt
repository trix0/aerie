package app.aerie.ui.common

import java.awt.Desktop
import java.net.URI

/** Opens [url] in the default browser (off the UI thread: some systems take a moment). */
fun openLink(url: String) {
    Thread {
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) Desktop.getDesktop().browse(URI(url))
        } catch (_: Exception) {
            // Not a valid address, or no browser: nothing to open.
        }
    }.apply { isDaemon = true }.start()
}
