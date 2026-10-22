package app.aerie.sessions

import app.aerie.sessions.application.FocusSession
import app.aerie.sessions.application.RunningTerminal
import app.aerie.sessions.application.SessionRegistry
import app.aerie.sessions.application.StartSession
import app.aerie.sessions.application.TerminalListener
import app.aerie.sessions.application.TerminalRuntime
import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.TerminalSize
import app.aerie.shared.events.EventBus
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FocusSessionTest {
    private class FakeTerminal : RunningTerminal {
        var size: TerminalSize? = null
        override fun write(text: String) = Unit
        override fun resize(size: TerminalSize) { this.size = size }
        override fun snapshot() = ScreenSnapshot.empty()
        override fun history(scrollback: Int) = ScreenSnapshot.empty()
        override fun stop() = Unit
    }

    private val terminal = FakeTerminal()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessions = SessionRegistry(
        object : TerminalRuntime {
            override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener) = terminal
        },
        EventBus(), Clock.System, scope,
    )
    private val id = TerminalId("t_1")
    private val focus = FocusSession(sessions)
    private val handle = StartSession(sessions)(id, "", "~")
    private val window = TerminalSize(200, 60)

    @AfterTest fun cleanUp() = scope.cancel()

    @Test fun `a popped out terminal takes its window's size and returns to the preview size`() {
        focus.popOut(id, window)
        assertEquals(window, terminal.size)
        assertTrue(id in sessions.docked)
        focus.popIn(id)
        assertEquals(handle.spec.size, terminal.size)
        assertTrue(id !in sessions.docked)
    }

    @Test fun `leaving the maximised view keeps the size of the terminal's own window`() {
        focus.popOut(id, window)
        focus.focus(id, TerminalSize(120, 40))
        focus.popOut(id, window)
        focus.unfocus()
        assertEquals(window, terminal.size)
    }

    @Test fun `closing the window of a maximised terminal keeps the maximised size`() {
        focus.focus(id, TerminalSize(120, 40))
        focus.popOut(id, window)
        focus.focus(id, TerminalSize(120, 40))
        focus.popIn(id)
        assertEquals(TerminalSize(120, 40), terminal.size)
    }

    @Test fun `hiding the panel keeps a terminal that is also in its own window refreshing`() {
        focus.dock(id, TerminalSize(80, 30))
        focus.popOut(id, window)
        focus.undock(id)
        assertTrue(id in sessions.docked)
        assertEquals(window, terminal.size)
        focus.popIn(id)
        assertTrue(id !in sessions.docked)
    }
}
