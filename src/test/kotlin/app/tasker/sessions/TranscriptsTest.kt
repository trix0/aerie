package app.tasker.sessions

import app.tasker.sessions.application.RunningTerminal
import app.tasker.sessions.application.SaveTranscripts
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.StartSession
import app.tasker.sessions.application.StopSession
import app.tasker.sessions.application.TerminalListener
import app.tasker.sessions.application.TerminalRuntime
import app.tasker.sessions.application.Transcripts
import app.tasker.sessions.domain.LaunchSpec
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.sessions.domain.TerminalSize
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.TerminalId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TranscriptsTest {
    private class MemoryTranscripts : Transcripts {
        val files = HashMap<TerminalId, String>()
        override fun load(id: TerminalId) = files[id]
        override fun save(id: TerminalId, text: String) { files[id] = text }
        override fun delete(id: TerminalId) { files.remove(id) }
    }

    /** Each started terminal "shows" the text it was started with plus one line of its own. */
    private class FakeRuntime : TerminalRuntime {
        val specs = mutableListOf<LaunchSpec>()
        override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener): RunningTerminal {
            specs += spec
            val shown = (spec.restored.lines().filter { it.isNotEmpty() } + "run ${specs.size}").joinToString("\n")
            return object : RunningTerminal {
                override fun write(text: String) = Unit
                override fun resize(size: TerminalSize) = Unit
                override fun snapshot() = ScreenSnapshot.empty()
                override fun transcript(maxLines: Int) = shown
                override fun stop() = Unit
            }
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runtime = FakeRuntime()
    private val sessions = SessionRegistry(runtime, EventBus(), Clock.System, scope)
    private val transcripts = MemoryTranscripts()
    private val start = StartSession(sessions, transcripts = transcripts)
    private val id = TerminalId("t_1")

    @AfterTest fun cleanUp() = scope.cancel()

    @Test fun `the first start shows the saved output, a restart keeps the output it had`() {
        transcripts.files[id] = "before quitting"
        start(id, "", "~")
        assertEquals("before quitting", runtime.specs[0].restored)

        start(id, "", "~")
        assertEquals("before quitting\nrun 1", runtime.specs[1].restored)
    }

    @Test fun `quitting saves the output, closing a workspace deletes it`() {
        start(id, "", "~")
        SaveTranscripts(sessions, transcripts)()
        assertEquals("run 1", transcripts.files[id])

        StopSession(sessions, transcripts)(id)
        assertNull(transcripts.files[id])
    }

    @Test fun `an agent that resumes its own conversation gets no saved output, as it shows the conversation again itself`() {
        transcripts.files[id] = "before quitting"
        start(id, "claude", "~", keepOutput = false)
        start(id, "claude", "~", keepOutput = false)
        assertEquals(listOf("", ""), runtime.specs.map { it.restored })
    }
}
