package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import app.aerie.ui.common.*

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
    DialogFrame(
        "Task details", onCancel, width = 600.dp, scrollable = true,
        subtitle = "Given to the agent when the task is started.",
        footer = {
            QuietButton("Cancel", onCancel)
            if (onSaveAndStart != null) SecondaryButton("Save and start", { onSaveAndStart(details()) }, enabled = canSave)
            PrimaryButton("Save", { onSave(details()) }, enabled = canSave)
        },
    ) {
        Field(
            title, { title = it }, "Title", fieldModifier = Modifier.focusRequester(focus),
            help = "Its line in the note.", error = if (canSave) null else "A task needs a title.",
        )
        Field(
            description, { description = it }, "Description", singleLine = false, minLines = 6,
            placeholder = "What needs doing, acceptance criteria…",
            help = "Given to the agent together with the title and link when the task is started.",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Space.s), verticalAlignment = Alignment.Bottom) {
            Field(url, { url = it }, "Link", Modifier.weight(1f), placeholder = "https://…, e.g. its Jira ticket", mono = true)
            val link = TaskDetails.cleanUrl(url)
            SecondaryButton("Open ↗", { openLink(link) }, enabled = link.isNotEmpty())
        }
        Field(
            result, { result = it }, "Result", singleLine = false, minLines = 3,
            placeholder = "What came of it, once it is done",
        )
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
