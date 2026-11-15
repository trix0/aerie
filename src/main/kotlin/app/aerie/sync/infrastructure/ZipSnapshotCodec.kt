package app.aerie.sync.infrastructure

import app.aerie.shared.json.MiniJson
import app.aerie.sync.application.SnapshotCodec
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSnapshot
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Adapter: a snapshot as a zip with `manifest.json` and the files under `files/`. Compressed before it is encrypted. */
class ZipSnapshotCodec : SnapshotCodec {
    override fun encode(snapshot: SyncSnapshot): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(MANIFEST))
            zip.write(MiniJson.write(manifestMap(snapshot.manifest)).encodeToByteArray())
            zip.closeEntry()
            snapshot.files.toSortedMap().forEach { (path, bytes) ->
                zip.putNextEntry(ZipEntry(FILES + path))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    override fun decode(bytes: ByteArray): SyncSnapshot {
        var manifest: SyncManifest? = null
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val content = zip.readBytes()
                total += content.size
                require(total <= MAX_UNPACKED) { "the snapshot unpacks to more than ${MAX_UNPACKED / (1 shl 20)} MB" }
                when {
                    entry.name == MANIFEST -> manifest = manifestOf(MiniJson.parse(content.decodeToString()) as Map<*, *>)
                    entry.name.startsWith(FILES) -> files[entry.name.removePrefix(FILES)] = content
                }
            }
        }
        // SyncSnapshot keeps only safe paths of the parts it lists.
        return SyncSnapshot(manifest ?: error("the snapshot has no manifest"), files)
    }

    private fun manifestMap(m: SyncManifest) = mapOf(
        "format" to m.format,
        "createdAt" to m.createdAtMillis,
        "machine" to m.machine,
        "home" to m.home.path,
        "separator" to m.home.separator.toString(),
        "appData" to m.home.appData,
        "parts" to m.parts.map { it.name },
    )

    private fun manifestOf(m: Map<*, *>) = SyncManifest(
        format = (m["format"] as Number).toInt(),
        createdAtMillis = (m["createdAt"] as Number).toLong(),
        machine = m["machine"] as? String ?: "",
        home = HomeRewrite.Home(m["home"] as String, (m["separator"] as? String)?.firstOrNull() ?: '/', m["appData"] as? String),
        parts = (m["parts"] as? List<*>).orEmpty().mapNotNull { name -> SyncPart.entries.firstOrNull { it.name == name } }.toSet(),
    )

    private companion object {
        const val MANIFEST = "manifest.json"
        const val FILES = "files/"
        const val MAX_UNPACKED = 512L shl 20
    }
}
