package app.tasker.ui

import app.tasker.ui.terminal.KeyEncoder
import java.awt.Component
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KeyEncoderTest {
    private val source = object : Component() {}

    private fun pressed(keyCode: Int, modifiers: Int = 0) =
        KeyEncoder.encode(KeyEvent(source, KeyEvent.KEY_PRESSED, 0, modifiers, keyCode, KeyEvent.CHAR_UNDEFINED))

    private fun typed(char: Char, modifiers: Int = 0) =
        KeyEncoder.encode(KeyEvent(source, KeyEvent.KEY_TYPED, 0, modifiers, KeyEvent.VK_UNDEFINED, char))

    @Test fun `Shift+Enter and Alt+Enter make a new line, Enter sends`() {
        assertEquals("\r", pressed(KeyEvent.VK_ENTER))
        assertEquals("\u001b\r", pressed(KeyEvent.VK_ENTER, InputEvent.SHIFT_DOWN_MASK))
        assertEquals("\u001b\r", pressed(KeyEvent.VK_ENTER, InputEvent.ALT_DOWN_MASK))
    }

    @Test fun `Alt+letter and Alt+digit are sent as ESC then the character, once`() {
        assertEquals("\u001bb", pressed(KeyEvent.VK_B, InputEvent.ALT_DOWN_MASK))
        assertEquals("\u001bB", pressed(KeyEvent.VK_B, InputEvent.ALT_DOWN_MASK or InputEvent.SHIFT_DOWN_MASK))
        assertEquals("\u001b1", pressed(KeyEvent.VK_1, InputEvent.ALT_DOWN_MASK))
        assertNull(typed('b', InputEvent.ALT_DOWN_MASK), "the typed event of the same key adds nothing")
        assertEquals("\u001b.", typed('.', InputEvent.ALT_DOWN_MASK))
        assertEquals("\u001b\u007f", pressed(KeyEvent.VK_BACK_SPACE, InputEvent.ALT_DOWN_MASK))
    }

    @Test fun `AltGr (Ctrl+Alt) still types characters, and Ctrl+letter stays a control code`() {
        assertEquals("@", typed('@', InputEvent.CTRL_DOWN_MASK or InputEvent.ALT_DOWN_MASK))
        assertNull(pressed(KeyEvent.VK_Q, InputEvent.CTRL_DOWN_MASK or InputEvent.ALT_DOWN_MASK))
        assertEquals("\u0003", pressed(KeyEvent.VK_C, InputEvent.CTRL_DOWN_MASK))
        assertEquals("a", typed('a'))
    }
}
