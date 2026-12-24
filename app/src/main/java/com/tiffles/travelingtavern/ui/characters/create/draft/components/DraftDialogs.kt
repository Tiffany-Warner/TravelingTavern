package com.tiffles.travelingtavern.ui.characters.create.draft.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftEvents
import com.tiffles.travelingtavern.ui.characters.create.draft.DraftQuestion
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The [question] over the results: they were paid for, and nothing else holds them. */
@Composable
fun DraftQuestionDialog(question: DraftQuestion, events: DraftEvents) = when (question) {
    DraftQuestion.Discard -> ConfirmDialog(
        title = stringResource(R.string.draft_discard_title),
        message = stringResource(R.string.draft_discard_message),
        confirmLabel = stringResource(R.string.draft_discard),
        onConfirm = events.onDiscard,
        onDismiss = { events.onAsk(null) },
        destructive = true,
        dismissLabel = stringResource(R.string.draft_keep)
    )
    DraftQuestion.WriteAgain -> ConfirmDialog(
        title = stringResource(R.string.draft_again_title),
        message = stringResource(R.string.draft_again_message),
        confirmLabel = stringResource(R.string.draft_again),
        onConfirm = events.onWriteAgain,
        onDismiss = { events.onAsk(null) }
    )
}

@Preview(name = "Discard · light")
@Preview(name = "Discard · dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DiscardPreview() {
    TravelingTavernTheme { DraftQuestionDialog(DraftQuestion.Discard, DraftEvents()) }
}

@Preview(name = "Write again")
@Composable
private fun WriteAgainPreview() {
    TravelingTavernTheme { DraftQuestionDialog(DraftQuestion.WriteAgain, DraftEvents()) }
}
