package app.aerie.ui.canvas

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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.aerie.canvas.domain.Workspace
import app.aerie.git.application.GitException
import app.aerie.git.domain.WorkAtRisk
import app.aerie.ui.common.DialogFrame
import app.aerie.ui.common.AerieColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Confirms closing a workspace. For a git workspace it says that the worktree and branch will be deleted and lists
 * what would be lost (uncommitted files, commits only on its branch), so the user can ask the agent to push first.
 * An external workspace (made outside Aerie) is only removed, and the dialog says its folder and branch stay.
 */
@Composable
fun CloseWorkspaceDialog(
    workspace: Workspace,
    loadWorkAtRisk: () -> WorkAtRisk,
    /** The project's remove command for a workspace its script made, offered as an option; null: none. */
    removeCommand: String?,
    onDelete: (removeWithScript: Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var removeWithScript by remember { mutableStateOf(false) }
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
            Text("Its terminal stops and the workspace is removed. The folder is left as it is.", color = AerieColors.textMuted, fontSize = 13.sp)
        } else if (!code.ownedByAerie) {
            Text(
                "Its terminal stops and the workspace is removed. Its folder and branch ${code.branch} were made outside Aerie, " +
                    "so they are left as they are" + if (removeCommand != null) " unless you remove it with the project's script." else ".",
                color = AerieColors.textMuted, fontSize = 13.sp,
            )
            if (removeCommand != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(removeWithScript, { removeWithScript = it })
                    Column {
                        Text("Also remove it with the project's script", color = AerieColors.text, fontSize = 13.sp)
                        Text(removeCommand, color = AerieColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }
        } else {
            Text(
                "Its terminal stops and the worktree folder and branch ${code.branch} are deleted.",
                color = AerieColors.textMuted, fontSize = 13.sp,
            )
            val loaded = risk
            when {
                loaded == null -> Text("Checking for unsaved work…", color = AerieColors.textMuted, fontSize = 12.sp)
                loaded.isFailure -> Text(
                    "Could not check for unsaved work: ${loaded.exceptionOrNull()?.message}",
                    color = AerieColors.error, fontSize = 12.sp,
                )
                loaded.getOrThrow().isEmpty -> Text("✓ Nothing unsaved: every commit is on another branch or pushed.", color = AerieColors.text, fontSize = 13.sp)
                else -> WorkAtRiskList(loaded.getOrThrow())
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onCancel) { Text("Cancel") }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { onDelete(removeWithScript) },
                enabled = code?.ownedByAerie != true || risk != null,
                colors = ButtonDefaults.buttonColors(containerColor = AerieColors.error),
            ) { Text(if (code?.ownedByAerie == true || removeWithScript) "Delete" else "Close") }
        }
    }
}

@Composable
internal fun WorkAtRiskList(risk: WorkAtRisk, showHint: Boolean = true) {
    Text("⚠ This work would be lost:", color = AerieColors.error, fontSize = 13.sp)
    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (risk.uncommittedFiles.isNotEmpty()) {
            Text("${risk.uncommittedFiles.size} uncommitted file(s)", color = AerieColors.text, fontSize = 12.sp)
            risk.uncommittedFiles.forEach { Text(it, color = AerieColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }
        if (risk.unsavedCommits.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Text("${risk.unsavedCommits.size} commit(s) only on this branch", color = AerieColors.text, fontSize = 12.sp)
            risk.unsavedCommits.forEach { Text(it, color = AerieColors.textMuted, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
        }
    }
    if (showHint) Text(KEEP_WORK_HINT, color = AerieColors.textMuted, fontSize = 12.sp)
}

internal const val KEEP_WORK_HINT = "To keep it, ask the agent in the workspace to commit and push (or open a pull request) first."
