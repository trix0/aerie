package app.tasker.sessions.application

import app.tasker.sessions.domain.LaunchSpec
import app.tasker.shared.kernel.TerminalId

/**
 * Use case: start (or restart) the process behind a workspace. A terminal starting for the first time since Tasker
 * started shows the output it had when Tasker quit ([transcripts]); a restart keeps the output it had until then.
 */
class StartSession(
    private val registry: SessionRegistry,
    /** Variables every session gets, e.g. where the Tasker API is. */
    private val baseEnvironment: () -> Map<String, String> = { emptyMap() },
    private val transcripts: Transcripts? = null,
) {
    operator fun invoke(
        id: TerminalId,
        command: String,
        workingDirectory: String,
        environment: Map<String, String> = emptyMap(),
        /** False for agents that resume their own conversation (they show it again themselves). */
        keepOutput: Boolean = true,
    ): SessionHandle =
        registry.launch(
            id,
            LaunchSpec(
                command = command,
                workingDirectory = workingDirectory,
                environment = baseEnvironment() + environment + ("TASKER_TERMINAL_ID" to id.value),
                restored = if (keepOutput && registry[id] == null) transcripts?.load(id).orEmpty() else "",
                keepOutput = keepOutput,
            ),
        )
}
