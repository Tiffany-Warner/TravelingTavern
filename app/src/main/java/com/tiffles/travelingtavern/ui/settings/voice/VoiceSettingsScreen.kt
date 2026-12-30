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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.chat.prompts.nameRes
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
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
    val onOpenDefaultVoice: () -> Unit = {},
    val onOpenYourVoice: () -> Unit = {},
    val onOpenPrompt: (AppPromptKind) -> Unit = {},
    val onShowEmotions: (Boolean) -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice. Full-screen: no bottom bar. */
@Composable
fun VoiceSettingsScreen(
    onBack: () -> Unit,
    onOpenCharacterVoices: () -> Unit,
    onOpenDefaultVoice: () -> Unit,
    onOpenYourVoice: () -> Unit,
    onOpenPrompt: (AppPromptKind) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: VoiceSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.loadPrompts() }
    VoiceSettingsContent(
        uiState = uiState,
        actions = VoiceSettingsActions(
            onBack = onBack,
            onOpenCharacterVoices = onOpenCharacterVoices,
            onOpenDefaultVoice = onOpenDefaultVoice,
            onOpenYourVoice = onOpenYourVoice,
            onOpenPrompt = onOpenPrompt,
            onShowEmotions = viewModel::setShowsEmotions,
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
            is VoiceSettingsUiState.Content -> Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
                Rows(uiState, actions)
            }
        }
    }
}

/** Default voice shows only once there are voices to pick from, the Tone prompt only for a voice that follows it, the switch for emotions for one that can act. */
@Composable
private fun Rows(state: VoiceSettingsUiState.Content, actions: VoiceSettingsActions) {
    val isSetUp = state.service != VoiceService.None
    ValueRow(
        title = stringResource(R.string.voice_characters_title),
        value = stringResource(if (isSetUp) state.service.nameRes() else R.string.voice_characters_not_set_up),
        onClick = actions.onOpenCharacterVoices,
        action = if (isSetUp) null else stringResource(R.string.voice_set_up)
    )
    if (isSetUp) {
        ValueRow(
            title = stringResource(R.string.voice_default_title),
            value = state.default?.let { stringResource(R.string.voice_default_detail, voiceLabel(it)) }
                ?: stringResource(R.string.voice_default_detail_unknown),
            onClick = actions.onOpenDefaultVoice
        )
    }
    ValueRow(
        title = stringResource(R.string.voice_yours_title),
        value = when (state.toText) {
            TextService.ThisPhone -> stringResource(R.string.voice_yours_by_phone)
            else -> stringResource(R.string.voice_yours_by_service, stringResource(state.toText.nameRes()))
        },
        onClick = actions.onOpenYourVoice
    )
    PromptRow(AppPromptKind.VoiceNote, state.editedPrompts, actions.onOpenPrompt)
    if (state.hasTonePrompt) PromptRow(AppPromptKind.Tone, state.editedPrompts, actions.onOpenPrompt)
    if (state.showsEmotions != null) {
        SwitchRow(
            label = stringResource(R.string.voice_show_emotions),
            checked = state.showsEmotions,
            onCheckedChange = actions.onShowEmotions,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            supporting = stringResource(R.string.voice_show_emotions_line)
        )
    }
}

@Composable
private fun PromptRow(kind: AppPromptKind, edited: Set<AppPromptKind>?, onOpen: (AppPromptKind) -> Unit) {
    ValueRow(
        title = stringResource(kind.nameRes()),
        value = when {
            edited == null -> ""
            kind in edited -> stringResource(R.string.app_prompts_edited)
            else -> stringResource(R.string.app_prompts_original)
        },
        onClick = { onOpen(kind) }
    )
}

@Preview(name = "Voice · light", showBackground = true)
@Preview(name = "Voice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceSettingsPreview() {
    TravelingTavernTheme {
        VoiceSettingsContent(
            VoiceSettingsUiState.Content(
                VoiceService.OpenRouter,
                default = Voice("kore", 1, "", name = "Kore"),
                toText = TextService.Groq,
                hasTonePrompt = true,
                showsEmotions = true,
                editedPrompts = setOf(AppPromptKind.VoiceNote)
            ),
            VoiceSettingsActions()
        )
    }
}

@Preview(name = "Voice · not set up", showBackground = true)
@Composable
private fun VoiceSettingsNotSetUpPreview() {
    TravelingTavernTheme { VoiceSettingsContent(VoiceSettingsUiState.Content(VoiceService.None, editedPrompts = emptySet()), VoiceSettingsActions()) }
}
