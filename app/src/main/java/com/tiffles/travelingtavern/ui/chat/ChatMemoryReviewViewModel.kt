package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** A Memory Books review waiting on [chat]: a round of [summaries], else one memory. */
data class WaitingReview(val chat: MemoryChat, val summaries: Boolean)

/**
 * Chat's part in Review memory and Review summaries: which Memory Books preview to open here, and
 * which one waits for another chat. A memory is reviewed only on the chat it is for: Memory Books marks
 * that chat's messages as processed, so saving it from another chat would leave them unmarked.
 * Summaries follow the same rule, so a review never opens over a chat it has nothing to do with.
 */
@HiltViewModel
class ChatMemoryReviewViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val memoryBooks: MemoryBooksRepository,
    chat: ChatSessionRepository
) : ViewModel() {

    private val characterId: String? = savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID]
    private val chatShown = MutableStateFlow(false)

    /** The open preview while this screen shows its chat, with whether it is for this chat. */
    private val placed: Flow<Placed?> = combine(memoryBooks.preview, chat.pageChat, chatShown) { preview, page, shown ->
        if (preview == null || !shown) null else Placed(preview, isHere = isFor(preview.chat, page))
    }.distinctUntilChanged()

    /**
     * Each preview for this chat, once. Collected only while Chat shows, so one that opens
     * elsewhere in the app waits for Chat; open it only when [claim] says so.
     */
    val previews: Flow<PendingReview> = placed.mapNotNull { it?.takeIf { place -> place.isHere }?.preview }.distinctUntilChangedBy { it.id }

    private val waitingPreview: StateFlow<PendingReview?> = placed
        .map { it?.takeIf { place -> !place.isHere }?.preview }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    /**
     * The review that waits for its chat while this screen shows another one, or null. The chat's name is left out
     * ("another chat") when it is this character's: their name would read as this chat.
     */
    val waiting: StateFlow<WaitingReview?> = waitingPreview
        .map { preview ->
            preview?.chat?.let { chat ->
                WaitingReview(
                    chat = if (chat.characterId == characterId) chat.copy(characterName = "") else chat,
                    summaries = preview is SummaryPreview
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    /**
     * Open that chat: the waiting preview opens there even if it was reviewed once already (and
     * left for full SillyTavern). Returns the chat to open, or null when nothing waits any more.
     */
    fun openWaiting(): MemoryChat? {
        val preview = waitingPreview.value ?: return null
        memoryBooks.requestReview(preview.id)
        return preview.chat
    }

    /** The screen shows its chat ([shown]: the chat is open and ready), or stopped showing it. */
    fun onChatShown(shown: Boolean) {
        chatShown.value = shown
    }

    /** True once per preview: its review opens now, and not again on the next return to Chat. */
    fun claim(id: Long): Boolean = memoryBooks.claimReview(id)

    /** [memoryChat] is this screen's character and the chat the page has open. */
    private fun isFor(memoryChat: MemoryChat, page: OpenChat?): Boolean =
        memoryChat.characterId == characterId && page?.characterId == memoryChat.characterId && page.chatFile == memoryChat.chatFile

    private data class Placed(val preview: PendingReview, val isHere: Boolean)

    private companion object {
        /** Keeps the banner's state through a rotation. */
        val STOP_TIMEOUT = 5.seconds
    }
}
