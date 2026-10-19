package app.tasker.sessions.infrastructure

import app.tasker.sessions.application.Transcripts
import app.tasker.shared.files.AppData
import app.tasker.shared.kernel.TerminalId
import java.io.File

/** Adapter: `transcripts/<terminal id>.txt` in the app-data folder; terminal output may be private, so only the user may read it. */
class FileTranscripts(private val dir: File = File(AppData.dir, "transcripts")) : Transcripts {
    override fun load(id: TerminalId): String? = file(id).takeIf { it.isFile }?.readText()

    override fun save(id: TerminalId, text: String) {
        if (text.isBlank()) return delete(id)
        dir.mkdirs()
        val file = file(id)
        file.writeText(text)
        file.setReadable(false, false)
        file.setReadable(true, true)
    }

    override fun delete(id: TerminalId) {
        file(id).delete()
    }

    private fun file(id: TerminalId) = File(dir, id.value.filter { it.isLetterOrDigit() || it == '_' } + ".txt")
}
