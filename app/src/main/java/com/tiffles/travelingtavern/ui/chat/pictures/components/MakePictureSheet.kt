package com.tiffles.travelingtavern.ui.chat.pictures.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.ui.chat.pictures.MakePictureUiState
import com.tiffles.travelingtavern.ui.components.IconTile
import com.tiffles.travelingtavern.ui.components.LongTextField
import com.tiffles.travelingtavern.ui.components.TileGrid
import com.tiffles.travelingtavern.ui.components.rememberExpandedSheetState
import com.tiffles.travelingtavern.ui.settings.voice.components.PickField
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Picture sheet's taps, grouped so previews and tests stay readable. */
data class MakePictureActions(
    val onKind: (PictureKind) -> Unit = {},
    val onDescription: (String) -> Unit = {},
    val onCharacterInIt: (Boolean) -> Unit = {},
    val onProfile: (id: String) -> Unit = {},
    val onMake: () -> Unit = {},
    val onSetUp: () -> Unit = {}
)

/** What Make a picture in the gallery opens, over the chat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MakePictureSheet(state: MakePictureUiState, isChatReady: Boolean, actions: MakePictureActions, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberExpandedSheetState()) {
        MakePictureContent(state, isChatReady, actions)
    }
}

/**
 * What [MakePictureSheet] holds: what the picture shows, which profile makes it, and the button. Without a profile, only the
 * way to set one up. [isChatReady]: the chat shows, so a picture can be asked for.
 */
@Composable
fun MakePictureContent(state: MakePictureUiState, isChatReady: Boolean, actions: MakePictureActions, modifier: Modifier = Modifier) {
    val settings = state.settings
    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(R.string.gallery_make),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.semantics { heading() }
        )
        when {
            settings == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            !settings.isSupported -> Text(stringResource(R.string.pictures_too_old), style = MaterialTheme.typography.bodyLarge)
            settings.isNewer -> Text(stringResource(R.string.app_prompt_newer), style = MaterialTheme.typography.bodyLarge)
            state.profile == null -> NoService(actions.onSetUp)
            else -> Choices(state, settings.profiles, state.profile, isChatReady, actions)
        }
    }
}

@Composable
private fun NoService(onSetUp: () -> Unit) {
    Text(
        stringResource(R.string.make_picture_no_service),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    WideButton(stringResource(R.string.make_picture_set_up), enabled = true, onClick = onSetUp)
}

@Composable
private fun Choices(
    state: MakePictureUiState,
    profiles: List<PictureProfile>,
    profile: PictureProfile,
    isChatReady: Boolean,
    actions: MakePictureActions
) {
    KindChoice(state, actions)
    ProfileField(profiles, profile, enabled = !state.isStarting, onPick = actions.onProfile)
    if (state.isPortraitLeftOut) WordsOnlyNotice(state.characterName, state.hasLooks, profile.service)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WideButton(
            text = stringResource(if (state.setup == SelfieSetup.ChatAi) R.string.make_picture_make else R.string.make_picture_next),
            enabled = state.canMake && isChatReady,
            isWorking = state.isStarting,
            onClick = actions.onMake
        )
        NoteUnderButton(stringResource(if (state.isMaking) R.string.make_picture_busy else state.costRes(profile)))
    }
}

/** Who may charge for a picture made with [profile]: a connection profile that describes the moment takes the chat AI's place. */
@StringRes
private fun MakePictureUiState.costRes(profile: PictureProfile): Int {
    val byProfile = profile.describer != null
    return when {
        kind == PictureKind.Other -> R.string.make_picture_cost_service
        setup == SelfieSetup.Myself -> R.string.make_picture_cost_myself
        setup == SelfieSetup.ChatAiChecked -> if (byProfile) R.string.make_picture_cost_check_profile else R.string.make_picture_cost_check
        else -> if (byProfile) R.string.make_picture_cost_both_profile else R.string.make_picture_cost_both
    }
}

@Composable
private fun KindChoice(state: MakePictureUiState, actions: MakePictureActions) {
    val enabled = !state.isStarting

    Column {
        KindTiles(state.kind, enabled, actions.onKind)
        Text(
            when (state.kind) {
                PictureKind.Selfie -> stringResource(R.string.make_picture_selfie_detail, state.characterName)
                PictureKind.Scene -> stringResource(R.string.make_picture_scene_detail)
                PictureKind.Other -> stringResource(R.string.make_picture_other_detail)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (state.kind == PictureKind.Other) {
            LongTextField(
                value = state.description,
                onValueChange = actions.onDescription,
                label = stringResource(R.string.make_picture_other),
                showLabel = false,
                minLines = DESCRIPTION_LINES,
                maxLength = PictureWish.MAX_DESCRIPTION,
                readOnly = !enabled,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.padding(top = 8.dp)
            )
            CharacterRow(state.characterName, state.isCharacterInIt, enabled, actions.onCharacterInIt)
        }
    }
}

@Composable
private fun KindTiles(picked: PictureKind, enabled: Boolean, onPick: (PictureKind) -> Unit) {
    fun tile(kind: PictureKind, @DrawableRes icon: Int, @StringRes name: Int): @Composable (Modifier) -> Unit =
        { IconTile(icon, stringResource(name), onClick = { onPick(kind) }, modifier = it, enabled = enabled, isSelected = kind == picked) }

    TileGrid(
        columns = 3,
        tiles = listOf(
            tile(PictureKind.Selfie, R.drawable.ic_person_outline, R.string.make_picture_selfie),
            tile(PictureKind.Scene, R.drawable.ic_movie, R.string.make_picture_scene),
            tile(PictureKind.Other, R.drawable.ic_edit, R.string.make_picture_other)
        ),
        modifier = Modifier.selectableGroup()
    )
}

@Composable
private fun CharacterRow(name: String, isInIt: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isInIt, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = isInIt, onCheckedChange = null, enabled = enabled)
        Text(stringResource(R.string.make_picture_in_it, name), style = MaterialTheme.typography.bodyLarge)
    }
}

/** The picture profile that makes a picture, and a menu to pick another. */
@Composable
internal fun ProfileField(profiles: List<PictureProfile>, selected: PictureProfile, enabled: Boolean, onPick: (id: String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        PickField(
            label = stringResource(R.string.picture_profile_title),
            value = selected.name,
            placeholder = "",
            enabled = enabled,
            onClick = { isOpen = true }
        )
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            profiles.forEach { profile ->
                DropdownMenuItem(
                    text = { Text(profile.name) },
                    onClick = {
                        isOpen = false
                        onPick(profile.id)
                    }
                )
            }
        }
    }
}

/** Says that the character may look different, and that Looks helps while that is empty. It never stops the picture. */
@Composable
private fun WordsOnlyNotice(name: String, hasLooks: Boolean, service: PictureService) {
    // What is set up in full SillyTavern may be able to use the portrait: the app can't tell.
    val why = if (service == PictureService.FullSillyTavern) R.string.make_picture_full_portrait else R.string.make_picture_words_only
    val text = listOfNotNull(
        stringResource(why, name),
        if (hasLooks) null else stringResource(R.string.make_picture_fill_in_looks, name)
    ).joinToString(" ")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** What a picture may cost, or why none can be made now. */
@Composable
internal fun NoteUnderButton(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
)

@Composable
internal fun WideButton(text: String, enabled: Boolean, onClick: () -> Unit, isWorking: Boolean = false) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        if (isWorking) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(text)
    }
}

private const val DESCRIPTION_LINES = 3

private val previewProfile =
    PictureProfile("a", "Fast", PictureService.OpenRouter, PictureModel("a", "Gemini 3.1 Flash Image", takesPortrait = true))
private val previewWordsOnly = previewProfile.copy(id = "b", model = PictureModel("b", "Recraft V2", takesPortrait = false))
private val previewState = MakePictureUiState(
    isOpen = true,
    characterName = "Ivy",
    settings = PictureSettings(profiles = listOf(previewProfile), defaultId = "a"),
    profile = previewProfile
)

@Composable
private fun ContentPreview(state: MakePictureUiState) = TravelingTavernTheme {
    Surface { MakePictureContent(state, isChatReady = true, MakePictureActions()) }
}

@Preview(name = "Picture · light", showBackground = true)
@Preview(name = "Picture · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun MakePicturePreview() = ContentPreview(previewState)

@Preview(name = "Picture · described, only words", showBackground = true)
@Composable
private fun MakePictureDescribedPreview() =
    ContentPreview(previewState.copy(kind = PictureKind.Other, description = "Us on the pier at night", profile = previewWordsOnly))

@Preview(name = "Picture · no service", showBackground = true)
@Composable
private fun MakePictureNoServicePreview() = ContentPreview(previewState.copy(settings = PictureSettings(), profile = null))
