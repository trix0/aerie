package app.tasker.app

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.tasker.shared.files.AppData
import app.tasker.ui.TaskerApp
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
                    override fun windowGainedFocus(e: WindowEvent) { services.windowActive = true }
                    override fun windowLostFocus(e: WindowEvent) { services.windowActive = false }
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
            TaskerApp(services)
        }
    }
}
