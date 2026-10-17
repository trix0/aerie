package app.tasker.app

import app.tasker.automation.api.McpHttpServer
import app.tasker.automation.api.McpTools
import app.tasker.automation.application.TaskerAutomation
import app.tasker.automation.infrastructure.ApiSettings
import app.tasker.board.application.AddTerminalToArea
import app.tasker.board.application.ArrangeArea
import app.tasker.board.application.BoardStore
import app.tasker.board.application.ChangeViewport
import app.tasker.board.application.CreateArea
import app.tasker.board.application.MoveArea
import app.tasker.board.application.MoveTerminal
import app.tasker.board.application.RemoveArea
import app.tasker.board.application.RemoveTerminal
import app.tasker.board.application.RenameArea
import app.tasker.board.application.RenameTerminal
import app.tasker.board.application.ResizeArea
import app.tasker.board.application.StyleBoardItems
import app.tasker.board.infrastructure.JsonBoardRepository
import app.tasker.monitoring.application.MonitorSessions
import app.tasker.notifications.application.NotifyUser
import app.tasker.notifications.infrastructure.DesktopNotifier
import app.tasker.sessions.application.FocusSession
import app.tasker.sessions.application.SendInput
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.SessionsReactToBoard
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

    // Board
    val boardStore = BoardStore(JsonBoardRepository(), events, scope)
    val createArea = CreateArea(boardStore)
    val renameArea = RenameArea(boardStore)
    val moveArea = MoveArea(boardStore)
    val resizeArea = ResizeArea(boardStore)
    val arrangeArea = ArrangeArea(boardStore)
    val styleItems = StyleBoardItems(boardStore)
    val removeArea = RemoveArea(boardStore)
    val addTerminal = AddTerminalToArea(boardStore)
    val moveTerminal = MoveTerminal(boardStore)
    val renameTerminal = RenameTerminal(boardStore)
    val removeTerminal = RemoveTerminal(boardStore)
    val changeViewport = ChangeViewport(boardStore)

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
        titleOf = { id -> boardStore.board.value.findCard(id)?.second?.title },
        isWatching = { id -> windowActive && sessions.focused == id },
    )

    // Automation API (MCP) so Claude can drive the board
    val apiSettings = ApiSettings()
    val automation: TaskerAutomation = TaskerAutomation(
        boardStore, createArea, renameArea, removeArea, arrangeArea, styleItems, addTerminal, moveTerminal, renameTerminal,
        removeTerminal, sessions, startSession, sendInput, monitor.statuses, clock,
    )
    val apiServer: McpHttpServer = McpHttpServer(McpTools(automation), apiSettings)

    init {
        apiServer.start()
        SessionsReactToBoard(events, startSession, stopSession).attach(scope)
        monitor.attach(scope)
        notifyUser.attach(scope, monitor.statuses)
        restoreSessions()
    }

    /** On launch, every saved card gets its session (and command) started again. */
    private fun restoreSessions() {
        boardStore.board.value.allCards.forEach { startSession(it.id, it.config.command, it.config.workingDirectory, it.config.environment) }
    }

    fun shutdown() {
        apiServer.stop()
        boardStore.flush()
        stopSession.all()
        scope.cancel()
    }
}
