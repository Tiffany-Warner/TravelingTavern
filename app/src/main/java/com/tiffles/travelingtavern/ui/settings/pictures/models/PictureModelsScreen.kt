package com.tiffles.travelingtavern.ui.settings.pictures.models

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.InfoIcon
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.rememberSyncedState
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfo
import com.tiffles.travelingtavern.ui.settings.pictures.components.PictureInfoSheet
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileUiState
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileViewModel
import com.tiffles.travelingtavern.ui.settings.voice.components.RadioRow
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The model page's taps, grouped so previews and tests stay readable. */
data class PictureModelsActions(
    val onBack: () -> Unit = {},
    val onSearch: (String) -> Unit = {},
    val onPick: (String) -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSave: (PictureModel) -> Unit = {}
)

/** The models to pick one from, over the profile editor ([editor]), which gets it at Save. */
@Composable
fun PictureModelsScreen(onBack: () -> Unit, editor: PictureProfileViewModel, viewModel: PictureModelsViewModel = hiltViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val profile by editor.uiState.collectAsStateWithLifecycle()
    PictureModelsContent(
        uiState = uiState,
        currentId = (profile as? PictureProfileUiState.Content)?.draft?.model?.id,
        actions = PictureModelsActions(
            onBack = onBack,
            onSearch = viewModel::search,
            onPick = viewModel::pick,
            onRetry = viewModel::load,
            onSave = {
                editor.pickModel(viewModel.service, it)
                onBack()
            }
        )
    )
}

/** [currentId]: the model the profile has now. */
@Composable
fun PictureModelsContent(
    uiState: PictureModelsUiState,
    currentId: String?,
    actions: PictureModelsActions,
    modifier: Modifier = Modifier
) {
    VoicePage(
        title = stringResource(R.string.voice_model),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState is PictureModelsUiState.Content) SaveBar(uiState.selected(currentId), actions.onSave) }
    ) {
        when (uiState) {
            PictureModelsUiState.Loading -> VoiceLoading()
            PictureModelsUiState.Failed -> EmptyState(
                message = stringResource(R.string.voice_models_failed),
                actionLabel = stringResource(R.string.voice_retry),
                onAction = actions.onRetry
            )
            is PictureModelsUiState.Content -> Column(modifier = Modifier.fillMaxSize()) {
                SearchField(uiState.query, actions.onSearch)
                Models(uiState, uiState.selected(currentId)?.id, actions.onPick)
            }
        }
    }
}

@Composable
private fun SaveBar(selected: PictureModel?, onSave: (PictureModel) -> Unit) = FormBottomBar {
    Button(
        onClick = { selected?.let(onSave) },
        enabled = selected != null,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) { Text(stringResource(R.string.voice_save)) }
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit) = OutlinedTextField(
    state = rememberSyncedState(query, onSearch),
    placeholder = { Text(stringResource(R.string.picture_model_search)) },
    trailingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
    shape = MaterialTheme.shapes.medium,
    lineLimits = TextFieldLineLimits.SingleLine,
    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
)

@Composable
private fun Models(state: PictureModelsUiState.Content, selectedId: String?, onPick: (String) -> Unit) {
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        if (state.takingPortrait.isEmpty() && state.onlyWords.isEmpty()) {
            item { QuietLine(R.string.picture_model_nothing_found) }
        } else {
            modelGroup(R.string.picture_model_portrait, state.takingPortrait, selectedId, onPick, isFirst = true) {
                InfoIcon(label = stringResource(R.string.picture_info_portrait), onClick = { showsInfo = true })
            }
            modelGroup(R.string.picture_model_words, state.onlyWords, selectedId, onPick, isFirst = state.takingPortrait.isEmpty())
            item { QuietLine(R.string.picture_model_prices) }
        }
    }
    if (showsInfo) PictureInfoSheet(PictureInfo.Portrait, onDismiss = { showsInfo = false })
}

/** A header and its [models]; nothing when there are none. */
private fun LazyListScope.modelGroup(
    @StringRes title: Int,
    models: List<PictureModel>,
    selectedId: String?,
    onPick: (String) -> Unit,
    isFirst: Boolean,
    info: (@Composable () -> Unit)? = null
) {
    if (models.isEmpty()) return
    item { SettingsGroupHeader(text = stringResource(title), first = isFirst, info = info) }
    items(models, key = { it.id }) { model ->
        RadioRow(
            name = model.name,
            detail = model.id,
            selected = model.id == selectedId,
            enabled = true,
            onPick = { onPick(model.id) },
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun QuietLine(@StringRes text: Int) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(16.dp)
)

private val previewModels = listOf(
    PictureModel("google/gemini-3.1-flash-image", "Gemini 3.1 Flash Image", takesPortrait = true),
    PictureModel("bytedance-seed/seedream-4.5", "Seedream 4.5", takesPortrait = true),
    PictureModel("recraft/recraft-v2", "Recraft V2", takesPortrait = false)
)

@Preview(name = "Models · light", showBackground = true)
@Preview(name = "Models · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PictureModelsPreview() = TravelingTavernTheme {
    PictureModelsContent(PictureModelsUiState.Content(previewModels), "bytedance-seed/seedream-4.5", PictureModelsActions())
}

@Preview(name = "Not loaded", showBackground = true)
@Composable
private fun PictureModelsFailedPreview() = TravelingTavernTheme {
    PictureModelsContent(PictureModelsUiState.Failed, null, PictureModelsActions())
}
