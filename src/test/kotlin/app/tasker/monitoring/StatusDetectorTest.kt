package app.tasker.monitoring

import app.tasker.monitoring.domain.DetectorProfile
import app.tasker.monitoring.domain.Observation
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusDetector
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
}
