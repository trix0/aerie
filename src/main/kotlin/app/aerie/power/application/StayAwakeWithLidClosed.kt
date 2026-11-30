package app.aerie.power.application

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Use case: keep the computer (and so Aerie's agents) running when its lid is closed, or let it sleep again. The
 * setting belongs to the system and outlives Aerie, so [state] is read from it ([refresh]), never stored by Aerie.
 * Runs programs (and may wait for a password dialog), so call it off the UI thread.
 */
class StayAwakeWithLidClosed(private val lid: LidSleep) {
    data class State(
        val supported: Boolean,
        /** Null until read, or when it cannot be read. */
        val staysAwake: Boolean? = null,
        /** What staying awake covers on this computer, e.g. "while plugged in". */
        val scope: String = "",
        /** Why the last change failed; null when it worked. */
        val problem: String? = null,
        val changing: Boolean = false,
    )

    private val current = MutableStateFlow(State(lid.supported, scope = lid.scope))
    val state: StateFlow<State> = current.asStateFlow()

    /** Reads the system setting again (it may have been changed outside Aerie). */
    fun refresh(): State {
        if (!lid.supported) return current.value
        current.value = current.value.copy(staysAwake = lid.staysAwake())
        return current.value
    }

    /** Turns staying awake on or off, then reads the setting back. */
    operator fun invoke(awake: Boolean): State {
        if (!lid.supported) return current.value.copy(problem = "Not available on this computer.").also { current.value = it }
        current.value = current.value.copy(changing = true, problem = null)
        val problem = lid.setStaysAwake(awake)
        current.value = current.value.copy(staysAwake = lid.staysAwake(), problem = problem, changing = false)
        return current.value
    }

    fun dismissProblem() {
        current.value = current.value.copy(problem = null)
    }
}
