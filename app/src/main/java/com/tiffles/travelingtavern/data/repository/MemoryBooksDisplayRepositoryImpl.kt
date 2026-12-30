package com.tiffles.travelingtavern.data.repository

import com.tiffles.travelingtavern.di.ApplicationScope
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.model.memorybooks.with
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksDisplayRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * [MemoryBooksDisplayRepository] on top of [MemoryBooksRepository]. Saving and re-opening run in the app's scope:
 * the page with the switches is often left before they are done. The page side of the re-open waits for the chat's save.
 */
@Singleton
class MemoryBooksDisplayRepositoryImpl @Inject constructor(
    private val memoryBooks: MemoryBooksRepository,
    private val chat: ChatSessionRepository,
    @param:ApplicationScope private val scope: CoroutineScope
) : MemoryBooksDisplayRepository {

    private val mutex = Mutex()

    /** The switch whose change still has to be shown by re-opening the chat; null when none. */
    private val reopenFor = MutableStateFlow<DisplaySwitch?>(null)
    private var reopenJob: Job? = null

    override val waiting: Flow<DisplaySwitch?> =
        combine(reopenFor, chat.generating) { pending, generating -> pending.takeIf { generating } }

    override suspend fun read(): Result<MemoryBooksDisplay> = mutex.withLock { memoryBooks.display() }

    override suspend fun set(before: MemoryBooksDisplay, switch: DisplaySwitch, on: Boolean): Result<MemoryBooksDisplay> =
        scope.async {
            mutex.withLock { memoryBooks.setDisplay(before.with(switch, on)) }
                .onSuccess { if (switch != DisplaySwitch.ClipButton) reopenChat(switch) }
        }.await()

    /** Re-opens the chat once no reply runs; a second change soon after makes it one re-open. */
    private fun reopenChat(switch: DisplaySwitch) {
        reopenFor.value = switch
        reopenJob?.cancel()
        reopenJob = scope.launch {
            delay(REOPEN_DEBOUNCE)
            chat.generating.first { !it }
            chat.reloadChat()
            reopenFor.value = null
        }
    }

    private companion object {
        val REOPEN_DEBOUNCE = 600.milliseconds
    }
}
