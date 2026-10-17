package app.tasker.projects.domain

import app.tasker.shared.kernel.DomainEvent
import app.tasker.shared.kernel.ProjectId
import app.tasker.shared.kernel.TerminalId

sealed interface ProjectEvent : DomainEvent {
    data class ProjectAdded(val projectId: ProjectId) : ProjectEvent
    data class ProjectSwitched(val projectId: ProjectId) : ProjectEvent
    /** The project was forgotten (its files stay); the terminals of its workspaces should stop. */
    data class ProjectRemoved(val projectId: ProjectId, val removedTerminals: List<TerminalId>) : ProjectEvent
}
