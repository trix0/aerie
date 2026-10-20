package app.tasker.settings.application

import app.tasker.settings.domain.AppSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Port: where the settings are kept. */
interface SettingsRepository {
    fun load(): AppSettings?
    fun save(settings: AppSettings)
}

/** The app's settings, loaded once and saved on every change. */
class SettingsStore(private val repository: SettingsRepository) {
    private val state = MutableStateFlow(repository.load()?.normalized() ?: AppSettings())
    val settings: StateFlow<AppSettings> = state

    internal fun set(settings: AppSettings) {
        if (settings == state.value) return
        state.value = settings
        repository.save(settings)
    }
}
