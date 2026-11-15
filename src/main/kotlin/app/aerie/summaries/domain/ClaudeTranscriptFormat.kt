package app.aerie.summaries.domain

import app.aerie.shared.json.MiniJson

/**
 * Claude Code's conversation files, read into [TranscriptItem]s: one JSON object per line. `user` and `assistant`
 * lines hold a `message` whose content is text or blocks (`text`, `thinking`, `tool_use`, `tool_result`, `image`);
 * everything else (titles, modes, attachments, API bookkeeping) is skipped. The format is Claude Code's own and
 * changes, so this is tolerant: unknown kinds and fields are ignored, and a line that cannot be read gives nothing.
 */
object ClaudeTranscriptFormat {
    /** The items of one line of the file. */
    fun parseLine(line: String): List<TranscriptItem> {
        if (line.isBlank()) return emptyList()
        val root = runCatching { MiniJson.parse(line) }.getOrNull() as? Map<*, *> ?: return emptyList()
        val type = root["type"] as? String ?: return emptyList()
        if (type != "user" && type != "assistant") return emptyList()
        if (root["isMeta"] == true) return emptyList()
        val uuid = root["uuid"] as? String ?: return emptyList()
        val timestamp = root["timestamp"] as? String
        val subAgent = root["isSidechain"] == true
        val message = root["message"] as? Map<*, *> ?: return emptyList()
        val blocks: List<Any?> = when (val content = message["content"]) {
            is String -> listOf(mapOf("type" to "text", "text" to content))
            is List<*> -> content
            else -> return emptyList()
        }
        val items = ArrayList<TranscriptItem>()
        blocks.forEachIndexed { i, raw ->
            val block = raw as? Map<*, *> ?: return@forEachIndexed
            val id = "$uuid#$i"
            fun entry(e: TranscriptEntry) = items.add(TranscriptItem.Entry(e.copy(timestamp = timestamp, subAgent = subAgent)))
            when (block["type"]) {
                "text" -> {
                    val text = (block["text"] as? String).orEmpty()
                    if (type == "user") userText(id, text)?.let(::entry)
                    else text.trim().takeIf { it.isNotEmpty() }?.let { entry(TranscriptEntry(id, EntryKind.Answer, it)) }
                }
                "image" -> if (type == "user") entry(TranscriptEntry(id, EntryKind.Prompt, "[image]"))
                "tool_use" -> toolCall(id, block)?.let(::entry)
                "tool_result" -> {
                    val toolUseId = block["tool_use_id"] as? String ?: return@forEachIndexed
                    items += TranscriptItem.Result(toolUseId, ToolOutcome(resultText(block["content"]), block["is_error"] == true))
                }
                // thinking, redacted thinking, documents…: not shown
            }
        }
        return items
    }

    /** A user's text: a prompt, a slash command, an interruption, or Claude Code's own notes (null: not shown). */
    private fun userText(id: String, raw: String): TranscriptEntry? {
        val text = SYSTEM_REMINDER.replace(raw, "").trim()
        if (text.isEmpty()) return null
        if (text.startsWith("[Request interrupted")) return TranscriptEntry(id, EntryKind.Interrupted, "Interrupted by the user")
        COMMAND_NAME.find(text)?.let { m ->
            val args = COMMAND_ARGS.find(text)?.groupValues?.get(1)?.trim().orEmpty()
            val name = m.groupValues[1].trim().let { if (it.startsWith("/")) it else "/$it" }
            return TranscriptEntry(id, EntryKind.Prompt, if (args.isEmpty()) name else "$name $args")
        }
        BASH_INPUT.find(text)?.let { m -> return TranscriptEntry(id, EntryKind.Prompt, "! " + m.groupValues[1].trim()) }
        // The output of a slash command and other notes Claude Code adds for itself.
        if (NOTE.containsMatchIn(text.take(40))) return null
        return TranscriptEntry(id, EntryKind.Prompt, text)
    }

    private fun toolCall(id: String, block: Map<*, *>): TranscriptEntry? {
        val name = block["name"] as? String ?: return null
        val input = block["input"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val useId = block["id"] as? String
        fun str(key: String) = (input[key] as? String)?.trim()?.takeIf { it.isNotEmpty() }
        if (name == "AskUserQuestion") {
            val questions = (input["questions"] as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.get("question") as? String }
            return TranscriptEntry(id, EntryKind.Question, questions.joinToString("\n").ifEmpty { "Asked a question" }, name, toolUseId = useId)
        }
        val target = when (name) {
            "Edit", "Write", "MultiEdit", "Read" -> str("file_path")
            "NotebookEdit" -> str("notebook_path")
            "Bash", "PowerShell" -> str("command")
            "Grep", "Glob" -> str("pattern")
            "WebFetch" -> str("url")
            "WebSearch" -> str("query")
            "Task", "Agent" -> str("description")
            else -> input.values.firstOrNull { it is String && it.isNotBlank() } as? String
        }
        val text = when (name) {
            "Bash", "PowerShell" -> "$ " + (target?.lineSequence()?.firstOrNull().orEmpty())
            "TodoWrite" -> "Updated the to-do list"
            else -> if (target != null) "$name ${target.lineSequence().first()}" else name
        }
        return TranscriptEntry(id, EntryKind.ToolCall, text, name, target, toolUseId = useId)
    }

    private fun resultText(content: Any?): String {
        val text = when (content) {
            is String -> content
            is List<*> -> content.mapNotNull { (it as? Map<*, *>)?.let { b -> b["text"] as? String } }.joinToString("\n")
            else -> ""
        }
        return if (text.length > MAX_OUTPUT) text.take(MAX_OUTPUT) + "\n…" else text
    }

    private const val MAX_OUTPUT = 4000
    private val SYSTEM_REMINDER = Regex("<system-reminder>.*?</system-reminder>", RegexOption.DOT_MATCHES_ALL)
    private val COMMAND_NAME = Regex("<command-name>(.*?)</command-name>", RegexOption.DOT_MATCHES_ALL)
    private val COMMAND_ARGS = Regex("<command-args>(.*?)</command-args>", RegexOption.DOT_MATCHES_ALL)
    private val BASH_INPUT = Regex("^<bash-input>(.*?)</bash-input>", RegexOption.DOT_MATCHES_ALL)
    private val NOTE =Regex("^<(local-command-[a-z]+|command-message|bash-[a-z]+|user-memory-input)>")
}
