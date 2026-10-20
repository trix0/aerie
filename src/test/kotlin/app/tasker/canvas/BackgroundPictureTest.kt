package app.tasker.canvas

import app.tasker.canvas.application.BackgroundPictures
import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.application.SetCanvasPicture
import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.infrastructure.FileBackgroundPictures
import app.tasker.projects.application.ProjectRepository
import app.tasker.projects.application.ProjectStore
import app.tasker.projects.domain.ProjectList
import app.tasker.shared.events.EventBus
import app.tasker.shared.kernel.ProjectId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackgroundPictureTest {
    private class MemoryRepository : ProjectRepository {
        var saved: ProjectList? = null
        val canvases = HashMap<ProjectId, Canvas>()
        override fun load() = saved
        override fun save(projects: ProjectList) { saved = projects }
        override fun canvasOf(id: ProjectId) = object : CanvasRepository {
            override fun load() = canvases[id]
            override fun save(canvas: Canvas) { canvases[id] = canvas }
        }
    }

    private class FakePictures : BackgroundPictures {
        val deleted = mutableListOf<String>()
        private var next = 0
        override fun import(path: String) = if (path.endsWith(".png")) "bg_${next++}" else null
        override fun file(name: String): File? = null
        override fun delete(name: String) { deleted += name }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val store = ProjectStore(MemoryRepository(), EventBus(), scope)
    private val pictures = FakePictures()
    private val setPicture = SetCanvasPicture(store, pictures)
    private val dir = Files.createTempDirectory("tasker-pictures").toFile()

    @AfterTest fun cleanUp() {
        scope.cancel()
        dir.deleteRecursively()
    }

    private fun background() = store.active.canvas.value.background

    @Test fun `a picture replaces the one before, which is deleted, and can be removed`() {
        assertEquals(SetCanvasPicture.Result.Set, setPicture("a.png"))
        assertEquals("bg_0", background().picture)
        setPicture("b.png")
        assertEquals("bg_1", background().picture)
        assertEquals(listOf("bg_0"), pictures.deleted)
        setPicture(null)
        assertNull(background().picture)
        assertEquals(listOf("bg_0", "bg_1"), pictures.deleted)
    }

    @Test fun `a file that is not a picture changes nothing`() {
        assertEquals(SetCanvasPicture.Result.NotAPicture, setPicture("notes.txt"))
        assertNull(background().picture)
    }

    @Test fun `the store keeps a copy of real pictures only, under its own names`() {
        val png = File(dir, "photo.png").also { ImageIO.write(BufferedImage(4, 3, BufferedImage.TYPE_INT_RGB), "png", it) }
        val fake = File(dir, "fake.png").apply { writeText("not a picture") }
        val files = FileBackgroundPictures(File(dir, "backgrounds"))

        val name = assertNotNull(files.import(png.path))
        png.delete()
        assertTrue(files.file(name)!!.isFile)
        assertNull(files.import(fake.path))
        assertNull(files.file("../photo.png"))
        files.delete(name)
        assertFalse(File(dir, "backgrounds/$name").exists())
    }
}
