package app.tasker.canvas.infrastructure

import app.tasker.canvas.application.CanvasRepository
import app.tasker.canvas.domain.Board
import app.tasker.canvas.domain.BoardLayout
import app.tasker.canvas.domain.BoardRule
import app.tasker.canvas.domain.CanvasBackground
import app.tasker.canvas.domain.Collect
import app.tasker.canvas.domain.Canvas
import app.tasker.canvas.domain.ChecklistItem
import app.tasker.canvas.domain.Note
import app.tasker.canvas.domain.NoteText
import app.tasker.canvas.domain.Workspace
import app.tasker.canvas.domain.WorkspaceCode
import app.tasker.canvas.domain.WorkspaceSetup
import app.tasker.canvas.domain.TerminalConfig
import app.tasker.canvas.domain.Tint
import app.tasker.canvas.domain.Viewport
import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import app.tasker.shared.kernel.WorldRect
import app.tasker.shared.kernel.WorldSize
import app.tasker.shared.json.MiniJson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Adapter: stores one project's canvas as versioned JSON. Writes are atomic (temp file + rename).
 */
class JsonCanvasRepository(private val file: File) : CanvasRepository {

    override fun load(): Canvas? {
        if (!file.isFile) return null
        return try {
            fromMap(MiniJson.parse(file.readText()) as Map<*, *>)
        } catch (e: Exception) {
            System.err.println("Tasker: could not read ${file.path}: ${e.message}. Starting with a blank canvas.")
            file.copyTo(File(file.path + ".broken"), overwrite = true)
            null
        }
    }

    override fun save(canvas: Canvas) {
        file.parentFile.mkdirs()
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeText(MiniJson.write(toMap(canvas)))
        Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private fun toMap(canvas: Canvas): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "viewport" to mapOf("x" to canvas.viewport.panX, "y" to canvas.viewport.panY, "zoom" to canvas.viewport.zoom),
        "boards" to canvas.boards.map { a ->
            mapOf(
                "id" to a.id.value,
                "title" to a.title,
                "rect" to rect(a.bounds),
                "defaultCwd" to a.defaultWorkingDirectory,
                "layout" to a.layout.name,
                "tint" to a.tint?.name,
                "rule" to a.rule?.let { mapOf("collect" to it.collect.name, "sendBack" to it.sendBack) },
                "workspaces" to a.workspaces.map { c ->
                    mapOf(
                        "id" to c.id.value,
                        "title" to c.title,
                        "rect" to rect(WorldRect(c.position.x, c.position.y, c.size.width, c.size.height)),
                        "command" to c.config.command,
                        "cwd" to c.config.workingDirectory,
                        "env" to c.config.environment,
                        "firstCommand" to c.config.firstCommand,
                        "resumesConversation" to c.config.resumesConversation,
                        "tint" to c.tint?.name,
                        "collapsed" to c.collapsed,
                        "code" to c.code?.let { code(it) },
                        "setup" to setupName(c.setup),
                        "setupError" to (c.setup as? WorkspaceSetup.Failed)?.reason,
                        "cameFrom" to c.cameFrom?.value,
                    )
                },
            )
        },
        "background" to mapOf(
            "pattern" to canvas.background.pattern.name,
            "tint" to canvas.background.tint?.name,
            "picture" to canvas.background.picture,
        ),
        "notes" to canvas.notes.map { n ->
            mapOf(
                "id" to n.id.value,
                "rect" to rect(n.bounds),
                "blocks" to n.blocks.map { b ->
                    when (b) {
                        is NoteText -> mapOf("id" to b.id.value, "text" to b.text)
                        is ChecklistItem -> mapOf(
                            "id" to b.id.value, "item" to true, "text" to b.text, "done" to b.done, "workspace" to b.workspace?.value,
                        )
                    }
                },
            )
        },
    )

    private fun fromMap(m: Map<*, *>): Canvas {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Canvas file is from a newer Tasker (schema $version)" }
        val vp = m["viewport"] as Map<*, *>
        return Canvas(
            viewport = Viewport(vp.f("x"), vp.f("y"), vp.f("zoom")),
            boards = (m["boards"] as List<*>).map { it as Map<*, *> }.map { a ->
                Board(
                    id = BoardId(a["id"] as String),
                    title = a["title"] as String,
                    bounds = rectOf(a["rect"] as Map<*, *>),
                    defaultWorkingDirectory = a["defaultCwd"] as? String ?: "~",
                    layout = BoardLayout.entries.firstOrNull { it.name == a["layout"] } ?: BoardLayout.Grid,
                    tint = Tint.entries.firstOrNull { it.name == a["tint"] },
                    rule = (a["rule"] as? Map<*, *>)?.let { r ->
                        Collect.entries.firstOrNull { it.name == r["collect"] }?.let { BoardRule(it, r["sendBack"] as? Boolean ?: true) }
                    },
                    workspaces = (a["workspaces"] as List<*>).map { it as Map<*, *> }.map { c ->
                        val r = rectOf(c["rect"] as Map<*, *>)
                        Workspace(
                            id = TerminalId(c["id"] as String),
                            title = c["title"] as String,
                            position = WorldPoint(r.x, r.y),
                            size = WorldSize(r.width, r.height),
                            config = TerminalConfig(
                                command = c["command"] as? String ?: "",
                                workingDirectory = c["cwd"] as? String ?: "~",
                                environment = (c["env"] as? Map<*, *>)?.entries?.associate { (k, v) -> k.toString() to v.toString() } ?: emptyMap(),
                                firstCommand = c["firstCommand"] as? String,
                                resumesConversation = c["resumesConversation"] as? Boolean ?: false,
                            ),
                            tint = Tint.entries.firstOrNull { it.name == c["tint"] },
                            collapsed = c["collapsed"] as? Boolean ?: false,
                            code = (c["code"] as? Map<*, *>)?.let { codeOf(it) },
                            setup = setupOf(c["setup"] as? String, c["setupError"] as? String),
                            cameFrom = (c["cameFrom"] as? String)?.let(::BoardId),
                        )
                    },
                )
            },
            background = (m["background"] as? Map<*, *>)?.let { b ->
                CanvasBackground(
                    CanvasBackground.Pattern.entries.firstOrNull { it.name == b["pattern"] } ?: CanvasBackground.Pattern.Dots,
                    Tint.entries.firstOrNull { it.name == b["tint"] },
                    b["picture"] as? String,
                )
            } ?: CanvasBackground(),
            notes = (m["notes"] as? List<*>).orEmpty().map { it as Map<*, *> }.map { n ->
                val id = NoteId(n["id"] as String)
                val bounds = rectOf(n["rect"] as Map<*, *>)
                // Notes saved before blocks existed (2026-10-19: text, then items) keep their content. Remove before release.
                val blocks = n["blocks"] as? List<*> ?: return@map Note(id, bounds).withContent(
                    (listOf(n["text"] as? String ?: "") + (n["items"] as? List<*>).orEmpty().map { it as Map<*, *> }.map { i ->
                        (if (i["done"] == true) "- [x] " else "- [ ] ") + i["text"]
                    }).joinToString("\n"),
                )
                Note(
                    id = id,
                    bounds = bounds,
                    blocks = blocks.map { it as Map<*, *> }.map { b ->
                        val id = NoteItemId(b["id"] as String)
                        if (b["item"] == true) {
                            ChecklistItem(
                                id = id,
                                text = b["text"] as String,
                                done = b["done"] as? Boolean ?: false,
                                workspace = (b["workspace"] as? String)?.let(::TerminalId),
                            )
                        } else {
                            NoteText(id, b["text"] as String)
                        }
                    },
                )
            },
        )
    }

    private fun code(c: WorkspaceCode) =
        mapOf("repo" to c.repoPath, "branch" to c.branch, "base" to c.baseBranch, "worktree" to c.worktreePath)

    private fun codeOf(m: Map<*, *>) =
        WorkspaceCode(m["repo"] as String, m["branch"] as String, m["base"] as String, m["worktree"] as String)

    private fun setupName(s: WorkspaceSetup) = when (s) {
        WorkspaceSetup.Preparing -> "preparing"
        WorkspaceSetup.Ready -> "ready"
        WorkspaceSetup.Missing -> "missing"
        is WorkspaceSetup.Failed -> "failed"
    }

    private fun setupOf(name: String?, error: String?): WorkspaceSetup = when (name) {
        "preparing" -> WorkspaceSetup.Preparing
        "missing" -> WorkspaceSetup.Missing
        "failed" -> WorkspaceSetup.Failed(error ?: "Unknown error")
        else -> WorkspaceSetup.Ready
    }

    private fun rect(r: WorldRect) = mapOf("x" to r.x, "y" to r.y, "w" to r.width, "h" to r.height)
    private fun rectOf(m: Map<*, *>) = WorldRect(m.f("x"), m.f("y"), m.f("w"), m.f("h"))
    private fun Map<*, *>.f(key: String) = (this[key] as Number).toFloat()

    companion object {
        const val SCHEMA_VERSION = 2
    }
}
