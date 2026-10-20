package app.tasker.settings.application

import app.tasker.settings.domain.AppSettings

/** Use case: the user changes how Tasker looks (theme, terminal colours and font, interface size). */
class UpdateSettings(private val store: SettingsStore) {
    operator fun invoke(change: (AppSettings) -> AppSettings): AppSettings {
        val updated = change(store.settings.value).normalized()
        store.set(updated)
        return updated
    }
}
