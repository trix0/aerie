package app.aerie.sync.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.sync.application.ConversationFiles
import app.aerie.sync.domain.ConversationText
import java.io.File

/**
 * Adapter: Claude Code's conversation files, `<claude folder>/projects/<folder of its cwd>/<id>.jsonl` (the Claude
 * folder is `~/.claude`, or `CLAUDE_CONFIG_DIR` when set), and the restored ones waiting in Aerie's app-data folder
 * under `conversations/`.
 */
class ClaudeConversationFiles(
    private val claudeDir: File = defaultClaudeDir(),
    appData: File = AppData.dir,
) : ConversationFiles {
    private val projects get() = File(claudeDir, "projects")
    private val waitingDir = File(appData, "conversations")

    override fun read(id: String): ByteArray? = find(id)?.readBytes()

    override fun size(id: String): Long? = find(id)?.length()

    override fun place(id: String, workingDirectory: String, bytes: ByteArray) {
        require(SAFE_ID.matches(id)) { "not a conversation id: $id" }
        val folder = File(projects, folderFor(workingDirectory)).apply { mkdirs() }
        val target = File(folder, "$id.jsonl")
        val temp = File(folder, "$id.jsonl.aerie-tmp")
        temp.writeBytes(bytes)
        target.delete()
        if (!temp.renameTo(target)) {
            temp.delete()
            throw java.io.IOException("could not write ${target.path}")
        }
    }

    override fun waiting(): Map<String, ByteArray> =
        waitingDir.listFiles { f -> f.isFile && f.name.endsWith(".jsonl") && SAFE_ID.matches(f.name.removeSuffix(".jsonl")) }.orEmpty()
            .associate { it.name.removeSuffix(".jsonl") to it.readBytes() }

    override fun done(id: String) {
        if (SAFE_ID.matches(id)) File(waitingDir, "$id.jsonl").delete()
    }

    /** The largest file of conversation [id] (Claude may hold copies under several folders). */
    private fun find(id: String): File? {
        if (!SAFE_ID.matches(id)) return null
        return projects.listFiles { f -> f.isDirectory }.orEmpty()
            .map { File(it, "$id.jsonl") }
            .filter { it.isFile }
            .maxByOrNull { it.length() }
    }

    /**
     * Claude Code's folder for [workingDirectory]. Very long names are shortened by Claude Code with a suffix of its
     * own: a folder already there that starts the same way is used then.
     */
    private fun folderFor(workingDirectory: String): String {
        val name = ConversationText.folderName(workingDirectory)
        if (name.length <= MAX_NAME) return name
        val start = name.take(MAX_NAME)
        return projects.listFiles { f -> f.isDirectory && f.name.startsWith(start) }.orEmpty().firstOrNull()?.name ?: name
    }

    companion object {
        private val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
        private const val MAX_NAME = 200

        fun defaultClaudeDir(): File =
            System.getenv("CLAUDE_CONFIG_DIR")?.takeIf { it.isNotBlank() }?.let(::File) ?: File(System.getProperty("user.home"), ".claude")
    }
}
