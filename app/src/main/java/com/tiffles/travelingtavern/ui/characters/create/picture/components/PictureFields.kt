package com.tiffles.travelingtavern.ui.characters.create.picture.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureFailure
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.ui.characters.create.draft.components.WriteForMe
import com.tiffles.travelingtavern.ui.characters.create.draft.components.WritingContent
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePictureActions
import com.tiffles.travelingtavern.ui.characters.create.picture.GeneratePictureUiState
import com.tiffles.travelingtavern.ui.chat.pictures.components.NoteUnderButton
import com.tiffles.travelingtavern.ui.chat.pictures.components.ProfileField
import com.tiffles.travelingtavern.ui.chat.pictures.components.WideButton
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.settings.voice.components.TypeField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the picture shows, its art style and who makes it. What went wrong comes first, so it is seen at once. */
@Composable
internal fun PictureFields(state: GeneratePictureUiState, hasDescription: Boolean, actions: GeneratePictureActions) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        state.failure?.let { PictureFailure(it) }
        if (state.pictures.isNotEmpty()) QuietButton(stringResource(R.string.own_picture_show_made), state.canEdit, actions.onShowPictures)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.large_picture_shows),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            LongTextField(
                value = state.shows,
                onValueChange = actions.onShows,
                label = stringResource(R.string.large_picture_shows),
                showLabel = false,
                minLines = SHOWS_LINES,
                maxLength = PictureWish.MAX_DESCRIPTION,
                readOnly = !state.canEdit,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (state.isWriting) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { WritingContent(state.isWritingSlow, actions.onStopWriting) }
        } else {
            WriteForMe(state.canWrite && hasDescription, state.blocker, state.draftFailure, actions.onWrite, actions.onOpenApiConnections)
        }
        TypeField(
            label = stringResource(R.string.picture_style),
            value = state.style,
            onValueChange = actions.onStyle,
            placeholder = stringResource(R.string.picture_style_example),
            enabled = state.canEdit
        )
        state.profile?.let { ProfileField(state.profiles, it, enabled = state.canEdit, onPick = actions.onProfile) }
    }
}

@Composable
internal fun MakeBar(state: GeneratePictureUiState, onMake: () -> Unit) = FormBottomBar {
    WideButton(
        text = stringResource(if (state.failure == null) R.string.make_picture_make else R.string.own_picture_try_again),
        enabled = state.canMake,
        onClick = onMake
    )
    NoteUnderButton(stringResource(if (state.isBusy) R.string.make_picture_busy else R.string.make_picture_cost_service))
}

/** An outlined button as wide as the page. */
@Composable
internal fun QuietButton(text: String, enabled: Boolean, onClick: () -> Unit) = OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    shape = MaterialTheme.shapes.medium,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
) { Text(text) }

/** Why no picture was made, and whether a new try may cost something. What the service said is plain text. */
@Composable
private fun PictureFailure(failure: OwnPictureFailure) {
    val lines = failure.lines()
    ErrorLine(lines.first(), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        lines.drop(1).forEach {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OwnPictureFailure.lines(): List<String> = when (this) {
    is OwnPictureFailure.Refused -> listOf(
        stringResource(R.string.own_picture_refused),
        when {
            isMute -> stringResource(R.string.own_picture_mute)
            words != null -> stringResource(R.string.own_picture_service_said, words)
            else -> stringResource(R.string.own_picture_no_words)
        },
        stringResource(R.string.own_picture_may_charge)
    )
    is OwnPictureFailure.Unknown -> listOf(
        stringResource(if (isLate) R.string.own_picture_late else R.string.own_picture_lost),
        stringResource(R.string.own_picture_unknown)
    )
    OwnPictureFailure.NotAsked -> listOf(stringResource(R.string.own_picture_not_asked))
    OwnPictureFailure.NotSetUp -> listOf(stringResource(R.string.own_picture_not_set_up))
    OwnPictureFailure.AlreadyMaking -> listOf(stringResource(R.string.make_picture_busy))
    OwnPictureFailure.Stopped, OwnPictureFailure.NotBegun -> listOf(stringResource(R.string.chat_action_failed))
}

private const val SHOWS_LINES = 5

@Preview(name = "Failures · light", showBackground = true)
@Preview(name = "Failures · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureFailuresPreview() = TravelingTavernTheme {
    Surface {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PictureFailure(OwnPictureFailure.Refused("Not enough credit.", isMute = false))
            PictureFailure(OwnPictureFailure.Unknown(isLate = true))
            PictureFailure(OwnPictureFailure.NotAsked)
        }
    }
}
