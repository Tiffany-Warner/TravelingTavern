package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.settings.voice.SampleProblem
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Whose voices the list has, with Change, which opens Character voices. Nothing while [service] isn't known or is None. */
@Composable
fun VoicesFromLine(service: VoiceService?, onChange: () -> Unit) {
    val from = when (service) {
        null, VoiceService.None -> return
        VoiceService.ThisPhone -> stringResource(R.string.voice_from_phone)
        VoiceService.Other -> stringResource(R.string.voice_from_other)
        else -> stringResource(R.string.voice_from, stringResource(service.nameRes()))
    }
    Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = from,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        val spoken = stringResource(R.string.voice_from_change_spoken)
        TextButton(onClick = onChange, modifier = Modifier.semantics { contentDescription = spoken }) {
            Text(stringResource(R.string.voice_from_change))
        }
    }
}

/** Under the voice's row: [service] hasn't answered for a while. Nothing while that is null. */
@Composable
fun SampleWaitingLine(service: VoiceService?) {
    if (service == null) return
    val text = when (service) {
        VoiceService.Kokoro -> stringResource(R.string.voice_waiting_kokoro)
        VoiceService.Other -> stringResource(R.string.voice_waiting_other)
        else -> stringResource(R.string.voice_waiting, stringResource(service.nameRes()))
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.shownOnce().padding(start = NAME_START, end = 16.dp, bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
    )
}

/** Scrolls what it is on into view, once: not again when its row is scrolled back in, or after a rotation. */
@Composable
private fun Modifier.shownOnce(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var isShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(requester) {
        if (!isShown) {
            isShown = true
            requester.bringIntoView()
        }
    }
    return bringIntoViewRequester(requester)
}

/**
 * Why a sample couldn't be heard, under the voice's row and in line with its name, with the way to Character voices where
 * that can help. It scrolls into view, and TalkBack reads it when it appears.
 */
@Composable
fun SampleProblemLine(problem: SampleProblem?, onOpenCharacterVoices: () -> Unit) {
    if (problem == null) return
    val text = failureText(problem.service, problem.why)
    Column(modifier = Modifier.shownOnce().padding(start = NAME_START, end = 16.dp)) {
        ErrorLine(
            text = phoneText(problem.why) ?: text ?: stringResource(R.string.voice_sample_failed),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            if (problem.why == VoiceFailure.MaybeBlocked) Text(stringResource(R.string.voice_check_blocked), style = MaterialTheme.typography.bodyMedium)
            if (text != null) {
                TextButton(onClick = onOpenCharacterVoices, contentPadding = PaddingValues()) {
                    Text(stringResource(if (problem.why == VoiceFailure.NoKey) R.string.voice_add_key else R.string.voice_check_setup))
                }
            }
        }
    }
}

/** In place of the list of [service], which needs its key first. */
@Composable
fun VoicesNeedKey(service: VoiceService, onOpenCharacterVoices: () -> Unit) = EmptyState(
    message = needsKeyText(service),
    actionLabel = stringResource(R.string.voice_add_key),
    onAction = onOpenCharacterVoices
)

/** In place of the list while Character voices is None: what voices need, and the way to set them up. */
@Composable
fun VoicesNotSetUp(onSetUp: () -> Unit) = Column(
    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    horizontalAlignment = Alignment.CenterHorizontally
) {
    Text(stringResource(R.string.voice_none_yet), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    Text(
        text = stringResource(R.string.voice_none_yet_detail),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
    Button(onClick = onSetUp, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text(stringResource(R.string.voice_set_up_voices)) }
}

/** Says that [service] needs its key before a voice can be heard, or the list be read. */
@Composable
fun needsKeyText(service: VoiceService): String =
    if (service == VoiceService.Other) stringResource(R.string.voice_other_needs_key)
    else stringResource(R.string.voice_needs_key, stringResource(service.nameRes()))

/** What [why] says about the phone itself; null when it is about something else. */
@Composable
private fun phoneText(why: VoiceFailure): String? = when (why) {
    VoiceFailure.SoundTaken -> stringResource(R.string.voice_sound_taken)
    VoiceFailure.VolumeOff -> stringResource(R.string.voice_volume_off)
    else -> null
}

/** What [why] means for [service], where Character voices can help; else null. */
@Composable
private fun failureText(service: VoiceService, why: VoiceFailure): String? {
    if (!service.isOutsidePhone) return null
    val name = stringResource(service.nameRes())
    return when (why) {
        VoiceFailure.Failed, VoiceFailure.SoundTaken, VoiceFailure.VolumeOff -> null
        VoiceFailure.NoKey -> needsKeyText(service)
        VoiceFailure.Unreached, VoiceFailure.MaybeBlocked -> when (service) {
            VoiceService.Kokoro -> stringResource(R.string.voice_kokoro_unreached)
            VoiceService.Other -> stringResource(R.string.voice_other_unreached)
            else -> stringResource(R.string.voice_unreached, name)
        }
        VoiceFailure.Refused -> when (service) {
            VoiceService.Kokoro -> stringResource(R.string.voice_kokoro_refused)
            VoiceService.Other -> stringResource(R.string.voice_other_refused)
            else -> stringResource(R.string.voice_refused, name)
        }
    }
}

/** Where a [VoiceRow]'s name starts: its padding, the radio button and the gap after that. */
private val NAME_START = 56.dp

@Preview(name = "Voice problems · light", showBackground = true)
@Preview(name = "Voice problems · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceProblemsPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                VoicesFromLine(VoiceService.Kokoro, onChange = {})
                VoiceRow("Heart", "American, female", selected = true, onPick = {}, onToggleSample = {})
                SampleProblemLine(SampleProblem("a", VoiceFailure.Unreached, VoiceService.Kokoro), onOpenCharacterVoices = {})
                SampleProblemLine(SampleProblem("a", VoiceFailure.NoKey, VoiceService.OpenRouter), onOpenCharacterVoices = {})
                SampleProblemLine(SampleProblem("a", VoiceFailure.SoundTaken, VoiceService.ThisPhone), onOpenCharacterVoices = {})
                SampleWaitingLine(VoiceService.Kokoro)
            }
        }
    }
}

@Preview(name = "Not set up · light", showBackground = true)
@Preview(name = "Not set up · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoicesNotSetUpPreview() = TravelingTavernTheme {
    VoicePage(title = "Theo's voice", onBack = {}) { VoicesNotSetUp(onSetUp = {}) }
}
