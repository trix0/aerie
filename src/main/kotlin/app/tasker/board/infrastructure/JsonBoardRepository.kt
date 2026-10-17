package app.tasker.board.infrastructure

import app.tasker.board.application.BoardRepository
import app.tasker.board.domain.Area
import app.tasker.board.domain.AreaLayout
import app.tasker.board.domain.Board
import app.tasker.board.domain.TerminalCard
import app.tasker.board.domain.TerminalConfig
import app.tasker.board.domain.Tint
import app.tasker.board.domain.Viewport
import app.tasker.shared.kernel.AreaId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize
import app.tasker.shared.json.MiniJson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Adapter: stores the board as versioned JSON. Writes are atomic (temp file + rename). */
class JsonBoardRepository(private val file: File = defaultFile()) : BoardRepository {

    override fun load(): Board? {
        if (!file.isFile) return null
        return try {
            fromMap(MiniJson.parse(file.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Tasker: could not read ${file.path}: ${e.message}. Starting with a blank board.")
            file.copyTo(File(file.path + ".broken"), overwrite = true)
            null
        }
    }

    override fun save(board: Board) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(MiniJson.write(toMap(board)))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun toMap(board: Board): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "viewport" to mapOf("x" to board.viewport.panX, "y" to board.viewport.panY, "zoom" to board.viewport.zoom),
        "areas" to board.areas.map { a ->
            mapOf(
                "id" to a.id.value,
                "title" to a.title,
                "rect" to rect(a.bounds),
                "defaultCwd" to a.defaultWorkingDirectory,
                "defaultCommand" to a.defaultCommand,
                "layout" to a.layout.name,
                "tint" to a.tint?.name,
                "terminals" to a.cards.map { c ->
                    mapOf(
                        "id" to c.id.value,
                        "title" to c.title,
                        "rect" to rect(WorldRect(c.position.x, c.position.y, c.size.width, c.size.height)),
                        "command" to c.config.command,
                        "cwd" to c.config.workingDirectory,
                        "env" to c.config.environment,
                        "tint" to c.tint?.name,
                        "collapsed" to c.collapsed,
                    )
                },
            )
        },
    )

    private fun fromMap(m: Map<*, *>): Board {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Board file is from a newer Tasker (schema $version)" }
        val vp = m["viewport"] as Map<*, *>
        return Board(
            viewport = Viewport(vp.f("x"), vp.f("y"), vp.f("zoom")),
            areas = (m["areas"] as List<*>).map { it as Map<*, *> }.map { a ->
                Area(
                    id = AreaId(a["id"] as String),
                    title = a["title"] as String,
                    bounds = rectOf(a["rect"] as Map<*, *>),
                    defaultWorkingDirectory = a["defaultCwd"] as? String ?: "~",
                    defaultCommand = a["defaultCommand"] as? String ?: "",
                    layout = AreaLayout.entries.firstOrNull { it.name == a["layout"] } ?: AreaLayout.Grid,
                    tint = Tint.entries.firstOrNull { it.name == a["tint"] },
                    cards = (a["terminals"] as List<*>).map { it as Map<*, *> }.map { c ->
                        val r = rectOf(c["rect"] as Map<*, *>)
                        TerminalCard(
                            id = TerminalId(c["id"] as String),
                            title = c["title"] as String,
                            position = WorldPoint(r.x, r.y),
                            size = WorldSize(r.width, r.height),
                            config = TerminalConfig(
                                command = c["command"] as? String ?: "",
                                workingDirectory = c["cwd"] as? String ?: "~",
                                environment = (c["env"] as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v.toString() } ?: emptyMap(),
                            ),
                            tint = Tint.entries.firstOrNull { it.name == c["tint"] },
                            collapsed = c["collapsed"] as? Boolean ?: false,
                        )
                    },
                )
            },
        )
    }

    private fun rect(r: WorldRect) = mapOf("x" to r.x, "y" to r.y, "w" to r.width, "h" to r.height)
    private fun rectOf(m: Map<*, *>) = WorldRect(m.f("x"), m.f("y"), m.f("w"), m.f("h"))
    private fun Map<*, *>.f(key: String) = (this[key] as Number).toFloat()

    companion object {
        const val SCHEMA_VERSION = 1

        /** ~/Library/Application Support/Tasker on macOS, %APPDATA%\Tasker on Windows. */
        fun defaultFile(): File {
            val os = System.getProperty("os.name").lowercase()
            val home = System.getProperty("user.home")
            val dir = when {
                os.contains("mac") -> File(home, "Library/Application Support/Tasker")
                os.contains("win") -> File(System.getenv("APPDATA") ?: home, "Tasker")
                else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config", "tasker")
            }
            return File(dir, "boards/default.json")
        }
    }
}
