package com.tiffles.travelingtavern.ui.memorybooks.review

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryScene
import com.tiffles.travelingtavern.ui.components.KeywordChipsField
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.memorybooks.review.components.ReviewMemoryButtons
import com.tiffles.travelingtavern.ui.memorybooks.review.components.ReviewMemoryTopBar
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The callbacks [ReviewMemoryContent] needs. */
data class ReviewMemoryActions(
    val onBack: () -> Unit = {},
    val onTitleChange: (String) -> Unit = {},
    val onContentChange: (String) -> Unit = {},
    val keywordEvents: KeywordEvents = KeywordEvents(onType = { line, _ -> line }, onCommit = {}, onRemove = {}, onEdit = {}),
    val onSave: () -> Unit = {},
    val onTryAgain: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onConfirmDiscard: () -> Unit = {},
    val onKeepReviewing: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/**
 * Review memory: Memory Books' preview as a phone screen over Chat. [onEnded] leaves it ([ReviewMemoryEnd]
 * says why); [onOpenFullSillyTavern] leaves it for full SillyTavern, where Memory Books' own pop-up still waits.
 */
@Composable
fun ReviewMemoryScreen(
    onEnded: (ReviewMemoryEnd) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: ReviewMemoryViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val failedMessage = stringResource(R.string.memory_review_failed)
    val currentOnEnded by rememberUpdatedState(onEnded)

    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.ended.collect { currentOnEnded(it) } }
    LaunchedEffect(viewModel) { viewModel.actionFailed.collect { snackbar.showSnackbar(failedMessage) } }

    ReviewMemoryContent(
        uiState = uiState,
        snackbar = snackbar,
        actions = remember(viewModel) {
            ReviewMemoryActions(
                onBack = viewModel::back,
                onTitleChange = viewModel::onTitleChange,
                onContentChange = viewModel::onContentChange,
                keywordEvents = KeywordEvents(
                    onType = viewModel::typeKeywords,
                    onCommit = viewModel::commitKeywordLine,
                    onRemove = viewModel::removeKeyword,
                    onEdit = viewModel::editKeyword
                ),
                onSave = viewModel::save,
                onTryAgain = viewModel::tryAgain,
                onDiscard = viewModel::back,
                onConfirmDiscard = viewModel::discard,
                onKeepReviewing = viewModel::keepReviewing,
                onOpenFullSillyTavern = onOpenFullSillyTavern
            )
        }
    )
}

@Composable
fun ReviewMemoryContent(
    uiState: ReviewMemoryUiState,
    actions: ReviewMemoryActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val reviewing = uiState as? ReviewMemoryUiState.Reviewing
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ReviewMemoryTopBar(
                heading = if (reviewing?.titleLocked == true) stringResource(R.string.memory_review_tracker_title, reviewing.title)
                else stringResource(R.string.memory_review_title),
                scene = reviewing?.scene,
                onBack = actions.onBack,
                onOpenFullSillyTavern = actions.onOpenFullSillyTavern
            )
        },
        bottomBar = {
            if (reviewing != null) {
                ReviewMemoryButtons(
                    canSave = reviewing.canSave,
                    enabled = reviewing.busy == null,
                    onDiscard = actions.onDiscard,
                    onTryAgain = actions.onTryAgain,
                    onSave = actions.onSave
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            when {
                reviewing == null -> Unit
                reviewing.busy == ReviewBusy.TryingAgain -> TryingAgain()
                else -> ReviewFields(reviewing, actions)
            }
        }
    }
    if (reviewing?.showDiscard == true) {
        ConfirmDialog(
            title = stringResource(R.string.memory_review_discard_title),
            message = stringResource(R.string.memory_review_discard_message),
            confirmLabel = stringResource(R.string.memory_review_discard),
            onConfirm = actions.onConfirmDiscard,
            onDismiss = actions.onKeepReviewing
        )
    }
}

@Composable
private fun TryingAgain() {
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Text(
            text = stringResource(R.string.memory_review_trying_again),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Title, the memory in a large field, and the keywords as chips. A tracker's title is read-only, and
 * its keywords aren't shown: Memory Books keeps only a tracker's text.
 */
@Composable
private fun ReviewFields(state: ReviewMemoryUiState.Reviewing, actions: ReviewMemoryActions) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        OutlinedTextField(
            value = state.title,
            onValueChange = actions.onTitleChange,
            label = { Text(stringResource(R.string.memory_review_field_title)) },
            readOnly = state.titleLocked,
            enabled = state.busy == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        LongTextField(
            value = state.content,
            onValueChange = actions.onContentChange,
            label = stringResource(R.string.memory_review_field_memory),
            minLines = MEMORY_MIN_LINES,
            readOnly = state.busy != null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth()
        )
        if (!state.titleLocked) {
            KeywordChipsField(
                keywords = state.keywords.keywords,
                line = state.keywords.line,
                keepVisible = state.keywords.added,
                onType = actions.keywordEvents.onType,
                onCommit = actions.keywordEvents.onCommit,
                onRemove = actions.keywordEvents.onRemove,
                onEdit = actions.keywordEvents.onEdit,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Tall enough that the memory fills most of a phone screen before it scrolls with the page. */
private const val MEMORY_MIN_LINES = 12

private val previewState = ReviewMemoryUiState.Reviewing(
    previewId = 1,
    title = "The lighthouse keeper's warning",
    content = "Mara reached the lighthouse at dusk and found the keeper waiting with the lamp unlit. He warned her " +
        "that the ships sinking off the point were not storms: someone on shore was signalling them onto the rocks.",
    keywords = KeywordDraft(keywords = listOf("lighthouse", "keeper", "logbook", "wreckers")),
    titleLocked = false,
    scene = MemoryScene(firstMessage = 120, lastMessage = 160, messageCount = 41, profile = "Main")
)

@Preview(name = "Review · light", showBackground = true, widthDp = 390, heightDp = 844)
@Preview(name = "Review · dark", showBackground = true, widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewMemoryPreview() {
    TravelingTavernTheme { ReviewMemoryContent(uiState = previewState, actions = ReviewMemoryActions()) }
}

@Preview(name = "Tracker", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewMemoryTrackerPreview() {
    TravelingTavernTheme {
        ReviewMemoryContent(
            uiState = previewState.copy(title = "Relationship tracker", titleLocked = true, keywords = KeywordDraft()),
            actions = ReviewMemoryActions()
        )
    }
}

@Preview(name = "Trying again", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewMemoryTryingAgainPreview() {
    TravelingTavernTheme { ReviewMemoryContent(uiState = previewState.copy(busy = ReviewBusy.TryingAgain), actions = ReviewMemoryActions()) }
}

@Preview(name = "Discard dialog", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewMemoryDiscardPreview() {
    TravelingTavernTheme { ReviewMemoryContent(uiState = previewState.copy(showDiscard = true), actions = ReviewMemoryActions()) }
}
