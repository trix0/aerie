package app.tasker.windows.application

import app.tasker.projects.application.ProjectStore

/**
 * Use case: Tasker reopens the windows it had when it quit (one project per monitor, terminals popped out), each where
 * it was. Projects and workspaces that are gone are skipped; with nothing left, one window shows the active project.
 */
class RememberWindows(
    private val projects: ProjectStore,
    private val canvases: CanvasWindows,
    private val terminals: TerminalWindows,
    private val repository: WindowLayoutRepository,
) {
    fun restore() {
        val layout = repository.load() ?: return
        val list = projects.projects.value
        val saved = layout.canvases.filter { list.find(it.project) != null }
        if (saved.isNotEmpty()) canvases.restore(saved.map { it.project to it.bounds })
        for (window in layout.terminals) {
            val (project, _) = projects.findWorkspace(window.terminal) ?: continue
            terminals.add(TerminalWindow(window.terminal, project.id))
            window.bounds?.let { terminals.setBounds(window.terminal, it) }
        }
    }

    fun save() {
        repository.save(
            WindowLayout(
                canvases = canvases.open.value.map { WindowLayout.SavedCanvasWindow(it.project, canvases.boundsOf(it.id)) },
                terminals = terminals.open.value.map { WindowLayout.SavedTerminalWindow(it.terminal, terminals.boundsOf(it.terminal)) },
            ),
        )
    }
}
