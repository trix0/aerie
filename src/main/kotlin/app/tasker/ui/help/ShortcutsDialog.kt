package app.tasker.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.TaskerColors

/** Every shortcut and mouse gesture, by where it works. Esc, Enter or a click outside closes it. */
@Composable
fun ShortcutsDialog(onClose: () -> Unit) {
    DialogFrame("Keyboard shortcuts", onClose, onClose, width = 640.dp) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            for (group in shortcutGroups()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    BasicText(group.title, style = TextStyle(color = TaskerColors.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
                    group.note?.let { BasicText(it, style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp)) }
                    for (shortcut in group.shortcuts) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            BasicText(
                                shortcut.keys,
                                Modifier.width(230.dp).padding(end = 12.dp),
                                style = TextStyle(color = TaskerColors.text, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            )
                            BasicText(shortcut.does, Modifier.weight(1f), style = TextStyle(color = TaskerColors.textMuted, fontSize = 12.sp))
                        }
                    }
                }
            }
        }
    }
}

