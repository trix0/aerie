package app.tasker.ui.common

import androidx.compose.ui.graphics.Color
import app.tasker.canvas.domain.Tint
import app.tasker.monitoring.domain.SessionStatus

object TaskerColors {
    val canvas = Color(0xFF0E1014)
    val gridDot = Color(0xFF262A33)
    val board = Color(0xFF15181E)
    val boardHeader = Color(0xFF1A1E25)
    val boardBorder = Color(0xFF2B303A)
    val workspace = Color(0xFF1B1F27)
    val workspaceBorder = Color(0xFF333946)
    val text = Color(0xFFE7EAF0)
    val textMuted = Color(0xFF8D95A5)
    val accent = Color(0xFF3B82F6)
    val note = Color(0xFF24221B)
    val noteHeader = Color(0xFF2D2A1F)
    val noteBorder = Color(0xFF4A4430)
    val noteMuted = Color(0xFFA39A7E)
    val terminalBackground = Color(0xFF16181D)
    val terminalForeground = Color(0xFFD8DEE4)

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
