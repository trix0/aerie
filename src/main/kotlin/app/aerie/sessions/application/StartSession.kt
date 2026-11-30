package app.aerie.sessions.application

import app.aerie.sessions.domain.LaunchSpec
import app.aerie.shared.kernel.TerminalId

/**
 * Use case: start (or restart) the process behind a workspace. A terminal starting for the first time since Aerie
 * started shows the output it had when Aerie quit ([transcripts]); a restart keeps the output it had until then.
 */
class StartSession(
    private val registry: SessionRegistry,
    /** Variables every session gets, e.g. where the Aerie API is. */
    private val baseEnvironment: () -> Map<String, String> = { emptyMap() },
    private val transcripts: Transcripts? = null,
    /** The command actually run for a terminal, e.g. continuing the conversation its agent last wrote. */
    private val commandFor: (TerminalId, String) -> String = { _, command -> command },
) {
    operator fun invoke(
        id: TerminalId,
        command: String,
        workingDirectory: String,
        environment: Map<String, String> = emptyMap(),
        /** False for agents that resume their own conversation (they show it again themselves). */
        keepOutput: Boolean = true,
        /** Output to show above the new prompt instead of the saved one, e.g. after a close that failed. */
        restored: String? = null,
    ): SessionHandle =
        registry.launch(
            id,
            LaunchSpec(
                command = commandFor(id, command),
                workingDirectory = workingDirectory,
                environment = baseEnvironment() + environment + ("AERIE_TERMINAL_ID" to id.value),
                restored = when {
                    !keepOutput -> ""
                    restored != null -> restored
                    registry[id] == null -> transcripts?.load(id).orEmpty()
                    else -> ""
                },
                keepOutput = keepOutput,
            ),
        )
}
