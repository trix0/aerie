package app.tasker.automation.infrastructure

import app.tasker.canvas.infrastructure.JsonCanvasRepository
import app.tasker.shared.json.MiniJson
import java.io.File
import java.security.SecureRandom

/**
 * Where the automation API listens and the secret callers must send. The token is created once and kept in
 * the Tasker app-data folder; the current URL and token are written to `api.json` there for tools to read.
 */
class ApiSettings(
    private val dir: File = JsonCanvasRepository.defaultFile().parentFile.parentFile,
    val preferredPort: Int = System.getenv("TASKER_API_PORT")?.toIntOrNull() ?: 7357,
) {
    val token: String by lazy {
        val file = File(dir, "api-token")
        file.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.length >= 32 } ?: newToken().also {
            dir.mkdirs()
            file.writeText(it)
        }
    }

    fun publish(url: String) {
        dir.mkdirs()
        File(dir, "api.json").writeText(MiniJson.write(mapOf("url" to url, "token" to token)))
    }

    /** The one command that registers Tasker with Claude Code (for every project). */
    fun claudeCodeCommand(url: String) =
        "claude mcp add --transport http --scope user tasker $url --header \"Authorization: Bearer $token\""

    private fun newToken(): String {
        val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
