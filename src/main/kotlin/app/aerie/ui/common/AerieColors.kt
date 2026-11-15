package app.aerie.ui.common

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import app.aerie.canvas.domain.Tint
import app.aerie.monitoring.domain.SessionStatus
import app.aerie.sessions.domain.TerminalPalette

/** The colours of Aerie's interface for one theme. */
data class UiPalette(
    val dark: Boolean,
    val canvas: Color,
    val gridDot: Color,
    val board: Color,
    val boardHeader: Color,
    val boardBorder: Color,
    val workspace: Color,
    val workspaceBorder: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val note: Color,
    val noteHeader: Color,
    val noteBorder: Color,
    val noteMuted: Color,
    /** Dialogs and menus: one step above the canvas. */
    val surface: Color,
    /** Cards and groups inside a dialog: one more step. */
    val surfaceRaised: Color,
    /** Fields and lists: a step below their surroundings, so they read as places to type or pick. */
    val surfaceSunken: Color,
    /** Hairlines between parts of a surface. */
    val divider: Color,
    /** Borders of fields and controls. */
    val control: Color,
    /** A row under the pointer. */
    val hover: Color,
    /** Third level of text: hints inside fields, disabled labels. */
    val textFaint: Color,
) {
    companion object {
        val Dark = UiPalette(
            dark = true,
            canvas = Color(0xFF0E1014),
            gridDot = Color(0xFF262A33),
            board = Color(0xFF15181E),
            boardHeader = Color(0xFF1A1E25),
            boardBorder = Color(0xFF2B303A),
            workspace = Color(0xFF1B1F27),
            workspaceBorder = Color(0xFF333946),
            text = Color(0xFFE7EAF0),
            textMuted = Color(0xFF8D95A5),
            accent = Color(0xFF3B82F6),
            note = Color(0xFF24221B),
            noteHeader = Color(0xFF2D2A1F),
            noteBorder = Color(0xFF4A4430),
            noteMuted = Color(0xFFA39A7E),
            surface = Color(0xFF181B22),
            surfaceRaised = Color(0xFF1F232C),
            surfaceSunken = Color(0xFF13161C),
            divider = Color(0xFF282D37),
            control = Color(0xFF363C49),
            hover = Color(0x14FFFFFF),
            textFaint = Color(0xFF5F6776),
        )

        val Light = UiPalette(
            dark = false,
            canvas = Color(0xFFEEF0F3),
            gridDot = Color(0xFFC9CED6),
            board = Color(0xFFFFFFFF),
            boardHeader = Color(0xFFF6F7F9),
            boardBorder = Color(0xFFD5DAE1),
            workspace = Color(0xFFFFFFFF),
            workspaceBorder = Color(0xFFC8CFD8),
            text = Color(0xFF1F2328),
            textMuted = Color(0xFF5F6874),
            accent = Color(0xFF2563EB),
            note = Color(0xFFFFF9DE),
            noteHeader = Color(0xFFFCF0C2),
            noteBorder = Color(0xFFE3CF85),
            noteMuted = Color(0xFF85733A),
            surface = Color(0xFFFFFFFF),
            surfaceRaised = Color(0xFFF7F8FA),
            surfaceSunken = Color(0xFFFFFFFF),
            divider = Color(0xFFE4E7EC),
            control = Color(0xFFCBD1DA),
            hover = Color(0x0D000000),
            textFaint = Color(0xFF9AA2AE),
        )
    }
}

/**
 * The colours the UI draws with. They follow the current theme ([palette]) and terminal colour scheme ([terminal]):
 * both are Compose state, so everything drawn with them updates when the user changes the theme.
 */
object AerieColors {
    var palette by mutableStateOf(UiPalette.Dark)
    var terminal by mutableStateOf(TerminalPalette.Dark)

    val canvas get() = palette.canvas
    val gridDot get() = palette.gridDot
    val board get() = palette.board
    val boardHeader get() = palette.boardHeader
    val boardBorder get() = palette.boardBorder
    val workspace get() = palette.workspace
    val workspaceBorder get() = palette.workspaceBorder
    val text get() = palette.text
    val textMuted get() = palette.textMuted
    val accent get() = palette.accent
    val note get() = palette.note
    val noteHeader get() = palette.noteHeader
    val noteBorder get() = palette.noteBorder
    val noteMuted get() = palette.noteMuted
    val surface get() = palette.surface
    val surfaceRaised get() = palette.surfaceRaised
    val surfaceSunken get() = palette.surfaceSunken
    val divider get() = palette.divider
    val control get() = palette.control
    val hover get() = palette.hover
    val textFaint get() = palette.textFaint
    val terminalBackground get() = Color(terminal.background)
    val terminalForeground get() = Color(terminal.foreground)

    val working = Color(0xFF22C55E)
    val needsInput = Color(0xFFF59E0B)
    val idle = Color(0xFF6B7280)
    val exited = Color(0xFF64748B)
    val error = Color(0xFFEF4444)

    fun tint(tint: Tint): Color = when (tint) {
        Tint.Red -> Color(0xFFEF4444)
        Tint.Orange -> Color(0xFFF97316)
        Tint.Yellow -> Color(0xFFEAB308)
        Tint.Green -> Color(0xFF22C55E)
        Tint.Teal -> Color(0xFF14B8A6)
        Tint.Blue -> Color(0xFF3B82F6)
        Tint.Purple -> Color(0xFFA855F7)
        Tint.Pink -> Color(0xFFEC4899)
        Tint.Gray -> Color(0xFF94A3B8)
    }

    fun of(status: SessionStatus?): Color = when (status) {
        SessionStatus.Working -> working
        SessionStatus.NeedsInput -> needsInput
        SessionStatus.Exited -> exited
        SessionStatus.Error -> error
        SessionStatus.Idle, SessionStatus.Starting, null -> idle
    }
}
