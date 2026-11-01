package app.aerie.notifications.infrastructure

import app.aerie.notifications.application.Notifier
import app.aerie.notifications.domain.Alert
import app.aerie.notifications.domain.AlertKind
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.image.BufferedImage

/**
 * Adapter: macOS Notification Center (as Aerie in the installed app, see [MacNotificationCenter]; via `osascript`
 * otherwise), Windows toasts via the system tray, plus the dock/taskbar badge.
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
            System.err.println("Aerie: notification failed: ${e.message}")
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
        // As Aerie, so a click opens Aerie; osascript's notifications belong to Script Editor (only used when running unbundled).
        if (MacNotificationCenter.post("Aerie", alert.title, alert.message, if (alert.kind == AlertKind.NeedsInput) "Glass" else null)) return
        val sound = if (alert.kind == AlertKind.NeedsInput) " sound name \"Glass\"" else ""
        val script = "display notification \"${esc(alert.message)}\" with title \"Aerie\" " +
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
        return TrayIcon(image, "Aerie").also {
            it.isImageAutoSize = true
            SystemTray.getSystemTray().add(it)
        }
    }

    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
}
