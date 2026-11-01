package app.aerie.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.settings.domain.AppSettings
import app.aerie.ui.common.DialogFrame
import app.aerie.ui.common.Picker
import app.aerie.ui.common.AerieColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Aerie's settings: theme, terminal colours and font, interface size. Changes apply at once (so the user sees them)
 * and are saved; "Reset" goes back to the defaults.
 */
@Composable
fun SettingsDialog(
    settings: AppSettings,
    onChange: ((AppSettings) -> AppSettings) -> Unit,
    onClose: () -> Unit,
    /** The Sync section (its own state and use cases). */
    sync: @Composable () -> Unit = {},
) {
    // Reading the installed fonts takes a moment the first time.
    val fonts by produceState<List<String>?>(null) { value = withContext(Dispatchers.IO) { MonospaceFonts.installed() } }

    DialogFrame("Settings", onClose, null, width = 520.dp, scrollable = true) {
        Section("Appearance")
        Picker("Theme", AppSettings.Theme.entries, settings.theme, "Pick a theme", { it.label }) { t -> onChange { it.copy(theme = t) } }
        Picker("Terminal colours", AppSettings.TerminalColors.entries, settings.terminalColors, "Pick colours", { it.label }) { c ->
            onChange { it.copy(terminalColors = c) }
        }
        Picker("Interface size", AppSettings.InterfaceSize.entries, settings.interfaceSize, "Pick a size", { it.label }) { s ->
            onChange { it.copy(interfaceSize = s) }
        }

        Section("Terminal font")
        val choices = listOf(DEFAULT_FONT) + (fonts ?: emptyList())
        Picker("Font", choices, settings.terminalFont ?: DEFAULT_FONT, if (fonts == null) "Reading fonts…" else "Pick a font", { it }) { f ->
            onChange { it.copy(terminalFont = f.takeUnless { name -> name == DEFAULT_FONT }) }
        }
        val sizes = (AppSettings.MIN_FONT_SIZE..AppSettings.MAX_FONT_SIZE).toList()
        Picker("Size", sizes, settings.terminalFontSize, "Pick a size", { "$it pt" }) { s -> onChange { it.copy(terminalFontSize = s) } }
        FontSample()
        Text(
            "Open terminals use this size; the master panel one point less. Previews on the canvas scale to fit.",
            color = AerieColors.textMuted, fontSize = 12.sp,
        )

        Section("Sync")
        sync()

        Section("Help")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(settings.showGetStarted, { show -> onChange { it.copy(showGetStarted = show) } })
            Text("Show “Get started” on canvases without workspaces", color = AerieColors.text, fontSize = 13.sp)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { onChange { AppSettings() } }) { Text("Reset to defaults") }
            Spacer(Modifier.weight(1f))
            Button(onClick = onClose) { Text("Done") }
        }
    }
}

@Composable
private fun Section(title: String) {
    Text(title, color = AerieColors.text, fontSize = 14.sp)
}

/** A line in the chosen terminal font and colours, to see the choice before opening a terminal. */
@Composable
private fun FontSample() {
    val font = LocalTerminalFont.current
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(AerieColors.terminalBackground).padding(10.dp)) {
        BasicText(
            "~/shop \$ git status   0O 1lI {}[] => != ✓",
            style = TextStyle(color = AerieColors.terminalForeground, fontFamily = font.family, fontSize = font.size),
        )
    }
}

private const val DEFAULT_FONT = "Default monospace"
