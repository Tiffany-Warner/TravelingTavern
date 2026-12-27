package com.tiffles.travelingtavern.ui.chat.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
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
import com.tiffles.travelingtavern.ui.chat.components.InputBarChip
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteProblem
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The taps on the microphone and in the recording bar. */
data class VoiceNoteActions(
    val onStart: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onRecordAgain: () -> Unit = {},
    val onSend: () -> Unit = {},
    val onTryAgain: () -> Unit = {},
    val onTogglePlay: () -> Unit = {},
    val onToggleWords: () -> Unit = {},
    val onFixWords: () -> Unit = {},
    val onOpenVoiceSettings: () -> Unit = {}
)

/**
 * The user's voice note for [characterName] in place of the message field and its chips, in two rows: the recording, and
 * what to do with it. Above them the words, once the user opened them, or what went wrong. When the phone can't turn it
 * into text, Settings opens where a voice service can. The screen stays on while it records, sends or makes the words.
 */
@Composable
fun RecordingBar(state: VoiceNoteUiState, characterName: String, actions: VoiceNoteActions, modifier: Modifier = Modifier) {
    val kept = state as? VoiceNoteUiState.Kept
    val isMakingWords = kept != null && kept.showsWords && kept.words == null
    val isAtWork = state is VoiceNoteUiState.Recording || state is VoiceNoteUiState.Sending || isMakingWords
    Column(
        modifier = modifier.fillMaxWidth().then(if (isAtWork) Modifier.keepScreenOn() else Modifier),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        kept?.problem?.let { ProblemLine(it, actions.onOpenVoiceSettings) }
        if (kept?.showsWords == true) RecordedWords(kept.words, characterName, onFix = actions.onFixWords)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .padding(4.dp)
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (state) {
                VoiceNoteUiState.Idle -> Unit
                is VoiceNoteUiState.Recording -> RecordingParts(state)
                is VoiceNoteUiState.Kept -> KeptParts(state, actions)
                is VoiceNoteUiState.Sending -> SendingParts()
            }
        }
        ButtonRow(state, actions)
    }
}

/** The buttons under the recording. When they don't fit side by side, the last one goes below, still at the end. */
@Composable
private fun ButtonRow(state: VoiceNoteUiState, actions: VoiceNoteActions) {
    FlowRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DiscardButton(isSending = state is VoiceNoteUiState.Sending, onClick = actions.onDiscard)
            if (state is VoiceNoteUiState.Kept) {
                InputBarChip(R.drawable.ic_mic, stringResource(R.string.own_voice_again), enabled = true, onClick = actions.onRecordAgain)
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            when {
                state is VoiceNoteUiState.Recording -> FilledIconButton(onClick = actions.onStop) {
                    Icon(painterResource(R.drawable.ic_stop), contentDescription = stringResource(R.string.own_voice_stop))
                }
                state is VoiceNoteUiState.Kept && state.problem != null -> TryAgainButton(actions.onTryAgain)
                state is VoiceNoteUiState.Kept -> FilledIconButton(onClick = actions.onSend) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.own_voice_send))
                }
            }
        }
    }
}

/** The trash can, or X while it is sent. */
@Composable
private fun DiscardButton(isSending: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        if (isSending) Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.own_voice_cancel))
        else Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.own_voice_throw_away))
    }
}

/** What [characterName] will read; null [words] are still being made. Long ones scroll, so the chat above keeps its place. */
@Composable
private fun RecordedWords(words: String?, characterName: String, onFix: () -> Unit) {
    if (words == null) {
        WaitingLine(stringResource(R.string.own_voice_making_text), Modifier.padding(horizontal = 8.dp, vertical = 12.dp))
        return
    }
    val style = MaterialTheme.typography.bodyLarge
    val fourLines = with(LocalDensity.current) { style.lineHeight.toDp() * SHOWN_LINES }
    // Sideways, or with a large font, four lines can be most of the screen.
    val share = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * MOST_OF_SCREEN }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            stringResource(R.string.own_voice_will_read, characterName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        Text(
            words,
            style = style,
            modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .heightIn(max = minOf(fourLines, share))
                .verticalScroll(rememberScrollState())
        )
        TextButton(onClick = onFix, contentPadding = PaddingValues(horizontal = 8.dp)) { Text(stringResource(R.string.voice_fix_title)) }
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
    Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp, bottom = if (offersSettings) 0.dp else 8.dp)) {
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
private fun RowScope.RecordingParts(state: VoiceNoteUiState.Recording) {
    val recording = stringResource(R.string.own_voice_recording)
    Canvas(Modifier.padding(start = 12.dp, end = 10.dp).size(10.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {}
    Text(state.length.clock(), modifier = Modifier.semantics { contentDescription = "$recording, ${state.length.clock()}" })
    LiveWave(state.levels, MaterialTheme.colorScheme.onSurface, Modifier.weight(1f).padding(start = 10.dp, end = 16.dp))
}

@Composable
private fun RowScope.KeptParts(state: VoiceNoteUiState.Kept, actions: VoiceNoteActions) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick = actions.onTogglePlay,
        colors = IconButtonDefaults.iconButtonColors(containerColor = colors.onSurface.copy(alpha = PLAY_CIRCLE_ALPHA), contentColor = colors.onSurface)
    ) {
        if (state.isPlaying) Icon(painterResource(R.drawable.ic_pause), contentDescription = stringResource(R.string.own_voice_pause))
        else Icon(Icons.Filled.PlayArrow, contentDescription = stringResource(R.string.own_voice_play))
    }
    val played = if (state.recording.length > Duration.ZERO) (state.played / state.recording.length).toFloat() else 0f
    WholeWave(state.recording.wave, played, Modifier.weight(1f).padding(horizontal = 12.dp))
    // Rounded, as the message card shows it.
    Text((state.recording.length + 0.5.seconds).clock(), modifier = Modifier.padding(end = if (state.canShowWords) 0.dp else 12.dp))
    if (state.canShowWords) {
        IconButton(onClick = actions.onToggleWords) {
            Icon(
                if (state.showsWords) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(if (state.showsWords) R.string.own_voice_hide_text else R.string.own_voice_show_text),
                tint = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RowScope.SendingParts() = WaitingLine(stringResource(R.string.own_voice_sending), Modifier.weight(1f).padding(horizontal = 12.dp))

/** A small spinner with what it is for. */
@Composable
private fun WaitingLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(text)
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

/** All of a recording, spread over the width; the part that has [played], from 0 to 1, is brighter. */
@Composable
private fun WholeWave(wave: List<Int>, played: Float, modifier: Modifier = Modifier) {
    val bright = MaterialTheme.colorScheme.onSurface
    val faded = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = FADED_ALPHA)
    Canvas(modifier.height(WAVE_HEIGHT)) {
        if (wave.isEmpty() || size.width < wave.size * BAR_WIDTH.toPx()) return@Canvas
        val step = size.width / wave.size
        wave.forEachIndexed { i, level -> drawBar(level, i * step, if (i < played * wave.size) bright else faded) }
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

/** Lines of the words before they scroll. */
private const val SHOWN_LINES = 4

/** The most of the window's height that the words take. */
private const val MOST_OF_SCREEN = 0.25f
private const val PLAY_CIRCLE_ALPHA = 0.08f
private const val FADED_ALPHA = 0.6f

@Preview(name = "Recording bar · light", showBackground = true)
@Preview(name = "Recording bar · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun RecordingBarPreview() {
    val recording = VoiceRecording("a", 6.seconds, List(25) { it * 37 % 100 })
    TravelingTavernTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                VoiceNoteUiState.Recording(6.seconds, List(60) { it * 37 % 100 }),
                VoiceNoteUiState.Kept(recording, isPlaying = true, played = 3.seconds),
                VoiceNoteUiState.Kept(recording, showsWords = true),
                VoiceNoteUiState.Kept(recording, words = "I made it home. The cat was late, but I'm fine.", showsWords = true),
                VoiceNoteUiState.Sending(recording),
                VoiceNoteUiState.Kept(recording, VoiceNoteProblem.NoWords),
                VoiceNoteUiState.Kept(recording, VoiceNoteProblem.CannotHear)
            ).forEach { RecordingBar(it, characterName = "Theo", actions = VoiceNoteActions()) }
        }
    }
}
