package app.tasker.notifications.application

import app.tasker.notifications.domain.Alert

/** Port: the OS-level ways to get the user's attention. */
interface Notifier {
    fun show(alert: Alert)
    /** Dock / taskbar badge; 0 clears it. */
    fun setBadge(count: Int)
}
