package app.aerie.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.aerie.settings.domain.AppSettings
import app.aerie.ui.common.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    /** Opens "Export setup" (for a colleague); the Settings close. */
    onExportSetup: () -> Unit = {},
    /** Picks a setup file and opens "Import setup"; the Settings close. */
    onImportSetup: () -> Unit = {},
) {
    // Reading the installed fonts takes a moment the first time.
    val fonts by produceState<List<String>?>(null) { value = withContext(Dispatchers.IO) { MonospaceFonts.installed() } }

    val pages = buildList {
        add(SettingsPage.Appearance)
        add(SettingsPage.Terminal)
        add(SettingsPage.Sync)
        add(SettingsPage.Share)
        add(SettingsPage.Summaries)
        if (claudeCommand != null) add(SettingsPage.ClaudeCode)
        add(SettingsPage.Help)
    }
    var page by remember { mutableStateOf(0) }

    DialogFrame(
        "Settings", onClose, null, width = 880.dp, height = 640.dp, bodyPadding = PaddingValues(0.dp),
        footer = {
            QuietButton("Reset to defaults", { onChange { AppSettings() } })
            Spacer(Modifier.weight(1f))
            PrimaryButton("Done", onClose)
        },
    ) {
        NavLayout(pages.map { NavItem(it.label) }, page.coerceAtMost(pages.lastIndex), { page = it }) {
            when (pages[page.coerceAtMost(pages.lastIndex)]) {
                SettingsPage.Appearance -> AppearancePage(settings, onChange)
                SettingsPage.Terminal -> TerminalPage(settings, fonts, onChange)
                SettingsPage.Sync -> {
                    SectionHeader("Sync", "An encrypted copy of Aerie's state in your own private git repository, for your other computers.")
                    sync()
                }
                SettingsPage.Share -> SharePage(onExportSetup, onImportSetup)
                SettingsPage.Summaries -> SummariesPage(settings, onChange)
                SettingsPage.ClaudeCode -> ConnectClaude(claudeCommand!!)
                SettingsPage.Help -> {
                    SectionHeader("Help")
                    Group {
                        CheckRow(
                            settings.showGetStarted, { show -> onChange { it.copy(showGetStarted = show) } },
                            "Show “Get started” on canvases without workspaces",
                            "A short guide in the middle of an empty canvas.",
                        )
                    }
                }
            }
        }
    }
}

private enum class SettingsPage(val label: String) {
    Appearance("Appearance"), Terminal("Terminal"), Sync("Sync"), Share("Share"), Summaries("Summaries"), ClaudeCode("Claude Code"), Help("Help"),
}

@Composable
private fun SharePage(onExport: () -> Unit, onImport: () -> Unit) {
    SectionHeader("Share", "Set up a colleague's Aerie like yours, with one file.")
    Group(title = "Export setup", description = "Settings, agent presets and, per project, its MCP servers, links, terminal buttons, workspace scripts, files copied into worktrees and background. You choose what goes in; secrets are left out.") {
        Row { PrimaryButton("Export setup…", onExport) }
    }
    Group(title = "Import setup", description = "Open a setup file a colleague sent you, and choose what to take. Repositories you don't have yet are cloned.") {
        Row { SecondaryButton("Import setup…", onImport) }
    }
    Notice(NoticeKind.Info, "Not shared: canvases, workspaces, notes, terminal output, conversations and sync. For your own computers, use Sync.")
}

/** The models a summary can be written with: Claude Code's aliases ("" is Claude Code's own default). */
private val SUMMARY_MODELS = listOf("" to "Claude Code's default", "haiku" to "Haiku: fastest, lightest on usage", "sonnet" to "Sonnet", "opus" to "Opus")

@Composable
private fun SummariesPage(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SectionHeader("Summaries", "The Summary view of a terminal (Shift+Y): its conversation, an outline, and a summary by Claude.")
    Group {
        CheckRow(
            settings.claudeSummaries, { on -> onChange { it.copy(claudeSummaries = on) } },
            "Summaries written by Claude",
            "Made by your own Claude Code (no API key), so they count toward your Claude usage. Off: the outline only, made without AI.",
        )
        HorizontalLine()
        SettingRow("Model", "A smaller model is faster and uses much less.") {
            Picker(
                null, SUMMARY_MODELS, SUMMARY_MODELS.firstOrNull { it.first == settings.summaryModel.orEmpty() } ?: SUMMARY_MODELS.first(),
                "Pick a model", { it.second }, Modifier.width(240.dp),
            ) { (alias, _) -> onChange { it.copy(summaryModel = alias.ifEmpty { null }) } }
        }
    }
    Notice(
        NoticeKind.Info,
        "A summary updates when the agent pauses (finishes its turn or asks you), only for summaries that are open or set to " +
            "201cKeep summarized201d, and only with what was added since. The first one is made when you click 201cSummarize with Claude201d.",
    )
}

@Composable
private fun AppearancePage(settings: AppSettings, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SectionHeader("Appearance", "Changes apply at once.")
    Group {
        SettingRow("Theme", "The colours of Aerie's interface.") {
            Picker(null, AppSettings.Theme.entries, settings.theme, "Pick a theme", { it.label }, Modifier.width(240.dp)) { t -> onChange { it.copy(theme = t) } }
        }
        HorizontalLine()
        SettingRow("Terminal colours", "Light or dark terminals, apart from the interface.") {
            Picker(null, AppSettings.TerminalColors.entries, settings.terminalColors, "Pick colours", { it.label }, Modifier.width(240.dp)) { c ->
                onChange { it.copy(terminalColors = c) }
            }
        }
        HorizontalLine()
        SettingRow("Interface size", "Scales everything but the terminals' text.") {
            Picker(null, AppSettings.InterfaceSize.entries, settings.interfaceSize, "Pick a size", { it.label }, Modifier.width(240.dp)) { s ->
                onChange { it.copy(interfaceSize = s) }
            }
        }
    }
}

@Composable
private fun TerminalPage(settings: AppSettings, fonts: List<String>?, onChange: ((AppSettings) -> AppSettings) -> Unit) {
    SectionHeader("Terminal", "The font open terminals are drawn with.")
    Group {
        val choices = listOf(DEFAULT_FONT) + (fonts ?: emptyList())
        SettingRow("Font", if (fonts == null) "Reading the installed fonts…" else "Monospace fonts installed on this computer.") {
            Picker(null, choices, settings.terminalFont ?: DEFAULT_FONT, "Pick a font", { it }, Modifier.width(240.dp)) { f ->
                onChange { it.copy(terminalFont = f.takeUnless { name -> name == DEFAULT_FONT }) }
            }
        }
        HorizontalLine()
        val sizes = (AppSettings.MIN_FONT_SIZE..AppSettings.MAX_FONT_SIZE).toList()
        SettingRow("Size", "Open terminals use this size, the master panel one point less. Previews on the canvas scale to fit.") {
            Picker(null, sizes, settings.terminalFontSize, "Pick a size", { "$it pt" }, Modifier.width(240.dp)) { s -> onChange { it.copy(terminalFontSize = s) } }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
        Text("Preview", style = AerieType.label, color = AerieColors.text)
        FontSample()
    }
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
    SectionHeader("Claude Code outside Aerie", "Let a Claude Code started elsewhere see and drive Aerie.")
    Notice(NoticeKind.Info, "Agents in Aerie's terminals and the master terminal can already drive Aerie: nothing to do for them.")
    Group(title = "Another terminal or your IDE", description = "Run this command once in a terminal; Claude Code then has Aerie's tools there too.") {
        Row(horizontalArrangement = Arrangement.spacedBy(Space.m), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton(if (copied) "✓ Copied" else "Copy the command", {
                app.aerie.ui.terminal.copyToClipboard(command)
                copied = true
            })
            if (copied) HelpText("Paste it in a terminal and press Enter.")
        }
    }
}

/** A line in the chosen terminal font and colours, to see the choice before opening a terminal. */
@Composable
private fun FontSample() {
    val font = LocalTerminalFont.current
    Box(
        Modifier.fillMaxWidth().clip(Radius.card).background(AerieColors.terminalBackground)
            .border(1.dp, AerieColors.divider, Radius.card).padding(horizontal = Space.l, vertical = Space.m),
    ) {
        BasicText(
            "~/shop \$ git status   0O 1lI {}[] => != ✓",
            style = TextStyle(color = AerieColors.terminalForeground, fontFamily = font.family, fontSize = font.size),
        )
    }
}

private const val DEFAULT_FONT = "Default monospace"
