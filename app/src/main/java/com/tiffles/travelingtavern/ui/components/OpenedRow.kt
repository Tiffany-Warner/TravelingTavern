package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * A row that unfolds something under it on a scrolling page. Near the page's end that would open out of sight, so when the
 * user opens it ([onOpened]) the page scrolls until the row is at its top, or as far as the page goes. A row that comes back
 * open, for example after a rotation, doesn't move the page.
 */
@Stable
class OpenedRow internal constructor(private val scope: CoroutineScope) {
    private val requester = BringIntoViewRequester()
    private var isWaiting = false

    /** For the row itself. */
    val row: Modifier = Modifier.bringIntoViewRequester(requester)

    /** For what unfolds. The page can only scroll that far once this has been laid out. */
    val content: Modifier = Modifier.onGloballyPositioned { if (isWaiting) scrollToRow() }

    /** The user's tap opened the row. */
    fun onOpened() {
        isWaiting = true
    }

    private fun scrollToRow() {
        isWaiting = false
        // Asked for something taller than any screen, the page puts its upper edge at the top.
        scope.launch { requester.bringIntoView(Rect(0f, 0f, 1f, TALLER_THAN_ANY_SCREEN)) }
    }

    private companion object {
        const val TALLER_THAN_ANY_SCREEN = 100_000f
    }
}

@Composable
fun rememberOpenedRow(): OpenedRow {
    val scope = rememberCoroutineScope()
    return remember { OpenedRow(scope) }
}
