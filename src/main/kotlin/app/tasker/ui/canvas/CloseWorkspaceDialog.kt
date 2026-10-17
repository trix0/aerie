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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tasker.canvas.domain.Workspace
import app.tasker.git.application.GitException
import app.tasker.git.domain.WorkAtRisk
import app.tasker.ui.common.DialogFrame
import app.tasker.ui.common.TaskerColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Confirms closing a workspace. For a git workspace it says that the worktree and branch will be deleted and lists
 * what would be lost (uncommitted files, commits only on its branch), so the user can ask the agent to push first.
 */
@Composable
fun CloseWorkspaceDialog(workspace: Workspace, loadWorkAtRisk: () -> WorkAtRisk, onDelete: () -> Unit, onCancel: () -> Unit) {
    val code = workspace.code
    val risk by produceState<Result<WorkAtRisk>?>(null) {
        value = withContext(Dispatchers.IO) {
            try {
                Result.success(loadWorkAtRisk())
            } catch (e: GitException) {
                Result.failure(e)
            }
        }
    }

    DialogFrame("Close “${workspace.title}”?", onCancel, width = 520.dp) {
        if (code == null) {
            Text("Its terminal stops and the workspace is removed. The folder is left as it is.", color = TaskerColors.textMuted, fontSize = 13.sp)
        } else {
            Text(
                "Its terminal stops and the worktree folder and branch ${code.branch} are deleted.",
                color = TaskerColors.textMuted, fontSize = 13.sp,
            )
            val loaded = risk
            when {
                loaded == null -> Text("Checking for unsaved work…", color = TaskerColors.textMuted, fontSize = 12.sp)
                loaded.isFailure -> Text(
                    "Could not check for unsaved work: ${loaded.exceptionOrNull()?.message}",
                    color = TaskerColors.error, fontSize = 12.sp,
                )
                loaded.getOrThrow().isEmpty -> Text("✓ Nothing unsaved: every commit is on another branch or pushed.", color = TaskerColors.text, fontSize = 13.sp)
                else -> WorkAtRiskList(loaded.getOrThrow())
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = onDelete,
                enabled = code == null || risk != null,
                colors = ButtonDefaults.buttonColors(containerColor = TaskerColors.error),
            ) { Text(if (code == null) "Close" else "Delete") }
        }
    }
}

@Composable
internal fun WorkAtRiskList(risk: WorkAtRisk, showHint: Boolean = true) {
    Text("⚠ This work would be lost:", color = TaskerColors.error, fontSize = 13.sp)
    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (risk.uncommittedFiles.isNotEmpty()) {
            Text("${risk.uncommittedFiles.size} uncommitted file(s)", color = TaskerColors.text, fontSize = 12.sp)
            risk.uncommittedFiles.forEach { Text(it, color = TaskerColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }
        if (risk.unsavedCommits.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text("${risk.unsavedCommits.size} commit(s) only on this branch", color = TaskerColors.text, fontSize = 12.sp)
            risk.unsavedCommits.forEach { Text(it, color = TaskerColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }
    }
    if (showHint) Text(KEEP_WORK_HINT, color = TaskerColors.textMuted, fontSize = 12.sp)
}

internal const val KEEP_WORK_HINT = "To keep it, ask the agent in the workspace to commit and push (or open a pull request) first."
