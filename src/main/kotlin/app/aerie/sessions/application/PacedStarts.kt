package app.aerie.sessions.application

import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import kotlinx.coroutines.delay

/**
 * Starts many terminals one after another instead of all at once (Aerie's launch): dozens of agents and their
 * pseudo-consoles booting together take every core, and the whole app stutters. After each start it waits until that
 * terminal has been quiet for [quietMillis] (it finished drawing its first screen), at least [minGapMillis] and at most
 * [maxGapMillis]. A terminal already running (started meanwhile, e.g. by the user) is skipped. Meanwhile, and for a
 * few seconds after, busy previews refresh less often ([SessionRegistry.sharedPreviewBudgetUntil]).
 */
class PacedStarts(
    private val registry: SessionRegistry,
    private val clock: Clock,
    private val minGapMillis: Long = 300,
    private val maxGapMillis: Long = 1_500,
    private val quietMillis: Long = 300,
) {
    /** One terminal to start: [start] returns false when it is no longer there to start (e.g. its workspace was closed). */
    class Start(val id: TerminalId, val start: () -> Boolean)

    suspend operator fun invoke(starts: List<Start>) {
        registry.sharedPreviewBudgetUntil = Long.MAX_VALUE
        try {
            for ((index, next) in starts.withIndex()) {
                if (registry[next.id] != null) continue
                if (!next.start()) continue
                if (index < starts.lastIndex) settle(next.id)
            }
        } finally {
            // The last ones are still drawing their first screens.
            registry.sharedPreviewBudgetUntil = clock.nowMillis() + AFTERWARDS_MILLIS
        }
    }

    private suspend fun settle(id: TerminalId) {
        val begin = clock.nowMillis()
        delay(minGapMillis)
        while (clock.nowMillis() - begin < maxGapMillis) {
            val handle = registry[id] ?: return
            val lastOutput = handle.lastOutputAt.get()
            if (lastOutput > 0 && clock.nowMillis() - lastOutput >= quietMillis) return
            delay(STEP_MILLIS)
        }
    }

    private companion object {
        const val STEP_MILLIS = 50L
        const val AFTERWARDS_MILLIS = 5_000L
    }
}
