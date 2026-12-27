package com.tiffles.travelingtavern.ui.characters.settings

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
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Edit character → the character's settings. */
@Composable
fun CharacterSettingsScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: CharacterSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    CharacterSettingsContent(
        uiState = uiState,
        onBack = onBack,
        onSendsWhenAsked = viewModel::setSendsWhenAsked,
        serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
    )
}

@Composable
fun CharacterSettingsContent(
    uiState: CharacterSettingsUiState,
    onBack: () -> Unit,
    onSendsWhenAsked: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    serverError: VoiceServerErrorActions = VoiceServerErrorActions()
) {
    VoicePage(title = stringResource(R.string.character_settings_title, uiState.name), onBack = onBack, modifier = modifier) {
        when {
            uiState.error != null -> VoiceServerError(uiState.error, serverError)
            uiState.isLoading -> VoiceLoading()
            else -> Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                uiState.sendsWhenAsked?.let { Pictures(uiState, it, onSendsWhenAsked) }
            }
        }
    }
}

@Composable
private fun Pictures(uiState: CharacterSettingsUiState, isOn: Boolean, onChange: (Boolean) -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.character_settings_pictures), first = true)
    uiState.problem?.let {
        ErrorLine(
            stringResource(if (it == PictureChange.Newer) R.string.app_prompt_newer else R.string.voice_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    SwitchRow(
        label = stringResource(R.string.character_settings_send),
        supporting = stringResource(R.string.character_settings_send_detail),
        checked = isOn,
        onCheckedChange = onChange,
        enabled = !uiState.isSaving,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterSettingsPreview() = TravelingTavernTheme {
    CharacterSettingsContent(CharacterSettingsUiState("Ivy", isLoading = false, sendsWhenAsked = true), onBack = {}, onSendsWhenAsked = {})
}
