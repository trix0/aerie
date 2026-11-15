package app.aerie.settings.infrastructure

import app.aerie.settings.application.SettingsRepository
import app.aerie.settings.domain.AppSettings
import app.aerie.shared.files.AppData
import app.aerie.shared.json.MiniJson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Adapter: `settings.json` in the app-data folder. Unknown or missing values fall back to the defaults. */
class JsonSettingsRepository(dir: File = AppData.dir) : SettingsRepository {
    private val file = File(dir, "settings.json")

    override fun load(): AppSettings? {
        if (!file.isFile) return null
        return try {
            val m = MiniJson.parse(file.readText()) as Map<*, *>
            val defaults = AppSettings()
            AppSettings(
                theme = AppSettings.Theme.entries.firstOrNull { it.name == m["theme"] } ?: defaults.theme,
                terminalColors = AppSettings.TerminalColors.entries.firstOrNull { it.name == m["terminalColors"] } ?: defaults.terminalColors,
                terminalFont = m["terminalFont"] as? String,
                terminalFontSize = (m["terminalFontSize"] as? Number)?.toInt() ?: defaults.terminalFontSize,
                interfaceSize = AppSettings.InterfaceSize.entries.firstOrNull { it.name == m["interfaceSize"] } ?: defaults.interfaceSize,
                showGetStarted = m["showGetStarted"] as? Boolean ?: defaults.showGetStarted,
                claudeSummaries = m["claudeSummaries"] as? Boolean ?: defaults.claudeSummaries,
                summaryModel = (m["summaryModel"] as? String)?.takeIf { it.isNotBlank() },
            )
        } catch (e: Exception) {
            System.err.println("Aerie: could not read ${file.path}: ${e.message}. Using the default settings.")
            null
        }
    }

    override fun save(settings: AppSettings) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(
            MiniJson.write(
                mapOf(
                    "theme" to settings.theme.name,
                    "terminalColors" to settings.terminalColors.name,
                    "terminalFont" to settings.terminalFont,
                    "terminalFontSize" to settings.terminalFontSize,
                    "interfaceSize" to settings.interfaceSize.name,
                    "showGetStarted" to settings.showGetStarted,
                    "claudeSummaries" to settings.claudeSummaries,
                    "summaryModel" to settings.summaryModel,
                ),
            ),
        )
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
