package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aerie.canvas.domain.Board
import app.aerie.ui.common.*
import app.aerie.workspaces.application.DeleteBoard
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

    DialogFrame(
        "Delete board “${board.title}”?", onCancel, width = 580.dp,
        footer = {
            QuietButton("Cancel", onCancel)
            DangerButton("Delete board", onDelete, enabled = risks != null)
        },
    ) {
        val parts = buildList {
            if (gitCount > 0) add("$gitCount workspace(s) are closed and their worktree folders and branches deleted")
            if (plainCount > 0) add("$plainCount terminal(s) stop")
        }
        BodyText(parts.joinToString("; ").replaceFirstChar { it.uppercase() } + ".")
        val loaded = risks
        when {
            loaded == null -> Notice(NoticeKind.Progress, "Checking for unsaved work…")
            loaded.all { it.work?.isEmpty == true } -> {
                if (gitCount > 0) Notice(NoticeKind.Success, "Nothing unsaved: every commit is on another branch or pushed.")
            }
            else -> Column(Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(Space.s)) {
                loaded.filter { it.work?.isEmpty != true }.forEach { risk ->
                    val heading = "${risk.workspace.title}  ⎇ ${risk.workspace.code?.branch}"
                    val work = risk.work
                    if (work == null) {
                        Notice(NoticeKind.Error, "$heading: could not check for unsaved work: ${risk.error}")
                    } else {
                        WorkAtRiskList(work, showHint = false, title = "$heading would lose")
                    }
                }
                HelpText(KEEP_WORK_HINT)
            }
        }
    }
}
