package com.tiffles.travelingtavern.ui.memorybooks.summaries

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.components.KeywordDraft
import com.tiffles.travelingtavern.ui.components.KeywordEvents
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
import com.tiffles.travelingtavern.ui.memorybooks.review.components.ReviewTopBar
import com.tiffles.travelingtavern.ui.memorybooks.review.reviewFailureText
import com.tiffles.travelingtavern.ui.memorybooks.summaries.components.ReviewSummariesButtons
import com.tiffles.travelingtavern.ui.memorybooks.summaries.components.SummaryCardEvents
import com.tiffles.travelingtavern.ui.memorybooks.summaries.components.SummaryReviewCard
import com.tiffles.travelingtavern.ui.memorybooks.summaries.components.SummaryTextEditor
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The callbacks [ReviewSummariesContent] needs. [cardEvents] gives those of the card with that index. */
data class ReviewSummariesActions(
    val onBack: () -> Unit = {},
    val cardEvents: (index: Int) -> SummaryCardEvents = { SummaryCardEvents() },
    val onSave: () -> Unit = {},
    val onTryAgain: () -> Unit = {},
    val onConfirmTryAgain: () -> Unit = {},
    val onConfirmDiscard: () -> Unit = {},
    val onKeepReviewing: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

/**
 * Review summaries: Memory Books' consolidation preview as a phone screen over Chat, one card per
 * summary. [onEnded] leaves it ([ReviewMemoryEnd] says why); [onOpenFullSillyTavern] leaves it for
 * full SillyTavern, where Memory Books' own pop-up still waits.
 */
@Composable
fun ReviewSummariesScreen(
    onEnded: (ReviewMemoryEnd) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: ReviewSummariesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalResources.current
    val currentOnEnded by rememberUpdatedState(onEnded)

    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.ended.collect { currentOnEnded(it) } }
    LaunchedEffect(viewModel) {
        viewModel.actionFailed.collect { reason ->
            snackbar.showSnackbar(resources.getString(reviewFailureText(reason)))
        }
    }

    ReviewSummariesContent(
        uiState = uiState,
        snackbar = snackbar,
        actions = remember(viewModel) {
            ReviewSummariesActions(
                onBack = viewModel::back,
                cardEvents = viewModel::eventsOf,
                onSave = viewModel::save,
                onTryAgain = viewModel::tryAgain,
                onConfirmTryAgain = viewModel::confirmTryAgain,
                onConfirmDiscard = viewModel::discard,
                onKeepReviewing = viewModel::keepReviewing,
                onOpenFullSillyTavern = onOpenFullSillyTavern
            )
        }
    )
}

private fun ReviewSummariesViewModel.eventsOf(index: Int) = SummaryCardEvents(
    onTitleChange = { onTitleChange(index, it) },
    onContentChange = { onContentChange(index, it) },
    onOpenText = { openText(index) },
    onKeepChange = { setKeep(index, it) },
    keywords = KeywordEvents(
        onType = { line, pasted -> typeKeywords(index, line, pasted) },
        onCommit = { commitKeywordLine(index) },
        onRemove = { removeKeyword(index, it) },
        onEdit = { editKeyword(index, it) }
    )
)

@Composable
fun ReviewSummariesContent(
    uiState: ReviewSummariesUiState,
    actions: ReviewSummariesActions,
    modifier: Modifier = Modifier,
    snackbar: SnackbarHostState = remember { SnackbarHostState() }
) {
    val reviewing = uiState as? ReviewSummariesUiState.Reviewing
    val open = reviewing?.cards?.indexOfFirst { it.index == reviewing.editing } ?: -1
    // Kept here, so closing a summary's text returns to where the cards were.
    val scroll = rememberScrollState()
    if (reviewing != null && open >= 0) {
        val card = reviewing.cards[open]
        SummaryTextEditor(
            heading = summaryHeading(reviewing, open),
            text = card.content,
            onTextChange = actions.cardEvents(card.index).onContentChange,
            onBack = actions.onBack,
            modifier = modifier
        )
    } else {
        SummaryCards(reviewing, actions, scroll, snackbar, modifier)
    }
    if (reviewing?.showDiscard == true) DiscardDialog(reviewing, actions)
    if (reviewing?.showTryAgain == true) TryAgainDialog(reviewing, actions)
}

@Composable
private fun SummaryCards(
    state: ReviewSummariesUiState.Reviewing?,
    actions: ReviewSummariesActions,
    scroll: ScrollState,
    snackbar: SnackbarHostState,
    modifier: Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            ReviewTopBar(
                heading = stringResource(R.string.summary_review_title),
                detail = state?.saved?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_review_saved, it, it) },
                onBack = actions.onBack,
                onOpenFullSillyTavern = actions.onOpenFullSillyTavern
            )
        },
        bottomBar = {
            if (state != null) {
                ReviewSummariesButtons(state = state, onDiscard = actions.onBack, onTryAgain = actions.onTryAgain, onSave = actions.onSave)
            }
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { innerPadding ->
        if (state != null) CardList(state, actions, Modifier.padding(innerPadding).fillMaxSize().verticalScroll(scroll).padding(16.dp))
    }
}

@Composable
private fun CardList(state: ReviewSummariesUiState.Reviewing, actions: ReviewSummariesActions, modifier: Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!state.choices) {
            Text(
                text = stringResource(R.string.summary_review_unclear, state.kind.manySourcesNoun()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        state.cards.forEachIndexed { position, card ->
            key(state.previewId, card.index) {
                SummaryReviewCard(
                    heading = summaryHeading(state, position),
                    kind = state.kind,
                    card = card,
                    choices = state.choices,
                    enabled = !state.busy,
                    events = actions.cardEvents(card.index)
                )
            }
        }
    }
}

/** "Arc 1 of 2": the summary's place in this round, not the number it gets when saved; just "Arc" for a single one. */
@Composable
private fun summaryHeading(state: ReviewSummariesUiState.Reviewing, position: Int): String =
    if (state.cards.size == 1) state.tier else stringResource(R.string.summary_review_heading, state.tier, position + 1, state.cards.size)

@Composable
private fun DiscardDialog(state: ReviewSummariesUiState.Reviewing, actions: ReviewSummariesActions) {
    ConfirmDialog(
        title = pluralStringResource(R.plurals.summary_review_discard_title, state.cards.size),
        message = pluralStringResource(R.plurals.summary_review_discard_message, state.cards.size, state.kind.manySourcesNoun()),
        note = state.saved.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.summary_review_discard_saved, it, it) },
        confirmLabel = stringResource(R.string.memory_review_discard),
        onConfirm = actions.onConfirmDiscard,
        onDismiss = actions.onKeepReviewing
    )
}

@Composable
private fun TryAgainDialog(state: ReviewSummariesUiState.Reviewing, actions: ReviewSummariesActions) {
    ConfirmDialog(
        title = stringResource(R.string.summary_review_try_again_title),
        message = pluralStringResource(R.plurals.summary_review_try_again_message, state.cards.size),
        confirmLabel = stringResource(R.string.summary_review_try_again),
        onConfirm = actions.onConfirmTryAgain,
        onDismiss = actions.onKeepReviewing
    )
}

private val previewState = ReviewSummariesUiState.Reviewing(
    previewId = 1,
    tier = "Arc",
    kind = SummaryKind.Arc,
    choices = true,
    saved = 0,
    leftOver = 0,
    cards = listOf(
        SummaryDraft(
            index = 0,
            title = "The lighthouse and the wreckers",
            content = "Mara found the keeper waiting with the lamp unlit, and learned that someone on shore was luring ships onto the rocks.",
            keywords = KeywordDraft(keywords = listOf("lighthouse", "wreckers")),
            keep = true,
            sources = listOf("[001] - The keeper's warning", "[002] - A ship with no crew")
        ),
        SummaryDraft(
            index = 1,
            title = "A debt in the harbour town",
            content = "Old Tomas asked for his money back, and Mara sold her compass to pay him.",
            keywords = KeywordDraft(),
            keep = false,
            sources = listOf("[003] - Old Tomas")
        )
    )
)

@Preview(name = "Summaries · light", showBackground = true, widthDp = 390, heightDp = 1200)
@Preview(name = "Summaries · dark", showBackground = true, widthDp = 390, heightDp = 1200, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ReviewSummariesPreview() {
    TravelingTavernTheme { ReviewSummariesContent(uiState = previewState, actions = ReviewSummariesActions()) }
}

@Preview(name = "Whole round only", showBackground = true, widthDp = 390, heightDp = 1200)
@Composable
private fun ReviewSummariesUnclearPreview() {
    TravelingTavernTheme {
        ReviewSummariesContent(
            uiState = previewState.copy(choices = false, cards = previewState.cards.map { it.copy(keep = true) }),
            actions = ReviewSummariesActions()
        )
    }
}

@Preview(name = "Later round, discard dialog", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewSummariesDiscardPreview() {
    TravelingTavernTheme {
        ReviewSummariesContent(
            uiState = previewState.copy(saved = 2, cards = previewState.cards.take(1), showDiscard = true),
            actions = ReviewSummariesActions()
        )
    }
}

@Preview(name = "Try again with edits, dialog", showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun ReviewSummariesTryAgainPreview() {
    TravelingTavernTheme {
        ReviewSummariesContent(uiState = previewState.copy(showTryAgain = true), actions = ReviewSummariesActions())
    }
}
