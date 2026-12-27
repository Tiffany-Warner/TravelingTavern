package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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

/**
 * Why a sample couldn't be heard, under the voice's row and in line with its name, with the way to Character voices where
 * that can help. It scrolls into view, and TalkBack reads it when it appears.
 */
@Composable
fun SampleProblemLine(problem: SampleProblem?, onOpenCharacterVoices: () -> Unit) {
    if (problem == null) return
    val requester = remember { BringIntoViewRequester() }
    // Once: not again when the row is scrolled back in, or after a rotation.
    var isShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(requester) {
        if (!isShown) {
            isShown = true
            requester.bringIntoView()
        }
    }
    val text = failureText(problem.service, problem.why)
    Column(modifier = Modifier.bringIntoViewRequester(requester).padding(start = NAME_START, end = 16.dp)) {
        ErrorLine(
            text = text ?: stringResource(R.string.voice_sample_failed),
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

/** Says that [service] needs its key before a voice can be heard, or the list be read. */
@Composable
fun needsKeyText(service: VoiceService): String =
    if (service == VoiceService.Other) stringResource(R.string.voice_other_needs_key)
    else stringResource(R.string.voice_needs_key, stringResource(service.nameRes()))

/** What [why] means for [service]; null when nothing more is known than that it failed. */
@Composable
private fun failureText(service: VoiceService, why: VoiceFailure): String? {
    if (!service.isOutsidePhone) return null
    val name = stringResource(service.nameRes())
    return when (why) {
        VoiceFailure.Failed -> null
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
            }
        }
    }
}
