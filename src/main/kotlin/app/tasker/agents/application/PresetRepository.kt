package app.tasker.agents.application

import app.tasker.agents.domain.PresetLibrary

/** Port: where the agent presets are kept between launches. */
interface PresetRepository {
    /** The saved presets, or null on a fresh install (or when the file could not be read). */
    fun load(): PresetLibrary?
    fun save(library: PresetLibrary)
}
