package app.tasker.agents.application

import app.tasker.agents.domain.PresetLibrary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Holds the preset library and saves every change right away (it changes rarely). Use cases are the only writers. */
class PresetStore(private val repository: PresetRepository) {
    private val lock = Any()
    private val state = MutableStateFlow(repository.load() ?: PresetLibrary.builtIn().also(repository::save))
    val library: StateFlow<PresetLibrary> = state.asStateFlow()

    fun change(block: (PresetLibrary) -> PresetLibrary): PresetLibrary = synchronized(lock) {
        val next = block(state.value)
        if (next != state.value) {
            state.value = next
            repository.save(next)
        }
        next
    }
}
