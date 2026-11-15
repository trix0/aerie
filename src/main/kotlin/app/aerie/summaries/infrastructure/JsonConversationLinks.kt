package app.aerie.summaries.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.application.ConversationLinks
import java.io.File

/** Adapter: `summaries/links.json` in the app-data folder, terminal id → the conversation it was last seen writing. */
class JsonConversationLinks(private val file: File = File(AppData.dir, "summaries/links.json")) : ConversationLinks {
    private val links: MutableMap<String, String> by lazy {
        val m = runCatching { MiniJson.parse(file.readText()) }.getOrNull() as? Map<*, *>
        m.orEmpty().entries.mapNotNull { (k, v) -> (k as? String)?.let { key -> (v as? String)?.let { key to it } } }.toMap().toMutableMap()
    }

    @Synchronized
    override fun of(terminal: TerminalId): String? = links[terminal.value]

    @Synchronized
    override fun remember(terminal: TerminalId, conversation: String) {
        links[terminal.value] = conversation
        runCatching {
            file.parentFile.mkdirs()
            val temp = File(file.parentFile, file.name + ".tmp")
            temp.writeText(MiniJson.write(links))
            if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
        }
    }
}
