package app.tasker.sessions.application

import app.tasker.sessions.domain.LaunchSpec
import app.tasker.sessions.domain.ScreenSnapshot
import app.tasker.sessions.domain.TerminalSize
import app.tasker.shared.kernel.TerminalId

/** Port: starts real terminal processes. Implemented in infrastructure (pty4j + JediTerm). */
interface TerminalRuntime {
    /** Starts the session; throws if the shell cannot be launched. */
    fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener): RunningTerminal
}

/** A live terminal: a PTY process plus a headless screen model. Thread-safe. */
interface RunningTerminal {
    fun write(text: String)

    /** Pasted text: marked as a paste when the program asked for that (bracketed paste), so line breaks do not run it. */
    fun paste(text: String) = write(text)

    fun resize(size: TerminalSize)
    fun snapshot(): ScreenSnapshot
    fun stop()
}

/** Callbacks from the runtime's background threads. Must return quickly. */
interface TerminalListener {
    fun onOutput(atMillis: Long)
    fun onBell(atMillis: Long)
    fun onExit(exitCode: Int)
}
