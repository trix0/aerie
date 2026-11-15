package app.aerie.sync.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import app.aerie.sync.application.SyncSettingsRepository
import app.aerie.sync.domain.SyncKey
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import java.io.File
import java.util.Base64

/** Adapter: `sync/settings.json` in the app-data folder, readable by the user only (it holds the key). Never synced. */
class JsonSyncSettingsRepository(dir: File = AppData.dir) : SyncSettingsRepository {
    private val file = File(dir, "sync/settings.json")

    override fun load(): SyncSettings {
        if (!file.isFile) return SyncSettings()
        val m = MiniJson.parse(file.readText()) as Map<*, *>
        val key = (m["key"] as? Map<*, *>)?.let {
            SyncKey(decode(it["salt"]), (it["iterations"] as Number).toInt(), decode(it["secret"]))
        }
        return SyncSettings(
            repoUrl = m["repo"] as? String,
            branch = m["branch"] as? String,
            parts = (m["parts"] as? List<*>)?.mapNotNull { name -> SyncPart.entries.firstOrNull { it.name == name } }?.toSet()
                ?: SyncSettings.DEFAULT_PARTS,
            key = key,
            lastPushMillis = (m["lastPush"] as? Number)?.toLong(),
            pushedConversations = (m["pushedConversations"] as? Map<*, *>).orEmpty().entries.associate { (k, v) -> k.toString() to v.toString() },
        )
    }

    override fun save(settings: SyncSettings) {
        file.parentFile.mkdirs()
        val text = MiniJson.write(
            mapOf(
                "repo" to settings.repoUrl,
                "branch" to settings.branch,
                "parts" to SyncPart.entries.filter { it in settings.parts }.map { it.name },
                "key" to settings.key?.let { mapOf("salt" to encode(it.salt), "iterations" to it.iterations, "secret" to encode(it.secret)) },
                "lastPush" to settings.lastPushMillis,
                "pushedConversations" to settings.pushedConversations,
            ),
        )
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText("")
        temp.setReadable(false, false)
        temp.setReadable(true, true)
        temp.writeText(text)
        java.nio.file.Files.move(
            temp.toPath(), file.toPath(),
            java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
        )
    }

    private fun encode(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)
    private fun decode(value: Any?) = Base64.getDecoder().decode(value as String)
}
