package app.tasker.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.Board
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.TaskerColors
import app.tasker.workspaces.application.DeleteBoard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Confirms deleting a board with workspaces on it. Every git workspace on it is closed (worktree and branch deleted),
 * so the dialog lists, per workspace, the work that would be lost.
 */
@Composable
fun DeleteBoardDialog(board: Board, loadWorkAtRisk: () -> List<DeleteBoard.Risk>, onDelete: () -> Unit, onCancel: () -> Unit) {
    val gitCount = board.workspaces.count { it.code != null }
    val plainCount = board.workspaces.size - gitCount
    val risks by produceState<List<DeleteBoard.Risk>?>(null) {
        value = if (gitCount == 0) emptyList() else withContext(Dispatchers.IO) { loadWorkAtRisk() }
    }

    DialogFrame("Delete board “${board.title}”?", onCancel, width = 560.dp) {
        val parts = buildList {
            if (gitCount > 0) add("$gitCount workspace(s) are closed and their worktree folders and branches deleted")
            if (plainCount > 0) add("$plainCount terminal(s) stop")
        }
        Text(parts.joinToString("; ").replaceFirstChar { it.uppercase() } + ".", color = TaskerColors.textMuted, fontSize = 13.sp)
        val loaded = risks
        when {
            loaded == null -> Text("Checking for unsaved work…", color = TaskerColors.textMuted, fontSize = 12.sp)
            loaded.all { it.work?.isEmpty == true } -> {
                if (gitCount > 0) Text("✓ Nothing unsaved: every commit is on another branch or pushed.", color = TaskerColors.text, fontSize = 13.sp)
            }
            else -> Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                loaded.filter { it.work?.isEmpty != true }.forEach { risk ->
                    Text("${risk.workspace.title}  ⎇ ${risk.workspace.code?.branch}", color = TaskerColors.text, fontSize = 13.sp)
                    val work = risk.work
                    if (work == null) {
                        Text("Could not check for unsaved work: ${risk.error}", color = TaskerColors.error, fontSize = 12.sp)
                    } else {
                        WorkAtRiskList(work, showHint = false)
                    }
                }
                Text(KEEP_WORK_HINT, color = TaskerColors.textMuted, fontSize = 12.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onDelete,
                enabled = risks != null,
                colors = ButtonDefaults.buttonColors(containerColor = TaskerColors.error),
            ) { Text("Delete board") }
        }
    }
}
