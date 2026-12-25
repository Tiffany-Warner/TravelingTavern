package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Voice page's taps, grouped so previews and tests stay readable. */
data class VoiceSettingsActions(
    val onBack: () -> Unit = {},
    val onOpenCharacterVoices: () -> Unit = {},
    val onOpenVoiceForEveryone: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice. Full-screen: no bottom bar. */
@Composable
fun VoiceSettingsScreen(
    onBack: () -> Unit,
    onOpenCharacterVoices: () -> Unit,
    onOpenVoiceForEveryone: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: VoiceSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    VoiceSettingsContent(
        uiState = uiState,
        actions = VoiceSettingsActions(
            onBack = onBack,
            onOpenCharacterVoices = onOpenCharacterVoices,
            onOpenVoiceForEveryone = onOpenVoiceForEveryone,
            serverError = VoiceServerErrorActions(viewModel::retry, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

@Composable
fun VoiceSettingsContent(uiState: VoiceSettingsUiState, actions: VoiceSettingsActions, modifier: Modifier = Modifier) {
    VoicePage(title = stringResource(R.string.voice_title), onBack = actions.onBack, modifier = modifier) {
        when (uiState) {
            VoiceSettingsUiState.Loading -> VoiceLoading()
            is VoiceSettingsUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is VoiceSettingsUiState.Content -> CharactersGroup(uiState, actions)
        }
    }
}

/** Voice for everyone shows only once there are voices to pick from. */
@Composable
private fun CharactersGroup(state: VoiceSettingsUiState.Content, actions: VoiceSettingsActions) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
        SettingsGroupHeader(stringResource(R.string.voice_group_characters), first = true)
        ValueRow(
            title = stringResource(R.string.voice_characters_title),
            value = when {
                state.service == VoiceService.None -> stringResource(R.string.voice_characters_not_set_up)
                state.service.isOutsidePhone -> stringResource(R.string.voice_characters_ready, stringResource(state.service.nameRes()))
                else -> stringResource(state.service.nameRes())
            },
            onClick = actions.onOpenCharacterVoices
        )
        if (state.service != VoiceService.None) {
            ValueRow(
                title = stringResource(R.string.voice_everyone_title),
                value = if (state.everyone != null) {
                    stringResource(R.string.voice_everyone_detail, voiceLabel(state.everyone))
                } else {
                    stringResource(R.string.voice_everyone_detail_unknown)
                },
                onClick = actions.onOpenVoiceForEveryone
            )
        }
    }
}

@Preview(name = "Voice · light", showBackground = true)
@Preview(name = "Voice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceSettingsPreview() {
    TravelingTavernTheme {
        VoiceSettingsContent(VoiceSettingsUiState.Content(VoiceService.OpenRouter, everyone = Voice("kore", 1, "", name = "Kore")), VoiceSettingsActions())
    }
}

@Preview(name = "Voice · not set up", showBackground = true)
@Composable
private fun VoiceSettingsNotSetUpPreview() {
    TravelingTavernTheme { VoiceSettingsContent(VoiceSettingsUiState.Content(VoiceService.None), VoiceSettingsActions()) }
}
