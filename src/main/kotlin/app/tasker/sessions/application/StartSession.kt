package app.tasker.sessions.application

import app.tasker.sessions.domain.LaunchSpec
import app.tasker.shared.kernel.TerminalId

/** Use case: start (or restart) the process behind a workspace. */
class StartSession(
    private val registry: SessionRegistry,
    /** Variables every session gets, e.g. where the Tasker API is. */
    private val baseEnvironment: () -> Map<String, String> = { emptyMap() },
) {
    operator fun invoke(
        id: TerminalId,
        command: String,
        workingDirectory: String,
        environment: Map<String, String> = emptyMap(),
    ): SessionHandle =
        registry.launch(
            id,
            LaunchSpec(
                command = command,
                workingDirectory = workingDirectory,
                environment = baseEnvironment() + environment + ("TASKER_TERMINAL_ID" to id.value),
            ),
        )
}
