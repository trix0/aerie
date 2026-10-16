package app.tasker.ui.common

import androidx.compose.ui.graphics.Color
import app.tasker.monitoring.domain.SessionStatus

object TaskerColors {
    val canvas = Color(0xFF0E1014)
    val gridDot = Color(0xFF262A33)
    val area = Color(0xFF15181E)
    val areaHeader = Color(0xFF1A1E25)
    val areaBorder = Color(0xFF2B303A)
    val card = Color(0xFF1B1F27)
    val cardBorder = Color(0xFF333946)
    val text = Color(0xFFE7EAF0)
    val textMuted = Color(0xFF8D95A5)
    val accent = Color(0xFF3B82F6)
    val terminalBackground = Color(0xFF16181D)
    val terminalForeground = Color(0xFFD8DEE4)

    val working = Color(0xFF22C55E)
    val needsInput = Color(0xFFF59E0B)
    val idle = Color(0xFF6B7280)
    val exited = Color(0xFF64748B)
    val error = Color(0xFFEF4444)

    fun of(status: SessionStatus?): Color = when (status) {
        SessionStatus.Working -> working
        SessionStatus.NeedsInput -> needsInput
        SessionStatus.Exited -> exited
        SessionStatus.Error -> error
        SessionStatus.Idle, SessionStatus.Starting, null -> idle
    }
}
