package app.tasker.canvas.domain

import app.tasker.shared.kernel.BoardId
import app.tasker.shared.kernel.DomainEvent
import app.tasker.shared.kernel.NoteId
import app.tasker.shared.kernel.NoteItemId
import app.tasker.shared.kernel.TerminalId

sealed interface CanvasEvent : DomainEvent {
    data class BoardCreated(val boardId: BoardId) : CanvasEvent
    data class BoardRenamed(val boardId: BoardId) : CanvasEvent
    data class BoardRemoved(val boardId: BoardId, val removedTerminals: List<TerminalId>) : CanvasEvent
    data class WorkspaceAdded(val boardId: BoardId, val workspace: Workspace) : CanvasEvent
    /** A workspace's code is in place, so its terminal can start; [firstStart] unless it came back after going missing. */
    data class WorkspaceReady(val workspace: Workspace, val firstStart: Boolean) : CanvasEvent
    data class WorkspaceMoved(val terminalId: TerminalId, val fromBoard: BoardId, val toBoard: BoardId) : CanvasEvent
    data class WorkspaceRenamed(val terminalId: TerminalId) : CanvasEvent
    data class WorkspaceRemoved(val terminalId: TerminalId) : CanvasEvent
    data class NoteCreated(val noteId: NoteId) : CanvasEvent
    /** A note's text or checklist changed (moving or resizing it is not an edit). */
    data class NoteEdited(val noteId: NoteId) : CanvasEvent
    data class NoteRemoved(val noteId: NoteId) : CanvasEvent
    data class NoteItemLinked(val noteId: NoteId, val itemId: NoteItemId, val workspace: TerminalId) : CanvasEvent
    /** Unlinked by the user, or because its workspace was removed. */
    data class NoteItemUnlinked(val noteId: NoteId, val itemId: NoteItemId, val workspace: TerminalId) : CanvasEvent
}
