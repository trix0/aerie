package app.aerie.automation.application

import app.aerie.sharing.application.ExportSetup
import app.aerie.sharing.application.ImportSetup
import app.aerie.sharing.application.OpenedSetup
import app.aerie.sharing.application.SetupException
import app.aerie.sharing.domain.ProjectPart
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.ProjectId
import java.io.File

/**
 * Setup files for outside callers: export this setup for a colleague, look into one, import one. Secrets left out of
 * a file are not asked for here: the user fills them in in the app (Import setup, or later in presets and MCP servers).
 */
class SharingAutomation(
    private val export: ExportSetup,
    private val import: ImportSetup,
    private val presetOf: (String) -> PresetId,
    private val projectOf: (String) -> ProjectId,
) {
    private val partNames = ProjectPart.entries.associateBy { it.name.snake() }

    /** Writes a setup file to [path]. Null lists mean the defaults: the user's own presets, every project with a repository. */
    fun exportSetup(path: String, settings: Boolean, presets: List<String>?, projects: List<String>?, parts: List<String>?, leaveOutSecrets: Boolean): Map<String, Any?> {
        val (draft, ids) = export.draft()
        val wanted = parts?.map { partNames[it] ?: throw AutomationException("No part '$it'. Parts: ${partNames.keys.joinToString()}") }?.toSet()
        val projectIds = projects?.map(projectOf)?.toSet()
            ?: draft.projects.zip(ids).filter { (p, _) -> p.remoteUrl != null || p.parts.isNotEmpty() }.map { it.second }.toSet()
        val choice = ExportSetup.Choice(
            settings = settings,
            presets = presets?.map(presetOf)?.toSet() ?: export.suggestedPresets(),
            projects = draft.projects.zip(ids).filter { it.second in projectIds }.associate { (p, id) -> id to (wanted?.intersect(p.parts) ?: p.parts) },
            leaveOutSecrets = leaveOutSecrets,
        )
        return when (val r = export(File(path), choice)) {
            is ExportSetup.Result.Saved -> mapOf("saved" to r.file.absolutePath, "leftOutSecrets" to r.leftOut.map { (owner, key) -> mapOf("owner" to owner, "key" to key) }) +
                describe(export.preview(choice))
            ExportSetup.Result.NothingChosen -> throw AutomationException("Nothing to export: choose settings, presets or projects.")
            is ExportSetup.Result.Failed -> throw AutomationException("Could not save it: ${r.reason}")
        }
    }

    /** What the setup file at [path] holds, and where each project would go here. */
    fun readSetup(path: String): Map<String, Any?> {
        val opened = open(path)
        val everything = import.everything(opened)
        return describe(opened.setup) + mapOf(
            "targets" to everything.projects.map { pick ->
                when (val t = pick.target) {
                    is ImportSetup.Target.Existing -> mapOf("project" to opened.setup.projects[pick.index].name, "into" to "existing", "id" to t.id.value)
                    is ImportSetup.Target.Folder -> mapOf("project" to opened.setup.projects[pick.index].name, "into" to "folder", "folder" to t.path)
                }
            },
            "missingSecrets" to opened.setup.missingSecrets.map { mapOf("owner" to it.owner, "key" to it.key) },
        )
    }

    /**
     * Imports from the setup file at [path]: everything by default; [projects] names the setup's projects to take
     * (others are skipped), [folders] puts a project (by its name in the setup) in a folder instead of the suggested place.
     */
    fun importSetup(path: String, settings: Boolean, presets: Boolean, projects: List<String>?, folders: Map<String, String>): Map<String, Any?> {
        val opened = open(path)
        val everything = import.everything(opened)
        val names = opened.setup.projects.map { it.name }
        projects?.firstOrNull { it !in names }?.let { throw AutomationException("The setup has no project '$it'. It has: ${names.joinToString()}") }
        folders.keys.firstOrNull { it !in names }?.let { throw AutomationException("The setup has no project '$it'. It has: ${names.joinToString()}") }
        val choice = everything.copy(
            settings = settings && everything.settings,
            presets = if (presets) everything.presets else emptySet(),
            projects = everything.projects.filter { projects == null || names[it.index] in projects }.map { pick ->
                folders[names[pick.index]]?.let { pick.copy(target = ImportSetup.Target.Folder(it)) } ?: pick
            },
        )
        val r = import(opened, choice)
        return mapOf("imported" to r.done, "problems" to r.problems, "cloning" to r.cloning,
            "missingSecrets" to opened.setup.missingSecrets.map { mapOf("owner" to it.owner, "key" to it.key) },
            "note" to "Blank secrets are filled in by the user in the app (Agent presets…, MCP servers for the project).")
    }

    private fun open(path: String): OpenedSetup = try {
        import.open(File(path))
    } catch (e: SetupException) {
        throw AutomationException(e.message ?: "Could not read the setup file.")
    }

    private fun describe(s: app.aerie.sharing.domain.SharedSetup): Map<String, Any?> = mapOf(
        "settings" to (s.settings != null),
        "presets" to s.presets.map { mapOf("id" to it.id.value, "name" to it.name, "command" to it.command) },
        "projects" to s.projects.map { p ->
            mapOf("name" to p.name, "remote" to p.remoteUrl, "parts" to p.parts.map { it.name.snake() })
        },
    )

    private fun String.snake() = replace(Regex("([a-z])([A-Z])"), "$1_$2").lowercase()
}
