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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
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
    /** The command that registers Aerie's MCP server with Claude Code; null while the server is not running. */
    claudeCommand: String? = null,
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

        if (claudeCommand != null) {
            Section("Claude Code outside Aerie")
            ConnectClaude(claudeCommand)
        }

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

/**
 * What "Connect Claude" is for, and the button that copies the command. Agents in Aerie's terminals and the master get
 * Aerie's MCP server by themselves; this is only for a Claude Code started elsewhere (another terminal, an IDE).
 */
@Composable
private fun ConnectClaude(command: String) {
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(4000)
            copied = false
        }
    }
    Text(
        "Agents in Aerie's terminals and the master terminal can already drive Aerie: nothing to do for them. " +
            "To let a Claude Code you start elsewhere (another terminal, your IDE) see and drive Aerie too, " +
            "run this command once in a terminal.",
        color = AerieColors.textMuted, fontSize = 12.sp,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = {
            app.aerie.ui.terminal.copyToClipboard(command)
            copied = true
        }) { Text(if (copied) "Copied! Paste it in a terminal" else "Copy the command") }
    }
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
