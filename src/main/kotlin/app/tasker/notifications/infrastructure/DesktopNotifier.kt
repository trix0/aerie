package app.tasker.notifications.infrastructure

import app.tasker.notifications.application.Notifier
import app.tasker.notifications.domain.Alert
import app.tasker.notifications.domain.AlertKind
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * Adapter: macOS Notification Center via `osascript`, Windows toasts via the system tray, plus the
 * dock/taskbar badge. A production build would use native APIs so clicks can route to the workspace.
 */
class DesktopNotifier : Notifier {
    private val os = System.getProperty("os.name").lowercase()
    private val isMac = os.contains("mac")
    private val trayIcon: TrayIcon? by lazy { createTrayIcon() }

    override fun show(alert: Alert) {
        try {
            when {
                isMac -> showOnMac(alert)
                trayIcon != null -> trayIcon!!.displayMessage(
                    alert.title,
                    alert.message,
                    if (alert.kind == AlertKind.Failed) TrayIcon.MessageType.ERROR else TrayIcon.MessageType.INFO,
                )
                else -> Toolkit.getDefaultToolkit().beep()
            }
            requestAttention()
        } catch (e: Exception) {
            System.err.println("Tasker: notification failed: ${e.message}")
        }
    }

    override fun setBadge(count: Int) {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = Taskbar.getTaskbar()
        if (taskbar.isSupported(Taskbar.Feature.ICON_BADGE_TEXT)) {
            taskbar.setIconBadge(if (count > 0) count.toString() else null)
        }
    }

    private fun showOnMac(alert: Alert) {
        val sound = if (alert.kind == AlertKind.NeedsInput) " sound name \"Glass\"" else ""
        val script = "display notification \"${esc(alert.message)}\" with title \"Tasker\" " +
            "subtitle \"${esc(alert.title)}\"$sound"
        ProcessBuilder("osascript", "-e", script).redirectErrorStream(true).start()
    }

    private fun requestAttention() {
        if (!Taskbar.isTaskbarSupported()) return
        val taskbar = Taskbar.getTaskbar()
        if (taskbar.isSupported(Taskbar.Feature.USER_ATTENTION)) taskbar.requestUserAttention(true, false)
    }

    private fun createTrayIcon(): TrayIcon? {
        if (!SystemTray.isSupported()) return null
        val image = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.color = java.awt.Color(0x3B, 0x82, 0xF6)
            g.fillRoundRect(1, 1, 14, 14, 4, 4)
            g.dispose()
        }
        return TrayIcon(image, "Tasker").also {
            it.isImageAutoSize = true
            SystemTray.getSystemTray().add(it)
        }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
