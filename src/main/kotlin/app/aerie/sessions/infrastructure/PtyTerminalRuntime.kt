package app.aerie.sessions.infrastructure

import app.aerie.sessions.application.RunningTerminal
import app.aerie.sessions.application.TerminalListener
import app.aerie.sessions.application.TerminalRuntime
import app.aerie.sessions.domain.CursorKeys
import app.aerie.sessions.domain.InheritedEnvironment
import app.aerie.sessions.domain.LaunchSpec
import app.aerie.sessions.domain.MouseInput
import app.aerie.sessions.domain.ScreenLine
import app.aerie.sessions.domain.ScreenSnapshot
import app.aerie.sessions.domain.StyledRun
import app.aerie.sessions.domain.StyledText
import app.aerie.sessions.domain.TerminalSize
import app.aerie.sessions.domain.TerminalPalette
import app.aerie.shared.kernel.TerminalId
import com.jediterm.core.input.MouseEvent
import com.jediterm.core.input.MouseWheelEvent
import com.jediterm.core.util.TermSize
import com.jediterm.terminal.RequestOrigin
import com.jediterm.terminal.TerminalColor
import com.jediterm.terminal.TerminalDisplay
import com.jediterm.terminal.TerminalOutputStream
import com.jediterm.terminal.TextStyle
import com.jediterm.terminal.emulator.JediEmulator
import com.jediterm.terminal.emulator.mouse.MouseButtonCodes
import com.jediterm.terminal.emulator.mouse.MouseButtonModifierFlags
import com.jediterm.terminal.emulator.mouse.MouseMode
import com.jediterm.terminal.model.JediTerminal
import com.jediterm.terminal.model.StyleState
import com.jediterm.terminal.model.TerminalLine
import com.jediterm.terminal.model.TerminalTextBuffer
import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import java.io.IOException
import java.io.InputStreamReader
import java.io.StringReader
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** Adapter: real PTYs via pty4j (ConPTY on Windows, forkpty on macOS) and JediTerm's VT emulator, headless. */
/** [palette] gives the colour scheme in use; it is read on every refresh, so a change shows at once. */
class PtyTerminalRuntime(private val palette: () -> TerminalPalette = { TerminalPalette.Dark }) : TerminalRuntime {
    override fun start(id: TerminalId, spec: LaunchSpec, listener: TerminalListener): RunningTerminal =
        PtyTerminal(id, spec, listener, palette).also { it.start() }
}

internal class PtyTerminal(
    private val id: TerminalId,
    private val spec: LaunchSpec,
    private val listener: TerminalListener,
    private val palette: () -> TerminalPalette,
) : RunningTerminal {

    private val styleState = StyleState()
    private val textBuffer = TerminalTextBuffer(spec.size.columns, spec.size.rows, styleState, HISTORY_LINES)

    @Volatile private var cursorVisible = true
    @Volatile private var windowTitle = ""
    /** The program asked for pastes to be marked (`ESC[?2004h`), e.g. Claude Code, so it can tell them from typing. */
    @Volatile private var bracketedPaste = false
    /** Whether the program asked for the mouse (htop, vim with mouse=a): clicks and the wheel then go to it. */
    @Volatile private var mouseMode = MouseMode.MOUSE_REPORTING_NONE
    private val version = AtomicLong()

    private val display: TerminalDisplay = proxyOf { method, args ->
        when (method) {
            "beep" -> listener.onBell(System.currentTimeMillis())
            "setCursorVisible" -> cursorVisible = args[0] as Boolean
            "setBracketedPasteMode" -> bracketedPaste = args[0] as Boolean
            "terminalMouseModeSet" -> mouseMode = args[0] as MouseMode
            "setWindowTitle" -> windowTitle = args[0] as String
            "getWindowTitle" -> windowTitle
            else -> null
        }
    }

    private val terminal = JediTerminal(display, textBuffer, styleState)
    private lateinit var process: PtyProcess
    private val writeLock = Any()

    fun start() {
        if (spec.restored.isNotBlank()) showRestored(spec.restored)
        val environment = HashMap(InheritedEnvironment.clean(System.getenv())).apply {
            put("TERM", "xterm-256color")
            put("COLORTERM", "truecolor")
            put("TERM_PROGRAM", "Aerie")
            putAll(spec.environment)
        }
        process = PtyProcessBuilder(ShellResolver.shellCommand())
            .setEnvironment(environment)
            .setDirectory(ShellResolver.resolveDirectory(spec.workingDirectory))
            .setInitialColumns(spec.size.columns)
            .setInitialRows(spec.size.rows)
            .setUseWinConPty(true)
            .start()

        // Replies to terminal queries (cursor position, device attributes) go back to the program.
        terminal.setTerminalOutput(proxyOf<TerminalOutputStream> { method, args ->
            when (method) {
                "sendBytes" -> writeBytes(args[0] as ByteArray)
                "sendString" -> writeBytes((args[0] as String).toByteArray(Charsets.UTF_8))
                else -> null
            }
        })

        thread(name = "aerie-pty-read-${id.value}", isDaemon = true) { readLoop() }
        thread(name = "aerie-pty-wait-${id.value}", isDaemon = true) {
            val code = try { process.waitFor() } catch (_: InterruptedException) { -1 }
            listener.onExit(code)
        }

        if (spec.command.isNotBlank()) write(typedLine(spec.command) + "\r")
    }

    /**
     * What to type for [command]. A terminal line on macOS holds at most 1024 bytes (`MAX_CANON`) until the shell
     * reads it: a longer one loses its end (closing quotes and all) and the shell waits for more. A long command is
     * therefore written to a script in the app-data folder, and the shell sources it (same shell, same effect).
     */
    private fun typedLine(command: String): String {
        if (ShellResolver.isWindows || command.toByteArray(Charsets.UTF_8).size <= MAX_TYPED_BYTES) return command
        return try {
            val dir = java.io.File(app.aerie.shared.files.AppData.dir, "launch").apply { mkdirs() }
            val file = java.io.File(dir, "${id.value}.sh")
            file.writeText(command + "\n", Charsets.UTF_8)
            ". '" + file.absolutePath.replace("'", "'\\''") + "'"
        } catch (_: IOException) {
            command
        }
    }

    /**
     * Writes output from before a restart into the screen (dimmed, it ends up in the history), with a line saying so,
     * before the shell starts. Only its colours survive ([StyledText.sanitize]): no other escape sequence or control
     * character gets through, so it cannot move the cursor or change any terminal mode.
     */
    private fun showRestored(text: String) {
        // Every colour code starts with a reset, which would end the dimming: it is dimmed again after each.
        val clean = StyledText.sanitize(text).replace("\u001b[0;", "\u001b[0;2;").replace(RESET, "\u001b[0;2m")
            .lines().joinToString("\r\n")
        val marker = "\r\n$DIM${app.aerie.shared.kernel.RestoredOutput.MARKER}$RESET\r\n"
        val stream = ReaderDataStream(StringReader(DIM + clean + RESET + marker)) {}
        val emulator = JediEmulator(stream, terminal)
        try {
            while (emulator.hasNext()) emulator.next()
        } catch (_: Exception) {
            // End of the text.
        }
    }

    override fun transcript(maxLines: Int): String {
        textBuffer.lock()
        try {
            val history = if (textBuffer.isUsingAlternateBuffer) 0 else textBuffer.historyLinesCount
            val lines = (-history until textBuffer.height).map { toScreenLine(textBuffer.getLine(it)) }
                .dropLastWhile { it.text.isBlank() }
                .takeLast(maxLines)
            return palette().let { p -> StyledText.encode(lines, p.foreground, p.background) }
        } finally {
            textBuffer.unlock()
        }
    }

    private fun readLoop() {
        val stream = ReaderDataStream(InputStreamReader(process.inputStream, Charsets.UTF_8)) {
            listener.onOutput(System.currentTimeMillis())
        }
        val emulator = JediEmulator(stream, terminal)
        try {
            while (emulator.hasNext()) emulator.next()
        } catch (_: IOException) {
            // PTY closed: the wait thread reports the exit code.
        }
    }

    /** Keys and commands from the user; cursor keys follow the program's cursor key mode. */
    override fun write(text: String) =
        writeBytes((if (applicationCursorKeys()) CursorKeys.toApplicationMode(text) else text).toByteArray(Charsets.UTF_8))

    /** JediTerm tracks the mode (DECCKM) but only shows it through the code it would send for a key. */
    private fun applicationCursorKeys(): Boolean =
        terminal.getCodeForKey(java.awt.event.KeyEvent.VK_UP, 0)?.let { String(it, Charsets.US_ASCII) == "\u001bOA" } == true

    override fun mouse(input: MouseInput) {
        if (!reportsMouse()) return
        val modifiers = (if (input.shift) MouseButtonModifierFlags.MOUSE_BUTTON_SHIFT_FLAG else 0) or
            (if (input.alt) MouseButtonModifierFlags.MOUSE_BUTTON_META_FLAG else 0) or
            (if (input.ctrl) MouseButtonModifierFlags.MOUSE_BUTTON_CTRL_FLAG else 0)
        val button = when (input.button) {
            MouseInput.Button.Left -> MouseButtonCodes.LEFT
            MouseInput.Button.Middle -> MouseButtonCodes.MIDDLE
            MouseInput.Button.Right -> MouseButtonCodes.RIGHT
        }
        val (x, y) = input.column to input.row
        try {
            when (input.action) {
                MouseInput.Action.Press -> terminal.mousePressed(x, y, MouseEvent(button, modifiers))
                MouseInput.Action.Release -> terminal.mouseReleased(x, y, MouseEvent(button, modifiers))
                MouseInput.Action.Drag -> terminal.mouseDragged(x, y, MouseEvent(button, modifiers))
                MouseInput.Action.Move -> terminal.mouseMoved(x, y, MouseEvent(MouseButtonCodes.NONE, modifiers))
                // JediTerm's names are the other way round: its SCROLLDOWN code is xterm's "wheel up".
                MouseInput.Action.WheelUp -> terminal.mouseWheelMoved(x, y, MouseWheelEvent(MouseButtonCodes.SCROLLDOWN, modifiers))
                MouseInput.Action.WheelDown -> terminal.mouseWheelMoved(x, y, MouseWheelEvent(MouseButtonCodes.SCROLLUP, modifiers))
            }
        } catch (_: Exception) {
            // The program turned the mouse off meanwhile.
        }
    }

    private fun reportsMouse() = mouseMode != MouseMode.MOUSE_REPORTING_NONE && mouseMode != MouseMode.MOUSE_REPORTING_FOCUS

    override fun paste(text: String) {
        // Line breaks are sent as Enter (CR), as terminals do; a paste-end marker inside the text would end it early.
        val body = text.replace("\r\n", "\r").replace('\n', '\r')
        write(if (bracketedPaste) PASTE_START + body.replace(PASTE_END, "") + PASTE_END else body)
    }

    private fun writeBytes(bytes: ByteArray) {
        synchronized(writeLock) {
            try {
                process.outputStream.write(bytes)
                process.outputStream.flush()
            } catch (_: IOException) {
                // Process already gone.
            }
        }
    }

    override fun resize(size: TerminalSize) {
        if (size.columns == textBuffer.width && size.rows == textBuffer.height) return
        // Once the process has exited, ConPTY's handle is closed and resizing it throws.
        if (!::process.isInitialized || !process.isAlive) return
        try {
            process.winSize = WinSize(size.columns, size.rows)
            terminal.resize(TermSize(size.columns, size.rows), RequestOrigin.User)
        } catch (_: Exception) {
            // The process exited between the check and the call; nothing to resize.
        }
    }

    override fun snapshot(): ScreenSnapshot = history(0)

    override fun history(scrollback: Int): ScreenSnapshot {
        textBuffer.lock()
        try {
            val columns = textBuffer.width
            val rows = textBuffer.height
            // The alternate screen (vim, less) has no history; the main screen's stays hidden behind it.
            val alternate = textBuffer.isUsingAlternateBuffer
            val history = if (alternate) 0 else textBuffer.historyLinesCount
            val back = scrollback.coerceIn(0, history)
            // getLine takes negative indices for history lines: -1 is the newest.
            val lines = (0 until rows).map { toScreenLine(textBuffer.getLine(it - back)) }
            return ScreenSnapshot(
                size = TerminalSize(columns.coerceAtLeast(20), rows.coerceAtLeast(5)),
                lines = lines,
                cursorColumn = terminal.cursorX - 1,
                cursorRow = terminal.cursorY - 1 + back,
                cursorVisible = cursorVisible && back == 0,
                version = version.incrementAndGet(),
                scrolledBack = back,
                history = history,
                alternateScreen = alternate,
                mouseReporting = reportsMouse(),
            )
        } finally {
            textBuffer.unlock()
        }
    }

    override fun text(fromLine: Int, fromColumn: Int, toLine: Int, toColumn: Int): String {
        textBuffer.lock()
        try {
            val history = if (textBuffer.isUsingAlternateBuffer) 0 else textBuffer.historyLinesCount
            val last = history + textBuffer.height - 1
            return (fromLine.coerceIn(0, last)..toLine.coerceIn(0, last)).joinToString("\n") { line ->
                val text = toScreenLine(textBuffer.getLine(line - history)).text
                val start = if (line == fromLine) fromColumn.coerceIn(0, text.length) else 0
                val end = if (line == toLine) (toColumn + 1).coerceIn(start, text.length) else text.length
                text.substring(start, end).trimEnd()
            }
        } finally {
            textBuffer.unlock()
        }
    }

    override fun processId(): Long? = if (::process.isInitialized) runCatching { process.pid() }.getOrNull() else null

    override fun stop() {
        try {
            if (::process.isInitialized && process.isAlive) process.destroy()
        } catch (_: Exception) {
            // Already gone.
        }
    }

    private fun toScreenLine(line: TerminalLine): ScreenLine {
        val runs = ArrayList<StyledRun>()
        for (entry in line.entries) {
            val raw = entry.text.toString()
            // Wide characters keep their filler (ScreenLine.WIDE_FILLER), so the screen stays aligned to its cells.
            val text = raw.replace('\u0000', ' ')
            if (text.isEmpty()) continue
            runs += toRun(text, entry.style)
        }
        return ScreenLine(runs)
    }

    private fun toRun(text: String, style: TextStyle): StyledRun {
        val p = palette()
        var fg = color(style.foreground, p.foreground, p)
        var bg = color(style.background, p.background, p)
        if (style.hasOption(TextStyle.Option.INVERSE)) fg = bg.also { bg = fg }
        if (style.hasOption(TextStyle.Option.DIM)) fg = dim(fg)
        if (style.hasOption(TextStyle.Option.HIDDEN)) fg = bg
        return StyledRun(
            text = text,
            foreground = fg,
            background = bg,
            bold = style.hasOption(TextStyle.Option.BOLD),
            italic = style.hasOption(TextStyle.Option.ITALIC),
            underline = style.hasOption(TextStyle.Option.UNDERLINED),
        )
    }

    private fun color(color: TerminalColor?, default: Int, p: TerminalPalette): Int = when {
        color == null -> default
        color.isIndexed -> p.indexed(color.colorIndex)
        else -> color.toColor().let { TerminalPalette.argb(it.red, it.green, it.blue) }
    }

    private fun dim(argb: Int): Int {
        val r = (argb shr 16 and 0xFF) * 2 / 3
        val g = (argb shr 8 and 0xFF) * 2 / 3
        val b = (argb and 0xFF) * 2 / 3
        return TerminalPalette.argb(r, g, b)
    }

    private companion object {
        const val PASTE_START = "\u001b[200~"
        const val PASTE_END = "\u001b[201~"

        const val DIM = "\u001b[2m"
        const val RESET = "\u001b[0m"

        /** Lines kept above the screen for scrolling back. */
        const val HISTORY_LINES = 10_000
        /** Longest start command typed as it is; well under macOS's 1024-byte line. */
        const val MAX_TYPED_BYTES = 512
    }
}
