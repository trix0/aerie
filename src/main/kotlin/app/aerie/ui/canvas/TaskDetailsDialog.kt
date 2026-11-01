package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import app.aerie.canvas.domain.ChecklistItem
import app.aerie.canvas.domain.Note
import app.aerie.canvas.domain.TaskDetails
import app.aerie.ui.common.DialogFrame
import app.aerie.ui.common.openLink

/**
 * A task's details: its title (its line in the note), a longer description, a link (e.g. its Jira ticket, with a
 * button to open it) and its result, written once it is done. "Save and start" also opens New workspace with the
 * task for the agent; it is offered while the task is not linked to a workspace yet. Long text grows the dialog,
 * which then scrolls.
 */
@Composable
fun TaskDetailsDialog(
    item: ChecklistItem,
    onSave: (TaskDetails) -> Unit,
    /** Saves, then starts a workspace for the task; null when it already has one. */
    onSaveAndStart: ((TaskDetails) -> Unit)?,
    onCancel: () -> Unit,
) {
    var title by remember { mutableStateOf(item.text) }
    var description by remember { mutableStateOf(item.description) }
    var url by remember { mutableStateOf(item.url) }
    var result by remember { mutableStateOf(item.result) }
    val focus = remember { FocusRequester() }
    val canSave = Note.cleanItemText(title).isNotEmpty()
    fun details() = TaskDetails(title, description, result, url)

    // No Enter to submit: the description and result take line breaks.
    DialogFrame("Task details", onCancel, width = 560.dp, scrollable = true) {
        OutlinedTextField(
            title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
            label = { Text("Title") }, isError = !canSave,
            supportingText = { Text(if (canSave) "Its line in the note." else "A task needs a title.") },
        )
        OutlinedTextField(
            description, { description = it }, Modifier.fillMaxWidth(),
            label = { Text("Description") }, minLines = 6,
            placeholder = { Text("What needs doing, acceptance criteria…") },
            supportingText = { Text("Given to the agent together with the title and link when the task is started.") },
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                url, { url = it }, Modifier.weight(1f), singleLine = true,
                label = { Text("Link") }, placeholder = { Text("https://…, e.g. its Jira ticket") },
            )
            val link = TaskDetails.cleanUrl(url)
            OutlinedButton(onClick = { openLink(link) }, enabled = link.isNotEmpty()) { Text("Open ↗") }
        }
        OutlinedTextField(
            result, { result = it }, Modifier.fillMaxWidth(),
            label = { Text("Result") }, minLines = 3,
            placeholder = { Text("What came of it, once it is done") },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            if (onSaveAndStart != null) {
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { onSaveAndStart(details()) }, enabled = canSave) { Text("Save and start") }
            }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { onSave(details()) }, enabled = canSave) { Text("Save") }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
