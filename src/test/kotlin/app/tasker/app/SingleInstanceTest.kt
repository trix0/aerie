package app.tasker.app

import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SingleInstanceTest {
    private val dir = Files.createTempDirectory("tasker-instance").toFile()

    @AfterTest fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test fun `a second launch is refused and wakes the first`() {
        val first = assertNotNull(SingleInstance.acquire(dir))
        val woken = CountDownLatch(1)
        first.listenForWakeUps { woken.countDown() }

        assertNull(SingleInstance.acquire(dir))
        assertTrue(woken.await(10, TimeUnit.SECONDS), "the first instance was not woken up")
        first.release()
    }

    @Test fun `the lock is free again after release`() {
        assertNotNull(SingleInstance.acquire(dir)).release()
        val again = assertNotNull(SingleInstance.acquire(dir))
        again.release()
        assertTrue(File(dir, "instance.lock").exists())
    }
}
