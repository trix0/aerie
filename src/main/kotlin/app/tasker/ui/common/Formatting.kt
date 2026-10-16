package app.tasker.ui.common

/** "12s", "4m", "2h 5m" */
fun formatElapsed(millis: Long): String {
    val s = (millis / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m"
        else -> "${s / 3600}h ${(s % 3600) / 60}m"
    }
}

val isMac: Boolean = System.getProperty("os.name").lowercase().contains("mac")
val primaryModifierLabel: String = if (isMac) "⌘" else "Ctrl+"
