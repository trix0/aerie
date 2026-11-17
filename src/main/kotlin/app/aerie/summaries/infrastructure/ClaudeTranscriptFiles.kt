package app.aerie.summaries.infrastructure

import app.aerie.summaries.application.TranscriptFiles
import java.io.File
import java.io.RandomAccessFile

/**
 * Adapter: Claude Code's conversation files, `<claude folder>/projects/<folder>/<id>.jsonl` (the Claude folder is
 * `~/.claude`, or `CLAUDE_CONFIG_DIR` when set). Only complete lines are returned: Claude may be writing the last one.
 */
class ClaudeTranscriptFiles(private val claudeDir: File = defaultClaudeDir()) : TranscriptFiles {
    private val found = HashMap<String, File>()

    override fun read(conversationId: String, from: Long): TranscriptFiles.Chunk? {
        val file = locate(conversationId) ?: return null
        val length = file.length()
        val restarted = length < from
        val start = if (restarted) 0L else from
        if (length == start) return TranscriptFiles.Chunk(emptyList(), start)
        val bytes = RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            ByteArray((length - start).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()).also { raf.readFully(it) }
        }
        val end = bytes.lastIndexOf('\n'.code.toByte())
        if (end < 0) return TranscriptFiles.Chunk(emptyList(), start, restarted)
        val lines = String(bytes, 0, end, Charsets.UTF_8).split('\n')
        return TranscriptFiles.Chunk(lines, start + end + 1, restarted)
    }

    /** Whether Claude Code has conversation [id] on this computer (it can be resumed). */
    fun exists(id: String): Boolean = locate(id) != null

    /** The file of [id]; the largest when several folders hold one (Claude started in different folders). */
    @Synchronized
    private fun locate(id: String): File? {
        if (!SAFE_ID.matches(id)) return null
        found[id]?.takeIf { it.isFile }?.let { return it }
        val file = File(claudeDir, "projects").listFiles { f -> f.isDirectory }.orEmpty()
            .map { File(it, "$id.jsonl") }.filter { it.isFile }.maxByOrNull { it.length() } ?: return null
        found[id] = file
        return file
    }

    companion object {
        private val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")

        fun defaultClaudeDir(): File =
            System.getenv("CLAUDE_CONFIG_DIR")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(System.getProperty("user.home"), ".claude")
    }
}
