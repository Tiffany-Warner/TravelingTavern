package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.res.Configuration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.boldStart
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The voice services to choose from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VoiceServiceSheet(onPick: (VoiceService) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) { VoiceServiceList(onPick) }
}

@Composable
private fun VoiceServiceList(onPick: (VoiceService) -> Unit) {
    Column(modifier = Modifier.padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.voice_service_label),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).semantics { heading() }
        )
        VoiceService.offered.forEach { service ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onPick(service) }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(stringResource(service.nameRes()), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(service.aboutRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** What an info icon on a service's page explains. */
internal enum class VoiceServiceInfo {
    Key,

    /** The same, and how to save it on the computer: only ElevenLabs' has a place there of its own. */
    ElevenLabsKey,

    /** A key the chats use too. */
    SharedKey,
    KokoroAddress,
    OtherAddress
}

@Composable
internal fun VoiceServiceInfoSheet(info: VoiceServiceInfo, onDismiss: () -> Unit) {
    val (title, paragraphs) = when (info) {
        VoiceServiceInfo.Key -> R.string.voice_info_key to listOf(R.string.voice_info_key_what, R.string.voice_info_key_where)
        VoiceServiceInfo.ElevenLabsKey -> R.string.voice_info_key to
            listOf(R.string.voice_info_key_what, R.string.voice_info_key_where, R.string.voice_info_key_computer)
        VoiceServiceInfo.SharedKey -> R.string.voice_info_key to
            listOf(R.string.voice_info_key_what, R.string.voice_info_key_where, R.string.voice_info_key_shared)
        VoiceServiceInfo.KokoroAddress -> R.string.voice_info_address to
            listOf(R.string.voice_info_kokoro_what, R.string.voice_info_kokoro_other, R.string.voice_info_kokoro_docker)
        VoiceServiceInfo.OtherAddress -> R.string.voice_info_address to listOf(R.string.voice_info_other_address)
    }
    InfoSheet(title = stringResource(title), paragraphs = paragraphs.map { AnnotatedString(stringResource(it)) }, onDismiss = onDismiss)
}

/** The info icon beside Who hears your recording. */
@Composable
internal fun WhoHearsYouSheet(onDismiss: () -> Unit) = InfoSheet(
    title = stringResource(R.string.voice_info_yours),
    paragraphs = listOf(
        AnnotatedString(stringResource(R.string.voice_info_yours_ai)),
        boldStart(stringResource(R.string.voice_info_yours_phone_label), stringResource(R.string.voice_info_yours_phone)),
        boldStart(stringResource(R.string.voice_info_yours_service_label), stringResource(R.string.voice_info_yours_service)),
        AnnotatedString(stringResource(R.string.voice_info_yours_wrong))
    ),
    onDismiss = onDismiss
)

@Preview(name = "Services · light", showBackground = true)
@Preview(name = "Services · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun VoiceServiceListPreview() {
    TravelingTavernTheme { Surface { VoiceServiceList(onPick = {}) } }
}
