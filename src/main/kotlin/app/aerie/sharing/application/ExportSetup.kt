package app.aerie.sharing.application

import app.aerie.agents.application.PresetStore
import app.aerie.agents.domain.PresetLibrary
import app.aerie.canvas.application.BackgroundPictures
import app.aerie.projects.application.ActionFiles
import app.aerie.projects.application.ProjectStore
import app.aerie.settings.application.SettingsStore
import app.aerie.sharing.domain.ProjectPart
import app.aerie.sharing.domain.Secrets
import app.aerie.sharing.domain.SharedProject
import app.aerie.sharing.domain.SharedSetup
import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import java.io.File

/**
 * Use case: "Export setup…": writes how Aerie is set up here (the settings, presets and projects' parts the user ticked)
 * to a setup file for a colleague. Values that look like secrets are left out unless the user keeps them.
 */
class ExportSetup(
    private val projects: ProjectStore,
    private val presets: PresetStore,
    private val settings: SettingsStore,
    private val actionFiles: ActionFiles,
    private val pictures: BackgroundPictures,
    private val files: SetupFiles,
    private val clock: Clock,
    /** This computer's home folder and its separator. */
    private val home: Pair<String, Char>,
) {
    data class Choice(
        val settings: Boolean = true,
        val presets: Set<PresetId>,
        val projects: Map<ProjectId, Set<ProjectPart>>,
        val leaveOutSecrets: Boolean = true,
    )

    sealed interface Result {
        /** Written; [leftOut] are the values left out as secrets (owner, name). */
        data class Saved(val file: File, val leftOut: List<Pair<String, String>>) : Result
        data object NothingChosen : Result
        data class Failed(val reason: String) : Result
    }

    /** Everything that could be shared, with the projects in list order (ids alongside). */
    fun draft(): Pair<SharedSetup, List<ProjectId>> {
        val all = projects.all()
        val setup = SharedSetup(
            settings = settings.settings.value,
            presets = presets.library.value.presets,
            projects = all.map { (p, store) -> SharedProject.of(p, store.canvas.value.background) },
            exportedAt = clock.nowMillis(),
            home = home.first,
            separator = home.second,
        )
        return setup to all.map { it.first.id }
    }

    /** The presets ticked at first: the user's own and the built-in ones they changed. */
    fun suggestedPresets(): Set<PresetId> {
        val builtIn = PresetLibrary.builtIn().presets
        return presets.library.value.presets.filter { it !in builtIn }.map { it.id }.toSet()
    }

    /** The setup [choice] makes, as it would be written. */
    fun preview(choice: Choice): SharedSetup {
        val (draft, ids) = draft()
        val chosen = draft.copy(
            settings = draft.settings.takeIf { choice.settings },
            presets = draft.presets.filter { it.id in choice.presets },
            projects = draft.projects.zip(ids).mapNotNull { (p, id) -> choice.projects[id]?.let(p::only) },
        )
        return if (choice.leaveOutSecrets) Secrets.leftOut(chosen) else chosen
    }

    operator fun invoke(target: File, choice: Choice): Result {
        val setup = preview(choice)
        if (setup.isEmpty) return Result.NothingChosen
        val attachments = buildMap {
            setup.projects.forEach { p ->
                p.terminalActions.orEmpty().flatMap { it.files }.forEach { name -> actionFiles.file(name)?.let { put(name, it) } }
                p.background?.picture?.let { name -> pictures.file(name)?.let { put(name, it) } }
            }
        }
        val file = if (target.name.endsWith(".$SETUP_EXTENSION")) target else File(target.path + ".$SETUP_EXTENSION")
        return try {
            files.write(file, setup, attachments)
            val leftOut = if (choice.leaveOutSecrets) Secrets.found(preview(choice.copy(leaveOutSecrets = false))) else emptyList()
            Result.Saved(file, leftOut)
        } catch (e: Exception) {
            Result.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}
