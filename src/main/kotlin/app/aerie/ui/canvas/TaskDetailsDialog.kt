package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.Note
import app.aerie.ui.common.DialogFrame

/**
 * A task's details: its title (its line in the note) and a longer description. "Save and start" also opens New
 * workspace with both as the agent's task; it is offered while the task is not linked to a workspace yet.
 */
@Composable
fun TaskDetailsDialog(
    item: ChecklistItem,
    onSave: (title: String, description: String) -> Unit,
    /** Saves, then starts a workspace for the task; null when it already has one. */
    onSaveAndStart: ((title: String, description: String) -> Unit)?,
    onCancel: () -> Unit,
) {
    var title by remember { mutableStateOf(item.text) }
    var description by remember { mutableStateOf(item.description) }
    val focus = remember { FocusRequester() }
    val canSave = Note.cleanItemText(title).isNotEmpty()

    // No Enter to submit: the description takes line breaks.
    DialogFrame("Task details", onCancel, width = 560.dp, scrollable = true) {
        OutlinedTextField(
            title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
            label = { Text("Title") }, isError = !canSave,
            supportingText = { Text(if (canSave) "Its line in the note." else "A task needs a title.") },
        )
        OutlinedTextField(
            description, { description = it }, Modifier.fillMaxWidth().heightIn(min = 160.dp),
            label = { Text("Description") }, minLines = 6, maxLines = 16,
            placeholder = { Text("What needs doing, acceptance criteria, links…") },
            supportingText = { Text("Given to the agent together with the title when the task is started.") },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            if (onSaveAndStart != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { onSaveAndStart(title, description) }, enabled = canSave) { Text("Save and start") }
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onSave(title, description) }, enabled = canSave) { Text("Save") }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
