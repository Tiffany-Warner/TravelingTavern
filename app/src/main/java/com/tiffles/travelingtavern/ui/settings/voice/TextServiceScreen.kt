package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.ui.components.Choice
import com.tiffles.travelingtavern.ui.components.ChoiceSheet
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.settings.voice.components.KeyField
import com.tiffles.travelingtavern.ui.settings.voice.components.PickField
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfo
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfoSheet
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Your voice notes page's taps, grouped so previews and tests stay readable. */
data class TextServiceActions(
    val onBack: () -> Unit = {},
    val onPick: (TextService) -> Unit = {},
    val onUse: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice → Your voice notes → A voice service. Closes once the service is in use. */
@Composable
fun TextServiceScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: TextServiceViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(viewModel) { viewModel.saved.collect { currentOnBack() } }
    TextServiceContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        actions = TextServiceActions(
            onBack = onBack,
            onPick = viewModel::pickService,
            onUse = viewModel::use,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

/** [keyField]: what is typed as the API key; it belongs to the ViewModel. */
@Composable
fun TextServiceContent(
    uiState: TextServiceUiState,
    keyField: TextFieldState,
    actions: TextServiceActions,
    modifier: Modifier = Modifier
) {
    VoicePage(
        title = stringResource(R.string.voice_group_yours),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState is TextServiceUiState.Content) UseBar(uiState, keyField, actions.onUse) }
    ) {
        when (uiState) {
            TextServiceUiState.Loading -> VoiceLoading()
            is TextServiceUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is TextServiceUiState.Content -> Fields(uiState, keyField, actions.onPick)
        }
    }
}

@Composable
private fun UseBar(state: TextServiceUiState.Content, keyField: TextFieldState, onUse: () -> Unit) = FormBottomBar {
    state.problem?.let {
        ErrorLine(stringResource(it.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
    Button(
        onClick = onUse,
        enabled = state.canUse(hasTypedKey = keyField.text.isNotBlank()),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        if (state.isSaving) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.voice_yours_use))
    }
}

@Composable
private fun Fields(state: TextServiceUiState.Content, keyField: TextFieldState, onPick: (TextService) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)
    ) {
        Text(
            stringResource(R.string.voice_yours_page_detail),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        PickField(
            label = stringResource(R.string.voice_service_label),
            value = state.service?.let { stringResource(it.nameRes()) },
            placeholder = stringResource(R.string.voice_service_choose),
            enabled = !state.isSaving,
            onClick = { isChoosing = true }
        )
        if (state.service != null) KeyField(keyField, state.hasSavedKey, enabled = !state.isSaving, onInfo = { showsInfo = true })
    }
    if (isChoosing) {
        ChoiceSheet(
            title = stringResource(R.string.voice_service_label),
            choices = TextService.offered.map { Choice(it, stringResource(it.nameRes())) },
            selected = state.service,
            onPick = {
                isChoosing = false
                onPick(it)
            },
            onDismiss = { isChoosing = false }
        )
    }
    if (showsInfo) {
        val info = if (state.service?.sharesKeyWithChats == true) VoiceServiceInfo.SharedKey else VoiceServiceInfo.Key
        VoiceServiceInfoSheet(info, onDismiss = { showsInfo = false })
    }
}

@Preview(name = "Your voice notes · light", showBackground = true)
@Preview(name = "Your voice notes · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun TextServicePreview() = TravelingTavernTheme {
    TextServiceContent(TextServiceUiState.Content(TextService.ElevenLabs, hasSavedKey = true), TextFieldState(), TextServiceActions())
}

@Preview(name = "Your voice notes · not saved", showBackground = true)
@Composable
private fun TextServiceNotSavedPreview() = TravelingTavernTheme {
    TextServiceContent(TextServiceUiState.Content(TextService.Groq, problem = VoiceSaveProblem.Failed), TextFieldState(), TextServiceActions())
}
