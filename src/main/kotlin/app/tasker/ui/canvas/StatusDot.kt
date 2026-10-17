package app.tasker.ui.canvas

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.ui.common.TaskerColors

/** Colored status dot; pulses while the terminal is working. */
@Composable
fun StatusDot(status: SessionStatus?, size: Dp = 10.dp) {
    val color = TaskerColors.of(status)
    if (status == SessionStatus.Working || status == SessionStatus.Starting) {
        val pulse by rememberInfiniteTransition().animateFloat(
            initialValue = 0.3f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        )
        Box(Modifier.size(size).alpha(pulse).clip(CircleShape).background(color))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(color))
    }
}
