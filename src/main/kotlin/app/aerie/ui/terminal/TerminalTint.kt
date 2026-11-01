package app.aerie.ui.terminal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import app.aerie.canvas.domain.Tint
import app.aerie.ui.common.AerieColors

/** The colour of the workspace whose terminal is drawn below (its terminal colour); null: the theme's background. */
val LocalTerminalTint = compositionLocalOf<Tint?> { null }

/** How much of the workspace's colour is mixed into the terminal background: enough to tell apart, text stays readable. */
private const val TINT_SHARE = 0.16f

/** The terminal background for the current [LocalTerminalTint]. */
val terminalBackground: Color
    @Composable get() = LocalTerminalTint.current
        ?.let { lerp(AerieColors.terminalBackground, AerieColors.tint(it), TINT_SHARE) }
        ?: AerieColors.terminalBackground
