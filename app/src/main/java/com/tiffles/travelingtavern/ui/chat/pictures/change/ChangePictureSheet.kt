package com.tiffles.travelingtavern.ui.chat.pictures.change

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.ui.chat.pictures.components.NoteUnderButton
import com.tiffles.travelingtavern.ui.chat.pictures.components.WideButton
import com.tiffles.travelingtavern.ui.chat.pictures.textRes
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The sheet Change it, while it is open: over the large view or the chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChangePictureHost(viewModel: ChangePictureViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val shown = state ?: return
    ModalBottomSheet(onDismissRequest = viewModel::close, sheetState = rememberExpandedSheetState()) {
        ChangePictureContent(shown, onTextChange = viewModel::setText, onMake = viewModel::make)
    }
}

/** What the sheet holds: what the picture shows, to edit, and the button. */
@Composable
fun ChangePictureContent(state: ChangePictureUiState, onTextChange: (String) -> Unit, onMake: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.large_picture_change),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(R.string.change_picture_detail, state.picture.name),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LongTextField(
            value = state.text,
            onValueChange = onTextChange,
            label = stringResource(R.string.large_picture_shows),
            showLabel = false,
            minLines = TEXT_LINES,
            maxLength = PictureWish.MAX_SHOWN,
            readOnly = state.isStarting,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
        state.problem?.let {
            ErrorLine(stringResource(it.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton(
                text = stringResource(if (state.isAnother) R.string.change_picture_make_another else R.string.make_picture_make),
                enabled = state.canMake,
                onClick = onMake,
                isWorking = state.isStarting
            )
            NoteUnderButton(stringResource(if (state.isAnother) R.string.change_picture_cost_another else R.string.make_picture_cost_service))
        }
    }
}

private const val TEXT_LINES = 4

@Preview(name = "Change it · light", showBackground = true)
@Preview(name = "Change it · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChangePicturePreview() = TravelingTavernTheme {
    val picture = PictureToChange.InMessage(ChatRef("Ivy.png", "Ivy - 1"), "", "Ivy", "Yellow raincoat with the hood up, on a rainy city street at night.")
    Surface { ChangePictureContent(ChangePictureUiState(picture), onTextChange = {}, onMake = {}) }
}
