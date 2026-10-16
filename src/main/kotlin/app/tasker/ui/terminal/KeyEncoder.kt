package app.tasker.ui.terminal

import java.awt.event.KeyEvent

/** Turns AWT key events into the bytes a terminal program expects (xterm conventions). */
object KeyEncoder {

    fun encode(e: KeyEvent): String? = when (e.id) {
        KeyEvent.KEY_PRESSED -> pressed(e)
        KeyEvent.KEY_TYPED -> typed(e)
        else -> null
    }

    private fun pressed(e: KeyEvent): String? {
        val mods = 1 + (if (e.isShiftDown) 1 else 0) + (if (e.isAltDown) 2 else 0) + (if (e.isControlDown) 4 else 0)
        fun csi(final: Char) = if (mods == 1) "\u001b[$final" else "\u001b[1;$mods$final"
        fun tilde(code: Int) = if (mods == 1) "\u001b[$code~" else "\u001b[$code;$mods~"

        return when (e.keyCode) {
            KeyEvent.VK_ENTER -> "\r"
            KeyEvent.VK_BACK_SPACE -> if (e.isControlDown) "\u0008" else "\u007f"
            KeyEvent.VK_TAB -> if (e.isShiftDown) "\u001b[Z" else "\t"
            KeyEvent.VK_ESCAPE -> "\u001b"
            KeyEvent.VK_UP -> csi('A')
            KeyEvent.VK_DOWN -> csi('B')
            KeyEvent.VK_RIGHT -> csi('C')
            KeyEvent.VK_LEFT -> csi('D')
            KeyEvent.VK_HOME -> csi('H')
            KeyEvent.VK_END -> csi('F')
            KeyEvent.VK_INSERT -> tilde(2)
            KeyEvent.VK_DELETE -> tilde(3)
            KeyEvent.VK_PAGE_UP -> tilde(5)
            KeyEvent.VK_PAGE_DOWN -> tilde(6)
            KeyEvent.VK_F1 -> "\u001bOP"
            KeyEvent.VK_F2 -> "\u001bOQ"
            KeyEvent.VK_F3 -> "\u001bOR"
            KeyEvent.VK_F4 -> "\u001bOS"
            KeyEvent.VK_F5 -> tilde(15)
            KeyEvent.VK_F6 -> tilde(17)
            KeyEvent.VK_F7 -> tilde(18)
            KeyEvent.VK_F8 -> tilde(19)
            KeyEvent.VK_F9 -> tilde(20)
            KeyEvent.VK_F10 -> tilde(21)
            KeyEvent.VK_F11 -> tilde(23)
            KeyEvent.VK_F12 -> tilde(24)
            else -> controlChord(e)
        }
    }

    /** Ctrl+letter -> ^A..^Z, plus a few punctuation chords. AltGr (Ctrl+Alt on Windows) is left to KEY_TYPED. */
    private fun controlChord(e: KeyEvent): String? {
        if (!e.isControlDown || e.isAltDown || e.isMetaDown) return null
        return when (e.keyCode) {
            in KeyEvent.VK_A..KeyEvent.VK_Z -> (e.keyCode - KeyEvent.VK_A + 1).toChar().toString()
            KeyEvent.VK_SPACE, KeyEvent.VK_2 -> "\u0000"
            KeyEvent.VK_OPEN_BRACKET -> "\u001b"
            KeyEvent.VK_BACK_SLASH -> "\u001c"
            KeyEvent.VK_CLOSE_BRACKET -> "\u001d"
            else -> null
        }
    }

    private fun typed(e: KeyEvent): String? {
        val c = e.keyChar
        if (c == KeyEvent.CHAR_UNDEFINED) return null
        if (e.isMetaDown) return null // Cmd shortcuts belong to the app
        if (e.isControlDown && !e.isAltDown) return null // already sent on KEY_PRESSED
        if (c.code < 0x20 || c.code == 0x7f) return null // Enter, Tab, Backspace, Esc: sent on KEY_PRESSED
        return c.toString()
    }
}
