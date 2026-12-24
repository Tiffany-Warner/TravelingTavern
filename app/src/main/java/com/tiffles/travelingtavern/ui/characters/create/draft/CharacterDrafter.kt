package com.tiffles.travelingtavern.ui.characters.create.draft

import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftAnswer
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailures
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** Where a [CharacterDrafter] keeps its state and finds the form: the form's ViewModel. */
interface DraftHost {
    val card: CharacterCard
    val draft: DraftUiState

    fun updateDraft(change: (DraftUiState) -> DraftUiState)

    /** Puts what the user kept in the form. */
    fun useCard(card: CharacterCard)

    /** [text]'s tokens, or null when SillyTavern doesn't say. */
    suspend fun countTokens(text: String): Int?
}

/**
 * Draft with AI for the character form in [host]. Sends one request for each tap on Draft or Write again
 * and never one by itself. Ends with [scope], which also stops a request on its way. Main thread only.
 */
class CharacterDrafter(
    private val repository: CharacterDraftRepository,
    private val clock: TimeSource.WithComparableMarks,
    private val scope: CoroutineScope,
    private val host: DraftHost
) {
    private var writing: Job? = null
    private var counting: Job? = null

    /** The parts that had text when the sheet was last opened. */
    private var writtenBefore = emptySet<DraftPart>()

    /** Opens the sheet. A part that got text since the last time is no longer ticked. */
    fun open() {
        if (host.draft.step != null) return
        val written = DraftPart.choices.filter { it.isWrittenIn(host.card) }.toSet()
        host.updateDraft { it.copy(step = DraftStep.Asking(), ticked = it.ticked - (written - writtenBefore)) }
        writtenBefore = written
    }

    fun setIdea(idea: String) = host.updateDraft { it.copy(idea = idea) }

    fun tick(part: DraftPart, on: Boolean) = host.updateDraft { it.copy(ticked = if (on) it.ticked + part else it.ticked - part) }

    /** What stands in the way of a draft now. A failure that said the same goes once nothing does. */
    fun onBlocker(blocker: DraftBlocker?) = host.updateDraft {
        val step = it.step
        val failure = (step as? DraftStep.Asking)?.failure ?: (step as? DraftStep.Result)?.failure
        val isOver = blocker == null && DraftBlocker.entries.any { gone -> gone.asCause() == failure?.cause }
        it.copy(blocker = blocker, step = if (!isOver) step else if (step is DraftStep.Result) step.withFailure(null) else DraftStep.Asking())
    }

    /** The user's tap on Draft. */
    fun draft() {
        if (host.draft.step is DraftStep.Asking && host.draft.canDraft(host.card)) write(over = null)
    }

    /** The user's Write again: the results on show stay until the new ones are there. */
    fun writeAgain() {
        val shown = host.draft.step as? DraftStep.Result ?: return
        host.updateDraft { it.copy(question = null) }
        val blocker = host.draft.blocker
        if (blocker == null) write(over = shown) else show(shown.withFailure(DraftFailure(blocker.asCause())))
    }

    /** Back to where Draft or Write again was tapped. SillyTavern is told, not waited for. */
    fun stop() {
        val step = host.draft.step as? DraftStep.Writing ?: return
        writing?.cancel()
        show(step.over ?: DraftStep.Asking())
    }

    /**
     * Back, or a sheet or result that is closed: stops what is being written, asks before it throws a
     * result away. False when there is nothing open.
     */
    fun back(): Boolean {
        when (host.draft.step) {
            null -> return false
            is DraftStep.Asking -> close()
            is DraftStep.Writing -> stop()
            is DraftStep.Result -> ask(DraftQuestion.Discard)
        }
        return true
    }

    fun ask(question: DraftQuestion?) = host.updateDraft { it.copy(question = question.takeIf { _ -> it.step is DraftStep.Result }) }

    /** Throws the results away; the idea stays. */
    fun discard() = close()

    /** Turns the text at [index] on or off. */
    fun keep(index: Int, on: Boolean) = host.updateDraft {
        val step = it.step as? DraftStep.Choosing ?: return@updateDraft it
        it.copy(step = step.copy(kept = if (on) step.kept + index else step.kept - index))
    }

    /** Puts what is turned on in the form; with nothing on it asks as [back] does. */
    fun use() {
        val step = host.draft.step as? DraftStep.Choosing ?: return
        val texts = step.keptTexts
        if (texts.isEmpty()) return ask(DraftQuestion.Discard)
        host.useCard(texts.fold(host.card) { card, text -> text.putInto(card) })
        host.updateDraft { it.copy(ticked = it.ticked - texts.map { text -> text.part }.toSet()) }
        close()
    }

    private fun close() {
        counting?.cancel()
        host.updateDraft { it.copy(step = null, question = null, counts = emptyMap()) }
    }

    private fun show(step: DraftStep) = host.updateDraft { it.copy(step = step) }

    private fun write(over: DraftStep.Result?) {
        val card = host.card
        val parts = host.draft.askedOf(card)
        val prompt = DraftPrompt.of(host.draft.idea, card, parts)
        val since = clock.markNow()
        show(DraftStep.Writing(since, over = over))
        writing = scope.launch {
            val result = request(prompt, since)
            // Stopped just now: whatever came is ignored.
            ensureActive()
            finish(result, DraftPrompt.askedParts(card, parts), over)
        }
    }

    /** One request, given up after [LIMIT] by the clock. */
    private suspend fun request(prompt: DraftPrompt, since: ComparableTimeMark): DraftResult = coroutineScope {
        val answer = async { repository.draft(prompt) }
        val watch = launch {
            waitUntil(since, TAKING_LONG)
            host.updateDraft { it.copy(step = (it.step as? DraftStep.Writing)?.copy(takingLong = true) ?: it.step) }
            waitUntil(since, LIMIT)
            answer.cancel()
        }
        try {
            answer.await()
        } catch (_: CancellationException) {
            currentCoroutineContext().ensureActive()
            DraftResult.Failed(DraftFailure(DraftFailureCause.TimedOut))
        } finally {
            watch.cancel()
        }
    }

    /** A delay alone stands still while the phone sleeps, so the clock is looked at again and again. */
    private suspend fun waitUntil(since: ComparableTimeMark, limit: Duration) {
        while (since.elapsedNow() < limit) delay((limit - since.elapsedNow()).coerceAtMost(CLOCK_CHECK))
    }

    private fun finish(result: DraftResult, asked: List<DraftPart>, over: DraftStep.Result?) {
        val before = over ?: DraftStep.Asking()
        when (result) {
            is DraftResult.Written -> when (val answer = DraftAnswer.read(result.text, asked, result.cutOff)) {
                is DraftAnswer.Parts -> showNew(DraftStep.Choosing(answer.texts, answer.missing, result.cutOff))
                is DraftAnswer.Unsplit -> showNew(DraftStep.Raw(answer.text, result.cutOff))
                is DraftAnswer.Empty -> show(before.failedWith(DraftFailures.ofEmptyAnswer(result.cutOff, answer.onlyThinking)))
            }
            is DraftResult.Failed -> show(before.failedWith(result.failure))
            DraftResult.NotSent -> show(before)
        }
    }

    private fun showNew(result: DraftStep.Result) {
        host.updateDraft { it.copy(step = result, counts = emptyMap()) }
        counting?.cancel()
        val texts = (result as? DraftStep.Choosing)?.texts.orEmpty().filter { it.part != DraftPart.Name }.map { it.text }.distinct()
        counting = scope.launch {
            texts.forEach { text ->
                val tokens = host.countTokens(text) ?: return@forEach
                host.updateDraft { it.copy(counts = it.counts + (text to tokens)) }
            }
        }
    }

    private fun DraftStep.failedWith(failure: DraftFailure): DraftStep =
        if (this is DraftStep.Result) withFailure(failure) else DraftStep.Asking(failure)

    private fun DraftBlocker.asCause(): DraftFailureCause = when (this) {
        DraftBlocker.NotConnected -> DraftFailureCause.NotConnected
        DraftBlocker.ReplyRunning -> DraftFailureCause.ReplyRunning
        DraftBlocker.MemoryBooksWorking -> DraftFailureCause.MemoryBooksWorking
    }

    companion object {
        /** From here on the sheet says that some AIs take several minutes. */
        val TAKING_LONG = 3.minutes

        /** The longest a draft may take. */
        val LIMIT = 10.minutes
        private val CLOCK_CHECK = 15.seconds
    }
}
