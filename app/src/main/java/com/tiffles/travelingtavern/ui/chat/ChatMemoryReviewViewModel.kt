package com.tiffles.travelingtavern.ui.chat

import androidx.lifecycle.ViewModel
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import javax.inject.Inject

/** Chat's part in Review memory: which Memory Books preview to open. */
@HiltViewModel
class ChatMemoryReviewViewModel @Inject constructor(
    private val memoryBooks: MemoryBooksRepository
) : ViewModel() {

    /**
     * The id of each Memory Books preview open in the page. Collected only while Chat shows, so one that
     * opens elsewhere in the app waits for Chat; open it only when [claim] says so.
     */
    val previews: Flow<Long> = memoryBooks.preview.mapNotNull { it?.id }.distinctUntilChanged()

    /** True once per preview: Review memory opens for it now, and not again on the next return to Chat. */
    fun claim(id: Long): Boolean = memoryBooks.claimReview(id)

}
