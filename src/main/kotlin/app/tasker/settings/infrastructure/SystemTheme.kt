package app.tasker.settings.infrastructure

import org.jetbrains.skiko.SystemTheme
import org.jetbrains.skiko.currentSystemTheme

/** Whether the operating system currently uses a dark theme (unknown counts as dark, Tasker's own default). */
fun systemIsDark(): Boolean = try {
    currentSystemTheme != SystemTheme.LIGHT
} catch (_: Throwable) {
    true
}
