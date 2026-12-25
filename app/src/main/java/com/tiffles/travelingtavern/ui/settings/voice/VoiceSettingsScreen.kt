package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.settings.voice.components.RadioRow
import com.tiffles.travelingtavern.ui.settings.voice.components.WhoHearsYouSheet
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.InfoIcon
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
    val onUseThisPhone: () -> Unit = {},
    val onOpenTextService: () -> Unit = {},
    val onOpenPrompt: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice. Full-screen: no bottom bar. */
@Composable
fun VoiceSettingsScreen(
    onBack: () -> Unit,
    onOpenCharacterVoices: () -> Unit,
    onOpenVoiceForEveryone: () -> Unit,
    onOpenTextService: () -> Unit,
    onOpenPrompt: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: VoiceSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.loadPrompt() }
    VoiceSettingsContent(
        uiState = uiState,
        actions = VoiceSettingsActions(
            onBack = onBack,
            onOpenCharacterVoices = onOpenCharacterVoices,
            onOpenVoiceForEveryone = onOpenVoiceForEveryone,
            onUseThisPhone = viewModel::useThisPhone,
            onOpenTextService = {
                viewModel.forgetProblem()
                onOpenTextService()
            },
            onOpenPrompt = onOpenPrompt,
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
                CharactersGroup(uiState, actions)
                YourVoiceNotesGroup(uiState.yours, actions)
                PromptGroup(uiState.isPromptEdited, actions.onOpenPrompt)
            }
        }
    }
}

/** Voice for everyone shows only once there are voices to pick from. */
@Composable
private fun CharactersGroup(state: VoiceSettingsUiState.Content, actions: VoiceSettingsActions) {
    Column {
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

/** This phone is saved at once; A voice service always opens its page, where it is chosen. */
@Composable
private fun YourVoiceNotesGroup(state: YourVoiceNotesState, actions: VoiceSettingsActions) {
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    val isPhone = state.service == TextService.ThisPhone
    val rowPadding = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
    Column {
        SettingsGroupHeader(stringResource(R.string.voice_group_yours)) {
            InfoIcon(label = stringResource(R.string.voice_info_yours), onClick = { showsInfo = true })
        }
        Text(
            stringResource(R.string.voice_yours_who),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Column(modifier = Modifier.selectableGroup()) {
            RadioRow(
                name = stringResource(R.string.voice_this_phone),
                detail = stringResource(R.string.voice_yours_phone_detail),
                selected = isPhone,
                enabled = !state.isSaving,
                onPick = actions.onUseThisPhone,
                modifier = rowPadding
            )
            RadioRow(
                name = stringResource(R.string.voice_service),
                detail = stringResource(if (isPhone) R.string.voice_yours_service_detail else state.service.nameRes()),
                selected = !isPhone,
                enabled = !state.isSaving,
                onPick = actions.onOpenTextService,
                modifier = rowPadding
            )
        }
        state.problem?.let {
            ErrorLine(stringResource(it.textRes()), modifier = rowPadding.semantics { liveRegion = LiveRegionMode.Polite })
        }
    }
    if (showsInfo) WhoHearsYouSheet(onDismiss = { showsInfo = false })
}

@Composable
private fun PromptGroup(isEdited: Boolean?, onOpen: () -> Unit) {
    Column {
        SettingsGroupHeader(stringResource(R.string.voice_group_prompt))
        ValueRow(
            title = stringResource(R.string.voice_note_prompt),
            value = when (isEdited) {
                true -> stringResource(R.string.app_prompts_edited)
                false -> stringResource(R.string.app_prompts_original)
                null -> ""
            },
            onClick = onOpen
        )
    }
}

@Preview(name = "Voice · light", showBackground = true)
@Preview(name = "Voice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceSettingsPreview() {
    TravelingTavernTheme {
        VoiceSettingsContent(
            VoiceSettingsUiState.Content(
                VoiceService.OpenRouter,
                everyone = Voice("kore", 1, "", name = "Kore"),
                yours = YourVoiceNotesState(TextService.Groq, problem = VoiceSaveProblem.Failed),
                isPromptEdited = true
            ),
            VoiceSettingsActions()
        )
    }
}

@Preview(name = "Voice · not set up", showBackground = true)
@Composable
private fun VoiceSettingsNotSetUpPreview() {
    TravelingTavernTheme { VoiceSettingsContent(VoiceSettingsUiState.Content(VoiceService.None, isPromptEdited = false), VoiceSettingsActions()) }
}
