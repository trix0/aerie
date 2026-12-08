package app.aerie.summaries.application

import app.aerie.shared.kernel.Clock
import app.aerie.shared.kernel.TerminalId
import app.aerie.summaries.domain.Summary
import app.aerie.summaries.domain.SummaryRequests
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Something the user can fix went wrong while summarizing (no `claude`, not logged in, usage limit…). */
class SummarizerException(message: String) : Exception(message)

/** Port: writes a summary with the user's own Claude Code. */
interface Summarizer {
    /**
     * The answer (JSON following [schema]) to [prompt], with [systemPrompt], on [model] (null: Claude Code's default).
     * Blocks while Claude works. @throws SummarizerException
     */
    fun summarize(systemPrompt: String, prompt: String, schema: String, model: String?): String
}

/** Port: where summaries are kept, by conversation id. */
interface SummaryRepository {
    fun load(conversationId: String): Summary?
    fun save(conversationId: String, summary: Summary)
}

/** A conversation's summary as shown: the summary (null: none yet), whether one is being made, and the last failure. */
data class SummaryState(val summary: Summary? = null, val running: Boolean = false, val error: String? = null)

/**
 * The Claude summaries of the terminals' conversations. [update] brings one up to date with what was added since it
 * was made (in parts for a long conversation), one at a time per conversation: asked again while running, it runs
 * once more after. Updates come when the user opens a summary or asks, and when an agent pauses ([onPause]) for
 * conversations whose summary is open or kept up to date. [enabled] and [model] come from the settings.
 */
class WorkspaceSummaries(
    private val transcripts: ConversationTranscripts,
    private val summarizer: Summarizer,
    private val repository: SummaryRepository,
    private val conversationOf: (TerminalId) -> String?,
    private val scope: CoroutineScope,
    private val clock: Clock,
    private val enabled: () -> Boolean,
    private val model: () -> String?,
) {
    private val states = MutableStateFlow<Map<String, SummaryState>>(emptyMap())
    val all: StateFlow<Map<String, SummaryState>> = states.asStateFlow()

    private val running = HashSet<String>()
    private val again = HashSet<String>()
    /** Conversations whose summary is on screen now. */
    private val shown = HashSet<String>()

    /** Terminal [terminal]'s summary as known now (loaded from disk the first time). */
    fun stateOf(terminal: TerminalId): SummaryState {
        val id = conversationOf(terminal) ?: return SummaryState()
        states.value[id]?.let { return it }
        val loaded = SummaryState(runCatching { repository.load(id) }.getOrNull())
        states.update { it + (id to (it[id] ?: loaded)) }
        return states.value.getValue(id)
    }

    /** The conversation [terminal] holds (the key of [all]), or null. */
    fun idOf(terminal: TerminalId): String? = conversationOf(terminal)

    /**
     * The summary of [terminal] is on screen ([on]) or not. Opening it brings an existing summary up to date; the first
     * one is made only when asked ([update]), so opening a long conversation never starts a large summary by itself.
     */
    fun shown(terminal: TerminalId, on: Boolean) {
        val id = conversationOf(terminal) ?: return
        synchronized(this) { if (on) shown += id else shown -= id }
        if (on && stateOf(terminal).summary?.coveredUpTo != null) update(terminal)
    }

    /** Keeps [terminal]'s summary up to date even while not shown. */
    fun setKeep(terminal: TerminalId, keep: Boolean) {
        val id = conversationOf(terminal) ?: return
        val current = stateOf(terminal).summary ?: Summary()
        val next = current.copy(keep = keep)
        runCatching { repository.save(id, next) }
        states.update { it + (id to (it[id] ?: SummaryState()).copy(summary = next)) }
        if (keep) update(terminal)
    }

    /**
     * Summarize [terminal]'s conversation about [focus], what the user wants to know from it (blank: what the agent was
     * asked, did and left open). A new focus starts the summary over; the same one only brings it up to date.
     */
    fun summarizeAbout(terminal: TerminalId, focus: String?) {
        val id = conversationOf(terminal) ?: return
        val current = stateOf(terminal).summary ?: Summary()
        val next = current.refocused(focus)
        if (next.focus != current.focus || current.coveredUpTo == null) {
            // A run still going finishes the old focus first; it is redone at once with the new one (see update).
            runCatching { repository.save(id, next) }
            states.update { it + (id to (it[id] ?: SummaryState()).copy(summary = next, error = null)) }
        }
        update(terminal)
    }

    /** An agent paused (finished its turn, or asks something): its summary follows if it is shown or kept. */
    fun onPause(terminal: TerminalId) {
        val id = conversationOf(terminal) ?: return
        val summary = stateOf(terminal).summary
        val wanted = summary?.keep == true || (synchronized(this) { id in shown } && summary?.coveredUpTo != null)
        if (wanted) update(terminal)
    }

    /** Brings [terminal]'s summary up to date in the background. */
    fun update(terminal: TerminalId) {
        if (!enabled()) return
        val id = conversationOf(terminal) ?: return
        stateOf(terminal) // loaded from disk before the state below is set, which would hide the saved summary
        synchronized(this) {
            if (id in running) { again += id; return }
            running += id
        }
        set(id) { it.copy(running = true, error = null) }
        scope.launch(Dispatchers.IO) {
            try {
                while (true) {
                    synchronized(this@WorkspaceSummaries) { again -= id }
                    run(terminal, id)
                    if (synchronized(this@WorkspaceSummaries) { id !in again }) break
                }
            } catch (e: SummarizerException) {
                set(id) { it.copy(error = e.message) }
            } catch (e: Exception) {
                set(id) { it.copy(error = "Could not summarize: ${e.message ?: e.javaClass.simpleName}") }
            } finally {
                synchronized(this@WorkspaceSummaries) { running -= id; again -= id }
                set(id) { it.copy(running = false) }
            }
        }
    }

    private fun run(terminal: TerminalId, id: String) {
        val transcript = transcripts.refresh(terminal) ?: return
        var summary = states.value[id]?.summary ?: runCatching { repository.load(id) }.getOrNull() ?: Summary()
        val fresh = summary.newEntries(transcript)
        if (fresh.isEmpty()) return
        for (part in SummaryRequests.parts(fresh)) {
            val focus = summary.focus
            val request = SummaryRequests.request(summary.takeIf { it.points.isNotEmpty() }, part, focus)
            val answer = summarizer.summarize(SummaryRequests.systemPrompt(focus), request.prompt, SummaryRequests.SCHEMA, model())
            // The user asked about something else meanwhile: this answer is not wanted (the next run starts over).
            if (states.value[id]?.summary?.focus != focus) return
            summary = SummaryRequests.read(answer, request, states.value[id]?.summary?.keep ?: summary.keep, clock.nowMillis(), focus)
                ?: throw SummarizerException("Claude's answer could not be read. Try again.")
            repository.save(id, summary)
            val shownSummary = summary
            set(id) { it.copy(summary = shownSummary, error = null) }
        }
    }

    private fun set(id: String, change: (SummaryState) -> SummaryState) {
        states.update { it + (id to change(it[id] ?: SummaryState())) }
    }
}
