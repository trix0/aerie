package app.aerie.sharing.infrastructure

import app.aerie.agents.domain.AgentPreset
import app.aerie.agents.domain.McpInput
import app.aerie.agents.domain.TaskInput
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.canvas.domain.Tint
import app.aerie.projects.domain.ExternalWorkspaces
import app.aerie.projects.domain.LinkRule
import app.aerie.projects.domain.McpServer
import app.aerie.projects.domain.TerminalAction
import app.aerie.settings.domain.AppSettings
import app.aerie.sharing.application.OpenedSetup
import app.aerie.sharing.application.SetupException
import app.aerie.sharing.application.SetupFiles
import app.aerie.sharing.domain.SharedProject
import app.aerie.sharing.domain.SharedSetup
import app.aerie.shared.json.MiniJson
import app.aerie.shared.kernel.PresetId
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Adapter: a setup file is a zip with `setup.json` (format `aerie-setup`, version 1) and the files it uses under
 * `files/`, by the names the setup gives them. Reading takes only those two kinds of entry, plain file names, and at
 * most [MAX_UNPACKED] bytes in all.
 */
class ZipSetupFiles(private val temp: () -> File = { Files.createTempDirectory("aerie-setup").toFile().apply { deleteOnExit() } }) : SetupFiles {

    override fun write(target: File, setup: SharedSetup, attachments: Map<String, File>) {
        target.absoluteFile.parentFile?.mkdirs()
        val partial = File(target.path + ".tmp")
        ZipOutputStream(partial.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry(SETUP))
            zip.write(MiniJson.write(toMap(setup)).encodeToByteArray())
            zip.closeEntry()
            attachments.toSortedMap().forEach { (name, file) ->
                require(NAME.matches(name)) { "unsafe file name $name" }
                zip.putNextEntry(ZipEntry(FILES + name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        Files.move(partial.toPath(), target.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }

    override fun read(source: File): OpenedSetup {
        if (!source.isFile) throw SetupException("${source.path} is not there.")
        try {
            ZipFile(source).use { zip ->
                val json = zip.getEntry(SETUP) ?: throw SetupException("${source.name} is not an Aerie setup file.")
                var total = json.size.coerceAtLeast(0)
                val setup = fromMap(MiniJson.parse(zip.getInputStream(json).readBytes().decodeToString()) as? Map<*, *>
                    ?: throw SetupException("${source.name} is not an Aerie setup file."))
                val dir = temp()
                val attachments = LinkedHashMap<String, File>()
                zip.entries().asSequence().filter { it.name.startsWith(FILES) && !it.isDirectory }.forEach { entry ->
                    val name = entry.name.removePrefix(FILES)
                    if (!NAME.matches(name)) return@forEach
                    val bytes = zip.getInputStream(entry).readBytes()
                    total += bytes.size
                    if (total > MAX_UNPACKED) throw SetupException("${source.name} unpacks to more than ${MAX_UNPACKED shr 20} MB.")
                    // In a folder of its own under the name the user gave it (a kept script is "script_<id>_<name>").
                    val own = File(dir, attachments.size.toString()).apply { mkdirs() }
                    val file = File(own, name.replace(KEPT_PREFIX, "").ifEmpty { name })
                    file.writeBytes(bytes)
                    attachments[name] = file
                }
                return OpenedSetup(setup, attachments, source)
            }
        } catch (e: SetupException) {
            throw e
        } catch (e: Exception) {
            throw SetupException("Could not read ${source.name}: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    // ------------------------------------------------------------------ JSON

    private fun toMap(s: SharedSetup): Map<String, Any?> = mapOf(
        "format" to FORMAT,
        "version" to VERSION,
        "exportedAt" to s.exportedAt,
        "home" to s.home,
        "separator" to s.separator.toString(),
        "settings" to s.settings?.let {
            mapOf(
                "theme" to it.theme.name, "terminalColors" to it.terminalColors.name, "terminalFont" to it.terminalFont,
                "terminalFontSize" to it.terminalFontSize, "interfaceSize" to it.interfaceSize.name,
                "claudeSummaries" to it.claudeSummaries, "summaryModel" to it.summaryModel,
            )
        },
        "presets" to s.presets.map {
            mapOf("id" to it.id.value, "name" to it.name, "command" to it.command, "env" to it.environment, "task" to it.taskInput.name, "mcp" to it.mcpInput.name)
        },
        "projects" to s.projects.map { p ->
            mapOf(
                "name" to p.name, "remote" to p.remoteUrl, "baseBranch" to p.baseBranch,
                "defaultPreset" to p.defaultPresetId?.value, "masterPreset" to p.masterPresetId?.value, "shareAerie" to p.shareAerie,
                "mcpServers" to p.mcpServers?.map {
                    when (it) {
                        is McpServer.Stdio -> mapOf("name" to it.name, "command" to it.command, "args" to it.args, "env" to it.environment)
                        is McpServer.Http -> mapOf("name" to it.name, "url" to it.url, "headers" to it.headers)
                    }
                },
                "linkRules" to p.linkRules?.map { mapOf("detect" to it.detect, "url" to it.url) },
                "terminalActions" to p.terminalActions?.map {
                    mapOf("name" to it.name, "icon" to it.icon, "kind" to it.kind.name, "text" to it.text, "enter" to it.enter, "script" to it.script, "shellInClaude" to it.shellInClaude)
                },
                "workspaceScripts" to p.workspaceScripts?.let {
                    mapOf("folder" to it.folder, "marker" to it.marker, "startIn" to it.startIn, "create" to it.create, "launch" to it.launch, "remove" to it.remove)
                },
                "copyIntoWorktrees" to p.copyIntoWorktrees,
                "background" to p.background?.let { mapOf("pattern" to it.pattern.name, "tint" to it.tint?.name, "picture" to it.picture) },
            )
        },
    )

    private fun fromMap(m: Map<*, *>): SharedSetup {
        if (m["format"] != FORMAT) throw SetupException("This is not an Aerie setup file.")
        val version = (m["version"] as? Number)?.toInt() ?: 0
        if (version > VERSION) throw SetupException("This setup file is from a newer Aerie: update Aerie to import it.")
        val defaults = AppSettings()
        return SharedSetup(
            settings = (m["settings"] as? Map<*, *>)?.let { s ->
                AppSettings(
                    theme = AppSettings.Theme.entries.firstOrNull { it.name == s["theme"] } ?: defaults.theme,
                    terminalColors = AppSettings.TerminalColors.entries.firstOrNull { it.name == s["terminalColors"] } ?: defaults.terminalColors,
                    terminalFont = s["terminalFont"] as? String,
                    terminalFontSize = (s["terminalFontSize"] as? Number)?.toInt() ?: defaults.terminalFontSize,
                    interfaceSize = AppSettings.InterfaceSize.entries.firstOrNull { it.name == s["interfaceSize"] } ?: defaults.interfaceSize,
                    claudeSummaries = s["claudeSummaries"] as? Boolean ?: defaults.claudeSummaries,
                    summaryModel = (s["summaryModel"] as? String)?.takeIf { it.isNotBlank() },
                ).normalized()
            },
            presets = maps(m["presets"]).map { p ->
                AgentPreset(
                    id = PresetId(p["id"] as? String ?: throw SetupException("A preset has no id.")),
                    name = p["name"] as? String ?: "",
                    command = p["command"] as? String ?: "",
                    environment = strings(p["env"]),
                    taskInput = TaskInput.entries.firstOrNull { it.name == p["task"] } ?: TaskInput.None,
                    mcpInput = McpInput.entries.firstOrNull { it.name == p["mcp"] } ?: McpInput.None,
                )
            },
            projects = maps(m["projects"]).map { p ->
                SharedProject(
                    name = p["name"] as? String ?: "Project",
                    remoteUrl = (p["remote"] as? String)?.takeIf { it.isNotBlank() },
                    baseBranch = (p["baseBranch"] as? String)?.takeIf { it.isNotBlank() },
                    defaultPresetId = (p["defaultPreset"] as? String)?.let(::PresetId),
                    masterPresetId = (p["masterPreset"] as? String)?.let(::PresetId),
                    shareAerie = p["shareAerie"] as? Boolean ?: false,
                    mcpServers = (p["mcpServers"] as? List<*>)?.let { list ->
                        list.mapNotNull { it as? Map<*, *> }.mapNotNull { s ->
                            val name = s["name"] as? String ?: return@mapNotNull null
                            val url = s["url"] as? String
                            if (url != null) McpServer.Http(name, url, strings(s["headers"]))
                            else McpServer.Stdio(name, s["command"] as? String ?: "", (s["args"] as? List<*>).orEmpty().map { it.toString() }, strings(s["env"]))
                        }
                    },
                    linkRules = (p["linkRules"] as? List<*>)?.mapNotNull { r -> (r as? Map<*, *>)?.let { LinkRule(it["detect"] as? String ?: "", it["url"] as? String ?: "") } },
                    terminalActions = (p["terminalActions"] as? List<*>)?.mapNotNull { a ->
                        (a as? Map<*, *>)?.let {
                            TerminalAction(
                                it["name"] as? String ?: "", it["icon"] as? String ?: "",
                                TerminalAction.Kind.entries.firstOrNull { k -> k.name == it["kind"] } ?: TerminalAction.Kind.Type,
                                it["text"] as? String ?: "", it["enter"] as? Boolean ?: true, it["script"] as? String ?: "", it["shellInClaude"] as? Boolean ?: true,
                            )
                        }
                    },
                    workspaceScripts = (p["workspaceScripts"] as? Map<*, *>)?.let {
                        ExternalWorkspaces(
                            it["folder"] as? String ?: "", it["marker"] as? String ?: "", it["startIn"] as? String ?: "",
                            it["create"] as? String ?: "", it["launch"] as? String ?: "", it["remove"] as? String ?: "",
                        )
                    },
                    copyIntoWorktrees = (p["copyIntoWorktrees"] as? List<*>)?.map { it.toString() },
                    background = (p["background"] as? Map<*, *>)?.let { b ->
                        CanvasBackground(
                            CanvasBackground.Pattern.entries.firstOrNull { it.name == b["pattern"] } ?: CanvasBackground.Pattern.Dots,
                            Tint.entries.firstOrNull { it.name == b["tint"] },
                            (b["picture"] as? String)?.takeIf { it.isNotBlank() },
                        )
                    },
                )
            },
            exportedAt = (m["exportedAt"] as? Number)?.toLong() ?: 0,
            home = m["home"] as? String,
            separator = (m["separator"] as? String)?.firstOrNull() ?: '/',
        )
    }

    private fun maps(value: Any?): List<Map<*, *>> = (value as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }

    private fun strings(value: Any?): Map<String, String> =
        (value as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v?.toString().orEmpty() } ?: emptyMap()

    private companion object {
        const val FORMAT = "aerie-setup"
        const val VERSION = 1
        const val SETUP = "setup.json"
        const val FILES = "files/"
        const val MAX_UNPACKED = 64L shl 20
        val NAME = Regex("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")
        val KEPT_PREFIX = Regex("^script_[0-9a-f]{8}_")
    }
}
