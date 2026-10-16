package app.tasker.sessions.infrastructure

import com.jediterm.terminal.ArrayTerminalDataStream
import com.jediterm.terminal.TerminalDataStream
import java.io.Reader

/** Feeds characters from the PTY into JediTerm's emulator, reporting each chunk that arrives. */
internal class ReaderDataStream(
    private val reader: Reader,
    private val onChunk: () -> Unit,
) : ArrayTerminalDataStream(CharArray(16 * 1024), 0, 0) {

    private fun fill() {
        myOffset = 0
        val read = reader.read(myBuf, 0, myBuf.size)
        if (read <= 0) {
            myLength = 0
            throw TerminalDataStream.EOF()
        }
        myLength = read
        onChunk()
    }

    override fun getChar(): Char {
        if (myLength == 0) fill()
        return super.getChar()
    }

    override fun readNonControlCharacters(maxChars: Int): String {
        if (myLength == 0) fill()
        return super.readNonControlCharacters(maxChars)
    }
}
