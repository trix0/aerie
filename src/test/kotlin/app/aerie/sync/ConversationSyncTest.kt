package app.aerie.sync

import app.aerie.git.infrastructure.GitCliWorktrees
import app.aerie.shared.kernel.Clock
import app.aerie.sync.application.ConnectSync
import app.aerie.sync.application.ConversationSync
import app.aerie.sync.application.PlaceConversations
import app.aerie.sync.application.PushState
import app.aerie.sync.application.RestoreState
import app.aerie.sync.application.SyncStore
import app.aerie.sync.application.UpdateSyncSettings
import app.aerie.sync.domain.ConversationPieces
import app.aerie.sync.domain.ConversationPieces.Plan
import app.aerie.sync.domain.ConversationText
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.PiecesThere
import app.aerie.sync.domain.PushedConversation
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.infrastructure.AesGcmSyncCipher
import app.aerie.sync.infrastructure.AppDataStateFiles
import app.aerie.sync.infrastructure.ClaudeConversationFiles
import app.aerie.sync.infrastructure.GitSyncRemote
import app.aerie.sync.infrastructure.JsonSyncSettingsRepository
import app.aerie.sync.infrastructure.ZipSnapshotCodec
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ConversationSyncTest {
    private val hashOf = ConversationSync::hashOf

    @Test fun `what was pushed of a conversation is saved as one line`() {
        val p = PushedConversation(120, "abc", 3, "def")
        assertEquals(p, PushedConversation.parse(p.encode()))
        assertNull(PushedConversation.parse("120:abc:3")) // an older record: not known, so compared again
        assertNull(PushedConversation.parse("x:abc:3:def"))
        assertNull(PushedConversation.parse(null))
    }

    @Test fun `a push appends what was added, and compares when the repository holds another version`() {
        val first = "a\nb\n".encodeToByteArray()
        val grown = "a\nb\nc\n".encodeToByteArray()
        val pushed = PushedConversation(first.size, hashOf(first, first.size), 2, "last")
        val there = PiecesThere(2, "last")
        assertEquals(Plan.Replace, ConversationPieces.plan(grown, pushed, null, hashOf))
        assertEquals(Plan.Unchanged, ConversationPieces.plan(first, pushed, there, hashOf))
        assertEquals(Plan.Append(first.size, 2), ConversationPieces.plan(grown, pushed, there, hashOf))
        // Another computer pushed since (more pieces, or another last one): compare instead of appending.
        assertEquals(Plan.Compare, ConversationPieces.plan(grown, pushed, PiecesThere(3, "theirs"), hashOf))
        assertEquals(Plan.Compare, ConversationPieces.plan(grown, pushed, PiecesThere(2, "theirs"), hashOf))
        assertEquals(Plan.Compare, ConversationPieces.plan(grown, null, there, hashOf))
        // The file no longer starts with what was pushed, or is shorter.
        assertEquals(Plan.Compare, ConversationPieces.plan("x\nb\nc\n".encodeToByteArray(), pushed, there, hashOf))
        assertEquals(Plan.Compare, ConversationPieces.plan("a\n".encodeToByteArray(), pushed, there, hashOf))
        // More entries wins; a tie keeps the repository's.
        assertTrue(ConversationPieces.keepsLocal(4, 3))
        assertFalse(ConversationPieces.keepsLocal(3, 3))
    }

    @Test fun `conversation text is read without changing what it does not touch`() {
        val text = "{\"cwd\":\"C:\\\\Users\\\\ana\\\\dev\\\\app\",\"n\":1.50,\"m\":\"say \\\"hi\\\" \\u00e9\"}\n{\"cwd\":\"other\"}\n{\"half\":"
        val bytes = text.encodeToByteArray()
        assertEquals("C:\\Users\\ana\\dev\\app", ConversationText.workingDirectory(bytes))
        assertEquals(2, ConversationText.entries(bytes))
        assertEquals(text.substringBeforeLast('\n') + "\n", ConversationText.complete(bytes).decodeToString())
        assertEquals("C--Users-ana-dev-app", ConversationText.folderName("C:\\Users\\ana\\dev\\app"))
        assertEquals("-Users-ana-my-app", ConversationText.folderName("/Users/ana/my.app"))

        // Paths move to the other computer's home; numbers, escapes and other strings keep their bytes.
        val rewrite = HomeRewrite(HomeRewrite.Home("C:\\Users\\ana", '\\'), HomeRewrite.Home("/Users/ana", '/'))
        val moved = ConversationText.rewritePaths(bytes, rewrite::rewrite).decodeToString()
        assertEquals("{\"cwd\":\"/Users/ana/dev/app\",\"n\":1.50,\"m\":\"say \\\"hi\\\" \\u00e9\"}\n{\"cwd\":\"other\"}\n{\"half\":", moved)
        assertEquals("/Users/ana/dev/app", ConversationText.workingDirectory(moved.encodeToByteArray()))
        // A "cwd" inside a string is not the field.
        assertEquals("real", ConversationText.workingDirectory("{\"m\":\"\\\"cwd\\\": \\\"x\\\"\",\"cwd\":\"real\"}\n".encodeToByteArray()))
    }

    @Test fun `conversations go through the repository in pieces and continue on the other computer`() {
        val git = GitCliWorktrees.findGit()
        val root = Files.createTempDirectory("aerie-sync-conversations").toFile()
        try {
            val bare = File(root, "remote.git")
            ProcessBuilder(git, "init", "--bare", "--quiet", bare.path).start().waitFor()
            val url = bare.absolutePath
            val cipher = AesGcmSyncCipher(iterations = 1_000)
            val codec = ZipSnapshotCodec()
            val work = File(root, "work").path.replace("\\", "\\\\")
            fun line(n: Int) = "{\"cwd\":\"$work\",\"n\":$n,\"text\":\"${"words ".repeat(50)}\"}\n"
            val id = "0f1e2d3c-aaaa-bbbb-cccc-000000000001"
            var ids = setOf(id)

            // Computer A: a conversation of one of its workspaces, pushed with the part ticked.
            val a = File(root, "a").apply { mkdirs() }
            File(a, "settings.json").writeText("""{"theme": "Dark"}""")
            val claudeA = File(root, "claude-a")
            val fileA = File(claudeA, "projects/somewhere/$id.jsonl").apply { parentFile.mkdirs(); writeText(line(1) + line(2)) }
            val storeA = SyncStore(JsonSyncSettingsRepository(a))
            val remoteA = GitSyncRemote(File(a, "sync/repo"), git)
            val syncA = ConversationSync(ClaudeConversationFiles(claudeA, a), codec, cipher) { ids }
            UpdateSyncSettings(storeA).run { setRepo(url); setPart(SyncPart.Conversations, true) }
            ConnectSync(storeA, remoteA, cipher)("pw".toCharArray())
            val pushA = PushState(storeA, AppDataStateFiles(a), codec, cipher, remoteA, Clock { 1000L }, syncA) {}
            assertEquals(1, pushA().conversations)
            assertEquals(1, remoteA.fetch(url, null)!!.conversations.getValue(id).size)
            assertEquals(0, pushA().conversations) // unchanged: nothing sent

            // A grows (Claude is still writing its last line): only the new complete entry is sent, as a second piece.
            fileA.appendText(line(3) + "{\"half")
            val second = pushA()
            assertEquals(1, second.conversations)
            assertTrue(second.conversationBytes < fileA.length() / 2)
            assertEquals(2, remoteA.fetch(url, null)!!.conversations.getValue(id).size)

            // Computer B restores, and at its next start the conversation is placed in the folder of its cwd.
            val b = File(root, "b").apply { mkdirs() }
            val claudeB = File(root, "claude-b")
            val storeB = SyncStore(JsonSyncSettingsRepository(b))
            val remoteB = GitSyncRemote(File(b, "sync/repo"), git)
            val syncB = ConversationSync(ClaudeConversationFiles(claudeB, b), codec, cipher) { ids }
            RestoreState(storeB, AppDataStateFiles(b), codec, cipher, remoteB, syncB)(url, null, "pw".toCharArray())
            assertTrue(SyncPart.Conversations in storeB.settings.value.parts)
            assertTrue(AppDataStateFiles(b).applyStaged())
            assertFalse(AppDataStateFiles(b).readAll().keys.any { it.startsWith("conversations/") }) // not in the snapshot
            assertEquals(1, PlaceConversations(ClaudeConversationFiles(claudeB, b))())
            val fileB = File(claudeB, "projects/${ConversationText.folderName(File(root, "work").path)}/$id.jsonl")
            assertEquals(line(1) + line(2) + line(3), fileB.readText())
            assertEquals(0, PlaceConversations(ClaudeConversationFiles(claudeB, b))()) // placed once

            // B continues it: its push appends to A's pieces.
            fileB.appendText(line(4))
            val pushB = PushState(storeB, AppDataStateFiles(b), codec, cipher, remoteB, Clock { 2000L }, syncB) {}
            assertEquals(1, pushB().conversations)
            assertEquals(3, remoteB.fetch(url, null)!!.conversations.getValue(id).size)

            // A is behind (3 entries against 4): its push keeps B's version.
            assertEquals(0, pushA().conversations)
            assertEquals(3, remoteA.fetch(url, null)!!.conversations.getValue(id).size)
            // A restoring again gets B's version.
            val c = File(root, "c")
            val syncC = ConversationSync(ClaudeConversationFiles(File(root, "claude-c"), c), codec, cipher) { ids }
            RestoreState(SyncStore(JsonSyncSettingsRepository(c)), AppDataStateFiles(c), codec, cipher, GitSyncRemote(File(c, "sync/repo"), git), syncC)(url, null, "pw".toCharArray())
            AppDataStateFiles(c).applyStaged()
            assertContentEquals((line(1) + line(2) + line(3) + line(4)).encodeToByteArray(), ClaudeConversationFiles(File(root, "claude-c"), c).waiting().getValue(id))

            // A workspace closed: its conversation leaves the repository. Unticked: all of them do.
            ids = emptySet()
            pushB()
            assertTrue(remoteB.fetch(url, null)!!.conversations.isEmpty())
            ids = setOf(id)
            pushB()
            assertEquals(1, remoteB.fetch(url, null)!!.conversations.size)
            UpdateSyncSettings(storeB).setPart(SyncPart.Conversations, false)
            pushB()
            assertTrue(remoteB.fetch(url, null)!!.conversations.isEmpty())
        } finally {
            root.deleteRecursively()
        }
    }
}
