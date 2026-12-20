package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.tiffles.travelingtavern.ui.chat.ChatMemoryReviewViewModel

/**
 * Opens Review memory for each Memory Books preview, once, and only while this screen is on view
 * (STARTED): a preview that opens elsewhere in the app waits for the return to Chat or Memories.
 */
@Composable
fun MemoryReviewEffect(viewModel: ChatMemoryReviewViewModel, onOpenMemoryReview: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val openReview by rememberUpdatedState(onOpenMemoryReview)
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.previews.collect { id -> if (viewModel.claim(id)) openReview() }
        }
    }
}
