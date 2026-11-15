package app.aerie.git

import app.aerie.git.application.GitException
import app.aerie.git.domain.Checkout
import app.aerie.git.infrastructure.GitCliWorktrees
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs against real temporary repositories. Skipped (passes trivially) when git is not installed. */
class GitCliWorktreesTest {
    private val root = Files.createTempDirectory("aerie-git").toFile().canonicalFile
    private val repo = File(root, "shop")
    private val git = GitCliWorktrees()
    private val gitInstalled = runCatching { sh(root, "--version") }.isSuccess

    @AfterTest fun cleanUp() {
        root.deleteRecursively()
    }

    /** A repository whose main branch is called "trunk", with one commit. */
    private fun newRepo(dir: File = repo): File {
        dir.mkdirs()
        sh(dir, "init", "-q", "-b", "trunk")
        File(dir, "README.md").writeText("shop\n")
        commitAll(dir, "First commit")
        return dir
    }

    private fun commitAll(dir: File, message: String) {
        sh(dir, "add", "-A")
        sh(dir, "-c", "user.name=Test", "-c", "user.email=test@example.com", "commit", "-q", "-m", message)
    }

    private fun sh(dir: File, vararg args: String): String {
        val p = ProcessBuilder(listOf(GitCliWorktrees.findGit(), "-C", dir.path) + args).redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        check(p.waitFor() == 0) { "git ${args.joinToString(" ")} failed: $out" }
        return out
    }

    private fun worktree(name: String) = File(root, "shop.aerie-worktrees/$name").path

    @Test fun `finds the repository root from a subfolder`() {
        if (!gitInstalled) return
        newRepo()
        val sub = File(repo, "src/app").apply { mkdirs() }
        assertEquals(repo.canonicalPath, git.repoRoot(sub.path))
        assertNull(git.repoRoot(root.path))
        assertNull(git.repoRoot(File(root, "nope").path))
    }

    @Test fun `the default branch is never assumed to be main`() {
        if (!gitInstalled) return
        newRepo()
        assertEquals("trunk", git.defaultBranch(repo.path))
        // A clone takes the remote's default branch, even with another branch checked out.
        val clone = File(root, "clone")
        sh(root, "clone", "-q", repo.path, clone.path)
        sh(clone, "switch", "-q", "-c", "feature")
        assertEquals("trunk", git.defaultBranch(clone.path))
    }

    @Test fun `a repository without commits has no default branch`() {
        if (!gitInstalled) return
        repo.mkdirs()
        sh(repo, "init", "-q", "-b", "trunk")
        assertNull(git.defaultBranch(repo.path))
    }

    @Test fun `creates a worktree on a new branch from the base`() {
        if (!gitInstalled) return
        newRepo()
        git.addWorktree(repo.path, worktree("refund-api"), "aerie/refund-api", "trunk")
        assertTrue(File(worktree("refund-api"), "README.md").isFile)
        assertEquals("aerie/refund-api", sh(File(worktree("refund-api")), "branch", "--show-current").trim())
        assertEquals(listOf("aerie/refund-api", "trunk"), git.localBranches(repo.path).sorted())
    }

    @Test fun `a branch that already exists is refused with git's message`() {
        if (!gitInstalled) return
        newRepo()
        sh(repo, "branch", "aerie/taken")
        val e = assertFailsWith<GitException> { git.addWorktree(repo.path, worktree("taken"), "aerie/taken", "trunk") }
        assertTrue("already exists" in e.message!!, e.message)
    }

    @Test fun `an unknown base branch is refused`() {
        if (!gitInstalled) return
        newRepo()
        assertFailsWith<GitException> { git.addWorktree(repo.path, worktree("x"), "aerie/x", "main") }
    }

    @Test fun `a fresh worktree has nothing at risk`() {
        if (!gitInstalled) return
        newRepo()
        git.addWorktree(repo.path, worktree("a"), "aerie/a", "trunk")
        assertTrue(git.workAtRisk(repo.path, worktree("a"), "aerie/a").isEmpty)
    }

    @Test fun `uncommitted files and unsaved commits are reported`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        File(wt, "refund.kt").writeText("fun refund() = Unit\n")
        commitAll(wt, "Add refund")
        File(wt, "README.md").appendText("more\n")
        File(wt, "notes/todo.txt").apply { parentFile.mkdirs() }.writeText("x")

        val risk = git.workAtRisk(repo.path, wt.path, "aerie/a")
        assertEquals(setOf(" M README.md", "?? notes/todo.txt"), risk.uncommittedFiles.toSet())
        assertEquals(1, risk.unsavedCommits.size)
        assertTrue(risk.unsavedCommits.single().endsWith(" Add refund"))
    }

    @Test fun `commits that another branch also has are safe`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        File(wt, "refund.kt").writeText("x")
        commitAll(wt, "Add refund")
        sh(repo, "merge", "-q", "--ff-only", "aerie/a")
        assertTrue(git.workAtRisk(repo.path, wt.path, "aerie/a").isEmpty)
    }

    @Test fun `removing deletes the folder and the branch, even with uncommitted work`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        File(wt, "draft.txt").writeText("unsaved")
        git.removeWorktree(repo.path, wt.path)
        git.deleteBranch(repo.path, "aerie/a")
        assertFalse(wt.exists())
        assertEquals(listOf("trunk"), git.localBranches(repo.path))
    }

    @Test fun `removing works when the folder was already deleted by hand`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        wt.deleteRecursively()
        assertTrue(git.workAtRisk(repo.path, wt.path, "aerie/a").isEmpty)
        git.removeWorktree(repo.path, wt.path)
        git.deleteBranch(repo.path, "aerie/a")
        git.deleteBranch(repo.path, "aerie/a") // twice is fine
        assertEquals(listOf("trunk"), git.localBranches(repo.path))
    }

    @Test fun `removing finishes a removal that left an empty folder behind`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        // What a removal leaves when the folder itself was still in use: git forgot it, the empty folder stayed.
        git.removeWorktree(repo.path, wt.path)
        File(wt, "build/classes").mkdirs()
        assertTrue(git.workAtRisk(repo.path, wt.path, "aerie/a").isEmpty)
        git.removeWorktree(repo.path, wt.path)
        assertFalse(wt.exists())
        git.deleteBranch(repo.path, "aerie/a")
        assertEquals(listOf("trunk"), git.localBranches(repo.path))
    }

    @Test fun `an existing branch can be checked out again after its folder was deleted`() {
        if (!gitInstalled) return
        newRepo()
        val wt = File(worktree("a"))
        git.addWorktree(repo.path, wt.path, "aerie/a", "trunk")
        File(wt, "refund.kt").writeText("x")
        commitAll(wt, "Add refund")
        wt.deleteRecursively()

        git.checkoutWorktree(repo.path, wt.path, "aerie/a")
        assertTrue(File(wt, "refund.kt").isFile)
        assertEquals("aerie/a", sh(wt, "branch", "--show-current").trim())
        assertFailsWith<GitException> { git.checkoutWorktree(repo.path, worktree("b"), "aerie/nope") }
    }

    @Test fun `a checkout knows its top folder, branch and main repository`() {
        if (!gitInstalled) return
        newRepo()
        git.addWorktree(repo.path, worktree("a"), "aerie/a", "trunk")
        val sub = File(worktree("a"), "src").apply { mkdirs() }
        assertEquals(Checkout(File(worktree("a")).canonicalPath, "aerie/a", repo.canonicalPath), git.checkout(sub.path))
        assertEquals(Checkout(repo.canonicalPath, "trunk", repo.canonicalPath), git.checkout(repo.path))
        sh(repo, "checkout", "-q", "--detach")
        assertNull(git.checkout(repo.path)!!.branch)
        assertNull(git.checkout(root.path))
    }

    @Test fun `a clone on another computer knows its origin and continues a branch that is only on the remote`() {
        if (!gitInstalled) return
        newRepo()
        sh(repo, "branch", "aerie/fix")
        File(repo, "fix.txt").writeText("on the branch\n")
        sh(repo, "checkout", "-q", "aerie/fix")
        commitAll(repo, "Fix")
        sh(repo, "checkout", "-q", "trunk")
        assertNull(git.originUrl(repo.path))

        val clone = File(root, "home/Projects/shop")
        git.clone(repo.path, clone.path)
        assertEquals(repo.path, git.originUrl(clone.path))
        assertFalse("aerie/fix" in git.localBranches(clone.path))
        assertTrue(git.onOrigin(clone.path, "aerie/fix"))
        assertFalse(git.onOrigin(clone.path, "nope"))
        val again = File(root, "home/Projects/shop.aerie-worktrees/fix").path
        git.checkoutWorktree(clone.path, again, "aerie/fix")
        assertEquals("on the branch\n", File(again, "fix.txt").readText().replace("\r\n", "\n"))
        assertEquals("aerie/fix", git.checkout(again)!!.branch)
        assertFailsWith<GitException> { git.clone(repo.path, clone.path) } // not over an existing folder
    }
}
