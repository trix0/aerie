package app.tasker.settings.domain

/** How Tasker looks, for the whole app (every project and window). */
data class AppSettings(
    val theme: Theme = Theme.System,
    val terminalColors: TerminalColors = TerminalColors.FollowTheme,
    /** A monospaced font installed on the computer; null is the system's default monospaced font. */
    val terminalFont: String? = null,
    /** Text size of open terminals (maximised, in their own window); the master panel uses one point less. */
    val terminalFontSize: Int = DEFAULT_FONT_SIZE,
    val interfaceSize: InterfaceSize = InterfaceSize.Normal,
    /** The "Get started" card on canvases without workspaces; the user can hide it for good. */
    val showGetStarted: Boolean = true,
) {
    enum class Theme(val label: String) { System("Same as the system"), Dark("Dark"), Light("Light") }

    /** Terminals can stay dark in a light Tasker: many tools (Claude Code among them) look best on dark. */
    enum class TerminalColors(val label: String) { FollowTheme("Same as the theme"), Dark("Always dark"), Light("Always light") }

    /** Scales everything in Tasker's windows (text, buttons, boards), like a zoom for the whole interface. */
    enum class InterfaceSize(val label: String, val scale: Float) { Small("Small", 0.9f), Normal("Normal", 1f), Large("Large", 1.15f) }

    /** Whether terminals are dark, given whether the system currently uses a dark theme. */
    fun darkTerminals(systemDark: Boolean): Boolean = when (terminalColors) {
        TerminalColors.Dark -> true
        TerminalColors.Light -> false
        TerminalColors.FollowTheme -> darkTheme(systemDark)
    }

    /** Whether Tasker's windows are dark, given whether the system currently uses a dark theme. */
    fun darkTheme(systemDark: Boolean): Boolean = when (theme) {
        Theme.System -> systemDark
        Theme.Dark -> true
        Theme.Light -> false
    }

    /** These settings with the font size kept in range and a blank font name meaning the default. */
    fun normalized(): AppSettings = copy(
        terminalFont = terminalFont?.trim()?.takeIf { it.isNotEmpty() },
        terminalFontSize = terminalFontSize.coerceIn(MIN_FONT_SIZE, MAX_FONT_SIZE),
    )

    companion object {
        const val DEFAULT_FONT_SIZE = 14
        const val MIN_FONT_SIZE = 9
        const val MAX_FONT_SIZE = 28
    }
}
