package com.tiffles.travelingtavern.ui.chat.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.characters.pictures.CharacterPicturesUiState
import com.tiffles.travelingtavern.ui.characters.pictures.OfferSwitch
import com.tiffles.travelingtavern.ui.chat.scene.CharacterVoice
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.voice.AnswerSwitchState
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickUiState
import com.tiffles.travelingtavern.ui.settings.voice.components.AnswerSwitch
import com.tiffles.travelingtavern.ui.settings.voice.components.voiceLabel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The switches in Chat's menu that have a sheet of their own here. Real time has its own. */
enum class CharacterSwitch { AutoVoice, AutoPictures }

/** What the sheets show: [voiceNotes] and [voice] for Auto voice notes, [pictures] for Auto-offer pictures. */
data class CharacterSwitchState(
    val voiceNotes: VoicePickUiState = VoicePickUiState(),
    val voice: CharacterVoice? = null,
    val pictures: CharacterPicturesUiState = CharacterPicturesUiState()
) {
    val autoVoice: SwitchStatus?
        get() = when {
            voiceNotes.service == null -> null
            else -> statusOf(isSetUp = voiceNotes.answers != null, isOn = voiceNotes.answers?.isOn == true)
        }

    val autoPictures: SwitchStatus?
        get() = if (pictures.isLoading) null else statusOf(pictures.isSetUp, pictures.sendsWhenAsked)

    private fun statusOf(isSetUp: Boolean, isOn: Boolean) = when {
        !isSetUp -> SwitchStatus.NotSetUp
        isOn -> SwitchStatus.On
        else -> SwitchStatus.Off
    }
}

data class CharacterSwitchActions(
    val onAutoVoice: (Boolean) -> Unit = {},
    val onOpenVoices: () -> Unit = {},
    val onSetUpVoices: () -> Unit = {},
    val onAutoPictures: (Boolean) -> Unit = {},
    val onSetUpPictures: () -> Unit = {},
    val onDismiss: () -> Unit = {}
)

/** The sheet of [open], if any. It is there again on the way back from setting voices or pictures up. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterSwitchSheetHost(open: CharacterSwitch?, state: CharacterSwitchState, actions: CharacterSwitchActions) {
    var isAway by rememberSaveable { mutableStateOf(false) }
    // Not while a back gesture only shows a bit of the chat.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { isAway = false }
    if (open == null || isAway) return
    val leaveFor = { setUp: () -> Unit ->
        isAway = true
        setUp()
    }
    ModalBottomSheet(onDismissRequest = actions.onDismiss, sheetState = rememberExpandedSheetState()) {
        CharacterSwitchContent(
            switch = open,
            state = state,
            actions = actions.copy(
                onSetUpVoices = { leaveFor(actions.onSetUpVoices) },
                onSetUpPictures = { leaveFor(actions.onSetUpPictures) }
            )
        )
    }
}

@Composable
fun CharacterSwitchContent(switch: CharacterSwitch, state: CharacterSwitchState, actions: CharacterSwitchActions) {
    val title = if (switch == CharacterSwitch.AutoVoice) R.string.auto_voice_title else R.string.auto_pictures_title
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        Text(
            text = stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp).semantics { heading() }
        )
        when (switch) {
            CharacterSwitch.AutoVoice -> when (state.autoVoice) {
                null -> Unit
                SwitchStatus.NotSetUp -> NotSetUp(R.string.auto_voice_not_set_up, R.string.voice_set_up_voices, actions.onSetUpVoices)
                else -> AutoVoice(state, actions)
            }
            CharacterSwitch.AutoPictures -> when (state.autoPictures) {
                null -> Unit
                SwitchStatus.NotSetUp -> NotSetUp(R.string.make_picture_no_service, R.string.make_picture_set_up, actions.onSetUpPictures)
                else -> OfferSwitch(state.pictures, actions.onAutoPictures)
            }
        }
    }
}

@Composable
private fun AutoVoice(state: CharacterSwitchState, actions: CharacterSwitchActions) {
    AnswerSwitch(state.voiceNotes, actions.onAutoVoice)
    val voice = when (val voice = state.voice) {
        // Its name can't be read right now.
        is CharacterVoice.Own -> voice.voice?.let { voiceLabel(it) } ?: stringResource(R.string.auto_voice_own)
        else -> stringResource(R.string.voice_default_title)
    }
    ValueRow(title = stringResource(R.string.voice_title), value = voice, onClick = actions.onOpenVoices)
}

@Composable
private fun NotSetUp(@StringRes text: Int, @StringRes button: Int, onSetUp: () -> Unit) {
    Text(
        text = stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp)
    )
    Button(onClick = onSetUp, modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp).heightIn(min = 48.dp)) {
        Text(stringResource(button))
    }
}

private val previewState = CharacterSwitchState(
    voiceNotes = VoicePickUiState("Ivy", VoiceService.ElevenLabs, answers = AnswerSwitchState(mayCharge = true)),
    voice = CharacterVoice.Default,
    pictures = CharacterPicturesUiState(name = "Ivy", isLoading = false, isSetUp = true, sendsWhenAsked = true)
)

@Preview(name = "Voice · light", showBackground = true)
@Preview(name = "Voice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AutoVoicePreview() = TravelingTavernTheme {
    Surface { CharacterSwitchContent(CharacterSwitch.AutoVoice, previewState, CharacterSwitchActions()) }
}

@Preview(name = "Pictures", showBackground = true)
@Composable
private fun AutoPicturesPreview() = TravelingTavernTheme {
    Surface { CharacterSwitchContent(CharacterSwitch.AutoPictures, previewState, CharacterSwitchActions()) }
}

@Preview(name = "Voice · not set up", showBackground = true)
@Composable
private fun AutoVoiceNotSetUpPreview() = TravelingTavernTheme {
    Surface { CharacterSwitchContent(CharacterSwitch.AutoVoice, CharacterSwitchState(VoicePickUiState("Ivy", VoiceService.None)), CharacterSwitchActions()) }
}
