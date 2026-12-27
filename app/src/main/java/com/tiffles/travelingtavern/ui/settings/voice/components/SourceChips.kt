package com.tiffles.travelingtavern.ui.settings.voice.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.settings.voice.VoiceSource
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Who does it, on Character voices and Your voice: a tap only shows that choice's part of the page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceChips(sources: List<VoiceSource>, shown: VoiceSource, enabled: Boolean, onShow: (VoiceSource) -> Unit) {
    FlowRow(
        modifier = Modifier.selectableGroup().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        sources.forEach { source ->
            val label = when (source) {
                VoiceSource.None -> R.string.voice_none
                VoiceSource.ThisPhone -> R.string.voice_this_phone
                VoiceSource.Service -> R.string.voice_service
            }
            FilterChip(selected = shown == source, onClick = { onShow(source) }, enabled = enabled, label = { Text(stringResource(label)) })
        }
    }
}

/** On the choice that is in use now. */
@Composable
internal fun InUseLine() = OkLine(stringResource(R.string.voice_in_use))

@Preview(showBackground = true)
@Composable
private fun SourceChipsPreview() = TravelingTavernTheme {
    SourceChips(VoiceSource.entries, shown = VoiceSource.ThisPhone, enabled = true, onShow = {})
}
