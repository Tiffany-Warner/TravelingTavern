package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.settings.voice.components.NoPhoneVoices
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesNotLoaded
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceRow
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The voice list's taps, grouped so previews and tests stay readable. */
data class VoicePickActions(
    val onBack: () -> Unit = {},
    val onPick: (voiceId: String?) -> Unit = {},
    val onToggleSample: (voiceId: String) -> Unit = {},
    val onSave: () -> Unit = {},
    val onRetry: () -> Unit = {}
)

/** Voice for everyone, from Settings → Voice, or one character's voice, from Edit character. Closes once saved. */
@Composable
fun VoicePickScreen(onBack: () -> Unit, viewModel: VoicePickViewModel = hiltViewModel()) {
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
            onRetry = viewModel::loadVoices
        )
    )
}

@Composable
fun VoicePickContent(uiState: VoicePickUiState, actions: VoicePickActions, modifier: Modifier = Modifier) {
    val title = when (val name = uiState.characterName) {
        null -> stringResource(R.string.voice_everyone_title)
        // Not known yet.
        "" -> stringResource(R.string.voice_title)
        else -> stringResource(R.string.voice_pick_title, name)
    }
    VoicePage(
        title = title,
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState.list is VoiceList.Loaded) SaveBar(uiState, actions.onSave) }
    ) {
        when (val list = uiState.list) {
            VoiceList.Loading -> VoiceLoading()
            VoiceList.Failed -> VoicesNotLoaded(actions.onRetry)
            VoiceList.None -> NoPhoneVoices()
            is VoiceList.Loaded -> Voices(list, uiState, actions)
        }
    }
}

@Composable
private fun SaveBar(state: VoicePickUiState, onSave: () -> Unit) = FormBottomBar {
    state.problem?.let {
        val text = when (it) {
            VoicePickProblem.NotSaved -> R.string.voice_save_failed
            VoicePickProblem.Newer -> R.string.app_prompt_newer
            VoicePickProblem.SampleFailed -> R.string.voice_sample_failed
        }
        ErrorLine(stringResource(text), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Button(onClick = onSave, enabled = !state.isSaving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
        Text(stringResource(R.string.voice_save))
    }
}

@Composable
private fun Voices(list: VoiceList.Loaded, state: VoicePickUiState, actions: VoicePickActions) {
    LazyColumn(modifier = Modifier.fillMaxSize().selectableGroup(), contentPadding = PaddingValues(bottom = 8.dp)) {
        item(contentType = "intro") {
            Text(
                text = stringResource(if (state.hasPaidSamples) R.string.voice_pick_intro_paid else R.string.voice_pick_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (state.characterName != null) {
            item(contentType = "same") {
                VoiceRow(
                    name = stringResource(R.string.voice_same_as_everyone),
                    detail = voiceLabel(list.everyone),
                    selected = list.selected == null,
                    onPick = { actions.onPick(null) }
                )
            }
        }
        items(list.voices, contentType = { "voice" }) { voice ->
            VoiceRow(
                name = voiceLabel(voice),
                detail = voice.detail,
                selected = list.selected == voice.id,
                onPick = { actions.onPick(voice.id) },
                sample = state.sample?.takeIf { it.voiceId == voice.id },
                onToggleSample = if (voice.sample == VoiceSampleFrom.Missing) null else { { actions.onToggleSample(voice.id) } }
            )
        }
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
                list = VoiceList.Loaded(voices, selected = "1", everyone = voices.first()),
                sample = VoiceSample("2", isPlaying = true)
            ),
            VoicePickActions()
        )
    }
}
