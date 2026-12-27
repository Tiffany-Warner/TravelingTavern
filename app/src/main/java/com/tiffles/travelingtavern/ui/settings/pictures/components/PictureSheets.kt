package com.tiffles.travelingtavern.ui.settings.pictures.components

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
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.ui.components.InfoSheet
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfo
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfoSheet
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The services that make pictures, to choose from. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PictureServiceSheet(onPick: (PictureService) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) { PictureServiceList(onPick) }
}

@Composable
private fun PictureServiceList(onPick: (PictureService) -> Unit) {
    Column(modifier = Modifier.padding(bottom = 16.dp).verticalScroll(rememberScrollState())) {
        Text(
            text = stringResource(R.string.voice_service_label),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).semantics { heading() }
        )
        PictureService.entries.forEach { service ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onPick(service) }
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(service.title, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(service.aboutRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun PictureService.aboutRes(): Int = when (this) {
    PictureService.OpenRouter -> R.string.picture_service_openrouter_about
    PictureService.Google -> R.string.picture_service_google_about
    PictureService.FullSillyTavern -> R.string.picture_service_full_about
}

/** What an info icon of Image generation explains. */
internal enum class PictureInfo { Profile, Key, Portrait, Style, Describer }

@Composable
internal fun PictureInfoSheet(info: PictureInfo, onDismiss: () -> Unit) {
    val (title, paragraphs) = when (info) {
        // The chats use these keys too.
        PictureInfo.Key -> return VoiceServiceInfoSheet(VoiceServiceInfo.SharedKey, onDismiss)
        PictureInfo.Profile -> R.string.pictures_info_profile to
            listOf(R.string.pictures_info_profile_what, R.string.pictures_info_profile_separate)
        PictureInfo.Portrait -> R.string.picture_info_portrait to listOf(R.string.picture_info_portrait_what)
        PictureInfo.Style -> R.string.picture_style to listOf(R.string.picture_info_style)
        PictureInfo.Describer -> R.string.picture_info_describer to
            listOf(R.string.picture_info_describer_what, R.string.picture_info_describer_other)
    }
    InfoSheet(title = stringResource(title), paragraphs = paragraphs.map { AnnotatedString(stringResource(it)) }, onDismiss = onDismiss)
}

@Preview(name = "Services · light", showBackground = true)
@Preview(name = "Services · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureServiceListPreview() = TravelingTavernTheme { Surface { PictureServiceList(onPick = {}) } }
