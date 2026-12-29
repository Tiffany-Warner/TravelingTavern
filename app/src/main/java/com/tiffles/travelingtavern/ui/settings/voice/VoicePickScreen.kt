package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.settings.voice.components.NoPhoneVoices
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePickList
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePickProblemLine
import com.tiffles.travelingtavern.ui.settings.voice.components.AnswerSwitch
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesFromLine
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesNeedKey
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesNotLoaded
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesNotSetUp
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The voice list's taps, grouped so previews and tests stay readable. */
data class VoicePickActions(
    val onBack: () -> Unit = {},
    val onPick: (voiceId: String?) -> Unit = {},
    val onToggleSample: (voiceId: String?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onOpenCharacterVoices: () -> Unit = {},
    val onAnswers: (Boolean) -> Unit = {}
)

/**
 * The default voice, from Settings → Voice, or one character's voice, from Edit character. Closes once saved. While Character voices
 * is None, it has the way to set them up.
 */
@Composable
fun VoicePickScreen(onBack: () -> Unit, onOpenCharacterVoices: () -> Unit, viewModel: VoicePickViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(viewModel) { viewModel.saved.collect { currentOnBack() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.loadVoices() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopSample() }
    VoicePickContent(
        uiState = uiState,
        actions = VoicePickActions(
            onBack = onBack,
            onPick = viewModel::pick,
            onToggleSample = viewModel::toggleSample,
            onSave = viewModel::save,
            onRetry = viewModel::loadVoices,
            onOpenCharacterVoices = {
                viewModel.pause()
                onOpenCharacterVoices()
            },
            onAnswers = viewModel::setAnswers
        )
    )
}

@Composable
fun VoicePickContent(uiState: VoicePickUiState, actions: VoicePickActions, modifier: Modifier = Modifier) {
    val title = when (val name = uiState.characterName) {
        null -> stringResource(R.string.voice_default_title)
        // Not known yet.
        "" -> stringResource(R.string.voice_title)
        else -> stringResource(R.string.voice_pick_title, name)
    }
    val hasVoices = uiState.service != VoiceService.None
    VoicePage(
        title = title,
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (hasVoices && uiState.list is VoiceList.Loaded) SaveBar(uiState, actions.onSave) }
    ) {
        val list = uiState.list
        when {
            !hasVoices -> VoicesNotSetUp(actions.onOpenCharacterVoices)
            list is VoiceList.Loaded -> VoicePickList(list, uiState, actions, Modifier.fillMaxSize())
            else -> Column {
                AnswerSwitch(uiState, actions.onAnswers)
                VoicesFromLine(uiState.service, actions.onOpenCharacterVoices)
                Box(Modifier.fillMaxSize()) {
                    when {
                        list == VoiceList.Loading -> VoiceLoading()
                        list == VoiceList.None -> NoPhoneVoices()
                        list == VoiceList.NoKey && uiState.service != null -> VoicesNeedKey(uiState.service, actions.onOpenCharacterVoices)
                        else -> VoicesNotLoaded(actions.onRetry)
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveBar(state: VoicePickUiState, onSave: () -> Unit) = FormBottomBar {
    state.problem?.let { VoicePickProblemLine(it) }
    Button(onClick = onSave, enabled = !state.isSaving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.voice_save))
    }
}

@Preview(name = "Voices · light", showBackground = true)
@Preview(name = "Voices · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoicePickPreview() {
    val voices = listOf("English (US)", "English (US)", "English (UK)").mapIndexed { index, language -> Voice("$index", index + 1, language) }
    TravelingTavernTheme {
        VoicePickContent(
            VoicePickUiState(
                characterName = "Theo",
                service = VoiceService.ThisPhone,
                list = VoiceList.Loaded(voices, selected = "1", everyone = voices.first()),
                sample = VoiceSample("2", isPlaying = true),
                answers = AnswerSwitchState()
            ),
            VoicePickActions()
        )
    }
}
