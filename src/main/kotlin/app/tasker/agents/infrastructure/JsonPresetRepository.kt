package app.tasker.agents.infrastructure

import app.tasker.agents.application.PresetRepository
import app.tasker.agents.domain.AgentPreset
import app.tasker.agents.domain.PresetLibrary
import app.tasker.agents.domain.McpInput
import app.tasker.agents.domain.TaskInput
import app.tasker.shared.files.AppData
import app.tasker.shared.json.MiniJson
import app.tasker.shared.kernel.PresetId
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Adapter: `presets.json` in the app-data folder. A file that cannot be read is kept as `presets.json.broken`. */
class JsonPresetRepository(dir: File = AppData.dir) : PresetRepository {
    private val file = File(dir, "presets.json")

    override fun load(): PresetLibrary? {
        if (!file.isFile) return null
        return try {
            fromMap(MiniJson.parse(file.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Tasker: could not read ${file.path}: ${e.message}. Starting with the built-in presets.")
            file.copyTo(File(file.path + ".broken"), overwrite = true)
            null
        }
    }

    override fun save(library: PresetLibrary) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(MiniJson.write(toMap(library)))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun toMap(library: PresetLibrary): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "presets" to library.presets.map { p ->
            mapOf(
                "id" to p.id.value,
                "name" to p.name,
                "command" to p.command,
                "env" to p.environment,
                "task" to p.taskInput.name,
                "mcp" to p.mcpInput.name,
            )
        },
    )

    private fun fromMap(m: Map<*, *>): PresetLibrary {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Presets are from a newer Tasker (schema $version)" }
        val presets = (m["presets"] as List<*>).map { it as Map<*, *> }.map { p ->
            AgentPreset(
                id = PresetId(p["id"] as String),
                name = p["name"] as String,
                command = p["command"] as? String ?: "",
                environment = (p["env"] as? Map<*, *>)?.entries?.associate { (k, v) -> k as String to v as String } ?: emptyMap(),
                taskInput = TaskInput.entries.firstOrNull { it.name == p["task"] } ?: TaskInput.None,
                // Missing in files written before MCP servers existed: the built-in preset's choice.
                mcpInput = McpInput.entries.firstOrNull { it.name == p["mcp"] }
                    ?: if (p["id"] == PresetLibrary.CLAUDE_CODE.value) McpInput.ClaudeConfigFile else McpInput.None,
            )
        }
        // Shell cannot be deleted in the app, but a hand-edited file might lack it.
        val withShell = if (presets.any { it.id == PresetLibrary.SHELL }) presets else presets + PresetLibrary.builtIn().shell
        return PresetLibrary(withShell)
    }

    companion object {
        const val SCHEMA_VERSION = 1
    }
}
