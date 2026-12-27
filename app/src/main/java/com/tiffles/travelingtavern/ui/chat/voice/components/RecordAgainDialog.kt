package com.tiffles.travelingtavern.ui.chat.voice.components

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Asks before the voice note, and the reply to it if there is one, are deleted for a new recording. */
@Composable
fun RecordAgainDialog(state: FixVoiceNoteUiState.RecordingAgain, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val replyBy = state.note.replyBy
    ConfirmDeleteDialog(
        title = stringResource(R.string.voice_again_question),
        warning = null,
        message = if (replyBy == null) stringResource(R.string.voice_again_detail) else stringResource(R.string.voice_again_detail_reply, replyBy),
        confirmLabel = stringResource(R.string.voice_again_confirm),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        isWorking = state.isDeleting
    )
}

@Preview(name = "Record again · light", showBackground = true)
@Preview(name = "Record again · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RecordAgainPreview() = TravelingTavernTheme {
    val note = OwnVoiceNote(ChatRef("Theo.png", "Theo - 1"), 3, "", "I made it comb.", isLatest = true, replyBy = "Theo")
    RecordAgainDialog(FixVoiceNoteUiState.RecordingAgain(note), onConfirm = {}, onDismiss = {})
}
