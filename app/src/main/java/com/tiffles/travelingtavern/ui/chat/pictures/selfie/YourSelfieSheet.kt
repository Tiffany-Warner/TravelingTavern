package com.tiffles.travelingtavern.ui.chat.pictures.selfie

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieDetails
import com.tiffles.travelingtavern.ui.chat.pictures.components.NoteUnderButton
import com.tiffles.travelingtavern.ui.chat.pictures.components.WideButton
import com.tiffles.travelingtavern.ui.chat.pictures.textRes
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The taps and texts of Your selfie, grouped so previews and tests stay readable. */
data class YourSelfieActions(
    val onOutfit: (String) -> Unit = {},
    val onScene: (String) -> Unit = {},
    val onLooks: (String) -> Unit = {},
    val onPosition: (String) -> Unit = {},
    val onMake: () -> Unit = {}
)

/** The sheet Your selfie, while it is open. */
@Composable
internal fun YourSelfieHost(viewModel: YourSelfieViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val actions = YourSelfieActions(viewModel::setOutfit, viewModel::setScene, viewModel::setLooks, viewModel::setPosition, viewModel::make)
    state?.let { YourSelfieSheet(it, actions, onDismiss = viewModel::close) }
}

/** What a selfie shows, before it is made. Closing it makes no picture. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YourSelfieSheet(state: YourSelfieUiState, actions: YourSelfieActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        YourSelfieContent(state, actions)
    }
}

/** What [YourSelfieSheet] holds. A picture that is no selfie has one field. */
@Composable
fun YourSelfieContent(state: YourSelfieUiState, actions: YourSelfieActions, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (state.isSelfie) R.string.your_selfie_title else R.string.make_picture_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() }
            )
            if (state.isWrittenByAi) {
                QuietLine(stringResource(if (state.isByProfile) R.string.your_selfie_written_profile else R.string.your_selfie_written))
            }
        }
        if (state.isSelfie) SelfieFields(state, actions) else {
            Field(stringResource(R.string.large_picture_shows), state.scene, actions.onScene, PictureWish.MAX_DESCRIPTION, state.isStarting, lines = 3)
        }
        state.problem?.let {
            ErrorLine(stringResource(it.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WideButton(stringResource(R.string.make_picture_make), enabled = state.canMake, onClick = actions.onMake, isWorking = state.isStarting)
            NoteUnderButton(stringResource(R.string.make_picture_cost_service))
        }
    }
}

@Composable
private fun SelfieFields(state: YourSelfieUiState, actions: YourSelfieActions) {
    val name = state.characterName
    Field(
        label = stringResource(R.string.your_selfie_outfit),
        value = state.outfit,
        onChange = actions.onOutfit,
        maxLength = SelfieDetails.MAX_OUTFIT,
        readOnly = state.isStarting,
        hint = stringResource(R.string.your_selfie_outfit_hint, name)
    )
    Field(
        label = stringResource(R.string.your_selfie_scene),
        value = state.scene,
        onChange = actions.onScene,
        maxLength = PictureWish.MAX_DESCRIPTION,
        readOnly = state.isStarting,
        lines = 2,
        hint = stringResource(R.string.your_selfie_scene_hint, name)
    )
    Column {
        FoldedField(stringResource(R.string.your_selfie_looks), state.looks, actions.onLooks, SelfieDetails.MAX_LOOKS, state.isStarting)
        state.position?.let {
            FoldedField(stringResource(R.string.your_selfie_position), it, actions.onPosition, SelfieDetails.MAX_POSITION, state.isStarting)
        }
    }
}

@Composable
private fun QuietLine(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A field with its [label] above it. */
@Composable
private fun Field(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    maxLength: Int,
    readOnly: Boolean,
    lines: Int = 1,
    hint: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // The field says its name itself.
        Text(label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.clearAndSetSemantics {})
        TextBox(label, value, onChange, maxLength, readOnly, lines, hint)
    }
}

@Composable
private fun TextBox(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    maxLength: Int,
    readOnly: Boolean,
    lines: Int,
    hint: String? = null
) = LongTextField(
    value = value,
    onValueChange = onChange,
    label = label,
    showLabel = false,
    minLines = lines,
    placeholder = hint,
    maxLength = maxLength,
    readOnly = readOnly,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
)

/** A field that is rarely changed: a row with the start of its text, which a tap unfolds. */
@Composable
private fun FoldedField(label: String, value: String, onChange: (String) -> Unit, maxLength: Int, readOnly: Boolean) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(if (isOpen) R.string.your_selfie_hide else R.string.your_selfie_show),
                onClick = { isOpen = !isOpen }
            )
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium)
            if (!isOpen) {
                Text(
                    value.trim().ifEmpty { stringResource(R.string.your_selfie_not_filled_in) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Icon(if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null)
    }
    if (isOpen) {
        Column(modifier = Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TextBox(label, value, onChange, maxLength, readOnly, lines = 3)
            QuietLine(stringResource(R.string.your_selfie_only_this))
        }
    }
}

private val previewState = YourSelfieUiState(
    chat = ChatRef("Ivy.png", "Ivy - 1"),
    profileId = "a",
    characterName = "Ivy",
    checkId = "1",
    outfit = "Dark green raincoat with the hood down",
    scene = "On a rainy city street at night by the tram stop, wet curls, smiling a little",
    position = "Head-and-shoulders selfie, cropped at the chest."
)

@Composable
private fun ContentPreview(state: YourSelfieUiState) = TravelingTavernTheme { Surface { YourSelfieContent(state, YourSelfieActions()) } }

@Preview(name = "Your selfie · light", showBackground = true)
@Preview(name = "Your selfie · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun YourSelfiePreview() = ContentPreview(previewState)

@Preview(name = "Your selfie · empty", showBackground = true)
@Composable
private fun YourSelfieEmptyPreview() = ContentPreview(previewState.copy(checkId = null, outfit = "", scene = ""))

@Preview(name = "Another picture", showBackground = true)
@Composable
private fun YourPicturePreview() = ContentPreview(previewState.copy(isSelfie = false, outfit = "", scene = "A red truck outside a house"))
