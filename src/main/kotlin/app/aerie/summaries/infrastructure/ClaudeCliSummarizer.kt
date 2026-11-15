package app.aerie.summaries.infrastructure

import app.aerie.sessions.domain.InheritedEnvironment
import app.aerie.shared.json.MiniJson
import app.aerie.summaries.application.SummarizerException
import app.aerie.summaries.application.Summarizer
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Adapter: the user's own Claude Code, headless (`claude -p`), so summaries use their subscription and Aerie makes
 * no network calls of its own. Run isolated: no tools, no MCP servers, no slash commands, not saving a conversation
 * of its own, in Aerie's scratch folder (no project CLAUDE.md), without the markers of a Claude Code session or
 * Aerie's own variables in its environment.
 */
class ClaudeCliSummarizer(
    private val workDir: File,
    private val timeoutSeconds: Long = 240,
) : Summarizer {
    override fun summarize(systemPrompt: String, prompt: String, schema: String, model: String?): String {
        val claude = findClaude() ?: throw SummarizerException(
            "Claude Code was not found. Summaries use your own Claude Code: install it, or check that `claude` runs in a terminal.",
        )
        workDir.mkdirs()
        val args = buildList {
            if (claude.name.endsWith(".cmd", ignoreCase = true)) { add("cmd"); add("/c") }
            add(claude.path)
            addAll(
                listOf(
                    "-p", "--output-format", "json", "--json-schema", schema,
                    "--tools", "", "--strict-mcp-config", "--no-session-persistence", "--disable-slash-commands",
                    "--system-prompt", systemPrompt,
                ),
            )
            if (!model.isNullOrBlank()) { add("--model"); add(model) }
        }
        // Java does not escape quotes inside arguments on Windows (the JSON Schema is full of them): quoted here the way
        // Windows programs read their command line; Java passes an argument already in quotes as it is.
        val windows = System.getProperty("os.name").lowercase().contains("win")
        val builder = ProcessBuilder(if (windows && !claude.name.endsWith(".cmd", true)) args.mapIndexed { i, a -> if (i == 0) a else windowsQuoted(a) } else args)
            .directory(workDir)
        val env = builder.environment()
        val cleaned = InheritedEnvironment.clean(env.toMap()).filterKeys { !it.startsWith("AERIE_", ignoreCase = true) }
        env.clear()
        env.putAll(cleaned)
        val process = try {
            builder.start()
        } catch (e: java.io.IOException) {
            throw SummarizerException("Could not start Claude Code: ${e.message}")
        }
        var error = ""
        val errReader = thread(isDaemon = true) { error = process.errorStream.bufferedReader().readText() }
        thread(isDaemon = true) {
            runCatching { process.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(prompt) } }
        }
        val out = StringBuilder()
        val outReader = thread(isDaemon = true) { out.append(process.inputStream.bufferedReader(Charsets.UTF_8).readText()) }
        if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            throw SummarizerException("Claude Code took longer than ${timeoutSeconds / 60} minutes. Try again later.")
        }
        outReader.join(5_000)
        errReader.join(1_000)
        val root = runCatching { MiniJson.parse(out.toString().trim()) }.getOrNull() as? Map<*, *>
        if (root == null) {
            val detail = error.lines().firstOrNull { it.isNotBlank() }?.take(300) ?: "exit code ${process.exitValue()}"
            throw SummarizerException("Claude Code could not summarize: $detail")
        }
        if (root["is_error"] == true) {
            val detail = (root["result"] as? String)?.take(300) ?: (root["subtype"] as? String) ?: "unknown error"
            throw SummarizerException("Claude Code could not summarize: $detail")
        }
        (root["structured_output"] as? Map<*, *>)?.let { return MiniJson.write(it) }
        return root["result"] as? String ?: throw SummarizerException("Claude Code gave no summary.")
    }

    companion object {
        /** [arg] in double quotes, read back unchanged by the usual Windows rules (backslashes before a quote doubled). */
        fun windowsQuoted(arg: String): String {
            val out = StringBuilder("\"")
            var backslashes = 0
            for (c in arg) {
                when (c) {
                    '\\' -> backslashes++
                    '"' -> { out.append("\\".repeat(backslashes * 2 + 1)).append('"'); backslashes = 0 }
                    else -> { out.append("\\".repeat(backslashes)).append(c); backslashes = 0 }
                }
            }
            return out.append("\\".repeat(backslashes * 2)).append('"').toString()
        }
    }

    /** `claude` on the PATH, or where its installer puts it. */
    private fun findClaude(): File? {
        val windows = System.getProperty("os.name").lowercase().contains("win")
        val names = if (windows) listOf("claude.exe", "claude.cmd") else listOf("claude")
        val path = System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).filter { it.isNotBlank() }
        val home = System.getProperty("user.home")
        val known = listOf("$home/.local/bin", "$home/.claude/local", "/opt/homebrew/bin", "/usr/local/bin")
        return (path + known).asSequence().flatMap { dir -> names.asSequence().map { File(dir, it) } }.firstOrNull { it.isFile }
    }
}
