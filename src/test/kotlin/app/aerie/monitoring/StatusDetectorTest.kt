package app.aerie.monitoring

import app.aerie.monitoring.domain.DetectorProfile
import app.aerie.monitoring.domain.Observation
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.monitoring.domain.StatusDetector
import kotlin.test.Test
import kotlin.test.assertEquals

class StatusDetectorTest {
    private val generic = StatusDetector(DetectorProfile.Generic)
    private val claude = StatusDetector(DetectorProfile.ClaudeCode)

    private fun obs(
        now: Long = 10_000,
        lastOutputAt: Long = 9_000,
        lastInputAt: Long = 0,
        lastBellAt: Long = 0,
        tail: List<String> = listOf("$ "),
        exitCode: Int? = null,
    ) = Observation(now, 1, lastOutputAt, lastInputAt, lastBellAt, tail, exitCode)

    @Test fun `no output yet is Starting`() = assertEquals(SessionStatus.Starting, generic.evaluate(obs(lastOutputAt = 0)))

    @Test fun `recent output is Working`() = assertEquals(SessionStatus.Working, generic.evaluate(obs(lastOutputAt = 9_900)))

    @Test fun `quiet terminal is Idle`() = assertEquals(SessionStatus.Idle, generic.evaluate(obs(lastOutputAt = 1_000)))

    @Test fun `yes-no prompt on last line needs input`() =
        assertEquals(SessionStatus.NeedsInput, generic.evaluate(obs(tail = listOf("Overwrite file? (y/n)"))))

    @Test fun `prompt that scrolled up does not count`() =
        assertEquals(SessionStatus.Idle, generic.evaluate(obs(lastOutputAt = 1_000, tail = listOf("Do you want to proceed? (y/n) y", "got y", "$ "))))

    @Test fun `prompt still settling stays Working`() =
        assertEquals(SessionStatus.Working, generic.evaluate(obs(lastOutputAt = 9_800, tail = listOf("Continue? [Y/n]"))))

    @Test fun `user typing suppresses needs input`() =
        assertEquals(SessionStatus.Working, generic.evaluate(obs(lastInputAt = 9_500, tail = listOf("Password:"))))

    @Test fun `unanswered bell needs input`() =
        assertEquals(SessionStatus.NeedsInput, generic.evaluate(obs(lastBellAt = 8_500, lastInputAt = 2_000)))

    @Test fun `claude permission menu needs input`() {
        val tail = listOf("Do you want to make this edit to api.kt?", "❯ 1. Yes", "  2. Yes, and don't ask again", "  3. No")
        assertEquals(SessionStatus.NeedsInput, claude.evaluate(obs(tail = tail)))
    }

    @Test fun `claude questions need input even when their options are far up`() {
        val tail = listOf("❯ 1. NeedsInput", "     Detection worked.") + List(10) { "  ${it + 2}. Option" } +
            listOf("──────", "  6. Chat about this", "Enter to select · ↑/↓ to navigate · Esc to cancel")
        assertEquals(SessionStatus.NeedsInput, claude.evaluate(obs(tail = tail)))
    }

    @Test fun `claude menus without numbers need input`() {
        val tail = listOf("Quick safety check: Is this a project you created or one you trust?", "❯ No, exit", "  Yes, I trust this folder", "Enter to confirm · Esc to cancel")
        assertEquals(SessionStatus.NeedsInput, claude.evaluate(obs(tail = tail)))
        assertEquals(SessionStatus.Idle, claude.evaluate(obs(lastOutputAt = 1_000, tail = tail.dropLast(1) + "> ")))
    }

    @Test fun `exit codes`() {
        assertEquals(SessionStatus.Exited, generic.evaluate(obs(exitCode = 0)))
        assertEquals(SessionStatus.Error, generic.evaluate(obs(exitCode = 2)))
    }

    @Test fun `profile chosen from command`() {
        assertEquals("Claude Code", DetectorProfile.forCommand("claude --continue").name)
        assertEquals("Generic", DetectorProfile.forCommand("npm test").name)
    }

    @Test fun `claude behind a project's launch wrapper still gets its rules`() {
        val wrapped = "{ set -a; . '/Users/m/ws/t-46/.workspace-env'; set +a; claude --session-id 262c --mcp-config '/Users/m/Aerie/mcp.json' -- 'T-46'; }"
        assertEquals("Claude Code", DetectorProfile.forCommand(wrapped).name)
        assertEquals("Claude Code", DetectorProfile.forCommand("./session launch t-46 -- /opt/bin/claude --resume x").name)
        assertEquals("Generic", DetectorProfile.forCommand("cd ~/claude-notes && ls").name)
        assertEquals("Generic", DetectorProfile.forCommand("vim /tmp/claude/x.txt").name)
    }

    @Test fun `claude typed into a shell workspace still gets its questions noticed`() {
        // The screen of a Shell workspace where the user ran `claude` and it asked a question (2026-11-13).
        val tail = listOf(
            " ☐ Topic", "", "What do you want to write or plan?", "",
            "❯ 1. Project plan", "     Break down a project into goals and steps",
            "  2. Personal plan", "  3. Document", "  4. Brainstorm", "  5. Type something.",
            "──────", "  6. Chat about this", "", "Enter to select · ↑/↓ to navigate · Esc to cancel",
        )
        assertEquals(SessionStatus.NeedsInput, generic.evaluate(obs(lastOutputAt = 1_000, tail = tail)))
        // A shell's own `>` lines are not menus.
        assertEquals(SessionStatus.Idle, generic.evaluate(obs(lastOutputAt = 1_000, tail = listOf(">> 1. item", ">"))))
    }

    @Test fun `claude ending its turn is idle, not needs input`() {
        // Counting a finished turn as Needs input (2026-11-13) turned every resting Claude amber; rolled back 2026-11-17.
        val box = listOf("──────", "❯ ", "──────", "  ⏵⏵ auto mode on (shift+tab to cycle)")
        val done = listOf("● What would you master overnight?", "", "✻ Sautéed for 5s · done 10:34 PM") + box
        assertEquals(SessionStatus.Idle, generic.evaluate(obs(lastOutputAt = 1_000, tail = done)))
        assertEquals(SessionStatus.Idle, claude.evaluate(obs(lastOutputAt = 1_000, tail = listOf("✻ Cooked for 1m 12s") + box)))
        // Working: the spinner line, and output keeps coming.
        val working = listOf("✻ Brewing… (12s · ↓ 300 tokens · esc to interrupt)") + box
        assertEquals(SessionStatus.Working, claude.evaluate(obs(lastOutputAt = 9_900, tail = working)))
        assertEquals(SessionStatus.Idle, claude.evaluate(obs(lastOutputAt = 1_000, tail = working.drop(1))), "a fresh Claude has no finished turn")
        // A finished turn far up (the user has gone on since) does not count.
        assertEquals(SessionStatus.Idle, claude.evaluate(obs(lastOutputAt = 1_000, tail = done.take(3) + List(12) { "line $it" } + "$ ")))
    }

    @Test fun `output from before a restart never counts`() {
        // A Shell workspace after a restart: Claude's last screen shown again, then the marker, then a fresh prompt (2026-11-13).
        val tail = listOf(
            "✻ Churned for 11s · done 11:22 PM · 1 shell still running", "──────", "❯", "──────", "  ⏵⏵ auto mode on · 1 shell",
            "── Output before the restart ──", "PS C:\\Users\\ana>",
        )
        assertEquals(SessionStatus.Idle, generic.evaluate(obs(lastOutputAt = 1_000, tail = tail)))
        // A question asked after the restart still counts.
        assertEquals(SessionStatus.NeedsInput, generic.evaluate(obs(tail = tail + "Overwrite file? (y/n)")))
    }

    @Test fun `claude question with another option selected needs input`() {
        val tail = listOf("Which one?", "  1. Maestro", "❯ 2. Something else", "  3. Type something.", "", "Enter to select · Tab/Arrow keys to navigate · Esc to cancel", "")
        assertEquals(SessionStatus.NeedsInput, claude.evaluate(obs(tail = tail)))
        assertEquals(SessionStatus.NeedsInput, claude.evaluate(obs(tail = tail.dropLast(2))), "no hint: the arrow on option 2 is enough")
    }
}
