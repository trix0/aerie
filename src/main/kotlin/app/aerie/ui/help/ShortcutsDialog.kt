package app.aerie.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aerie.ui.common.*

/** Every shortcut and mouse gesture, by where it works. Esc, Enter or a click outside closes it. */
@Composable
fun ShortcutsDialog(onClose: () -> Unit) {
    DialogFrame(
        "Keyboard shortcuts", onClose, onClose, width = 700.dp, scrollable = true,
        subtitle = "And mouse gestures, by where they work.",
        footer = { PrimaryButton("Done", onClose) },
    ) {
        for (group in shortcutGroups()) {
            Group(title = group.title, description = group.note) {
                group.shortcuts.forEachIndexed { i, shortcut ->
                    if (i > 0) HorizontalLine()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(240.dp).padding(end = Space.m)) {
                            if (isGesture(shortcut.keys)) Text(shortcut.keys, style = AerieType.label, color = AerieColors.textMuted) else KeyCap(shortcut.keys)
                        }
                        Text(shortcut.does, Modifier.weight(1f), style = AerieType.body, color = AerieColors.text)
                    }
                }
            }
        }
    }
}

/** "Drag a title bar", "Ctrl+ scroll": a mouse gesture, shown as words rather than a key cap. */
private fun isGesture(keys: String): Boolean = keys.split(' ', '+', ',').any { word -> word.length > 3 && word.all { it.isLowerCase() } }
