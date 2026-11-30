package app.aerie.ui.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import app.aerie.canvas.domain.Workspace
import app.aerie.git.application.GitException
import app.aerie.git.domain.WorkAtRisk
import app.aerie.ui.common.*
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
    /** Removes it whatever happens (see `ForceCloseWorkspace`). */
    onForceDelete: () -> Unit,
    onCancel: () -> Unit,
    /** A close of it is already running (and may be stuck): only force delete is offered. */
    stillDeleting: Boolean = false,
    /** The project's force delete command for it (Project settings › General), shown; null: none. */
    forceDeleteCommand: String? = null,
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

    val ownedGit = code?.ownedByAerie == true
    DialogFrame(
        "Close “${workspace.title}”?", onCancel, width = 540.dp,
        footer = {
            QuietButton("Force delete", onForceDelete, color = AerieColors.error)
            QuietButton("Cancel", onCancel)
            DangerButton(
                if (ownedGit || removeWithScript) "Delete workspace" else "Close workspace",
                { onDelete(removeWithScript) },
                enabled = !stillDeleting && (!ownedGit || risk != null),
            )
        },
    ) {
        if (stillDeleting) {
            Notice(NoticeKind.Progress, "It is still being deleted. If that is stuck, Force delete removes it now.")
        }
        if (code == null) {
            BodyText("Its terminal stops and the workspace is removed. The folder is left as it is.")
        } else if (!code.ownedByAerie) {
            BodyText(
                "Its terminal stops and the workspace is removed. Its folder and branch ${code.branch} were made outside Aerie, " +
                    "so they are left as they are" + if (removeCommand != null) " unless you remove it with the project's script." else ".",
            )
            if (removeCommand != null) {
                Group {
                    CheckRow(removeWithScript, { removeWithScript = it }, "Also remove it with the project's script")
                    Text(removeCommand, style = AerieType.mono, color = AerieColors.textMuted)
                }
            }
        } else {
            BodyText("Its terminal stops, and the worktree folder and branch ${code.branch} are deleted.")
            val loaded = risk
            when {
                loaded == null -> Notice(NoticeKind.Progress, "Checking for unsaved work…")
                loaded.isFailure -> Notice(NoticeKind.Error, "Could not check for unsaved work: ${loaded.exceptionOrNull()?.message}")
                loaded.getOrThrow().isEmpty -> Notice(NoticeKind.Success, "Nothing unsaved: every commit is on another branch or pushed.")
                else -> WorkAtRiskList(loaded.getOrThrow())
            }
        }
        HelpText(
            "Force delete removes it even if closing fails or hangs: the terminal stops" +
                (if (ownedGit) ", the worktree and branch are deleted as far as possible, unsaved work included" else "") +
                ", and anything that cannot be deleted is left on disk." +
                if (forceDeleteCommand != null) " It also runs the project's force delete command:" else "",
        )
        if (forceDeleteCommand != null) Text(forceDeleteCommand, style = AerieType.mono, color = AerieColors.textMuted)
    }
}

/** The work closing a workspace would lose, as a warning with the files and commits listed. */
@Composable
internal fun WorkAtRiskList(risk: WorkAtRisk, showHint: Boolean = true, title: String = "This work would be lost") {
    Notice(NoticeKind.Warning, title) {
        Column(verticalArrangement = Arrangement.spacedBy(Space.s)) {
            if (risk.uncommittedFiles.isNotEmpty()) {
                Text("${risk.uncommittedFiles.size} uncommitted file(s)", style = AerieType.label, color = AerieColors.text)
                ScrollingLines(risk.uncommittedFiles, maxHeight = 120.dp)
            }
            if (risk.unsavedCommits.isNotEmpty()) {
                Text("${risk.unsavedCommits.size} commit(s) only on this branch", style = AerieType.label, color = AerieColors.text)
                ScrollingLines(risk.unsavedCommits, maxHeight = 120.dp)
            }
            if (showHint) HelpText(KEEP_WORK_HINT)
        }
    }
}

internal const val KEEP_WORK_HINT = "To keep it, ask the agent in the workspace to commit and push (or open a pull request) first."
