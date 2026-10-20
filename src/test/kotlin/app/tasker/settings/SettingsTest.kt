package app.tasker.settings

import app.tasker.sessions.domain.TerminalPalette
import app.tasker.settings.application.SettingsRepository
import app.tasker.settings.application.SettingsStore
import app.tasker.settings.application.UpdateSettings
import app.tasker.settings.domain.AppSettings
import app.tasker.settings.infrastructure.JsonSettingsRepository
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SettingsTest {
    private class MemoryRepository : SettingsRepository {
        var saved: AppSettings? = null
        var saves = 0
        override fun load() = saved
        override fun save(settings: AppSettings) { saved = settings; saves++ }
    }

    @Test fun `the theme and terminal colours follow the system unless chosen`() {
        val system = AppSettings()
        assertTrue(system.darkTheme(systemDark = true))
        assertFalse(system.darkTheme(systemDark = false))
        assertFalse(system.darkTerminals(systemDark = false))
        val lightWithDarkTerminals = AppSettings(theme = AppSettings.Theme.Light, terminalColors = AppSettings.TerminalColors.Dark)
        assertFalse(lightWithDarkTerminals.darkTheme(systemDark = true))
        assertTrue(lightWithDarkTerminals.darkTerminals(systemDark = false))
    }

    @Test fun `changes are kept in range and saved once`() {
        val repository = MemoryRepository()
        val update = UpdateSettings(SettingsStore(repository))
        val updated = update { it.copy(terminalFontSize = 99, terminalFont = "  ") }
        assertEquals(AppSettings.MAX_FONT_SIZE, updated.terminalFontSize)
        assertNull(updated.terminalFont)
        assertEquals(updated, repository.saved)
        update { it.copy(terminalFontSize = 99) }
        assertEquals(1, repository.saves)
    }

    @Test fun `the settings file keeps every value and copes with a broken one`() {
        val dir = Files.createTempDirectory("tasker-settings").toFile()
        val file = JsonSettingsRepository(dir)
        val settings = AppSettings(
            AppSettings.Theme.Light, AppSettings.TerminalColors.Dark, "JetBrains Mono", 16, AppSettings.InterfaceSize.Large,
        )
        file.save(settings)
        assertEquals(settings, file.load())
        dir.resolve("settings.json").writeText("""{"theme": "Purple", "terminalFontSize": 12}""")
        assertEquals(AppSettings(terminalFontSize = 12), file.load())
        dir.resolve("settings.json").writeText("not json")
        assertNull(file.load())
        dir.deleteRecursively()
    }

    @Test fun `palettes give their basic colours, then xterm's cube and greys`() {
        assertEquals(TerminalPalette.Light.base16[1], TerminalPalette.Light.indexed(1))
        assertEquals(TerminalPalette.argb(255, 0, 0), TerminalPalette.Dark.indexed(196))
        assertEquals(TerminalPalette.argb(8, 8, 8), TerminalPalette.Dark.indexed(232))
        assertEquals(TerminalPalette.Dark.indexed(255), TerminalPalette.Dark.indexed(999))
    }
}
