package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.ui.settings.voice.VoiceSample
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What a voice is called: its service's name for it, or "Voice 3" for one of the phone's. */
@Composable
fun voiceLabel(voice: Voice): String = voice.name ?: stringResource(R.string.voice_name, voice.number)

/** One voice to pick, with Play at the end when it has a sample ([onToggleSample]). [sample]: it is being made or heard. */
@Composable
fun VoiceRow(
    name: String,
    detail: String,
    selected: Boolean,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    sample: VoiceSample? = null,
    onToggleSample: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 64.dp)
                .selectable(selected = selected, role = Role.RadioButton, onClick = onPick)
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            RadioButton(selected = selected, onClick = null)
            Column {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                if (detail.isNotEmpty()) {
                    Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        onToggleSample?.let { SampleButton(name, sample, it) }
    }
}

/** Play, or Stop while the sample is made (with a spinner) or heard. */
@Composable
private fun SampleButton(name: String, sample: VoiceSample?, onToggle: () -> Unit) {
    val label = stringResource(if (sample == null) R.string.voice_play_sample else R.string.voice_stop_sample, name)
    FilledIconButton(
        onClick = onToggle,
        modifier = Modifier.size(48.dp).semantics { contentDescription = label },
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface
        )
    ) {
        when {
            sample == null -> Icon(Icons.Filled.PlayArrow, contentDescription = null)
            sample.isPlaying -> Icon(painterResource(R.drawable.ic_stop), contentDescription = null)
            else -> CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        }
    }
}

@Preview(name = "Voice rows · light", showBackground = true)
@Preview(name = "Voice rows · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceRowPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                VoiceRow("Same as everyone", "Voice 1", selected = false, onPick = {})
                VoiceRow("Voice 1", "English (US)", selected = true, onPick = {}, onToggleSample = {})
                VoiceRow("Voice 2", "English (UK)", selected = false, onPick = {}, sample = VoiceSample("b"), onToggleSample = {})
            }
        }
    }
}
