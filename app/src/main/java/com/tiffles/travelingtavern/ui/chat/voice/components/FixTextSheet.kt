package com.tiffles.travelingtavern.ui.chat.voice.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNoteChange
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteUiState
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The text of one of the user's voice notes, to correct what was misheard. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixTextSheet(
    state: FixVoiceNoteUiState.FixingText,
    onTextChange: (String) -> Unit,
    onSave: (wantsReply: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        FixTextContent(state, onTextChange, onSave)
    }
}

/** What [FixTextSheet] holds. Get a new reply is only there for the latest voice note. */
@Composable
fun FixTextContent(
    state: FixVoiceNoteUiState.FixingText,
    onTextChange: (String) -> Unit,
    onSave: (wantsReply: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    FixTextFields(
        text = state.text,
        detail = stringResource(R.string.voice_fix_detail),
        onTextChange = onTextChange,
        modifier = modifier.then(if (state.isSaving) Modifier.keepScreenOn() else Modifier),
        readOnly = state.isSaving,
        problem = state.problem?.let { stringResource(it.textRes()) }
    ) {
        SaveButtons(state, onSave)
    }
}

/** The text of a recording that isn't sent yet, for [characterName]: Save only keeps it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixRecordedTextSheet(
    text: String,
    canSave: Boolean,
    characterName: String,
    onTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        FixRecordedTextContent(text, canSave, characterName, onTextChange, onSave)
    }
}

/** What [FixRecordedTextSheet] holds. */
@Composable
fun FixRecordedTextContent(text: String, canSave: Boolean, characterName: String, onTextChange: (String) -> Unit, onSave: () -> Unit) {
    FixTextFields(text, detail = stringResource(R.string.own_voice_fix_detail, characterName), onTextChange = onTextChange) {
        MainButton(stringResource(R.string.own_voice_fix_save), enabled = canSave, onClick = onSave)
    }
}

/** Fix the text: what it is, [detail], the field with [text], why it wasn't saved, and [buttons]. */
@Composable
private fun FixTextFields(
    text: String,
    detail: String,
    onTextChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    problem: String? = null,
    buttons: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.voice_fix_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LongTextField(
            value = text,
            onValueChange = onTextChange,
            label = stringResource(R.string.voice_fix_title),
            showLabel = false,
            minLines = TEXT_LINES,
            readOnly = readOnly,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
        problem?.let { ErrorLine(it, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        buttons()
    }
}

@Composable
private fun SaveButtons(state: FixVoiceNoteUiState.FixingText, onSave: (wantsReply: Boolean) -> Unit) {
    val isLatest = state.note.isLatest
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        MainButton(
            stringResource(if (isLatest) R.string.voice_fix_new_reply else R.string.voice_fix_only_save),
            enabled = state.canSave,
            isBusy = state.isSaving,
            onClick = { onSave(isLatest) }
        )
        if (isLatest) {
            TextButton(onClick = { onSave(false) }, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.voice_fix_only_save))
            }
        }
    }
}

@Composable
private fun MainButton(label: String, enabled: Boolean, onClick: () -> Unit, isBusy: Boolean = false) {
    Button(onClick = onClick, enabled = enabled, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        if (isBusy) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(label)
    }
}

@StringRes
private fun OwnVoiceNoteChange.textRes(): Int = when (this) {
    OwnVoiceNoteChange.NotConnected -> R.string.chat_not_connected
    OwnVoiceNoteChange.Busy -> R.string.chat_reply_busy
    OwnVoiceNoteChange.Loading -> R.string.chat_loading
    OwnVoiceNoteChange.Stale -> R.string.chat_message_changed
    OwnVoiceNoteChange.NoReply -> R.string.voice_fix_no_reply
    OwnVoiceNoteChange.Done, OwnVoiceNoteChange.Failed -> R.string.app_prompt_save_failed
}

private const val TEXT_LINES = 3

@Preview(name = "Fix the text · light", showBackground = true)
@Preview(name = "Fix the text · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FixTextPreview() = TravelingTavernTheme {
    val note = OwnVoiceNote(ChatRef("Theo.png", "Theo - 1"), 3, "", "I made it comb. The bus was late.", isLatest = true, replyBy = "Theo")
    Surface {
        Column {
            FixTextContent(FixVoiceNoteUiState.FixingText(note, "I made it home. The bus was late."), onTextChange = {}, onSave = {})
            FixTextContent(
                FixVoiceNoteUiState.FixingText(note.copy(isLatest = false), problem = OwnVoiceNoteChange.Failed), onTextChange = {}, onSave = {}
            )
            FixRecordedTextContent("I made it comb.", canSave = false, characterName = "Theo", onTextChange = {}, onSave = {})
        }
    }
}
