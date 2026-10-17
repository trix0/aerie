package app.tasker.automation.application

import app.tasker.board.application.AddTerminalToArea
import app.tasker.board.application.ArrangeArea
import app.tasker.board.application.BoardStore
import app.tasker.board.application.CreateArea
import app.tasker.board.application.MoveTerminal
import app.tasker.board.application.RemoveArea
import app.tasker.board.application.RemoveTerminal
import app.tasker.board.application.RenameArea
import app.tasker.board.application.RenameTerminal
import app.tasker.board.application.StyleBoardItems
import app.tasker.board.domain.Tint
import app.tasker.board.domain.Area
import app.tasker.board.domain.AreaLayout
import app.tasker.board.domain.TerminalCard
import app.tasker.monitoring.domain.SessionStatus
import app.tasker.monitoring.domain.StatusInfo
import app.tasker.sessions.application.SendInput
import app.tasker.sessions.application.SessionRegistry
import app.tasker.sessions.application.StartSession
import app.tasker.shared.kernel.Clock
import app.tasker.shared.kernel.TerminalId
import app.tasker.shared.kernel.WorldPoint
import kotlinx.coroutines.flow.StateFlow

/** A request the automation API cannot carry out; the message is shown to the caller (e.g. Claude). */
class AutomationException(message: String) : RuntimeException(message)

/**
 * Application service that lets an outside caller (Claude via MCP, scripts) do everything a user can do.
 * It only orchestrates existing use cases; it adds no rules of its own. Areas and terminals can be
 * referred to by id or by title ("Implementing", "group a").
 */
class TaskerAutomation(
    private val store: BoardStore,
    private val createArea: CreateArea,
    private val renameArea: RenameArea,
    private val removeArea: RemoveArea,
    private val arrangeArea: ArrangeArea,
    private val styleItems: StyleBoardItems,
    private val addTerminal: AddTerminalToArea,
    private val moveTerminal: MoveTerminal,
    private val renameTerminal: RenameTerminal,
    private val removeTerminal: RemoveTerminal,
    private val sessions: SessionRegistry,
    private val startSession: StartSession,
    private val sendInput: SendInput,
    private val statuses: StateFlow<Map<TerminalId, StatusInfo>>,
    private val clock: Clock,
) {
    // ----------------------------------------------------------------- queries

    fun board(): Map<String, Any?> = mapOf(
        "areas" to store.board.value.areas.map { areaView(it) },
    )

    fun readTerminal(terminalRef: String, lines: Int = 40): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        val screen = sessions[card.id]?.screen?.value?.lines?.map { it.text.trimEnd() }.orEmpty()
            .dropLastWhile { it.isBlank() }
            .takeLast(lines.coerceIn(1, 500))
        return terminalView(card) + ("screen" to screen.joinToString("\n"))
    }

    // ----------------------------------------------------------------- areas

    fun createArea(title: String, x: Float? = null, y: Float? = null, autoArrange: Boolean = true): Map<String, Any?> {
        val at = if (x != null && y != null) WorldPoint(x, y) else nextFreeAreaSpot()
        val id = createArea.invoke(at, title)
        if (!autoArrange) arrangeArea.setAutoArrange(id, false)
        return areaView(store.board.value.area(id)!!)
    }

    fun renameArea(areaRef: String, title: String): Map<String, Any?> {
        val area = resolveArea(areaRef)
        renameArea.invoke(area.id, title)
        return areaView(store.board.value.area(area.id)!!)
    }

    fun deleteArea(areaRef: String): Map<String, Any?> {
        val area = resolveArea(areaRef)
        removeArea.invoke(area.id)
        return mapOf("deleted" to area.title, "closedTerminals" to area.cards.map { it.title })
    }

    fun arrangeArea(areaRef: String, autoArrange: Boolean?): Map<String, Any?> {
        val area = resolveArea(areaRef)
        if (autoArrange == null) arrangeArea.now(area.id) else arrangeArea.setAutoArrange(area.id, autoArrange)
        return areaView(store.board.value.area(area.id)!!)
    }

    // ----------------------------------------------------------------- terminals

    fun addTerminal(
        areaRef: String,
        title: String?,
        command: String,
        workingDirectory: String?,
        environment: Map<String, String>,
    ): Map<String, Any?> {
        val area = resolveArea(areaRef)
        val name = title?.takeIf { it.isNotBlank() } ?: command.trim().substringBefore(' ').ifBlank { "Shell" }
        val id = addTerminal.invoke(
            AddTerminalToArea.Input(
                areaId = area.id,
                title = name,
                command = command,
                workingDirectory = workingDirectory?.takeIf { it.isNotBlank() } ?: area.defaultWorkingDirectory,
                environment = environment,
            ),
        ) ?: throw AutomationException("Could not add a terminal to '${area.title}'")
        return terminalView(store.board.value.findCard(id)!!.second)
    }

    /**
     * Types [text] into a terminal, then presses Enter if [pressEnter], then sends [keys] in order.
     * Enter goes in separately after a short pause so TUIs (Claude Code) treat it as a key, not pasted text.
     */
    fun sendInput(terminalRef: String, text: String, pressEnter: Boolean, keys: List<String>): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        requireRunning(card)
        if (text.isNotEmpty()) sendInput.invoke(card.id, text)
        if (pressEnter) {
            if (text.isNotEmpty()) Thread.sleep(150)
            sendInput.invoke(card.id, "\r")
        }
        keys.forEach { key ->
            val bytes = KEYS[key.trim().lowercase()] ?: throw AutomationException(
                "Unknown key '$key'. Known keys: ${KEYS.keys.joinToString()}",
            )
            Thread.sleep(60)
            sendInput.invoke(card.id, bytes)
        }
        return mapOf("sent" to true, "terminal" to card.title)
    }

    fun moveTerminal(terminalRef: String, toAreaRef: String): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        val target = resolveArea(toAreaRef)
        // Drop at the end of the target: below its last card.
        val bottom = target.cards.maxOfOrNull { it.position.y + it.displaySize.height } ?: Area.CONTENT_TOP
        moveTerminal.invoke(card.id, WorldPoint(target.bounds.x + Area.PADDING, target.bounds.y + bottom + Area.PADDING), card.displaySize)
        val (area, moved) = store.board.value.findCard(card.id)!!
        return terminalView(moved) + ("area" to area.title)
    }

    /** Colours a board (area) or a workspace (terminal). [target] is tried as an area first, then as a terminal. */
    fun setColor(target: String, color: String?): Map<String, Any?> {
        val tint = parseTint(color)
        val area = runCatching { resolveArea(target) }.getOrNull()
        if (area != null) {
            styleItems.tintArea(area.id, tint)
            return areaView(store.board.value.area(area.id)!!)
        }
        val (_, card) = resolveTerminal(target)
        styleItems.tintTerminal(card.id, tint)
        return terminalView(store.board.value.findCard(card.id)!!.second)
    }

    fun setCollapsed(terminalRef: String, collapsed: Boolean): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        styleItems.setCollapsed(card.id, collapsed)
        return terminalView(store.board.value.findCard(card.id)!!.second)
    }

    private fun parseTint(color: String?): Tint? {
        if (color.isNullOrBlank() || color.equals("none", true) || color.equals("default", true)) return null
        return Tint.entries.firstOrNull { it.name.equals(color.trim(), ignoreCase = true) }
            ?: throw AutomationException("Unknown colour '$color'. Use one of: ${Tint.entries.joinToString { it.name.lowercase() }}, none")
    }

    fun renameTerminal(terminalRef: String, title: String): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        renameTerminal.invoke(card.id, title)
        return terminalView(store.board.value.findCard(card.id)!!.second)
    }

    fun closeTerminal(terminalRef: String): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        removeTerminal.invoke(card.id)
        return mapOf("closed" to card.title)
    }

    fun restartTerminal(terminalRef: String): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        startSession(card.id, card.config.command, card.config.workingDirectory, card.config.environment)
        return terminalView(card)
    }

    /**
     * Blocks until the terminal reaches one of [until] (and, if given, its screen contains [screenContains]),
     * or [timeoutSeconds] pass. Lets Claude orchestrate: start a job, wait for Needs input or Idle, read, answer.
     */
    fun waitForTerminal(terminalRef: String, until: Set<SessionStatus>, screenContains: String?, timeoutSeconds: Int): Map<String, Any?> {
        val (_, card) = resolveTerminal(terminalRef)
        val deadline = clock.nowMillis() + timeoutSeconds.coerceIn(1, 600) * 1000L
        while (true) {
            val status = statuses.value[card.id]?.status
            val screenOk = screenContains.isNullOrEmpty() ||
                sessions[card.id]?.screen?.value?.lines?.any { it.text.contains(screenContains, ignoreCase = true) } == true
            if (status != null && status in until && screenOk) return readTerminal(card.id.value, 30) + ("timedOut" to false)
            if (clock.nowMillis() > deadline) return readTerminal(card.id.value, 30) + ("timedOut" to true)
            Thread.sleep(250)
        }
    }

    // ----------------------------------------------------------------- lookup

    fun resolveArea(ref: String): Area {
        val areas = store.board.value.areas
        val r = ref.trim()
        areas.firstOrNull { it.id.value == r }?.let { return it }
        val exact = areas.filter { it.title.equals(r, ignoreCase = true) }
        if (exact.size == 1) return exact.single()
        val partial = areas.filter { it.title.contains(r, ignoreCase = true) }
        if (partial.size == 1) return partial.single()
        throw AutomationException(
            (if (exact.size + partial.size > 1) "Several areas match '$ref'" else "No area matches '$ref'") +
                ". Areas: " + areas.joinToString { "'${it.title}' (${it.id.value})" }.ifEmpty { "none yet" },
        )
    }

    fun resolveTerminal(ref: String): Pair<Area, TerminalCard> {
        val board = store.board.value
        val r = ref.trim()
        board.findCard(TerminalId(r))?.let { return it }
        val all = board.areas.flatMap { a -> a.cards.map { a to it } }
        val exact = all.filter { it.second.title.equals(r, ignoreCase = true) }
        if (exact.size == 1) return exact.single()
        val partial = all.filter { it.second.title.contains(r, ignoreCase = true) }
        if (partial.size == 1) return partial.single()
        throw AutomationException(
            (if (exact.size + partial.size > 1) "Several terminals match '$ref'; use its id" else "No terminal matches '$ref'") +
                ". Terminals: " + all.joinToString { "'${it.second.title}' in '${it.first.title}' (${it.second.id.value})" }.ifEmpty { "none yet" },
        )
    }

    // ----------------------------------------------------------------- views

    private fun areaView(area: Area): Map<String, Any?> = mapOf(
        "id" to area.id.value,
        "title" to area.title,
        "autoArrange" to (area.layout == AreaLayout.Grid),
        "color" to area.tint?.name?.lowercase(),
        "terminals" to area.cards.map { terminalView(it) },
    )

    private fun terminalView(card: TerminalCard): Map<String, Any?> {
        val status = statuses.value[card.id]
        return mapOf(
            "id" to card.id.value,
            "title" to card.title,
            "status" to (status?.status?.name ?: "Starting"),
            "exitCode" to status?.exitCode,
            "command" to card.config.command,
            "workingDirectory" to card.config.workingDirectory,
            "color" to card.tint?.name?.lowercase(),
            "collapsed" to card.collapsed,
        )
    }

    private fun requireRunning(card: TerminalCard) {
        val status = statuses.value[card.id]?.status
        if (status == SessionStatus.Exited || status == SessionStatus.Error || sessions[card.id] == null) {
            throw AutomationException("'${card.title}' is not running (status ${status?.name ?: "unknown"}). Use restart_terminal first.")
        }
    }

    private fun nextFreeAreaSpot(): WorldPoint {
        val areas = store.board.value.areas
        if (areas.isEmpty()) {
            val v = store.board.value.viewport
            return v.toWorld(40f, 80f)
        }
        return WorldPoint(areas.maxOf { it.bounds.x + it.bounds.width } + 48f, areas.minOf { it.bounds.y })
    }

    companion object {
        val KEYS: Map<String, String> = linkedMapOf(
            "enter" to "\r", "escape" to "\u001b", "tab" to "\t", "shift+tab" to "\u001b[Z", "backspace" to "\u007f",
            "up" to "\u001b[A", "down" to "\u001b[B", "right" to "\u001b[C", "left" to "\u001b[D", "space" to " ",
            "ctrl+c" to "\u0003", "ctrl+d" to "\u0004", "ctrl+z" to "\u001a", "ctrl+l" to "\u000c",
        )
    }
}
