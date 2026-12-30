package com.tiffles.travelingtavern.ui.memorybooks.review

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalResources
import com.tiffles.travelingtavern.R

/** Says why nothing was saved when Review memory or Review summaries ended without the user's answer ([reviewEnd], until shown). */
@Composable
internal fun MemoryReviewEndNotice(reviewEnd: ReviewMemoryEnd?, snackbarHostState: SnackbarHostState, onShown: () -> Unit) {
    val resources = LocalResources.current
    val shown by rememberUpdatedState(onShown)
    // Cleared only once shown: clearing first would restart this effect and cancel its snackbar.
    LaunchedEffect(reviewEnd) {
        val message = when (reviewEnd) {
            ReviewMemoryEnd.NotSaved -> R.string.memory_review_not_saved
            ReviewMemoryEnd.SummariesNotSaved -> R.string.summary_review_not_saved
            ReviewMemoryEnd.Done, null -> null
        }
        if (message != null) snackbarHostState.showSnackbar(resources.getString(message), duration = SnackbarDuration.Long)
        if (reviewEnd != null) shown()
    }
}
