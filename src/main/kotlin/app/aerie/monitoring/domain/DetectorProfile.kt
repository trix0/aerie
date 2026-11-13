package app.aerie.monitoring.domain

/**
 * A regex that, when it matches near the bottom of the screen, means the program is waiting for an answer.
 * [linesFromBottom] limits where it may match: a shell prompt must be on the last line, while an agent's
 * menu can span several. Old prompts that have scrolled up therefore never count.
 */
data class PromptRule(val name: String, val pattern: Regex, val linesFromBottom: Int = 1)

/** Tunable detection settings. Profiles let agents like Claude Code get their own prompt rules. */
data class DetectorProfile(
    val name: String,
    val rules: List<PromptRule>,
    /** Output within this window counts as Working. */
    val workingWindowMillis: Long = 3_000,
    /** A prompt must sit still this long before it counts as Needs input. */
    val promptSettleMillis: Long = 700,
    /** Typing this recently suppresses Needs input (the user is already answering). */
    val recentInputMillis: Long = 1_500,
) {
    companion object {
        private fun rule(name: String, regex: String, lines: Int = 1) =
            PromptRule(name, Regex(regex, RegexOption.IGNORE_CASE), lines)

        val Generic = DetectorProfile(
            name = "Generic",
            rules = listOf(
                rule("yes/no", """[(\[]\s*y(es)?\s*/\s*n(o)?\s*[)\]]"""),
                rule("do you want", """\bdo you want to\b.*\?"""),
                rule("are you sure", """\bare you sure\b"""),
                rule("continue?", """\b(continue|proceed)\s*\?\s*$"""),
                rule("press enter", """\bpress (enter|return|any key)\b"""),
                rule("password", """(password|passphrase)[^:\n]*:\s*$"""),
                // Claude Code's menus (permission dialogs, its questions) in any terminal: it is often started by
                // typing `claude` in a Shell workspace, whose command says nothing about it (missed on 2026-11-13).
                // A ❯ arrow on a numbered option (Claude preselected one, or the user went down the list).
                rule("numbered choice, selected", """^\s*[│|]?\s*❯\s*\d+\.\s+\S""", lines = 10),
                // Its menus end with a key hint: "Enter to confirm · Esc to cancel" (e.g. "Do you trust this folder?") or
                // "Enter to select · ↑/↓ to navigate · Esc to cancel" (questions, whose options can be far above).
                rule("menu hint", """\b(enter to (confirm|select)|esc to cancel)\b""", lines = 4),
                // Claude finished its turn ("✻ Brewed for 8s", "✻ Cooked for 1m 12s · done 10:38 PM" above its input
                // box): it waits for the user, whether it asked a question in plain text or is done. While it works the
                // spinner line says "(12s · esc to interrupt)" instead, and keeps the terminal busy (Working).
                rule("claude turn done", """^\s*[✻✢✳✶✽*]\s+\S+ for (\d+h\s*)?(\d+m\s*)?\d+s\b""", lines = 12),
            ),
        )

        /**
         * Started as Claude Code: also a plain `>` as the arrow on option 1 (older versions; too common in shells to
         * count everywhere).
         */
        val ClaudeCode = Generic.copy(
            name = "Claude Code",
            rules = Generic.rules + rule("numbered choice", """^\s*[│|]?\s*[❯>]\s*1\.\s+\S""", lines = 10),
        )

        /**
         * Claude Code when the command runs `claude` anywhere, not only first: a project's launch wrapper
         * (`{ set -a; . ./.workspace-env; set +a; claude …; }`, `./session launch x -- claude …`) puts it later.
         */
        fun forCommand(command: String): DetectorProfile = if (CLAUDE.containsMatchIn(command)) ClaudeCode else Generic

        private val CLAUDE = Regex("""(^|[\s;&|({'"])(\S*/)?claude(-code)?(?=$|[\s;&|)}'"])""")
    }
}
