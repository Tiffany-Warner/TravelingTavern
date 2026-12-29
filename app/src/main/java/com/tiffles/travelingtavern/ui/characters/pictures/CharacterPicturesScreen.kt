package com.tiffles.travelingtavern.ui.characters.pictures

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Edit character → ⋮ → Picture settings: what the app does about pictures of this one character. */
@Composable
fun CharacterPicturesScreen(
    onBack: () -> Unit,
    onOpenLooks: (characterId: String) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: CharacterPicturesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    CharacterPicturesContent(
        uiState = uiState,
        actions = CharacterPicturesActions(
            onBack = onBack,
            onSendsWhenAsked = viewModel::setSendsWhenAsked,
            onOpenLooks = { onOpenLooks(viewModel.characterId) },
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

/** The page's taps, grouped so previews and tests stay readable. */
data class CharacterPicturesActions(
    val onBack: () -> Unit = {},
    val onSendsWhenAsked: (Boolean) -> Unit = {},
    val onOpenLooks: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

@Composable
fun CharacterPicturesContent(uiState: CharacterPicturesUiState, actions: CharacterPicturesActions, modifier: Modifier = Modifier) {
    VoicePage(title = stringResource(R.string.character_picture_settings), onBack = actions.onBack, modifier = modifier) {
        when {
            uiState.error != null -> VoiceServerError(uiState.error, actions.serverError)
            uiState.isLoading -> VoiceLoading()
            else -> Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                Choices(uiState, actions)
            }
        }
    }
}

@Composable
private fun Choices(uiState: CharacterPicturesUiState, actions: CharacterPicturesActions) {
    OfferSwitch(uiState, actions.onSendsWhenAsked)
    ValueRow(
        title = stringResource(R.string.looks_title),
        value = uiState.looks.ifBlank { stringResource(R.string.looks_optional) },
        onClick = actions.onOpenLooks,
        valueMaxLines = LOOKS_LINES
    )
}

/** Whether the character offers pictures the user asks for, on the page and in Chat's sheet. */
@Composable
fun OfferSwitch(uiState: CharacterPicturesUiState, onChange: (Boolean) -> Unit) {
    uiState.problem?.let {
        ErrorLine(
            stringResource(if (it == PictureChange.Newer) R.string.app_prompt_newer else R.string.voice_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    SwitchRow(
        label = stringResource(R.string.character_pictures_send),
        supporting = stringResource(R.string.character_pictures_send_detail, uiState.name),
        checked = uiState.sendsWhenAsked,
        onCheckedChange = onChange,
        enabled = !uiState.isSaving,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

private const val LOOKS_LINES = 2

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterPicturesPreview() = TravelingTavernTheme {
    CharacterPicturesContent(
        uiState = CharacterPicturesUiState(name = "Ivy", isLoading = false, sendsWhenAsked = true, looks = "Curly dark red hair in a messy bun, freckles."),
        actions = CharacterPicturesActions()
    )
}
