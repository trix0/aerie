package app.aerie.app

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
import app.aerie.shared.files.AppData
import app.aerie.ui.AerieApp
import app.aerie.ui.common.appIcon
import app.aerie.ui.settings.FollowAppearance
import app.aerie.ui.settings.LocalSyncPush
import app.aerie.ui.settings.SyncPusher
import app.aerie.ui.settings.WithAppearance
import app.aerie.ui.windows.LocalAwtWindow
import app.aerie.ui.windows.LocalAerieWindows
import app.aerie.ui.windows.PopOutWindow
import app.aerie.ui.windows.AerieWindows
import app.aerie.ui.windows.TrackBounds
import app.aerie.ui.windows.WithTitleBar
import app.aerie.ui.windows.rememberPlacedWindowState
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import kotlin.system.exitProcess

fun main() {
    System.setProperty("apple.awt.application.name", "Aerie")
    // A second Aerie would overwrite the first one's saves: ask the running one to come forward instead.
    val instance = SingleInstance.acquire(AppData.dir) ?: exitProcess(0)
    // State restored from a sync repository waits for this moment: before anything is loaded.
    val restored = runCatching { AerieServices.applyPendingRestore() }.onFailure { System.err.println("Aerie: could not apply the restore: ${it.message}") }.getOrDefault(false)
    // Also at every start, so one that could not be placed last time is tried again.
    runCatching { AerieServices.placeRestoredConversations() }.onFailure { System.err.println("Aerie: could not place the restored Claude conversations: ${it.message}") }
    var wakeUps by mutableIntStateOf(0)
    instance.listenForWakeUps { wakeUps++ }
    val services = AerieServices(justRestored = restored)
    val windows = AerieWindows(services.terminalWindows, services.openTerminalWindow, services.closeTerminalWindow)
    val syncPusher = SyncPusher(services)
    // Focus moves between Aerie's windows as "lost" in one, then "gained" in the other: any of them having it counts.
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
                val title = if (several) "${projects.find(canvasWindow.project)?.name ?: ""} — Aerie" else "Aerie"
                Window(
                    onCloseRequest = {
                        // Closing the last canvas window quits Aerie.
                        if (!services.closeCanvasWindow(canvasWindow.id)) quit()
                    },
                    state = state,
                    icon = appIcon,
                    title = title,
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
                    CompositionLocalProvider(
                        LocalAerieWindows provides windows, LocalAwtWindow provides window, LocalSyncPush provides syncPusher::push,
                    ) {
                        WithTitleBar(window, projects.find(canvasWindow.project)?.name?.let { "$it — Aerie" } ?: "Aerie") { WithAppearance(services) { AerieApp(services, canvasWindow.id, syncPusher, onQuit = quit) } }
                    }
                }
            }
        }
        val popped by windows.open.collectAsState()
        for (window in popped) {
            key(window.terminal) {
                CompositionLocalProvider(LocalSyncPush provides syncPusher::push) { PopOutWindow(services, windows, window, onWindowFocus) }
            }
        }
    }
}
