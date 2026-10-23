package app.aerie.git.infrastructure

import app.aerie.git.application.DeletionLog
import app.aerie.shared.files.AppData
import app.aerie.shared.kernel.Clock
import java.io.File
import java.time.Instant

/**
 * Adapter: appends one line per deletion to `deletions.log` in the app-data folder (UTC time stamps in ISO form).
 * Never fails the deletion it records: a log that cannot be written is reported on stderr.
 */
class FileDeletionLog(
    private val file: File = File(AppData.dir, "deletions.log"),
    private val clock: Clock = Clock.System,
) : DeletionLog {
    @Synchronized
    override fun deleted(what: String, reason: String) {
        val line = "${Instant.ofEpochMilli(clock.nowMillis())}  $what  ($reason)"
        try {
            file.parentFile?.mkdirs()
            file.appendText(line + System.lineSeparator())
        } catch (e: Exception) {
            System.err.println("Aerie: could not write ${file.path}: ${e.message}. Deleted: $line")
        }
    }
}
