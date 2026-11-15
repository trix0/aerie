package app.aerie.ui.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.SystemFont
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.aerie.app.AerieServices
import app.aerie.sessions.domain.TerminalPalette
import app.aerie.settings.domain.AppSettings
import app.aerie.ui.common.AerieColors
import app.aerie.ui.common.UiPalette

/** The font open terminals are drawn with: [family] at [size] (the master panel uses one point less). */
data class TerminalFont(val family: FontFamily, val size: TextUnit) {
    val smaller: TextUnit get() = (size.value - 1).sp
}

val LocalTerminalFont = staticCompositionLocalOf { TerminalFont(FontFamily.Monospace, AppSettings.DEFAULT_FONT_SIZE.sp) }

/**
 * Keeps the theme in step with the settings and the system: [AerieColors] (the interface and the terminal colour
 * scheme) and whether the system is dark (for "Same as the system"). Called once, above all windows.
 */
@Composable
fun FollowAppearance(services: AerieServices) {
    val settings by services.settings.settings.collectAsState()
    val systemDark = isSystemInDarkTheme()
    LaunchedEffect(systemDark) { services.systemDark = systemDark }
    // Read here, not inside SideEffect: reads in a side effect do not make this recompose when the settings change.
    val palette = if (settings.darkTheme(systemDark)) UiPalette.Dark else UiPalette.Light
    val terminal = if (settings.darkTerminals(systemDark)) TerminalPalette.Dark else TerminalPalette.Light
    SideEffect {
        AerieColors.palette = palette
        AerieColors.terminal = terminal
    }
}

/** [content] at the chosen interface size, with the chosen terminal font. Wraps each window's content. */
@OptIn(ExperimentalTextApi::class)
@Composable
fun WithAppearance(services: AerieServices, content: @Composable () -> Unit) {
    val settings by services.settings.settings.collectAsState()
    val density = LocalDensity.current
    val scale = settings.interfaceSize.scale
    val family = remember(settings.terminalFont) {
        settings.terminalFont?.let { FontFamily(SystemFont(it)) } ?: FontFamily.Monospace
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale),
        LocalTerminalFont provides TerminalFont(family, settings.terminalFontSize.sp),
    ) { app.aerie.ui.common.AerieTheme(content) }
}
