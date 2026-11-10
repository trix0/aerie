package app.aerie.monitoring.domain

/**
 * How far a workspace's agent is through its work, as it reports it: [done] of [total] steps, and the step it is on.
 * Aerie cannot see inside an agent's plan or workflow, so this comes only from the agent (`report_progress`).
 */
data class Progress(val done: Int, val total: Int, val step: String = "") {
    val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total
    val finished: Boolean get() = done >= total
    val label: String get() = "$done/$total"

    companion object {
        const val MAX_STEPS = 999
        const val MAX_STEP_LENGTH = 120

        /** A valid progress, or why not. */
        fun of(done: Int, total: Int, step: String = ""): Pair<Progress?, String?> = when {
            total < 1 || total > MAX_STEPS -> null to "total is 1 to $MAX_STEPS steps."
            done < 0 || done > total -> null to "done is 0 to total ($total)."
            else -> Progress(done, total, step.lines().joinToString(" ").trim().take(MAX_STEP_LENGTH)) to null
        }
    }
}
