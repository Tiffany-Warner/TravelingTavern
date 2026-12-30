package com.tiffles.travelingtavern.ui.settings.voice.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceSampleFrom
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.SwitchRow
import com.tiffles.travelingtavern.ui.settings.voice.AnswerSwitchState
import com.tiffles.travelingtavern.ui.settings.voice.SampleProblem
import com.tiffles.travelingtavern.ui.settings.voice.VoiceList
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickActions
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickProblem
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The voices to pick from, on the page and in Chat's sheet. A character's start with Default voice. */
@Composable
fun VoicePickList(list: VoiceList.Loaded, state: VoicePickUiState, actions: VoicePickActions, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier.selectableGroup(), contentPadding = PaddingValues(bottom = 8.dp)) {
        if (state.answers != null) item(contentType = "answers") { AnswerSwitch(state, actions.onAnswers) }
        item(contentType = "from") { VoicesFromLine(state.service, actions.onOpenCharacterVoices) }
        item(contentType = "intro") {
            Text(
                text = stringResource(if (state.hasPaidSamples) R.string.voice_pick_intro_paid else R.string.voice_pick_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
        if (state.characterName != null) {
            item(contentType = "voice") { DefaultVoiceRow(list.everyone, selected = list.selected == null, state, actions) }
        }
        items(list.voices, contentType = { "voice" }) { voice ->
            Column {
                VoiceRow(
                    name = voiceLabel(voice),
                    detail = voice.detail,
                    selected = list.selected == voice.id,
                    onPick = { actions.onPick(voice.id) },
                    sample = state.sample?.takeIf { it.voiceId == voice.id },
                    onToggleSample = if (voice.sample == VoiceSampleFrom.Missing) null else { { actions.onToggleSample(voice.id) } }
                )
                SampleLines(voice.id, state, actions.onOpenCharacterVoices)
            }
        }
    }
}

/** Whether the character answers voice notes with one, on the page and in Chat's sheet. Nothing for the default voice, or without voices. */
@Composable
fun AnswerSwitch(state: VoicePickUiState, onAnswers: (Boolean) -> Unit) {
    val answers = state.answers ?: return
    // Not known yet, or gone.
    val name = state.characterName?.ifEmpty { null } ?: return
    val detail = stringResource(R.string.voice_answers_detail, name)
    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        SwitchRow(
            label = stringResource(R.string.voice_answers),
            supporting = if (answers.mayCharge) detail + "\n" + stringResource(R.string.voice_answers_cost) else detail,
            checked = answers.isOn,
            onCheckedChange = onAnswers,
            enabled = !answers.isSaving
        )
        answers.problem?.let { VoicePickProblemLine(it) }
    }
}

/** [voice]: the default one; null while the voices aren't known, so there is nothing to play. */
@Composable
fun DefaultVoiceRow(voice: Voice?, selected: Boolean, state: VoicePickUiState, actions: VoicePickActions) = Column {
    VoiceRow(
        name = stringResource(R.string.voice_default_title),
        detail = voice?.let { voiceLabel(it) }.orEmpty(),
        selected = selected,
        onPick = { actions.onPick(null) },
        sample = state.sample?.takeIf { it.voiceId == null },
        onToggleSample = if (voice == null || voice.sample == VoiceSampleFrom.Missing) null else { { actions.onToggleSample(null) } }
    )
    SampleLines(voiceId = null, state, actions.onOpenCharacterVoices)
}

/** What there is to say about the sample of [voiceId] (null: Default voice), under its row. */
@Composable
private fun SampleLines(voiceId: String?, state: VoicePickUiState, onOpenCharacterVoices: () -> Unit) {
    SampleWaitingLine(state.sample?.takeIf { it.voiceId == voiceId }?.waitingFor)
    SampleProblemLine(state.sampleProblem?.takeIf { it.voiceId == voiceId }, onOpenCharacterVoices)
}

/** Why the choice wasn't saved, above the button; TalkBack reads it when it appears. */
@Composable
fun VoicePickProblemLine(problem: VoicePickProblem) {
    val text = when (problem) {
        VoicePickProblem.NotSaved -> R.string.voice_save_failed
        VoicePickProblem.Newer -> R.string.app_prompt_newer
    }
    ErrorLine(stringResource(text), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@Preview(showBackground = true)
@Composable
private fun VoicePickListPreview() {
    val voices = listOf(Voice("a", 1, "English (US)"), Voice("b", 2, "English (UK)"))
    val list = VoiceList.Loaded(voices, selected = null, everyone = voices.first())
    val state = VoicePickUiState(
        characterName = "Theo",
        service = VoiceService.Kokoro,
        list = list,
        sampleProblem = SampleProblem("a", VoiceFailure.Unreached, VoiceService.Kokoro),
        answers = AnswerSwitchState(isOn = true)
    )
    TravelingTavernTheme { VoicePickList(list, state, VoicePickActions()) }
}
