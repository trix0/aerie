package app.aerie.canvas.infrastructure

import app.aerie.canvas.application.CanvasRepository
import app.aerie.canvas.domain.Board
import app.aerie.canvas.domain.BoardLayout
import app.aerie.canvas.domain.BoardRule
import app.aerie.canvas.domain.TaskBoardSpec
import app.aerie.canvas.domain.CanvasBackground
import app.aerie.canvas.domain.Collect
import app.aerie.canvas.domain.Canvas
import app.aerie.canvas.domain.CommandRecipe
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.CodeOwner
import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.NoteText
import app.aerie.canvas.domain.Workspace
import app.aerie.canvas.domain.WorkspaceCode
import app.aerie.canvas.domain.WorkspaceSetup
import app.aerie.canvas.domain.TerminalConfig
import app.aerie.canvas.domain.Tint
import app.aerie.canvas.domain.Viewport
import app.aerie.shared.kernel.BoardId
import app.aerie.shared.kernel.NoteId
import app.aerie.shared.kernel.NoteItemId
import app.aerie.shared.kernel.PresetId
import app.aerie.shared.kernel.TerminalId
import app.aerie.shared.kernel.WorldPoint
import app.aerie.shared.kernel.WorldRect
import app.aerie.shared.kernel.WorldSize
import app.aerie.shared.json.MiniJson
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
            System.err.println("Aerie: could not read ${file.path}: ${e.message}. Starting with a blank canvas.")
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
                "layer" to a.layer,
                "tasks" to a.tasks?.let { t -> mapOf("prefix" to t.prefix, "workspaceBoard" to t.workspaceBoard?.value, "primary" to t.primary) },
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
                        "recipe" to c.config.recipe?.let { r -> mapOf("preset" to r.preset?.value, "command" to r.command, "shell" to r.shell) },
                        "tint" to c.tint?.name,
                        "terminalTint" to c.terminalTint?.name,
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
                "title" to n.title,
                "layer" to n.layer,
                "blocks" to n.blocks.map { b ->
                    when (b) {
                        is NoteText -> mapOf("id" to b.id.value, "text" to b.text)
                        is ChecklistItem -> mapOf(
                            "id" to b.id.value, "item" to true, "text" to b.text, "done" to b.done, "workspace" to b.workspace?.value,
                            "description" to b.description, "result" to b.result, "url" to b.url,
                        )
                    }
                },
            )
        },
    )

    private fun fromMap(m: Map<*, *>): Canvas {
        val version = (m["schemaVersion"] as Number).toInt()
        require(version <= SCHEMA_VERSION) { "Canvas file is from a newer Aerie (schema $version)" }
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
                    layer = (a["layer"] as? Number)?.toInt() ?: 0,
                    tint = Tint.entries.firstOrNull { it.name == a["tint"] },
                    rule = (a["rule"] as? Map<*, *>)?.let { r ->
                        Collect.entries.firstOrNull { it.name == r["collect"] }?.let { BoardRule(it, r["sendBack"] as? Boolean ?: true) }
                    },
                    tasks = (a["tasks"] as? Map<*, *>)?.let { t ->
                        (t["prefix"] as? String)?.let { TaskBoardSpec(it, (t["workspaceBoard"] as? String)?.let(::BoardId), t["primary"] == true) }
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
                                recipe = (c["recipe"] as? Map<*, *>)?.let { r ->
                                    CommandRecipe((r["preset"] as? String)?.let(::PresetId), r["command"] as? String, r["shell"] as? String ?: "posix")
                                },
                            ),
                            tint = Tint.entries.firstOrNull { it.name == c["tint"] },
                            terminalTint = Tint.entries.firstOrNull { it.name == c["terminalTint"] },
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
                    title = n["title"] as? String ?: "",
                    layer = (n["layer"] as? Number)?.toInt() ?: 0,
                    blocks = blocks.map { it as Map<*, *> }.map { b ->
                        val id = NoteItemId(b["id"] as String)
                        if (b["item"] == true) {
                            ChecklistItem(
                                id = id,
                                text = b["text"] as String,
                                done = b["done"] as? Boolean ?: false,
                                workspace = (b["workspace"] as? String)?.let(::TerminalId),
                                description = b["description"] as? String ?: "",
                                result = b["result"] as? String ?: "",
                                url = b["url"] as? String ?: "",
                            )
                        } else {
                            NoteText(id, b["text"] as String)
                        }
                    },
                )
            },
        ).let { canvas -> canvas.setPrimaryTaskBoard(canvas.primaryTaskBoard?.id).canvas } // at most one primary, even in an edited file
    }

    private fun code(c: WorkspaceCode) =
        mapOf(
            "repo" to c.repoPath, "branch" to c.branch, "base" to c.baseBranch, "worktree" to c.worktreePath,
            "owner" to c.owner.name.lowercase(), "slug" to c.slug,
        )

    private fun codeOf(m: Map<*, *>) = WorkspaceCode(
        m["repo"] as String, m["branch"] as String, m["base"] as String, m["worktree"] as String,
        // Anything but "aerie" counts as external: Aerie must never delete a folder it is not sure it made.
        owner = if (m["owner"] == null || m["owner"] == "aerie") CodeOwner.Aerie else CodeOwner.External,
        slug = m["slug"] as? String,
    )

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
