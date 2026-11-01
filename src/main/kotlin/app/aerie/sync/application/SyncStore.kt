package app.aerie.sync.application

import app.aerie.sync.domain.SyncSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The sync settings in memory, saved on every change. */
class SyncStore(private val repository: SyncSettingsRepository) {
    private val state = MutableStateFlow(runCatching { repository.load() }.getOrDefault(SyncSettings()))
    val settings: StateFlow<SyncSettings> = state.asStateFlow()

    @Synchronized
    fun change(transform: (SyncSettings) -> SyncSettings) {
        val next = transform(state.value)
        if (next == state.value) return
        state.value = next
        repository.save(next)
    }
}
