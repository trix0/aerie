package app.tasker.sessions.application

import app.tasker.sessions.domain.LaunchSpec
import app.tasker.shared.kernel.TerminalId

/** Use case: start (or restart) the process behind a card. */
class StartSession(private val registry: SessionRegistry) {
    operator fun invoke(id: TerminalId, command: String, workingDirectory: String): SessionHandle =
        registry.launch(
            id,
            LaunchSpec(
                command = command,
                workingDirectory = workingDirectory,
                environment = mapOf("TASKER_TERMINAL_ID" to id.value),
            ),
        )
}
