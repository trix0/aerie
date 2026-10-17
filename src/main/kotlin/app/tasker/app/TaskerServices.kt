package app.tasker.app

import app.tasker.automation.api.McpHttpServer
import app.tasker.automation.api.McpTools
import app.tasker.automation.application.TaskerAutomation
import app.tasker.automation.infrastructure.ApiSettings
import app.tasker.canvas.application.AddWorkspace
import app.tasker.canvas.application.ArrangeBoard
import app.tasker.canvas.application.CanvasStore
import app.tasker.canvas.application.ChangeViewport
import app.tasker.canvas.application.CreateBoard
import app.tasker.canvas.application.MoveBoard
import app.tasker.canvas.application.MoveWorkspace
import app.tasker.canvas.application.RemoveBoard
import app.tasker.canvas.application.RemoveWorkspace
import app.tasker.canvas.application.RenameBoard
import app.tasker.canvas.application.RenameWorkspace
import app.tasker.canvas.application.ResizeBoard
import app.tasker.canvas.application.StyleBoardItems
import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.monitoring.application.MonitorSessions
import app.tasker.notifications.application.NotifyUser
import app.tasker.notifications.infrastructure.DesktopNotifier
import app.tasker.sessions.application.FocusSession
import app.tasker.sessions.application.SendInput
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.SessionsReactToCanvas
import app.tasker.sessions.application.StartSession
import app.tasker.sessions.application.StopSession
import app.tasker.sessions.infrastructure.PtyTerminalRuntime
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Composition root: the only place where adapters are wired to ports and features are connected.
 */
class TaskerServices {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val events = EventBus()
    private val clock = Clock.System

    // Canvas
    val canvasStore = CanvasStore(JsonCanvasRepository(), events, scope)
    val createBoard = CreateBoard(canvasStore)
    val renameBoard = RenameBoard(canvasStore)
    val moveBoard = MoveBoard(canvasStore)
    val resizeBoard = ResizeBoard(canvasStore)
    val arrangeBoard = ArrangeBoard(canvasStore)
    val styleItems = StyleBoardItems(canvasStore)
    val removeBoard = RemoveBoard(canvasStore)
    val addWorkspace = AddWorkspace(canvasStore)
    val moveWorkspace = MoveWorkspace(canvasStore)
    val renameWorkspace = RenameWorkspace(canvasStore)
    val removeWorkspace = RemoveWorkspace(canvasStore)
    val changeViewport = ChangeViewport(canvasStore)

    // Sessions
    val sessions = SessionRegistry(PtyTerminalRuntime(), events, clock, scope)
    val startSession: StartSession = StartSession(sessions) {
        apiServer.url?.let { mapOf("TASKER_API_URL" to it) } ?: emptyMap()
    }
    val stopSession = StopSession(sessions)
    val sendInput = SendInput(sessions, clock)
    val focusSession = FocusSession(sessions)

    // Monitoring
    val monitor = MonitorSessions(sessions, events, clock)

    // Notifications
    @Volatile var windowActive: Boolean = true
    val notifyUser = NotifyUser(
        events = events,
        notifier = DesktopNotifier(),
        clock = clock,
        titleOf = { id -> canvasStore.canvas.value.findWorkspace(id)?.second?.title },
        isWatching = { id -> windowActive && sessions.focused == id },
    )

    // Automation API (MCP) so Claude can drive the canvas
    val apiSettings = ApiSettings()
    val automation: TaskerAutomation = TaskerAutomation(
        canvasStore, createBoard, renameBoard, removeBoard, arrangeBoard, styleItems, addWorkspace, moveWorkspace, renameWorkspace,
        removeWorkspace, sessions, startSession, sendInput, monitor.statuses, clock,
    )
    val apiServer: McpHttpServer = McpHttpServer(McpTools(automation), apiSettings)

    init {
        apiServer.start()
        SessionsReactToCanvas(events, startSession, stopSession).attach(scope)
        monitor.attach(scope)
        notifyUser.attach(scope, monitor.statuses)
        restoreSessions()
    }

    /** On launch, every saved workspace whose code is in place gets its session (and command) started again. */
    private fun restoreSessions() {
        canvasStore.canvas.value.allWorkspaces.filter { it.canRun }.forEach { startSession(it.id, it.config.command, it.config.workingDirectory, it.config.environment) }
    }

    fun shutdown() {
        apiServer.stop()
        canvasStore.flush()
        stopSession.all()
        scope.cancel()
    }
}
