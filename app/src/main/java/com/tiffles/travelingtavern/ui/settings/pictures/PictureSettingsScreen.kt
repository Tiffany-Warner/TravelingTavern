package com.tiffles.travelingtavern.ui.settings.pictures

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.ui.chat.prompts.nameRes
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.settings.memorybooks.components.ValueRow
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfo
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfoSheet
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureProfileCard
import com.tiffles.travelingtavern.ui.settings.voice.components.RadioRow
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Image generation page's taps, grouped so previews and tests stay readable. */
data class PictureSettingsActions(
    val onBack: () -> Unit = {},
    /** With a profile's id, or null for a new one. */
    val onOpenProfile: (String?) -> Unit = {},
    val onSelfieSetup: (SelfieSetup) -> Unit = {},
    val onOpenPrompt: (AppPromptKind) -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Image generation. */
@Composable
fun PictureSettingsScreen(
    onBack: () -> Unit,
    onOpenProfile: (String?) -> Unit,
    onOpenPrompt: (AppPromptKind) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: PictureSettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_START) { viewModel.loadPrompts() }
    PictureSettingsContent(
        uiState = uiState,
        actions = PictureSettingsActions(
            onBack = onBack,
            onOpenProfile = onOpenProfile,
            onSelfieSetup = viewModel::setSelfieSetup,
            onOpenPrompt = onOpenPrompt,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

@Composable
fun PictureSettingsContent(uiState: PictureSettingsUiState, actions: PictureSettingsActions, modifier: Modifier = Modifier) {
    VoicePage(title = stringResource(R.string.pictures_title), onBack = actions.onBack, modifier = modifier) {
        when (uiState) {
            PictureSettingsUiState.Loading -> VoiceLoading()
            is PictureSettingsUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is PictureSettingsUiState.Content -> when {
                !uiState.settings.isSupported -> OnlyText(stringResource(R.string.pictures_too_old))
                uiState.settings.isNewer -> OnlyText(stringResource(R.string.app_prompt_newer))
                else -> Settings(uiState, actions)
            }
        }
    }
}

@Composable
private fun OnlyText(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(16.dp))

@Composable
private fun Settings(state: PictureSettingsUiState.Content, actions: PictureSettingsActions) {
    val settings = state.settings
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
        SettingsGroupHeader(
            text = stringResource(R.string.pictures_profiles),
            first = true,
            info = { InfoIcon(label = stringResource(R.string.pictures_info_profile), onClick = { showsInfo = true }) }
        )
        settings.profiles.forEach { profile ->
            PictureProfileCard(
                profile = profile,
                isDefault = profile.id == settings.defaultId,
                onOpen = { actions.onOpenProfile(profile.id) },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            )
        }
        if (settings.hasRoom) {
            TextButton(onClick = { actions.onOpenProfile(null) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                Text(stringResource(R.string.pictures_new_profile))
            }
        }
        SelfieSetupChoice(state, actions.onSelfieSetup)
        Prompts(state.editedPrompts, actions.onOpenPrompt)
    }
    if (showsInfo) PictureInfoSheet(PictureInfo.Profile, onDismiss = { showsInfo = false })
}

@Composable
private fun SelfieSetupChoice(state: PictureSettingsUiState.Content, onPick: (SelfieSetup) -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.pictures_who_sets_up))
    state.problem?.let {
        ErrorLine(
            stringResource(if (it == PictureChange.Newer) R.string.app_prompt_newer else R.string.voice_save_failed),
            modifier = Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
    }
    Column(modifier = Modifier.selectableGroup()) {
        SelfieSetup.entries.forEach { setup ->
            RadioRow(
                name = stringResource(setup.nameRes),
                detail = stringResource(setup.detailRes),
                selected = setup == state.setup,
                enabled = state.savingSetup == null,
                onPick = { onPick(setup) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }
}

/** The three prompts, each opening its editor. [edited]: those the user changed; null: not known yet. */
@Composable
private fun Prompts(edited: Set<AppPromptKind>?, onOpen: (AppPromptKind) -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.pictures_prompts))
    AppPromptKind.entries.filter { it.set == AppPromptSet.Pictures }.forEach { kind ->
        val state = edited?.let { stringResource(if (kind in it) R.string.app_prompts_edited else R.string.app_prompts_original) }
        ValueRow(
            title = stringResource(kind.nameRes()),
            value = listOfNotNull(stringResource(kind.detailRes()), state).joinToString(" · "),
            onClick = { onOpen(kind) }
        )
    }
}

private fun AppPromptKind.detailRes(): Int = when (this) {
    AppPromptKind.Selfie -> R.string.picture_prompt_selfie_detail
    AppPromptKind.ScenePicture -> R.string.picture_prompt_scene_detail
    else -> R.string.picture_prompt_moment_detail
}

private val SelfieSetup.nameRes: Int
    get() = when (this) {
        SelfieSetup.ChatAi -> R.string.pictures_setup_ai
        SelfieSetup.ChatAiChecked -> R.string.pictures_setup_check
        SelfieSetup.Myself -> R.string.pictures_setup_me
    }

private val SelfieSetup.detailRes: Int
    get() = when (this) {
        SelfieSetup.ChatAi -> R.string.pictures_setup_ai_detail
        SelfieSetup.ChatAiChecked -> R.string.pictures_setup_check_detail
        SelfieSetup.Myself -> R.string.pictures_setup_me_detail
    }

private val previewSettings = PictureSettings(
    profiles = listOf(
        PictureProfile("a", "OpenRouter", PictureService.OpenRouter, PictureModel("a", "Seedream 4.5", takesPortrait = true)),
        PictureProfile("b", "Fast", PictureService.OpenRouter, PictureModel("b", "Gemini 3.1 Flash Image", takesPortrait = true))
    ),
    defaultId = "a"
)

@Preview(name = "Profiles · light", showBackground = true)
@Preview(name = "Profiles · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureSettingsPreview() = TravelingTavernTheme {
    PictureSettingsContent(PictureSettingsUiState.Content(previewSettings, editedPrompts = setOf(AppPromptKind.Selfie)), PictureSettingsActions())
}

@Preview(name = "Too old", showBackground = true)
@Composable
private fun PictureSettingsTooOldPreview() = TravelingTavernTheme {
    PictureSettingsContent(PictureSettingsUiState.Content(PictureSettings(isSupported = false)), PictureSettingsActions())
}
