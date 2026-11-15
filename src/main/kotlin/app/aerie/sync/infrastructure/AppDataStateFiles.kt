package app.aerie.sync.infrastructure

import app.aerie.shared.files.AppData
import app.aerie.sync.application.StateFiles
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSnapshot
import app.aerie.sync.domain.SyncedFiles
import java.io.File
import java.net.InetAddress

/**
 * Adapter: Aerie's saved files in the app-data folder. A restore is staged in `sync/restore/` (the parts it replaces in
 * `parts.txt`, the files under `files/`) and moved into place by [applyStaged] when Aerie starts, before anything loads.
 */
class AppDataStateFiles(private val dir: File = AppData.dir) : StateFiles {
    private val staged = File(dir, "sync/restore")

    // Conversations waiting to be placed are not part of the snapshot: they are pushed as pieces, from Claude's folder.
    // (Their summaries are, in the conversations part.)
    override fun readAll(): Map<String, ByteArray> =
        syncedFiles().filter { (path, _) -> !path.startsWith("conversations/") }.associate { (path, file) -> path to file.readBytes() }

    override fun stage(parts: Set<SyncPart>, files: Map<String, ByteArray>) {
        val temp = File(dir, "sync/restore.tmp")
        temp.deleteRecursively()
        files.forEach { (path, bytes) ->
            require(SyncSnapshot.isSafe(path)) { "unsafe path in snapshot: $path" }
            File(temp, "files/$path").apply { parentFile.mkdirs(); writeBytes(bytes); private() }
        }
        File(temp, "parts.txt").apply { parentFile.mkdirs(); writeText(parts.joinToString("\n") { it.name }) }
        staged.deleteRecursively()
        if (!temp.renameTo(staged)) throw java.io.IOException("could not move the restore into ${staged.path}")
    }

    /** Moves a staged restore into place: each part it holds replaces this computer's files of that part. */
    fun applyStaged(): Boolean {
        val partsFile = File(staged, "parts.txt")
        if (!partsFile.isFile) return false
        val parts = partsFile.readLines().mapNotNull { name -> SyncPart.entries.firstOrNull { it.name == name.trim() } }.toSet()
        syncedFiles().filter { (path, _) -> SyncedFiles.partOf(path) in parts }.forEach { (_, file) -> file.delete() }
        val root = File(staged, "files")
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            if (SyncSnapshot.isSafe(path) && SyncedFiles.partOf(path) in parts) {
                File(dir, path).apply { parentFile.mkdirs(); file.copyTo(this, overwrite = true); private() }
            }
        }
        staged.deleteRecursively()
        return true
    }

    override fun hasStaged(): Boolean = File(staged, "parts.txt").isFile

    override fun home(): HomeRewrite.Home = HomeRewrite.Home(System.getProperty("user.home"), File.separatorChar, dir.absolutePath)

    override fun machine(): String =
        System.getenv("COMPUTERNAME")
            ?: runCatching { InetAddress.getLocalHost().hostName.removeSuffix(".local") }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: System.getProperty("os.name")

    private fun syncedFiles(): List<Pair<String, File>> {
        if (!dir.isDirectory) return emptyList()
        return dir.walkTopDown()
            .onEnter { it == dir || it.name != "sync" || it.parentFile != dir } // never the sync folder itself
            .filter { it.isFile }
            .map { it.relativeTo(dir).invariantSeparatorsPath to it }
            .filter { (path, _) -> SyncedFiles.isSynced(path) }
            .toList()
    }

    // Terminal output and the project list (MCP headers, environment) may be private: only the user may read them.
    private fun File.private() {
        setReadable(false, false)
        setReadable(true, true)
    }
}
