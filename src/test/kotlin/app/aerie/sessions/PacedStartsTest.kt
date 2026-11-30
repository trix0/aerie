package app.aerie.sessions

import app.aerie.sessions.application.PacedStarts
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
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PacedStartsTest {
    private val started = mutableListOf<Pair<TerminalId, Long>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sessions = SessionRegistry(
        object : TerminalRuntime {
            override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener): RunningTerminal {
                started += id to System.currentTimeMillis()
                listener.onOutput(System.currentTimeMillis()) // draws its first screen, then stays quiet
                return object : RunningTerminal {
                    override fun write(text: String) = Unit
                    override fun resize(size: TerminalSize) = Unit
                    override fun snapshot() = ScreenSnapshot.empty()
                    override fun stop() = Unit
                }
            }
        },
        EventBus(), Clock.System, scope,
    )
    private val start = StartSession(sessions)

    @AfterTest fun cleanUp() = scope.cancel()

    private fun starting(id: String) = PacedStarts.Start(TerminalId(id)) { start(TerminalId(id), "", "~"); true }

    @Test fun `terminals start one after another, skipping those already running or gone`() = runBlocking {
        start(TerminalId("b"), "", "~")
        started.clear()
        val gone = PacedStarts.Start(TerminalId("gone")) { false }
        PacedStarts(sessions, Clock.System, minGapMillis = 50, maxGapMillis = 400, quietMillis = 30)(
            listOf(starting("a"), starting("b"), gone, starting("c")),
        )
        assertEquals(listOf("a", "c"), started.map { it.first.value })
        assertTrue(started[1].second - started[0].second >= 50, "waits between starts")
    }
}
