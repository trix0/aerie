package app.aerie.monitoring.domain

import app.aerie.shared.kernel.RestoredOutput

/**
 * Pure domain service: turns an [Observation] into a [SessionStatus].
 *
 * Priority: process exit > bell or matching prompt (Needs input) > recent output (Working) > Idle.
 */
class StatusDetector(private val profile: DetectorProfile) {

    fun evaluate(o: Observation): SessionStatus {
        if (o.failedToStart) return SessionStatus.Error
        o.exitCode?.let { return if (it == 0) SessionStatus.Exited else SessionStatus.Error }
        if (o.lastOutputAt == 0L) return SessionStatus.Starting

        val quietFor = o.now - o.lastOutputAt
        val userRecentlyTyped = o.now - o.lastInputAt < profile.recentInputMillis

        if (!userRecentlyTyped) {
            val bellUnanswered = o.lastBellAt > o.lastInputAt && o.lastBellAt > 0
            if (bellUnanswered && quietFor >= profile.promptSettleMillis) return SessionStatus.NeedsInput
            if (quietFor >= profile.promptSettleMillis && matchesPrompt(o.screenTail)) return SessionStatus.NeedsInput
        }

        return if (quietFor < profile.workingWindowMillis) SessionStatus.Working else SessionStatus.Idle
    }

    /** The first rule matching near the bottom; output from before a restart (above its marker line) never counts. */
    fun matchingRule(tail: List<String>): PromptRule? {
        val live = RestoredOutput.live(tail)
        return profile.rules.firstOrNull { rule -> live.takeLast(rule.linesFromBottom).any { rule.pattern.containsMatchIn(it) } }
    }

    private fun matchesPrompt(tail: List<String>) = matchingRule(tail) != null
}
