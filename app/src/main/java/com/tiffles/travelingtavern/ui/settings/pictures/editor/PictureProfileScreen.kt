package com.tiffles.travelingtavern.ui.settings.pictures.editor

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteDialog
import com.tiffles.travelingtavern.ui.components.dialogs.DiscardChangesDialog
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfo
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfoSheet
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureServiceSheet
import com.tiffles.travelingtavern.ui.settings.voice.components.Hint
import com.tiffles.travelingtavern.ui.settings.voice.components.KeyField
import com.tiffles.travelingtavern.ui.settings.voice.components.Label
import com.tiffles.travelingtavern.ui.settings.voice.components.OkLine
import com.tiffles.travelingtavern.ui.settings.voice.components.PickField
import com.tiffles.travelingtavern.ui.settings.voice.components.TypeField
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The profile editor's taps, grouped so previews and tests stay readable. */
data class PictureProfileActions(
    val onBack: () -> Unit = {},
    val onName: (String) -> Unit = {},
    val onService: (PictureService) -> Unit = {},
    val onOpenModels: (PictureService) -> Unit = {},
    val onShape: (PictureShape) -> Unit = {},
    val onStyle: (String) -> Unit = {},
    /** With a connection profile's id, or null for the chat's AI. */
    val onDescriber: (String?) -> Unit = {},
    val onSave: () -> Unit = {},
    val onUseByDefault: () -> Unit = {},
    val onDuplicate: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onConfirmDelete: () -> Unit = {},
    val onDiscard: () -> Unit = {},
    val onCloseDialog: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Image generation → a profile, or a new one. Closes once it is saved or deleted. */
@Composable
fun PictureProfileScreen(
    onBack: () -> Unit,
    onOpenModels: (PictureService) -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: PictureProfileViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    BackHandler(onBack = viewModel::back)
    LaunchedEffect(viewModel) { viewModel.closed.collect { currentOnBack() } }
    PictureProfileContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        actions = PictureProfileActions(
            onBack = viewModel::back,
            onName = viewModel::setName,
            onService = viewModel::pickService,
            onOpenModels = onOpenModels,
            onShape = viewModel::setShape,
            onStyle = viewModel::setStyle,
            onDescriber = viewModel::setDescriber,
            onSave = viewModel::save,
            onUseByDefault = viewModel::useByDefault,
            onDuplicate = viewModel::duplicate,
            onDelete = viewModel::askToDelete,
            onConfirmDelete = viewModel::delete,
            onDiscard = viewModel::discard,
            onCloseDialog = viewModel::closeDialog,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

/** [keyField]: what is typed as the API key; it belongs to the ViewModel. */
@Composable
fun PictureProfileContent(
    uiState: PictureProfileUiState,
    keyField: TextFieldState,
    actions: PictureProfileActions,
    modifier: Modifier = Modifier
) {
    val content = uiState as? PictureProfileUiState.Content
    VoicePage(
        title = stringResource(R.string.picture_profile_title),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { content?.let { SaveBar(it, keyField, actions.onSave) } },
        actions = { if (content?.isSaved == true) ProfileMenu(content, actions) }
    ) {
        when (uiState) {
            PictureProfileUiState.Loading -> VoiceLoading()
            is PictureProfileUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is PictureProfileUiState.Content -> Fields(uiState, keyField, actions)
        }
    }
    content?.let { ProfileDialogs(it, actions) }
}

@Composable
private fun ProfileMenu(state: PictureProfileUiState.Content, actions: PictureProfileActions) {
    var isOpen by remember { mutableStateOf(false) }

    @Composable
    fun Item(@StringRes text: Int, onClick: () -> Unit, color: Color = Color.Unspecified) = DropdownMenuItem(
        text = { Text(stringResource(text), color = color) },
        onClick = {
            isOpen = false
            onClick()
        }
    )
    Box {
        IconButton(onClick = { isOpen = true }, enabled = !state.isWorking) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.picture_profile_more))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            if (!state.isDefault) Item(R.string.picture_profile_use_by_default, actions.onUseByDefault)
            if (state.canDuplicate) Item(R.string.picture_profile_duplicate, actions.onDuplicate)
            Item(R.string.picture_profile_delete, actions.onDelete, MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun SaveBar(state: PictureProfileUiState.Content, keyField: TextFieldState, onSave: () -> Unit) = FormBottomBar {
    state.problem?.let {
        ErrorLine(stringResource(it.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Button(
        onClick = onSave,
        enabled = state.canSave(hasTypedKey = keyField.text.isNotBlank()),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        if (state.isWorking) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.voice_save))
    }
}

/** The fields. Before a service is picked there are only the name and the service. */
@Composable
private fun Fields(state: PictureProfileUiState.Content, keyField: TextFieldState, actions: PictureProfileActions) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    var info by rememberSaveable { mutableStateOf<PictureInfo?>(null) }
    val isEnabled = !state.isWorking
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        TypeField(
            label = stringResource(R.string.picture_profile_name),
            value = state.draft.name,
            onValueChange = actions.onName,
            placeholder = "",
            enabled = isEnabled,
            isError = state.problem == PictureProfileProblem.NameTaken
        )
        PickField(
            label = stringResource(R.string.voice_service_label),
            value = state.draft.service?.title,
            placeholder = stringResource(R.string.voice_service_choose),
            enabled = isEnabled,
            onClick = { isChoosing = true }
        )
        state.draft.service?.let { service ->
            if (service.hasModels) {
                KeyField(keyField, state.hasSavedKey, isEnabled, onInfo = { info = PictureInfo.Key })
                ModelField(state.draft.model, isEnabled, onOpen = { actions.onOpenModels(service) })
                ShapeChips(state.draft.shape, isEnabled, actions.onShape)
                StyleField(state.draft.style, isEnabled, actions.onStyle, onInfo = { info = PictureInfo.Style })
            }
            DescriberField(state, isEnabled, actions.onDescriber, onInfo = { info = PictureInfo.Describer })
            if (!service.hasModels) FullSillyTavernSetup(isEnabled, actions.serverError.onOpenFullSillyTavern)
        }
    }
    if (isChoosing) {
        PictureServiceSheet(
            onPick = {
                isChoosing = false
                actions.onService(it)
            },
            onDismiss = { isChoosing = false }
        )
    }
    info?.let { PictureInfoSheet(it, onDismiss = { info = null }) }
}

@Composable
private fun ModelField(model: PictureModel?, enabled: Boolean, onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PickField(
            label = stringResource(R.string.voice_model),
            value = model?.name,
            placeholder = stringResource(R.string.voice_model_choose),
            enabled = enabled,
            onClick = onOpen
        )
        when (model?.takesPortrait) {
            true -> OkLine(stringResource(R.string.picture_model_portrait))
            false -> Hint(stringResource(R.string.picture_model_words_detail))
            null -> Unit
        }
    }
}

@Composable
private fun ShapeChips(selected: PictureShape, enabled: Boolean, onPick: (PictureShape) -> Unit) {
    Column {
        Label(stringResource(R.string.picture_shape), hidden = false)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PictureShape.entries.forEach { shape ->
                FilterChip(
                    selected = shape == selected,
                    onClick = { onPick(shape) },
                    enabled = enabled,
                    label = { Text(stringResource(shape.labelRes())) }
                )
            }
        }
    }
}

@Composable
private fun StyleField(style: String, enabled: Boolean, onChange: (String) -> Unit, onInfo: () -> Unit) = TypeField(
    label = stringResource(R.string.picture_style),
    value = style,
    onValueChange = onChange,
    placeholder = stringResource(R.string.picture_style_example),
    enabled = enabled,
    infoLabel = stringResource(R.string.picture_style),
    onInfo = onInfo,
    detail = stringResource(R.string.picture_style_detail)
)

/** Who describes the moment before a selfie or the scene. One that is gone stays picked, with what to do about it. */
@Composable
private fun DescriberField(state: PictureProfileUiState.Content, enabled: Boolean, onPick: (String?) -> Unit, onInfo: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val chatAi = stringResource(R.string.picture_describer_chat_ai)
    val picked = state.draft.describer

    @Composable
    fun Item(name: String, id: String?) = DropdownMenuItem(
        text = { Text(name) },
        onClick = {
            isOpen = false
            onPick(id)
        }
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            PickField(
                label = stringResource(R.string.picture_describer),
                value = if (picked == null) chatAi else state.describers.firstOrNull { it.id == picked }?.name,
                placeholder = stringResource(R.string.picture_describer_choose),
                enabled = enabled,
                onClick = { isOpen = true },
                infoLabel = stringResource(R.string.picture_info_describer),
                onInfo = onInfo
            )
            DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
                Item(chatAi, null)
                state.describers.forEach { Item(it.name, it.id) }
            }
        }
        if (state.isDescriberGone) ErrorLine(stringResource(R.string.picture_describer_gone))
    }
}

/** Says where a profile without a model of its own is set up. */
@Composable
private fun FullSillyTavernSetup(enabled: Boolean, onOpen: () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Text(stringResource(R.string.picture_full_setup), style = MaterialTheme.typography.bodyMedium)
    SheetOutlinedButton(stringResource(R.string.picture_open_full), onClick = onOpen, enabled = enabled)
}

@Composable
private fun ProfileDialogs(state: PictureProfileUiState.Content, actions: PictureProfileActions) = when (state.dialog) {
    PictureProfileDialog.Delete -> ConfirmDeleteDialog(
        title = stringResource(R.string.picture_profile_delete_title),
        warning = null,
        message = stringResource(R.string.picture_profile_delete_message, state.savedName.orEmpty()),
        confirmLabel = stringResource(R.string.picture_profile_delete),
        onConfirm = actions.onConfirmDelete,
        onDismiss = actions.onCloseDialog
    )
    PictureProfileDialog.Discard -> DiscardChangesDialog(
        title = stringResource(R.string.discard_changes_title),
        onDiscard = actions.onDiscard,
        onKeepEditing = actions.onCloseDialog
    )
    null -> Unit
}

@StringRes
private fun PictureShape.labelRes(): Int = when (this) {
    PictureShape.Tall -> R.string.picture_shape_tall
    PictureShape.Square -> R.string.picture_shape_square
    PictureShape.Wide -> R.string.picture_shape_wide
}

@StringRes
private fun PictureProfileProblem.textRes(): Int = when (this) {
    PictureProfileProblem.NameTaken -> R.string.picture_profile_name_taken
    PictureProfileProblem.Newer -> R.string.app_prompt_newer
    PictureProfileProblem.Failed -> R.string.voice_save_failed
    PictureProfileProblem.NotDeleted -> R.string.picture_profile_not_deleted
}

private val previewState = PictureProfileUiState.Content(
    draft = PictureProfileDraft("Fast", PictureService.OpenRouter, PictureModel("a", "Gemini 3.1 Flash Image", takesPortrait = true)),
    savedName = "Fast",
    canDuplicate = true,
    hasSavedKey = true
)

@Composable
private fun ProfilePreview(state: PictureProfileUiState) =
    TravelingTavernTheme { PictureProfileContent(state, TextFieldState(), PictureProfileActions()) }

@Preview(name = "Profile · light", showBackground = true)
@Preview(name = "Profile · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureProfilePreview() = ProfilePreview(previewState)

@Preview(name = "New profile", showBackground = true)
@Composable
private fun NewPictureProfilePreview() = ProfilePreview(PictureProfileUiState.Content())

@Preview(name = "Full SillyTavern", showBackground = true)
@Composable
private fun FullSetupPreview() = ProfilePreview(
    PictureProfileUiState.Content(
        PictureProfileDraft("ComfyUI", PictureService.FullSillyTavern, describer = "b"),
        savedName = "ComfyUI",
        describers = listOf(MomentDescriber("a", "Cheap"))
    )
)

@Preview(name = "Delete", showBackground = true)
@Composable
private fun PictureProfileDeletePreview() = ProfilePreview(previewState.copy(dialog = PictureProfileDialog.Delete))
