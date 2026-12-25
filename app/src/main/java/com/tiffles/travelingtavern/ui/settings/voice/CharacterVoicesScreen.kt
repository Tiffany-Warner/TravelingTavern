package com.tiffles.travelingtavern.ui.settings.voice

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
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
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.components.SheetOutlinedButton
import com.tiffles.travelingtavern.ui.settings.voice.components.NoPhoneVoices
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceActions
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServiceFields
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicesNotLoaded
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Character voices page's taps, grouped so previews and tests stay readable. */
data class CharacterVoicesActions(
    val onBack: () -> Unit = {},
    val onShow: (VoiceSource) -> Unit = {},
    val onUseThisPhone: () -> Unit = {},
    val onRetryVoices: () -> Unit = {},
    val service: VoiceServiceActions = VoiceServiceActions(),
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice → Character voices. Closes once This phone or a voice service is in use. */
@Composable
fun CharacterVoicesScreen(
    onBack: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    viewModel: CharacterVoicesViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentOnBack by rememberUpdatedState(onBack)
    LaunchedEffect(viewModel) { viewModel.saved.collect { currentOnBack() } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.loadVoices() }
    CharacterVoicesContent(
        uiState = uiState,
        keyField = viewModel.keyField,
        actions = CharacterVoicesActions(
            onBack = onBack,
            onShow = viewModel::show,
            onUseThisPhone = viewModel::useThisPhone,
            onRetryVoices = viewModel::loadVoices,
            service = VoiceServiceActions(
                onPickService = viewModel::pickService,
                onChange = viewModel::changeForm,
                onRetryModels = viewModel::loadModels,
                onConnect = viewModel::connect,
                onCancel = viewModel::cancelConnect
            ),
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

/** [keyField]: what is typed as a service's API key; it belongs to the ViewModel. */
@Composable
fun CharacterVoicesContent(
    uiState: CharacterVoicesUiState,
    keyField: TextFieldState,
    actions: CharacterVoicesActions,
    modifier: Modifier = Modifier
) {
    VoicePage(
        title = stringResource(R.string.voice_characters_title),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState is CharacterVoicesUiState.Content) SaveBar(uiState, keyField, actions) }
    ) {
        when (uiState) {
            CharacterVoicesUiState.Loading -> VoiceLoading()
            is CharacterVoicesUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is CharacterVoicesUiState.Content -> Choices(uiState, keyField, actions)
        }
    }
}

@Composable
private fun SaveBar(state: CharacterVoicesUiState.Content, keyField: TextFieldState, actions: CharacterVoicesActions) {
    if (!state.offersThisPhone && !state.offersConnect && state.problem == null) return
    FormBottomBar {
        state.problem?.let {
            ErrorLine(stringResource(it.text()), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (state.offersThisPhone) {
            Button(onClick = actions.onUseThisPhone, enabled = !state.isBusy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.voice_use_this_phone))
            }
        }
        if (state.offersConnect) ConnectButton(state, keyField, actions.service)
    }
}

/** Connect; while it runs, that it does, and Cancel. */
@Composable
private fun ConnectButton(state: CharacterVoicesUiState.Content, keyField: TextFieldState, actions: VoiceServiceActions) {
    val isConnecting = state.service.isConnecting
    // Kokoro may take minutes at first, and a screen that turns off would end it.
    val awake = if (isConnecting) Modifier.keepScreenOn() else Modifier
    Button(
        onClick = actions.onConnect,
        enabled = !state.isBusy && state.service.canConnect(hasTypedKey = keyField.text.isNotBlank()),
        modifier = awake.fillMaxWidth().heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        if (isConnecting) CircularProgressIndicator(modifier = Modifier.padding(end = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Text(stringResource(if (isConnecting) R.string.voice_connecting else R.string.voice_connect))
    }
    if (isConnecting) SheetOutlinedButton(stringResource(R.string.voice_connect_cancel), actions.onCancel)
}

private fun VoiceSaveProblem.text(): Int = when (this) {
    VoiceSaveProblem.Failed -> R.string.voice_save_failed
    VoiceSaveProblem.Newer -> R.string.app_prompt_newer
    VoiceSaveProblem.NotLocal -> R.string.voice_kokoro_not_local
    is VoiceSaveProblem.NotConnected -> when (service) {
        VoiceService.Kokoro -> R.string.voice_check_kokoro
        VoiceService.Other -> R.string.voice_check_key_address
        else -> R.string.voice_check_key
    }
}

@Composable
private fun Choices(state: CharacterVoicesUiState.Content, keyField: TextFieldState, actions: CharacterVoicesActions) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        SourceChips(state, actions.onShow)
        when (state.shown) {
            VoiceSource.None -> Detail(stringResource(R.string.voice_none_detail))
            VoiceSource.ThisPhone -> ThisPhone(state.phone, actions.onRetryVoices)
            VoiceSource.Service -> Column(
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Detail(stringResource(R.string.voice_service_detail))
                VoiceServiceFields(state.service, keyField, actions.service)
            }
        }
    }
}

@Composable
private fun ThisPhone(phone: PhoneVoicesState, onRetry: () -> Unit) = when (phone) {
    PhoneVoicesState.None -> NoPhoneVoices()
    PhoneVoicesState.Failed -> VoicesNotLoaded(onRetry)
    PhoneVoicesState.Loading, PhoneVoicesState.Ready -> Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Detail(stringResource(R.string.voice_phone_detail))
        Detail(stringResource(R.string.voice_phone_other_phones))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceChips(state: CharacterVoicesUiState.Content, onShow: (VoiceSource) -> Unit) {
    FlowRow(
        modifier = Modifier.selectableGroup().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VoiceSource.entries.forEach { source ->
            val label = when (source) {
                VoiceSource.None -> R.string.voice_none
                VoiceSource.ThisPhone -> R.string.voice_this_phone
                VoiceSource.Service -> R.string.voice_service
            }
            FilterChip(
                selected = state.shown == source,
                onClick = { onShow(source) },
                enabled = !state.isBusy,
                label = { Text(stringResource(label)) }
            )
        }
    }
}

@Composable
private fun Detail(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Preview(name = "Character voices · light", showBackground = true)
@Preview(name = "Character voices · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterVoicesPreview() {
    TravelingTavernTheme {
        CharacterVoicesContent(
            CharacterVoicesUiState.Content(VoiceSource.ThisPhone, saved = VoiceService.None, phone = PhoneVoicesState.Ready),
            TextFieldState(),
            CharacterVoicesActions()
        )
    }
}

@Preview(name = "Character voices · not saved", showBackground = true)
@Composable
private fun CharacterVoicesNotSavedPreview() {
    TravelingTavernTheme {
        CharacterVoicesContent(
            CharacterVoicesUiState.Content(
                VoiceSource.ThisPhone, saved = VoiceService.None, phone = PhoneVoicesState.Ready, problem = VoiceSaveProblem.Failed
            ),
            TextFieldState(),
            CharacterVoicesActions()
        )
    }
}
