package app.aerie.ui.common

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Spacing: multiples of 4 only (see CONTRIBUTING.md). Dialogs pad with [l]/[xl], groups with [l], rows apart by [s]/[m].
 */
object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

/** Corner radii: controls 6, cards 8, dialogs 12 (outer = inner + padding, roughly). */
object Radius {
    val control = RoundedCornerShape(6.dp)
    val card = RoundedCornerShape(8.dp)
    val dialog = RoundedCornerShape(12.dp)
}

/**
 * The type scale (ratio about 1.2 from a 13sp body). Hierarchy comes from weight and colour more than size: a
 * dialog has one [title]; sections use [section]; labels [label]; explanations [help] in the muted colour.
 */
object AerieType {
    val title = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val section = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val label = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontSize = 13.sp, lineHeight = 19.sp)
    val help = TextStyle(fontSize = 12.sp, lineHeight = 17.sp)
    val caption = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp)
    val mono = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontFamily = FontFamily.Monospace)
}

/**
 * Material components (fields, buttons, checkboxes, menus) in Aerie's colours and type scale, so they look like the
 * rest of Aerie in both themes instead of Material's own defaults. Wraps each window's content.
 */
@Composable
fun AerieTheme(content: @Composable () -> Unit) {
    val p = AerieColors.palette
    val scheme = if (p.dark) {
        darkColorScheme(
            primary = p.accent, onPrimary = Color.White, primaryContainer = p.accent.copy(alpha = 0.22f), onPrimaryContainer = p.text,
            secondary = p.accent, onSecondary = Color.White, secondaryContainer = p.accent.copy(alpha = 0.18f), onSecondaryContainer = p.text,
            background = p.canvas, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surfaceRaised, onSurfaceVariant = p.textMuted,
            surfaceContainerLowest = p.surfaceSunken, surfaceContainerLow = p.surface, surfaceContainer = p.surfaceRaised,
            surfaceContainerHigh = p.surfaceRaised, surfaceContainerHighest = p.surfaceRaised, surfaceTint = Color.Transparent,
            outline = p.control, outlineVariant = p.divider,
            error = AerieColors.error, onError = Color.White,
        )
    } else {
        lightColorScheme(
            primary = p.accent, onPrimary = Color.White, primaryContainer = p.accent.copy(alpha = 0.14f), onPrimaryContainer = p.text,
            secondary = p.accent, onSecondary = Color.White, secondaryContainer = p.accent.copy(alpha = 0.12f), onSecondaryContainer = p.text,
            background = p.canvas, onBackground = p.text,
            surface = p.surface, onSurface = p.text, surfaceVariant = p.surfaceRaised, onSurfaceVariant = p.textMuted,
            surfaceContainerLowest = p.surfaceSunken, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
            surfaceContainerHigh = p.surface, surfaceContainerHighest = p.surfaceRaised, surfaceTint = Color.Transparent,
            outline = p.control, outlineVariant = p.divider,
            error = AerieColors.error, onError = Color.White,
        )
    }
    val base = Typography()
    val typography = Typography(
        titleLarge = AerieType.title, titleMedium = AerieType.section, titleSmall = AerieType.label,
        bodyLarge = AerieType.body.copy(fontSize = 14.sp, lineHeight = 20.sp), bodyMedium = AerieType.body, bodySmall = AerieType.help,
        labelLarge = AerieType.label, labelMedium = AerieType.help.copy(fontWeight = FontWeight.Medium), labelSmall = AerieType.caption,
        displayLarge = base.displayLarge, displayMedium = base.displayMedium, displaySmall = base.displaySmall,
        headlineLarge = base.headlineLarge, headlineMedium = base.headlineMedium, headlineSmall = base.headlineSmall,
    )
    val shapes = Shapes(
        extraSmall = Radius.control, small = Radius.control, medium = Radius.card, large = Radius.dialog, extraLarge = Radius.dialog,
    )
    MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
}
