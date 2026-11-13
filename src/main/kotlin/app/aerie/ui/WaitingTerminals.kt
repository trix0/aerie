package app.aerie.ui

import app.aerie.shared.kernel.ProjectId
import app.aerie.shared.kernel.TerminalId

/** A terminal waiting for the user's answer, in [project]. */
data class WaitingTerminal(val project: ProjectId, val terminal: TerminalId)

/**
 * The terminal [primaryModifierLabel]J opens next. Of the terminals waiting for the user: the next one after [current]
 * in the shown project ([order] is its workspaces in canvas order, [waiting] those that wait), else the first one in
 * another project ([elsewhere], in project order), else the first one before [current]. Never [current] itself, so
 * pressing it again goes on to the next one; null when nothing else waits.
 */
fun nextWaiting(
    current: TerminalId?,
    shown: ProjectId,
    order: List<TerminalId>,
    waiting: Set<TerminalId>,
    elsewhere: List<WaitingTerminal>,
): WaitingTerminal? {
    val at = order.indexOf(current)
    fun pick(ids: List<TerminalId>) = ids.firstOrNull { it in waiting && it != current }?.let { WaitingTerminal(shown, it) }
    return pick(order.drop(at + 1)) ?: elsewhere.firstOrNull { it.terminal != current } ?: pick(order.take(at.coerceAtLeast(0)))
}
