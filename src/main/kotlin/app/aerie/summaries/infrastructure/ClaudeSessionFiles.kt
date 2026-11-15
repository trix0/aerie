package app.aerie.summaries.infrastructure

import app.aerie.shared.json.MiniJson
import app.aerie.summaries.application.RunningClaude
import java.io.File

/**
 * Adapter: Claude Code writes `<claude folder>/sessions/<pid>.json` for each running process, with the id of the
 * conversation it writes (`sessionId`). The processes started under a terminal's shell are looked up there; when
 * several are found (a sub-shell, two Claudes), the most recently active one wins.
 */
class ClaudeSessionFiles(private val claudeDir: File = ClaudeTranscriptFiles.defaultClaudeDir()) : RunningClaude {
    override fun conversationUnder(rootPid: Long): String? {
        val root = ProcessHandle.of(rootPid).orElse(null) ?: return null
        val sessions = File(claudeDir, "sessions")
        return root.descendants()
            .map { File(sessions, "${it.pid()}.json") }
            .filter { it.isFile }
            .toList()
            .mapNotNull { file ->
                val m = runCatching { MiniJson.parse(file.readText()) }.getOrNull() as? Map<*, *> ?: return@mapNotNull null
                val id = m["sessionId"] as? String ?: return@mapNotNull null
                id to ((m["updatedAt"] as? Number)?.toLong() ?: file.lastModified())
            }
            .maxByOrNull { it.second }?.first
    }
}
