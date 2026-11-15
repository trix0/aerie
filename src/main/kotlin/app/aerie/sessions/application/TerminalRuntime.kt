package app.aerie.sessions.application

import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.MouseInput
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.TerminalSize
import app.aerie.shared.kernel.TerminalId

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

    /** The screen as seen [scrollback] lines up in the history (clamped); the live screen for 0. */
    fun history(scrollback: Int): ScreenSnapshot = snapshot()

    /** Its history and screen as plain text, at most the last [maxLines] lines, trailing blank lines left out. */
    fun transcript(maxLines: Int): String = ""

    /** The text between two cells, by absolute line (see [ScreenSnapshot.firstLine]) and column, end included. */
    fun text(fromLine: Int, fromColumn: Int, toLine: Int, toColumn: Int): String = ""

    /** A mouse action for the program, when it asked for the mouse ([ScreenSnapshot.mouseReporting]); ignored otherwise. */
    fun mouse(input: MouseInput) = Unit

    /** The id of the process the terminal runs (its shell), or null when not known or not started. */
    fun processId(): Long? = null
    fun stop()
}

/** Callbacks from the runtime's background threads. Must return quickly. */
interface TerminalListener {
    fun onOutput(atMillis: Long)
    fun onBell(atMillis: Long)
    fun onExit(exitCode: Int)
}
