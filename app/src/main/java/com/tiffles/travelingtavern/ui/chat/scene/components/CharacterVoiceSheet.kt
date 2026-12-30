package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.voice.VoiceList
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickActions
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickUiState
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickViewModel
import com.tiffles.travelingtavern.ui.settings.voice.components.AnswerSwitch
import com.tiffles.travelingtavern.ui.settings.voice.components.DefaultVoiceRow
import com.tiffles.travelingtavern.ui.settings.voice.components.NoPhoneVoices
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePickList
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePickProblemLine
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesFromLine
import com.tiffles.travelingtavern.ui.settings.voice.components.needsKeyText
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The character's voice sheet over Chat, open while [use] isn't null. [onSaved]: the choice is saved. */
@Composable
fun CharacterVoiceSheetHost(
    use: VoiceSheetUse?,
    viewModel: VoicePickViewModel,
    onSaved: () -> Unit,
    onOpenCharacterVoices: () -> Unit,
    onDismiss: () -> Unit
) {
    val currentOnSaved by rememberUpdatedState(onSaved)
    LaunchedEffect(viewModel) { viewModel.saved.collect { currentOnSaved() } }
    if (use == null) return
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.loadVoices() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.stopSample() }
    CharacterVoiceSheet(
        use = use,
        state = uiState,
        actions = VoicePickActions(
            onBack = onDismiss,
            onPick = viewModel::pick,
            onToggleSample = viewModel::toggleSample,
            onSave = viewModel::save,
            onRetry = viewModel::loadVoices,
            onOpenCharacterVoices = onOpenCharacterVoices,
            onAnswers = viewModel::setAnswers
        )
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CharacterVoiceSheet(use: VoiceSheetUse, state: VoicePickUiState, actions: VoicePickActions) {
    ModalBottomSheet(onDismissRequest = actions.onBack, sheetState = rememberExpandedSheetState()) {
        CharacterVoiceSheetContent(use, state, actions)
    }
}

/** The voices scroll; the button stays in view. While they couldn't be loaded, Default voice can still be used. */
@Composable
fun CharacterVoiceSheetContent(use: VoiceSheetUse, state: VoicePickUiState, actions: VoicePickActions) {
    Column {
        Text(
            text = stringResource(R.string.voice_pick_title, state.characterName.orEmpty()),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() }
        )
        // The list scrolls it along.
        if (state.list !is VoiceList.Loaded) {
            AnswerSwitch(state, actions.onAnswers)
            VoicesFromLine(state.service, actions.onOpenCharacterVoices)
        }
        when (val list = state.list) {
            VoiceList.Loading -> Box(Modifier.fillMaxWidth().height(PLACEHOLDER_HEIGHT)) { VoiceLoading() }
            VoiceList.None -> Box(Modifier.weight(1f, fill = false).heightIn(max = PLACEHOLDER_HEIGHT)) { NoPhoneVoices() }
            VoiceList.Failed, VoiceList.NoKey -> NotLoaded(state, actions, Modifier.weight(1f, fill = false))
            is VoiceList.Loaded -> VoicePickList(list, state, actions, Modifier.weight(1f, fill = false))
        }
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.problem?.let { VoicePickProblemLine(it) }
            Button(onClick = actions.onSave, enabled = state.canSave, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(if (use == VoiceSheetUse.GetVoiceNote) R.string.scene_voice_get else R.string.voice_save))
            }
        }
    }
}

@Composable
private fun NotLoaded(state: VoicePickUiState, actions: VoicePickActions, modifier: Modifier) {
    val service = state.service.takeIf { state.list == VoiceList.NoKey }
    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        DefaultVoiceRow(voice = null, selected = state.isDefaultPicked, state, actions)
        Text(
            text = service?.let { needsKeyText(it) } ?: stringResource(R.string.voice_load_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        FilledTonalButton(onClick = if (service != null) actions.onOpenCharacterVoices else actions.onRetry) {
            Text(stringResource(if (service != null) R.string.voice_add_key else R.string.voice_retry))
        }
    }
}

private val PLACEHOLDER_HEIGHT = 240.dp

@Preview(name = "Voice sheet · light", showBackground = true)
@Preview(name = "Voice sheet · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterVoiceSheetPreview() {
    val voices = listOf(Voice("a", 1, "American, female", "Sarah"), Voice("b", 2, "American, male", "Brian"))
    val list = VoiceList.Loaded(voices, selected = "b", everyone = voices.first())
    TravelingTavernTheme {
        Surface { CharacterVoiceSheetContent(VoiceSheetUse.GetVoiceNote, VoicePickUiState("Theo", VoiceService.Kokoro, list), VoicePickActions()) }
    }
}

@Preview(name = "Voice sheet · no key", showBackground = true)
@Composable
private fun CharacterVoiceSheetNoKeyPreview() {
    TravelingTavernTheme {
        val state = VoicePickUiState("Theo", VoiceService.ElevenLabs, VoiceList.NoKey, isDefaultPicked = true)
        Surface { CharacterVoiceSheetContent(VoiceSheetUse.Change, state, VoicePickActions()) }
    }
}
