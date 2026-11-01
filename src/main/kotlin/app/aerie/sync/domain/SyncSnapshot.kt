package app.aerie.sync.domain

import app.aerie.shared.json.MiniJson

/** Where a snapshot was made: when, on which computer, and that computer's home folder (to move paths from). */
data class SyncManifest(
    val format: Int,
    val createdAtMillis: Long,
    val machine: String,
    val home: HomeRewrite.Home,
    /** The parts it holds; a restore replaces these and leaves the others on the computer as they are. */
    val parts: Set<SyncPart>,
) {
    companion object {
        const val FORMAT = 1
    }
}

/** Aerie's saved state at one moment: the [SyncedFiles] of the manifest's parts, by path relative to the app-data folder. */
class SyncSnapshot(val manifest: SyncManifest, files: Map<String, ByteArray>) {
    val files: Map<String, ByteArray> = files.filterKeys { isSafe(it) && SyncedFiles.partOf(it) in manifest.parts }

    companion object {
        /** No way out of the app-data folder: no absolute paths, no "..", only '/' between folders. */
        fun isSafe(path: String): Boolean =
            path.isNotEmpty() && !path.startsWith("/") && '\\' !in path && ':' !in path && path.split('/').none { it.isEmpty() || it == "." || it == ".." }
    }

    /**
     * The files to write on this computer: paths under the snapshot's home folder are moved to [home] (see [HomeRewrite]).
     * A file whose paths cannot be read is kept as it was.
     */
    fun restoredFor(home: HomeRewrite.Home): Map<String, ByteArray> {
        val rewrite = HomeRewrite(manifest.home, home)
        if (!rewrite.changesAnything) return files
        return files.mapValues { (path, bytes) ->
            if (!SyncedFiles.holdsPaths(path)) return@mapValues bytes
            runCatching { MiniJson.write(rewrite.rewriteTree(MiniJson.parse(bytes.decodeToString()))).encodeToByteArray() }.getOrDefault(bytes)
        }
    }
}
