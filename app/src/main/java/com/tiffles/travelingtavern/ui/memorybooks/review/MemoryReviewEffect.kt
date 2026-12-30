package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.ui.chat.ChatMemoryReviewViewModel
import kotlinx.coroutines.flow.Flow

/**
 * Opens Review memory or Review summaries for each Memory Books preview, once, and only while this screen is the one
 * on top: a preview that opens elsewhere in the app waits for the return to Chat, Memories or Continue in a new chat.
 */
@Composable
fun MemoryReviewEffect(viewModel: ChatMemoryReviewViewModel, onOpenReview: (PendingReview) -> Unit) =
    MemoryReviewEffect(previews = viewModel.previews, claim = viewModel::claim, onOpenReview = onOpenReview)

/**
 * The same for any [previews]; [claim] is true once per preview. RESUMED, not STARTED: a back gesture on the screen
 * above starts this one as soon as the finger moves. A review opened then lies on top of the screen that is being
 * left, and is closed together with it when the gesture ends.
 */
@Composable
internal fun MemoryReviewEffect(previews: Flow<PendingReview>, claim: (Long) -> Boolean, onOpenReview: (PendingReview) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val claimReview by rememberUpdatedState(claim)
    val openReview by rememberUpdatedState(onOpenReview)
    LaunchedEffect(previews, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            previews.collect { review -> if (claimReview(review.id)) openReview(review) }
        }
    }
}
