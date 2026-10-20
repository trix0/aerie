package app.tasker.workspaces

import app.tasker.projects.domain.WorktreeCopies
import app.tasker.workspaces.application.CopyIntoWorktree
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class WorktreeCopiesTest {
    @Test fun `entries are cleaned up`() {
        val result = WorktreeCopies.clean(listOf(" .env ", "./config\\local.json", "", ".env", "certs/"))
        assertEquals(WorktreeCopies.Result.Cleaned(listOf(".env", "config/local.json", "certs")), result)
    }

    @Test fun `entries outside the repository or with wildcards in folders are refused`() {
        assertIs<WorktreeCopies.Result.Refused>(WorktreeCopies.clean(listOf("../secrets.env")))
        assertIs<WorktreeCopies.Result.Refused>(WorktreeCopies.clean(listOf("/etc/hosts")))
        assertIs<WorktreeCopies.Result.Refused>(WorktreeCopies.clean(listOf("C:\\Users\\me\\.env")))
        assertIs<WorktreeCopies.Result.Refused>(WorktreeCopies.clean(listOf("*/local.json")))
    }

    @Test fun `wildcards match names`() {
        assertTrue(WorktreeCopies.matches(".env*", ".env.local"))
        assertTrue(WorktreeCopies.matches("?.txt", "a.txt"))
        assertFalse(WorktreeCopies.matches("*.json", "settings.json.bak"))
    }

    private val root = Files.createTempDirectory("tasker-copies").toFile()
    private val repo = File(root, "repo").apply { mkdirs() }
    private val worktree = File(root, "worktree").apply { mkdirs() }

    @AfterTest fun cleanUp() {
        root.deleteRecursively()
    }

    private fun write(dir: File, path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }

    @Test fun `files, folders and matches are copied, files already in the worktree are kept`() {
        write(repo, ".env", "SECRET=1")
        write(repo, ".env.local", "LOCAL=1")
        write(repo, "certs/dev/key.pem", "key")
        write(repo, "README.md", "repo")
        write(worktree, "README.md", "worktree")
        write(repo, ".git/config", "git")

        val problems = CopyIntoWorktree.run(repo, worktree, listOf(".env*", "certs", "README.md", "missing.txt", ".gi?"))

        assertEquals(emptyList(), problems)
        assertEquals("SECRET=1", File(worktree, ".env").readText())
        assertEquals("LOCAL=1", File(worktree, ".env.local").readText())
        assertEquals("key", File(worktree, "certs/dev/key.pem").readText())
        assertEquals("worktree", File(worktree, "README.md").readText())
        assertFalse(File(worktree, ".git").exists())
    }
}
