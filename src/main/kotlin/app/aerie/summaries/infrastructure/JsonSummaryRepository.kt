package app.aerie.summaries.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.summaries.application.SummaryRepository
import app.aerie.summaries.domain.Summary
import app.aerie.summaries.domain.SummaryPoint
import java.io.File

/** Adapter: summaries as `summaries/<conversation id>.json` in the app-data folder (synced with the conversations). */
class JsonSummaryRepository(private val dir: File = File(AppData.dir, "summaries")) : SummaryRepository {
    override fun load(conversationId: String): Summary? {
        val file = fileOf(conversationId) ?: return null
        if (!file.isFile) return null
        val m = runCatching { MiniJson.parse(file.readText()) }.getOrNull() as? Map<*, *> ?: return null
        return Summary(
            points = (m["points"] as? List<*>).orEmpty().mapNotNull { raw ->
                val p = raw as? Map<*, *> ?: return@mapNotNull null
                val text = p["text"] as? String ?: return@mapNotNull null
                SummaryPoint(text, (p["entries"] as? List<*>).orEmpty().filterIsInstance<String>())
            },
            coveredUpTo = m["coveredUpTo"] as? String,
            madeAtMillis = (m["madeAt"] as? Number)?.toLong(),
            keep = m["keep"] == true,
            focus = (m["focus"] as? String)?.takeIf { it.isNotBlank() },
        )
    }

    override fun save(conversationId: String, summary: Summary) {
        val file = fileOf(conversationId) ?: return
        dir.mkdirs()
        val temp = File(dir, file.name + ".tmp")
        temp.writeText(
            MiniJson.write(
                mapOf(
                    "points" to summary.points.map { mapOf("text" to it.text, "entries" to it.entries) },
                    "coveredUpTo" to summary.coveredUpTo,
                    "madeAt" to summary.madeAtMillis,
                    "keep" to summary.keep,
                    "focus" to summary.focus,
                ),
            ),
        )
        if (!temp.renameTo(file)) { file.delete(); temp.renameTo(file) }
    }

    private fun fileOf(id: String): File? = File(dir, "$id.json").takeIf { SAFE_ID.matches(id) }

    private companion object {
        val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
    }
}
