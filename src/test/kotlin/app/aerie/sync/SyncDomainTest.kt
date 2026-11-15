package app.aerie.sync

import app.aerie.shared.json.MiniJson
import app.aerie.sync.domain.HomeRewrite
import app.aerie.sync.domain.SyncBranch
import app.aerie.sync.domain.SyncKey
import app.aerie.sync.domain.SyncManifest
import app.aerie.sync.domain.SyncPart
import app.aerie.sync.domain.SyncSettings
import app.aerie.sync.domain.SyncSnapshot
import app.aerie.sync.domain.SyncedFiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncDomainTest {
    private val win = HomeRewrite.Home("C:\\Users\\ana", '\\')
    private val mac = HomeRewrite.Home("/Users/ana", '/')

    @Test fun `a path under the home moves to the other home with its separators`() {
        val r = HomeRewrite(win, mac)
        assertEquals("/Users/ana/dev/shop", r.rewrite("C:\\Users\\ana\\dev\\shop"))
        assertEquals("/Users/ana/My Projects/x", r.rewrite("C:\\Users\\ana\\My Projects\\x"))
        assertEquals("/Users/ana", r.rewrite("c:\\users\\ana")) // Windows paths ignore case
        assertEquals("C:\\Users\\ana\\dev", HomeRewrite(mac, win).rewrite("/Users/ana/dev"))
    }

    @Test fun `paths inside commands move too, others stay`() {
        val r = HomeRewrite(win, mac)
        assertEquals(
            "cd \"/Users/ana/dev/shop\" && claude --add-dir /Users/ana/notes D:\\other",
            r.rewrite("cd \"C:\\Users\\ana\\dev\\shop\" && claude --add-dir C:\\Users\\ana\\notes D:\\other"),
        )
        assertEquals("C:\\Users\\anastasia\\x", r.rewrite("C:\\Users\\anastasia\\x"))
        assertEquals("~", r.rewrite("~"))
        assertEquals("X=/Users/ana/bin", r.rewrite("X=C:\\Users\\ana\\bin"))
    }

    @Test fun `Aerie's own folder moves to Aerie's folder on the other system, spaces included`() {
        val macToWin = HomeRewrite(HomeRewrite.Home("/Users/ana", '/'), HomeRewrite.Home("C:\\Users\\ana", '\\', "C:\\Users\\ana\\AppData\\Roaming\\Aerie"))
        assertEquals(
            "claude --mcp-config 'C:\\Users\\ana\\AppData\\Roaming\\Aerie\\projects\\p_1\\mcp.json'; x",
            macToWin.rewrite("claude --mcp-config '/Users/ana/Library/Application Support/Aerie/projects/p_1/mcp.json'; x"),
        )
        assertEquals("C:\\Users\\ana\\AppData\\Roaming\\Aerie\\actions\\a.ps1", macToWin.rewrite("/Users/ana/Library/Application Support/Aerie/actions/a.ps1"))
        // Other folders under the home still move with the home.
        assertEquals("cd 'C:\\Users\\ana\\Projects\\x' && ls", macToWin.rewrite("cd '/Users/ana/Projects/x' && ls"))
        assertEquals("/Users/ana/Library/Application Support/Aerie/t.txt",
            HomeRewrite(HomeRewrite.Home("C:\\Users\\ana", '\\', "C:\\Users\\ana\\AppData\\Roaming\\Aerie"), HomeRewrite.Home("/Users/ana", '/'))
                .rewrite("C:\\Users\\ana\\AppData\\Roaming\\Aerie\\t.txt"))
        // A computer that sets its own app-data folder (in the manifest) is honoured.
        assertEquals("/data/aerie/x", HomeRewrite(HomeRewrite.Home("C:\\Users\\a", '\\', "D:\\Aerie"), HomeRewrite.Home("/home/a", '/', "/data/aerie")).rewrite("D:\\Aerie\\x"))
    }

    @Test fun `only Aerie's state files are synced, by part`() {
        assertEquals(SyncPart.Projects, SyncedFiles.partOf("projects/index.json"))
        assertEquals(SyncPart.Projects, SyncedFiles.partOf("projects/p_1/canvas.json"))
        assertEquals(SyncPart.Scrollback, SyncedFiles.partOf("transcripts/t_1.txt"))
        assertEquals(SyncPart.Settings, SyncedFiles.partOf("settings.json"))
        assertEquals(SyncPart.Presets, SyncedFiles.partOf("presets.json"))
        assertEquals(SyncPart.Backgrounds, SyncedFiles.partOf("backgrounds/sea.jpg"))
        // Terminal buttons' kept pictures and scripts go with the projects.
        assertEquals(SyncPart.Projects, SyncedFiles.partOf("actions/script_1a2b3c4d_build.ps1"))
        assertEquals(SyncPart.Projects, SyncedFiles.partOf("actions/icon_1a2b3c4d.png"))
        listOf("api-token", "api.json", "windows.json", "projects/p_1/mcp.json", "projects/p_1/master-mcp.json", "launch/t.sh",
            "projects/p_1/canvas.json.tmp", "sync/settings.json", "instance.lock", "deletions.log").forEach { assertNull(SyncedFiles.partOf(it), it) }
    }

    @Test fun `a snapshot holds only its parts and safe paths, and restores paths for this computer`() {
        val canvas = MiniJson.write(mapOf("cwd" to "C:\\Users\\ana\\dev\\shop")).encodeToByteArray()
        val snapshot = SyncSnapshot(
            SyncManifest(1, 0, "pc", win, setOf(SyncPart.Projects)),
            mapOf(
                "projects/p_1/canvas.json" to canvas,
                "settings.json" to "{}".encodeToByteArray(),
                "projects/../../evil/canvas.json" to "{}".encodeToByteArray(),
            ),
        )
        assertEquals(setOf("projects/p_1/canvas.json"), snapshot.files.keys)
        val restored = snapshot.restoredFor(mac)
        assertEquals("/Users/ana/dev/shop", (MiniJson.parse(restored.getValue("projects/p_1/canvas.json").decodeToString()) as Map<*, *>)["cwd"])
    }

    @Test fun `a new repository needs the password again`() {
        val s = SyncSettings(repoUrl = "a", key = app.aerie.sync.domain.SyncKey(ByteArray(1), 1, ByteArray(1)))
        assertTrue(s.connected)
        assertFalse(s.withRepo("b").connected)
        assertTrue(s.withRepo(" a ").connected)
        assertEquals(SyncSettings.DEFAULT_PARTS - SyncPart.Scrollback, s.withPart(SyncPart.Scrollback, false).parts)
        assertFalse(SyncPart.Conversations in SyncSettings().parts) // large, and may hold work context: the user ticks it
    }

    @Test fun `a branch is kept with its repository and checked for git's rules`() {
        val s = SyncSettings(repoUrl = "a", key = SyncKey(byteArrayOf(1), 1, byteArrayOf(2)), lastPushMillis = 5)
        val onBranch = s.withBranch(" aerie/state ")
        assertEquals("aerie/state", onBranch.branch)
        assertTrue(onBranch.connected) // same repository: the key stays
        assertNull(onBranch.lastPushMillis)
        assertNull(onBranch.withBranch("  ").branch)
        assertNull(onBranch.withRepo("b").branch) // another repository starts on its default branch
        listOf("main", "aerie/state", "v1.2", "my_branch-2").forEach { assertTrue(SyncBranch.isValid(it), it) }
        listOf("-x", "a..b", "a b", "a/", "/a", ".a", "a.lock", "a//b", "a/.b", "a~1", "a:b", "x.").forEach { assertFalse(SyncBranch.isValid(it), it) }
        assertFailsWith<IllegalArgumentException> { s.withBranch("bad name") }
    }
}
