package app.tasker.app

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import app.tasker.ui.TaskerApp
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

fun main() {
    System.setProperty("apple.awt.application.name", "Tasker")
    val services = TaskerServices()
    application {
        val state = rememberWindowState(width = 1440.dp, height = 900.dp)
        Window(
            onCloseRequest = {
                services.shutdown()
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
            TaskerApp(services)
        }
    }
}
