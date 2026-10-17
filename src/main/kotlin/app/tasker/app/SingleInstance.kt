package app.tasker.app

import java.io.File
import java.io.RandomAccessFile
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.StandardWatchEventKinds
import java.util.concurrent.TimeUnit

/**
 * Makes sure only one Tasker runs per app-data folder (two would overwrite each other's saves).
 *
 * The first instance holds a lock on `instance.lock`. A second launch fails to get the lock, writes `wake-up`
 * and exits; the first instance watches the folder and brings its window forward when that file appears.
 */
class SingleInstance private constructor(
    private val dir: File,
    private val channel: FileChannel,
    private val lock: FileLock,
) {
    @Volatile private var watcher: Thread? = null

    /** Calls [onWakeUp] (on a background thread) whenever another launch asks this instance to show itself. */
    fun listenForWakeUps(onWakeUp: () -> Unit) {
        val service = FileSystems.getDefault().newWatchService()
        dir.toPath().register(service, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY)
        watcher = Thread({
            try {
                while (!Thread.currentThread().isInterrupted) {
                    val key = service.poll(1, TimeUnit.SECONDS) ?: continue
                    val woken = key.pollEvents().any { it.context().toString() == WAKE_FILE }
                    key.reset()
                    if (woken) {
                        File(dir, WAKE_FILE).delete()
                        onWakeUp()
                    }
                }
            } catch (_: InterruptedException) {
            } catch (_: ClosedWatchServiceException) {
            } finally {
                service.close()
            }
        }, "tasker-single-instance").apply { isDaemon = true; start() }
    }

    fun release() {
        watcher?.interrupt()
        runCatching { lock.release() }
        runCatching { channel.close() }
    }

    companion object {
        private const val LOCK_FILE = "instance.lock"
        private const val WAKE_FILE = "wake-up"

        /** The lock if this is the only Tasker, else null after asking the running one to come forward. */
        fun acquire(dir: File): SingleInstance? {
            dir.mkdirs()
            val channel = RandomAccessFile(File(dir, LOCK_FILE), "rw").channel
            val lock = try {
                channel.tryLock()
            } catch (_: Exception) {
                null
            }
            if (lock == null) {
                channel.close()
                File(dir, WAKE_FILE).writeText(System.currentTimeMillis().toString())
                return null
            }
            File(dir, WAKE_FILE).delete()
            return SingleInstance(dir, channel, lock)
        }
    }
}
