package app.tasker.sessions.domain

/**
 * The environment Tasker passes on to its terminals. When Tasker itself was started from a Claude Code session (e.g.
 * Claude ran `gradlew run`), it inherits that session's markers; a Claude Code started in a terminal would then take
 * itself for a child session (no saved transcript, so `--resume` finds nothing). Those markers are left out. Claude
 * Code settings the user set on purpose (e.g. `CLAUDE_CODE_USE_BEDROCK`) are kept.
 */
object InheritedEnvironment {
    private val sessionMarkers = setOf(
        "CLAUDECODE",
        "CLAUDE_PID",
        "CLAUDE_EFFORT",
        "CLAUDE_CODE_CHILD_SESSION",
        "CLAUDE_CODE_SESSION_ID",
        "CLAUDE_CODE_SESSION_ATTENDED",
        "CLAUDE_CODE_ENTRYPOINT",
        "CLAUDE_CODE_EXECPATH",
        "CLAUDE_CODE_MESSAGING_SOCKET",
        "CLAUDE_CODE_MESSAGING_TOKEN",
        "CLAUDE_CODE_SSE_PORT",
    )

    fun clean(environment: Map<String, String>): Map<String, String> =
        environment.filterKeys { key -> sessionMarkers.none { it.equals(key, ignoreCase = true) } }
}
