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
import androidx.compose.ui.unit.DpSize
import app.tasker.shared.files.AppData
import app.tasker.ui.TaskerApp
import app.tasker.ui.common.appIcon
import app.tasker.ui.settings.FollowAppearance
import app.tasker.ui.settings.WithAppearance
import app.tasker.ui.windows.LocalAwtWindow
import app.tasker.ui.windows.LocalTaskerWindows
import app.tasker.ui.windows.PopOutWindow
import app.tasker.ui.windows.TaskerWindows
import app.tasker.ui.windows.TrackBounds
import app.tasker.ui.windows.rememberPlacedWindowState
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
        // Quits with every window open, so all of them come back at the next launch.
        val quit: () -> Unit = {
            services.shutdown()
            instance.release()
            exitApplication()
        }
        val canvasWindows by services.canvasWindows.open.collectAsState()
        val projects by services.projects.projects.collectAsState()
        for (canvasWindow in canvasWindows) {
            key(canvasWindow.id) {
                val state = rememberPlacedWindowState(services.canvasWindows.boundsOf(canvasWindow.id), DpSize(1440.dp, 900.dp))
                val several = canvasWindows.size > 1
                Window(
                    onCloseRequest = {
                        // Closing the last canvas window quits Tasker.
                        if (!services.closeCanvasWindow(canvasWindow.id)) quit()
                    },
                    state = state,
                    icon = appIcon,
                    title = if (several) "${projects.find(canvasWindow.project)?.name ?: ""} — Tasker" else "Tasker",
                ) {
                    TrackBounds(state) { services.canvasWindows.setBounds(canvasWindow.id, it) }
                    DisposableEffect(window) {
                        val listener = object : WindowAdapter() {
                            override fun windowGainedFocus(e: WindowEvent) {
                                onWindowFocus(true)
                                services.canvasWindows.focus(canvasWindow.id)
                            }
                            override fun windowLostFocus(e: WindowEvent) = onWindowFocus(false)
                        }
                        window.addWindowFocusListener(listener)
                        onDispose { window.removeWindowFocusListener(listener) }
                    }
                    LaunchedEffect(wakeUps) {
                        if (wakeUps == 0 || services.canvasWindows.focused != canvasWindow.id) return@LaunchedEffect
                        state.isMinimized = false
                        window.toFront()
                        window.requestFocus()
                    }
                    FollowAppearance(services)
                    CompositionLocalProvider(LocalTaskerWindows provides windows, LocalAwtWindow provides window) {
                        WithAppearance(services) { TaskerApp(services, canvasWindow.id, onQuit = quit) }
                    }
                }
            }
        }
        val popped by windows.open.collectAsState()
        for (window in popped) {
            key(window.terminal) { PopOutWindow(services, windows, window, onWindowFocus) }
        }
    }
}
