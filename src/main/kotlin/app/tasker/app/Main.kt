package app.tasker.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.tasker.shared.files.AppData
import app.tasker.ui.TaskerApp
import app.tasker.ui.windows.LocalAwtWindow
import app.tasker.ui.windows.LocalTaskerWindows
import app.tasker.ui.windows.PopOutWindow
import app.tasker.ui.windows.TaskerWindows
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.system.exitProcess

fun main() {
    System.setProperty("apple.awt.application.name", "Tasker")
    // A second Tasker would overwrite the first one's saves: ask the running one to come forward instead.
    val instance = SingleInstance.acquire(AppData.dir) ?: exitProcess(0)
    var wakeUps by mutableIntStateOf(0)
    instance.listenForWakeUps { wakeUps++ }
    val services = TaskerServices()
    val windows = TaskerWindows(services.terminalWindows, services.openTerminalWindow, services.closeTerminalWindow)
    // Focus moves between Tasker's windows as "lost" in one, then "gained" in the other: any of them having it counts.
    val onWindowFocus: (Boolean) -> Unit = { services.windowActive = it }
    application {
        val state = rememberWindowState(width = 1440.dp, height = 900.dp)
        Window(
            onCloseRequest = {
                services.shutdown()
                instance.release()
                exitApplication()
            },
            state = state,
            title = "Tasker",
        ) {
            DisposableEffect(window) {
                val listener = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent) = onWindowFocus(true)
                    override fun windowLostFocus(e: WindowEvent) = onWindowFocus(false)
                }
                window.addWindowFocusListener(listener)
                onDispose { window.removeWindowFocusListener(listener) }
            }
            LaunchedEffect(wakeUps) {
                if (wakeUps == 0) return@LaunchedEffect
                state.isMinimized = false
                window.toFront()
                window.requestFocus()
            }
            CompositionLocalProvider(LocalTaskerWindows provides windows, LocalAwtWindow provides window) {
                TaskerApp(services)
            }
        }
        val popped by windows.open.collectAsState()
        for (window in popped) {
            key(window.terminal) { PopOutWindow(services, windows, window, onWindowFocus) }
        }
    }
}
