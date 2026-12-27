package com.tiffles.travelingtavern.ui.characters.create.draft

import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPrompt
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftResult
import com.tiffles.travelingtavern.domain.repository.CharacterDraftRepository
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import kotlinx.coroutines.CancellationException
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

/** From here on the screen says that some AIs take several minutes. */
internal val DRAFT_TAKING_LONG = 3.minutes

/** The longest a draft may take. */
internal val DRAFT_LIMIT = 10.minutes
private val CLOCK_CHECK = 15.seconds

/** One request that began at [since], given up after [DRAFT_LIMIT] by the clock. [onTakingLong]: it is still going after [DRAFT_TAKING_LONG]. */
internal suspend fun CharacterDraftRepository.draftWithinLimit(
    prompt: DraftPrompt,
    since: ComparableTimeMark,
    onTakingLong: () -> Unit
): DraftResult = coroutineScope {
    val answer = async { draft(prompt) }
    val watch = launch {
        waitUntil(since, DRAFT_TAKING_LONG)
        onTakingLong()
        waitUntil(since, DRAFT_LIMIT)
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

/** What a request says that this stands in the way of. */
internal fun DraftBlocker.asCause(): DraftFailureCause = when (this) {
    DraftBlocker.NotConnected -> DraftFailureCause.NotConnected
    DraftBlocker.ReplyRunning -> DraftFailureCause.ReplyRunning
    DraftBlocker.MemoryBooksWorking -> DraftFailureCause.MemoryBooksWorking
}

/** This failure was about something that stands in the way, and no longer does. */
internal fun DraftFailure?.isOverWith(blocker: DraftBlocker?): Boolean =
    blocker == null && DraftBlocker.entries.any { it.asCause() == this?.cause }
