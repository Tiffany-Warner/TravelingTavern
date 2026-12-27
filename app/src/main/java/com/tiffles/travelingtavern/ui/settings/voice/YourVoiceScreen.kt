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
import com.tiffles.travelingtavern.ui.settings.voice.components.Hint
import com.tiffles.travelingtavern.ui.settings.voice.components.InUseLine
import com.tiffles.travelingtavern.ui.settings.voice.components.KeyField
import com.tiffles.travelingtavern.ui.settings.voice.components.LabelWithInfo
import com.tiffles.travelingtavern.ui.settings.voice.components.PickField
import com.tiffles.travelingtavern.ui.settings.voice.components.SourceChips
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfo
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceInfoSheet
import com.tiffles.travelingtavern.ui.settings.voice.components.WhoHearsYouSheet
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Your voice page's taps, grouped so previews and tests stay readable. */
data class YourVoiceActions(
    val onBack: () -> Unit = {},
    val onShow: (VoiceSource) -> Unit = {},
    val onUseThisPhone: () -> Unit = {},
    val onPick: (TextService) -> Unit = {},
    val onUseService: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice → Your voice. Closes once This phone or the service is in use. */
@Composable
fun YourVoiceScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: YourVoiceViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(viewModel) { viewModel.saved.collect { currentOnBack() } }
    YourVoiceContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        actions = YourVoiceActions(
            onBack = onBack,
            onShow = viewModel::show,
            onUseThisPhone = viewModel::useThisPhone,
            onPick = viewModel::pickService,
            onUseService = viewModel::useService,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

/** [keyField]: what is typed as the API key; it belongs to the ViewModel. */
@Composable
fun YourVoiceContent(
    uiState: YourVoiceUiState,
    keyField: TextFieldState,
    actions: YourVoiceActions,
    modifier: Modifier = Modifier
) {
    VoicePage(
        title = stringResource(R.string.voice_yours_title),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState is YourVoiceUiState.Content) UseBar(uiState, keyField, actions) }
    ) {
        when (uiState) {
            YourVoiceUiState.Loading -> VoiceLoading()
            is YourVoiceUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is YourVoiceUiState.Content -> Choices(uiState, keyField, actions)
        }
    }
}

/** The button that saves what is shown. This phone has none once it is in use. */
@Composable
private fun UseBar(state: YourVoiceUiState.Content, keyField: TextFieldState, actions: YourVoiceActions) {
    val isPhone = state.shown == VoiceSource.ThisPhone
    if (isPhone && state.isInUse && !state.isSaving) return
    FormBottomBar {
        state.problem?.let {
            ErrorLine(stringResource(it.textRes()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        Button(
            onClick = if (isPhone) actions.onUseThisPhone else actions.onUseService,
            enabled = if (isPhone) !state.isSaving else state.canUse(hasTypedKey = keyField.text.isNotBlank()),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            if (state.isSaving) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
            Text(stringResource(if (isPhone) R.string.voice_use_this_phone else R.string.voice_yours_use))
        }
    }
}

@Composable
private fun Choices(state: YourVoiceUiState.Content, keyField: TextFieldState, actions: YourVoiceActions) {
    var showsWhoHears by rememberSaveable { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        SourceChips(listOf(VoiceSource.ThisPhone, VoiceSource.Service), state.shown, enabled = !state.isSaving, onShow = actions.onShow)
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            val isPhone = state.shown == VoiceSource.ThisPhone
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Hint(stringResource(if (isPhone) R.string.voice_yours_phone_detail else R.string.voice_yours_service_detail))
                if (state.isInUse) InUseLine()
            }
            if (!isPhone) ServiceFields(state, keyField, actions.onPick)
            LabelWithInfo(stringResource(R.string.voice_info_yours), stringResource(R.string.voice_info_yours), onInfo = { showsWhoHears = true })
        }
    }
    if (showsWhoHears) WhoHearsYouSheet(onDismiss = { showsWhoHears = false })
}

@Composable
private fun ServiceFields(state: YourVoiceUiState.Content, keyField: TextFieldState, onPick: (TextService) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    var showsInfo by rememberSaveable { mutableStateOf(false) }
    PickField(
        label = stringResource(R.string.voice_service_label),
        value = state.service?.let { stringResource(it.nameRes()) },
        placeholder = stringResource(R.string.voice_service_choose),
        enabled = !state.isSaving,
        onClick = { isChoosing = true }
    )
    if (state.service != null) KeyField(keyField, state.hasSavedKey, enabled = !state.isSaving, onInfo = { showsInfo = true })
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
        val info = if (state.service == TextService.ElevenLabs) VoiceServiceInfo.ElevenLabsKey else VoiceServiceInfo.SharedKey
        VoiceServiceInfoSheet(info, onDismiss = { showsInfo = false })
    }
}

@Preview(name = "Your voice · light", showBackground = true)
@Preview(name = "Your voice · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun YourVoicePreview() = TravelingTavernTheme {
    YourVoiceContent(
        YourVoiceUiState.Content(VoiceSource.Service, TextService.ElevenLabs, TextService.ElevenLabs, hasSavedKey = true),
        TextFieldState(),
        YourVoiceActions()
    )
}

@Preview(name = "Your voice · not saved", showBackground = true)
@Composable
private fun YourVoiceNotSavedPreview() = TravelingTavernTheme {
    YourVoiceContent(
        YourVoiceUiState.Content(VoiceSource.ThisPhone, TextService.Groq, problem = VoiceSaveProblem.Failed), TextFieldState(), YourVoiceActions()
    )
}
