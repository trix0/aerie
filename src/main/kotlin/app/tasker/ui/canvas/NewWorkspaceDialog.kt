package app.tasker.ui.canvas

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.tasker.canvas.domain.Board
import app.tasker.projects.domain.Project
import app.tasker.ui.common.TaskerColors

/**
 * Asks for a title, command and folder for a new terminal, with one-click presets. The folder starts in the
 * project's repository (if it has one), else the board's default folder.
 */
@Composable
fun NewWorkspaceDialog(board: Board, project: Project, onCreate: (title: String, command: String, cwd: String) -> Unit, onCancel: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var command by remember { mutableStateOf(board.defaultCommand.ifBlank { project.defaultCommand }) }
    var cwd by remember { mutableStateOf(project.repoPath ?: board.defaultWorkingDirectory) }
    val focus = remember { FocusRequester() }
    val submit = {
        val name = title.ifBlank { command.ifBlank { "Shell" }.substringBefore(' ') }
        onCreate(name, command, cwd)
    }

    Box(
        Modifier.fillMaxSize().background(Color(0x99000000)).pointerInput(Unit) { detectTapGestures { onCancel() } },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .width(460.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(TaskerColors.workspace)
                .pointerInput(Unit) { detectTapGestures { } } // clicks inside don't close
                .onPreviewKeyEvent {
                    when {
                        it.type == KeyEventType.KeyDown && it.key == Key.Enter -> { submit(); true }
                        it.type == KeyEventType.KeyDown && it.key == Key.Escape -> { onCancel(); true }
                        else -> false
                    }
                }
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("New terminal in “${board.title}”", color = TaskerColors.text)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillButton("Shell", { command = ""; if (title.isBlank()) title = "Shell" })
                PillButton("Claude Code", { command = "claude"; if (title.isBlank()) title = "Claude" })
            }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Title") }, singleLine = true)
            OutlinedTextField(
                command, { command = it }, Modifier.fillMaxWidth(),
                label = { Text("Command to run (empty = plain shell)") }, singleLine = true,
            )
            OutlinedTextField(cwd, { cwd = it }, Modifier.fillMaxWidth(), label = { Text("Working directory") }, singleLine = true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = submit) { Text("Create") }
            }
        }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
}
