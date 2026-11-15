package app.aerie.agents.domain

import java.util.Base64

/** Which shell a script or command line is written for, read from its text: PowerShell if it reads like it, else POSIX. */
object ScriptLanguage {
    private val powerShell = Regex(
        "\\\$env:|\\\$LASTEXITCODE|-ErrorAction|\\\$PSScriptRoot|\\b(Get|Set|New|Remove|Write|Test|Start|Invoke|Join|Copy|Move)-[A-Z][A-Za-z]+|^\\s*&\\s",
        setOf(RegexOption.MULTILINE),
    )

    fun of(text: String): ShellSyntax = if (powerShell.containsMatchIn(text)) ShellSyntax.PowerShell else ShellSyntax.Posix

    /** The name saved for [syntax] ("posix", "powershell"). */
    fun nameOf(syntax: ShellSyntax): String = syntax.name.lowercase()

    fun parse(name: String?): ShellSyntax? = ShellSyntax.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }
}

/**
 * Runs a line written for one shell from a terminal running another: a bash line (a project's launch command, written
 * on a Mac) from PowerShell on Windows goes through Git Bash, a PowerShell line from zsh through `pwsh`. The line is
 * handed over base64-encoded, so no quote or `$` in it is changed on the way (PowerShell 5.1 mangles double quotes in
 * arguments to programs).
 */
object ShellBridge {
    /** [line] for a [terminal] shell; null when it needs bash and there is none ([bash] is Git Bash's `bash.exe`). */
    fun run(line: String, language: ShellSyntax, terminal: ShellSyntax, bash: String?): String? {
        if (line.isBlank() || language == terminal) return line
        val encoded = Base64.getEncoder().encodeToString(line.toByteArray(Charsets.UTF_8))
        return when (language) {
            // CHERE_INVOKING keeps Git Bash's login profile from moving to the home folder.
            ShellSyntax.Posix -> bash?.let {
                "\$env:CHERE_INVOKING = '1'; & ${ShellQuoting.quote(it, ShellSyntax.PowerShell)} -lc 'source <(echo $encoded | base64 -d)'"
            }
            ShellSyntax.PowerShell -> "pwsh -NoLogo -NoProfile -EncodedCommand ${utf16(line)}"
        }
    }

    /** Arguments that run [line] (a [language] line) as a program, without a terminal: e.g. a project's create command. */
    fun programFor(line: String, language: ShellSyntax, bash: String?): List<String>? = when (language) {
        ShellSyntax.Posix -> bash?.let { listOf(it, "-lc", "source <(echo ${Base64.getEncoder().encodeToString(line.toByteArray(Charsets.UTF_8))} | base64 -d)") }
        ShellSyntax.PowerShell -> listOf("pwsh", "-NoLogo", "-NoProfile", "-NonInteractive", "-EncodedCommand", utf16(line))
    }

    /** PowerShell's -EncodedCommand: base64 of the UTF-16LE text. */
    private fun utf16(line: String) = Base64.getEncoder().encodeToString(line.toByteArray(Charsets.UTF_16LE))
}
