package app.aerie.workspaces.infrastructure

import app.aerie.agents.domain.ShellBridge
import app.aerie.agents.domain.ShellSyntax
import app.aerie.workspaces.application.WorkspaceScript
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Adapter: runs a workspace script line with the user's shell ([shell], e.g. `zsh -l`, plus `-c`; PowerShell gets
 * `-Command`), output and errors together, nothing on its input. Stopped after [timeoutMinutes] (setting up several
 * repositories, installs included, can take a while).
 */
class ShellWorkspaceScript(
    private val shell: Array<String>,
    private val environment: (Map<String, String>) -> Map<String, String> = { it },
    private val timeoutMinutes: Long = 20,
    /** Git Bash, for bash scripts on Windows; null where there is none. */
    private val bash: String? = null,
) : WorkspaceScript {
    override fun run(command: String, workingDirectory: String, language: ShellSyntax?): WorkspaceScript.Outcome {
        val powerShell = shell.first().lowercase().let { "powershell" in it || "pwsh" in it }
        val own = if (powerShell) ShellSyntax.PowerShell else ShellSyntax.Posix
        // A script written for the other shell (bash on Windows: Git Bash) runs with that one.
        val args = if (language == null || language == own) {
            shell.toList() + (if (powerShell) listOf("-NonInteractive", "-Command") else listOf("-c")) + command
        } else {
            ShellBridge.programFor(command, language, bash)
                ?: return WorkspaceScript.Outcome(127, "This script is written for bash: install Git for Windows (it brings Git Bash), then try again.")
        }
        val process = try {
            ProcessBuilder(args)
                .directory(File(workingDirectory))
                .redirectErrorStream(true)
                .redirectInput(ProcessBuilder.Redirect.from(File(if (powerShell) "NUL" else "/dev/null")))
                .apply {
                    val env = environment()
                    val cleaned = environment(HashMap(env))
                    env.clear()
                    env.putAll(cleaned)
                    env["CHERE_INVOKING"] = "1" // Git Bash's login profile stays in the working folder
                }
                .start()
        } catch (e: java.io.IOException) {
            return WorkspaceScript.Outcome(127, "Could not start ${args.first()}: ${e.message}")
        }
        val output = StringBuilder()
        val reader = Thread { process.inputStream.bufferedReader().forEachLine { synchronized(output) { output.appendLine(it) } } }
            .apply { isDaemon = true; start() }
        if (!process.waitFor(timeoutMinutes, TimeUnit.MINUTES)) {
            process.descendants().forEach { it.destroyForcibly() }
            process.destroyForcibly()
            return WorkspaceScript.Outcome(124, synchronized(output) { output.toString() } + "\nStopped after $timeoutMinutes minutes.")
        }
        reader.join(2_000)
        return WorkspaceScript.Outcome(process.exitValue(), synchronized(output) { output.toString() })
    }
}
