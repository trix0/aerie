package app.aerie.sync

import app.aerie.git.infrastructure.GitCliWorktrees
import app.aerie.shared.kernel.Clock
import app.aerie.sync.application.ChangeSyncPassword
import app.aerie.sync.application.ConnectSync
import app.aerie.sync.application.OpenSyncRepository
import app.aerie.sync.application.PushState
import app.aerie.sync.application.RestoreState
import app.aerie.sync.application.SyncException
import app.aerie.sync.application.SyncStore
import app.aerie.sync.application.UpdateSyncSettings
import app.aerie.sync.application.WrongPassword
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSnapshot
import app.aerie.sync.infrastructure.AesGcmSyncCipher
import app.aerie.sync.infrastructure.AppDataStateFiles
import app.aerie.sync.infrastructure.GitSyncRemote
import app.aerie.sync.infrastructure.JsonSyncSettingsRepository
import app.aerie.sync.infrastructure.ZipSnapshotCodec
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncInfrastructureTest {
    private val cipher = AesGcmSyncCipher(iterations = 1_000) // fast in tests; real use has 600 000
    private val home = HomeRewrite.Home(System.getProperty("user.home"), File.separatorChar)

    @Test fun `sealed bytes open with the same password only`() {
        val key = cipher.newKey("secret".toCharArray())
        val sealed = cipher.seal(key, "hello".encodeToByteArray())
        assertFalse(sealed.decodeToString().contains("hello"))
        assertContentEquals("hello".encodeToByteArray(), cipher.open(cipher.keyFor("secret".toCharArray(), sealed), sealed))
        assertFailsWith<WrongPassword> { cipher.open(cipher.keyFor("wrong".toCharArray(), sealed), sealed) }
        // A changed byte anywhere (header included) is noticed.
        val tampered = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertFailsWith<WrongPassword> { cipher.open(key, tampered) }
        assertFailsWith<SyncException> { cipher.keyFor("x".toCharArray(), "not ours".encodeToByteArray()) }
    }

    @Test fun `a snapshot goes through the zip unchanged`() {
        val snapshot = SyncSnapshot(
            SyncManifest(1, 42, "pc", home, setOf(SyncPart.Projects, SyncPart.Scrollback)),
            mapOf("projects/index.json" to "{}".encodeToByteArray(), "transcripts/t_1.txt" to "out".encodeToByteArray()),
        )
        val back = ZipSnapshotCodec().decode(ZipSnapshotCodec().encode(snapshot))
        assertEquals(snapshot.manifest, back.manifest)
        assertEquals(snapshot.files.keys, back.files.keys)
        assertContentEquals("out".encodeToByteArray(), back.files.getValue("transcripts/t_1.txt"))
    }

    @Test fun `a staged restore replaces only its parts at the next start`() {
        val dir = Files.createTempDirectory("aerie-state").toFile()
        try {
            File(dir, "transcripts").mkdirs()
            File(dir, "transcripts/old.txt").writeText("old")
            File(dir, "settings.json").writeText("local")
            File(dir, "api-token").writeText("token")
            val files = AppDataStateFiles(dir)
            files.stage(setOf(SyncPart.Scrollback), mapOf("transcripts/new.txt" to "new".encodeToByteArray()))
            assertTrue(files.hasStaged())
            assertTrue(files.applyStaged())
            assertFalse(File(dir, "transcripts/old.txt").exists())
            assertEquals("new", File(dir, "transcripts/new.txt").readText())
            assertEquals("local", File(dir, "settings.json").readText())
            assertEquals("token", File(dir, "api-token").readText())
            assertFalse(files.hasStaged())
            assertEquals(setOf("transcripts/new.txt", "settings.json"), files.readAll().keys)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun `push on one computer, restore on another, through a git repository`() {
        val git = GitCliWorktrees.findGit()
        val root = Files.createTempDirectory("aerie-sync").toFile()
        try {
            val bare = File(root, "remote.git")
            ProcessBuilder(git, "init", "--bare", "--quiet", bare.path).start().waitFor()
            val url = bare.absolutePath

            // Computer A: some state, connected and pushed.
            val a = File(root, "a").apply { mkdirs() }
            File(a, "projects/p_1").mkdirs()
            File(a, "projects/index.json").writeText("""{"schemaVersion": 1}""")
            File(a, "projects/p_1/canvas.json").writeText("""{"cwd": "x"}""")
            File(a, "transcripts").mkdirs()
            File(a, "transcripts/t_1.txt").writeText("scrollback")
            File(a, "settings.json").writeText("""{"theme": "Dark"}""")
            File(a, "api-token").writeText("secret token")
            val storeA = SyncStore(JsonSyncSettingsRepository(a))
            val remoteA = GitSyncRemote(File(a, "sync/repo"), git)
            UpdateSyncSettings(storeA).run { setRepo(url); setPart(SyncPart.Settings, false) }
            assertFalse(ConnectSync(storeA, remoteA, cipher)("pw".toCharArray()))
            var saved = false
            val push = PushState(storeA, AppDataStateFiles(a), ZipSnapshotCodec(), cipher, remoteA, Clock { 1000L }) { saved = true }
            push()
            assertTrue(saved)
            push() // a second push on top of the first
            assertEquals(1000L, SyncStore(JsonSyncSettingsRepository(a)).settings.value.lastPushMillis)

            // Computer B: wrong password first, then the right one.
            val b = File(root, "b").apply { mkdirs() }
            File(b, "settings.json").writeText("""{"theme": "Light"}""")
            val storeB = SyncStore(JsonSyncSettingsRepository(b))
            val restore = RestoreState(storeB, AppDataStateFiles(b), ZipSnapshotCodec(), cipher, GitSyncRemote(File(b, "sync/repo"), git))
            assertFailsWith<WrongPassword> { restore(url, null, "nope".toCharArray()) }
            val manifest = restore(url, null, "pw".toCharArray())
            assertEquals(SyncPart.entries.toSet() - SyncPart.Settings - SyncPart.Conversations, manifest.parts)
            assertTrue(storeB.settings.value.connected)
            assertTrue(AppDataStateFiles(b).applyStaged())
            assertEquals("scrollback", File(b, "transcripts/t_1.txt").readText())
            assertTrue(File(b, "projects/p_1/canvas.json").isFile)
            assertEquals("""{"theme": "Light"}""", File(b, "settings.json").readText()) // not ticked on A: kept
            assertFalse(File(b, "api-token").exists())

            // B can connect to the same repository with its password, and not with another.
            val storeC = SyncStore(JsonSyncSettingsRepository(File(root, "c")))
            UpdateSyncSettings(storeC).setRepo(url)
            assertFailsWith<WrongPassword> { ConnectSync(storeC, GitSyncRemote(File(root, "c/sync/repo"), git), cipher)("bad".toCharArray()) }
            assertTrue(ConnectSync(storeC, GitSyncRemote(File(root, "c/sync/repo"), git), cipher)("pw".toCharArray()))

            // A changes the password without the old one; B (old key) may not push over it and is disconnected.
            ChangeSyncPassword(storeA, cipher, push)("new pw".toCharArray())
            val pushB = PushState(storeB, AppDataStateFiles(b), ZipSnapshotCodec(), cipher, GitSyncRemote(File(b, "sync/repo"), git), Clock { 2000L }) {}
            assertFailsWith<SyncException> { pushB() }
            assertFalse(storeB.settings.value.connected)
            push() // A keeps pushing with the new key
            val storeD = SyncStore(JsonSyncSettingsRepository(File(root, "d")))
            UpdateSyncSettings(storeD).setRepo(url)
            val connectD = ConnectSync(storeD, GitSyncRemote(File(root, "d/sync/repo"), git), cipher)
            assertFailsWith<WrongPassword> { connectD("pw".toCharArray()) }
            assertTrue(connectD("new pw".toCharArray()))
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun `pushes go to the chosen branch, created on the first push, and restore reads from it`() {
        val git = GitCliWorktrees.findGit()
        val root = Files.createTempDirectory("aerie-sync-branch").toFile()
        try {
            val bare = File(root, "remote.git")
            ProcessBuilder(git, "init", "--bare", "--quiet", bare.path).start().waitFor()
            val url = bare.absolutePath
            val a = File(root, "a").apply { mkdirs() }
            File(a, "settings.json").writeText("""{"theme": "Dark"}""")
            val storeA = SyncStore(JsonSyncSettingsRepository(a))
            val remoteA = GitSyncRemote(File(a, "sync/repo"), git)
            val push = PushState(storeA, AppDataStateFiles(a), ZipSnapshotCodec(), cipher, remoteA, Clock { 1000L }) {}

            // First on the default branch, then on another one: the default keeps its own snapshot.
            UpdateSyncSettings(storeA).setRepo(url)
            ConnectSync(storeA, remoteA, cipher)("pw".toCharArray())
            push()
            val onMain = remoteA.fetch(url, null)!!.sealed
            UpdateSyncSettings(storeA).setBranch("aerie/laptop")
            assertEquals("aerie/laptop", SyncStore(JsonSyncSettingsRepository(a)).settings.value.branch)
            assertEquals(null, remoteA.fetch(url, "aerie/laptop")) // not pushed there yet
            File(a, "settings.json").writeText("""{"theme": "Light"}""")
            push()
            val branches = remoteA.branches(url)
            assertEquals(listOf("aerie/laptop", "main"), branches.names)
            assertEquals("main", branches.default)
            assertContentEquals(onMain, remoteA.fetch(url, "main")!!.sealed)
            assertTrue(remoteA.fetch(url, "aerie/laptop") != null)
            push() // a second push on the branch goes on top of the first

            // Another computer connects first (no password): it sees the snapshot and where it came from, downloaded.
            val b = File(root, "b").apply { mkdirs() }
            val storeB = SyncStore(JsonSyncSettingsRepository(b))
            val remoteB = GitSyncRemote(File(b, "sync/repo"), git)
            val open = OpenSyncRepository(remoteB)
            val opened = open(" $url ", "aerie/laptop")
            assertEquals("aerie/laptop", opened.branch)
            assertEquals(listOf("aerie/laptop", "main"), opened.branches.names)
            val snapshot = opened.snapshot!!
            assertEquals(AppDataStateFiles(a).machine(), snapshot.machine)
            assertTrue(snapshot.pushedAtMillis!! > 0)
            assertEquals("main", open(url, null).branch) // no branch chosen: the default one
            assertEquals(null, open(url, "nowhere").snapshot)
            assertFailsWith<SyncException> { open(File(root, "missing.git").absolutePath, null) }

            // Then restores what was downloaded, and keeps pushing to that branch.
            val restore = RestoreState(storeB, AppDataStateFiles(b), ZipSnapshotCodec(), cipher, remoteB)
            assertFailsWith<SyncException> { restore(url, "nowhere", "pw".toCharArray()) }
            restore(url, "aerie/laptop", "pw".toCharArray(), snapshot)
            assertEquals("aerie/laptop", storeB.settings.value.branch)
            assertTrue(AppDataStateFiles(b).applyStaged())
            assertEquals(mapOf("theme" to "Light"), app.aerie.shared.json.MiniJson.parse(File(b, "settings.json").readText()))
            assertFailsWith<SyncException> { UpdateSyncSettings(storeB).setBranch("no spaces") }
        } finally {
            root.deleteRecursively()
        }
    }
}
