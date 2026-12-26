package com.tiffles.travelingtavern.ui.chat.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceRecording
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteProblem
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The user's voice note in place of the message field: X, the time and the wave, and Send, or Try again under what went
 * wrong. When the phone can't turn it into text, Settings opens where a voice service can. X always throws the recording
 * away. The screen stays on while it records or sends.
 */
@Composable
fun RecordingBar(
    state: VoiceNoteUiState,
    onDiscard: () -> Unit,
    onSend: () -> Unit,
    onTogglePlay: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isAtWork = state is VoiceNoteUiState.Recording || state is VoiceNoteUiState.Sending
    Column(modifier.fillMaxWidth().then(if (isAtWork) Modifier.keepScreenOn() else Modifier)) {
        (state as? VoiceNoteUiState.Kept)?.problem?.let { ProblemLine(it, onOpenVoiceSettings) }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(4.dp)
                .heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiscardButton(isSending = state is VoiceNoteUiState.Sending, onClick = onDiscard)
            when (state) {
                VoiceNoteUiState.Idle -> Unit
                is VoiceNoteUiState.Recording -> RecordingParts(state, Modifier.weight(1f))
                is VoiceNoteUiState.Kept -> KeptParts(state, onTogglePlay, Modifier.weight(1f))
                is VoiceNoteUiState.Sending -> SendingParts(Modifier.weight(1f))
            }
            when {
                state is VoiceNoteUiState.Kept && state.problem != null -> TryAgainButton(onSend)
                state is VoiceNoteUiState.Sending -> Unit
                else -> FilledIconButton(onClick = onSend) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.own_voice_send))
                }
            }
        }
    }
}

@Composable
private fun DiscardButton(isSending: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            Icons.Filled.Close,
            contentDescription = stringResource(if (isSending) R.string.own_voice_cancel else R.string.own_voice_throw_away)
        )
    }
}

@Composable
private fun ProblemLine(problem: VoiceNoteProblem, onOpenVoiceSettings: () -> Unit) {
    val text = when (problem) {
        VoiceNoteProblem.NoWords -> R.string.own_voice_no_words
        VoiceNoteProblem.NotHeard -> R.string.own_voice_not_heard
        VoiceNoteProblem.CannotHear -> R.string.own_voice_cannot_hear
        VoiceNoteProblem.NotSent -> R.string.own_voice_not_sent
        VoiceNoteProblem.ChatLoading -> R.string.chat_send_loading
        VoiceNoteProblem.ChatNotLoaded -> R.string.chat_send_not_loaded
    }
    val offersSettings = problem == VoiceNoteProblem.CannotHear
    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = if (offersSettings) 4.dp else 12.dp)) {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(painterResource(R.drawable.ic_error), contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
            Text(stringResource(text), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (offersSettings) {
            TextButton(onClick = onOpenVoiceSettings, modifier = Modifier.align(Alignment.End)) {
                Text(stringResource(R.string.own_voice_open_settings))
            }
        }
    }
}

@Composable
private fun RecordingParts(state: VoiceNoteUiState.Recording, modifier: Modifier) {
    val recording = stringResource(R.string.own_voice_recording)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {}
        Text(state.length.clock(), modifier = Modifier.semantics { contentDescription = "$recording, ${state.length.clock()}" })
        LiveWave(state.levels, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
    }
}

@Composable
private fun KeptParts(state: VoiceNoteUiState.Kept, onTogglePlay: () -> Unit, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onTogglePlay) {
            if (state.isPlaying) Icon(painterResource(R.drawable.ic_stop), contentDescription = stringResource(R.string.own_voice_stop_playing))
            else Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.own_voice_play))
        }
        // Rounded, as the message card shows it.
        Text((state.recording.length + 0.5.seconds).clock())
        WholeWave(state.recording.wave, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
    }
}

@Composable
private fun SendingParts(modifier: Modifier) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.own_voice_sending))
    }
}

@Composable
private fun TryAgainButton(onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Text(stringResource(R.string.own_voice_try_again), maxLines = 1)
    }
}

/** The last moments, coming in from the right. */
@Composable
private fun LiveWave(levels: List<Int>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.height(WAVE_HEIGHT)) {
        val step = (BAR_WIDTH + BAR_GAP).toPx()
        levels.asReversed().take((size.width / step).toInt()).forEachIndexed { i, level ->
            drawBar(level, size.width - i * step - BAR_WIDTH.toPx(), color)
        }
    }
}

/** All of a recording, spread over the width. */
@Composable
private fun WholeWave(wave: List<Int>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.height(WAVE_HEIGHT)) {
        if (wave.isEmpty() || size.width < wave.size * BAR_WIDTH.toPx()) return@Canvas
        val step = size.width / wave.size
        wave.forEachIndexed { i, level -> drawBar(level, i * step, color) }
    }
}

private fun DrawScope.drawBar(level: Int, x: Float, color: Color) {
    val width = BAR_WIDTH.toPx()
    val height = (size.height * level / 100).coerceAtLeast(width)
    drawRoundRect(color, Offset(x, (size.height - height) / 2), Size(width, height), CornerRadius(width / 2))
}

/** "0:06" */
private fun Duration.clock(): String = String.format(Locale.ROOT, "%d:%02d", inWholeSeconds / 60, inWholeSeconds % 60)

private val WAVE_HEIGHT = 28.dp
private val BAR_WIDTH = 3.dp
private val BAR_GAP = 2.dp

@Preview(name = "Recording bar · light", showBackground = true)
@Preview(name = "Recording bar · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RecordingBarPreview() {
    val recording = VoiceRecording("a", 6.seconds, List(25) { it * 37 % 100 })
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                VoiceNoteUiState.Recording(6.seconds, List(60) { it * 37 % 100 }),
                VoiceNoteUiState.Kept(recording),
                VoiceNoteUiState.Sending(recording),
                VoiceNoteUiState.Kept(recording, VoiceNoteProblem.NoWords),
                VoiceNoteUiState.Kept(recording, VoiceNoteProblem.CannotHear)
            ).forEach { RecordingBar(it, onDiscard = {}, onSend = {}, onTogglePlay = {}, onOpenVoiceSettings = {}) }
        }
    }
}
