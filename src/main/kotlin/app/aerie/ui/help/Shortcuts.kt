package app.aerie.ui.help

import app.aerie.ui.common.isMac
import app.aerie.ui.common.primaryModifierLabel

/** One line of the shortcut list: the [keys] to press (or the mouse action) and what it does. */
data class Shortcut(val keys: String, val does: String)

data class ShortcutGroup(val title: String, val note: String?, val shortcuts: List<Shortcut>)

/** Every keyboard shortcut and mouse gesture in Aerie, by where it works. Keep it in step with the code. */
fun shortcutGroups(): List<ShortcutGroup> {
    val p = primaryModifierLabel // "⌘" on macOS, "Ctrl+" elsewhere
    return listOf(
        ShortcutGroup(
            "Anywhere in Aerie",
            "While no terminal has the keyboard.",
            listOfNotNull(
                Shortcut("${p}J", "Open the next terminal that needs input, in this project or another"),
                Shortcut("${p}Shift+F", "Search the agents' conversations (every workspace of the project, or all projects)"),
                Shortcut("${p}Shift+M", "Show or hide the master terminal"),
                Shortcut("${p}Shift+N", "Open this project in a new window"),
                Shortcut("$p,", "Settings (theme, fonts, interface size, sync)"),
                Shortcut("${p}S", "Push the encrypted state to the sync repository (Settings › Sync)"),
                Shortcut("F1  or  $p/", "This list"),
                Shortcut("${p}Q", "Quit Aerie, keeping its windows for next time").takeIf { isMac },
            ),
        ),
        ShortcutGroup(
            "Canvas",
            null,
            listOf(
                Shortcut("Drag empty space, or scroll", "Move around"),
                Shortcut("$p scroll", "Zoom"),
                Shortcut("Right-click", "Menu of the canvas, a board, a workspace or a note"),
                Shortcut("Click a terminal", "Open it large"),
                Shortcut("Double-click a title", "Rename the board or workspace"),
                Shortcut("Drag a title bar", "Move a workspace to another board"),
            ),
        ),
        ShortcutGroup(
            "Open terminal",
            "Maximised, in its own window, or the master panel after a click into it. Every other key goes to the program, Esc included.",
            listOf(
                Shortcut("${p}Enter", "Back to the board (maximised terminal); it stays selected"),
                Shortcut("${p}Shift+Y", "Summary: the conversation and its outline instead of the terminal, and back"),
                Shortcut("Enter  /  Shift+Enter", "In the summary's search: next / previous match (Esc clears)"),
                Shortcut("← ↑ ↓ →  then  Enter", "On the board after that: choose another workspace, open it (Esc: done)"),
                Shortcut("${p}Shift+M", "Hide the master panel (while it has the keyboard)"),
                Shortcut(if (isMac) "⌘S" else "Ctrl+Shift+S", "Push to the sync repository (Ctrl+S stays with the program)"),
                Shortcut(if (isMac) "⌘C" else "Ctrl+C", if (isMac) "Copy the selection" else "Copy the selection; without one it stops the program, as usual"),
                Shortcut(if (isMac) "⌘C" else "Ctrl+Shift+C", "Copy the selection").takeIf { !isMac },
                Shortcut(if (isMac) "⌘V" else "Ctrl+V  or  Ctrl+Shift+V", "Paste"),
                Shortcut("Right-click", "Copy the selection, or paste when nothing is selected"),
                Shortcut("Shift+Enter", "New line without sending (e.g. in Claude Code)"),
                Shortcut("Shift+PgUp  /  Shift+PgDn", "Scroll the history a page up or down"),
                Shortcut("Mouse wheel", "Scroll the history; typing goes back to the live screen"),
                Shortcut("Drag  ·  double-click", "Select text  ·  select a word"),
                Shortcut("$p click", "Open a link"),
                Shortcut("Shift+drag", "Select text in programs that use the mouse (htop, vim)"),
            ).filterNotNull(),
        ),
        ShortcutGroup(
            "Notes",
            null,
            listOf(
                Shortcut("${p}Shift+L", "Turn the line (or the selected lines) into checklist items, or an item back"),
                Shortcut("Shift+click tasks", "Select several tasks; then ☐ Task or • List turns them into text or bulleted lines"),
                Shortcut("Enter", "On an item: a new item; on an empty one: end the list"),
                Shortcut("Backspace", "At the start of an item: back to text; on an empty one: remove it"),
            ),
        ),
        ShortcutGroup(
            "Dialogs",
            null,
            listOf(Shortcut("Enter", "Confirm"), Shortcut("Esc, or click outside", "Cancel")),
        ),
    )
}
