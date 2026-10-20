package app.tasker.sessions

import app.tasker.sessions.domain.InheritedEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals

class InheritedEnvironmentTest {
    @Test fun `a parent Claude session's markers are left out, settings and everything else kept`() {
        val inherited = mapOf(
            "PATH" to "/bin",
            "CLAUDECODE" to "1",
            "CLAUDE_CODE_CHILD_SESSION" to "1",
            "CLAUDE_CODE_SESSION_ID" to "abc",
            "CLAUDE_CODE_ENTRYPOINT" to "cli",
            "CLAUDE_CODE_USE_BEDROCK" to "1",
            "ANTHROPIC_API_KEY" to "key",
        )
        assertEquals(
            mapOf("PATH" to "/bin", "CLAUDE_CODE_USE_BEDROCK" to "1", "ANTHROPIC_API_KEY" to "key"),
            InheritedEnvironment.clean(inherited),
        )
    }
}
