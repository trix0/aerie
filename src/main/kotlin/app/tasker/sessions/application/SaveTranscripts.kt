package app.tasker.sessions.application

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Use case: keep what every terminal shows, so it is there again after Tasker restarts (above the new prompt). Runs
 * every minute (in case Tasker is killed) and when Tasker quits.
 */
class SaveTranscripts(private val registry: SessionRegistry, private val transcripts: Transcripts) {
    operator fun invoke() {
        registry.all().forEach { handle ->
            val terminal = handle.terminal ?: return@forEach
            try {
                transcripts.save(handle.id, terminal.transcript(MAX_LINES))
            } catch (e: Exception) {
                System.err.println("Tasker: could not save the output of ${handle.id.value}: ${e.message}")
            }
        }
    }

    fun attach(scope: CoroutineScope) = scope.launch(Dispatchers.IO) {
        while (isActive) {
            delay(INTERVAL_MILLIS)
            invoke()
        }
    }

    private companion object {
        const val MAX_LINES = 3_000
        const val INTERVAL_MILLIS = 60_000L
    }
}
