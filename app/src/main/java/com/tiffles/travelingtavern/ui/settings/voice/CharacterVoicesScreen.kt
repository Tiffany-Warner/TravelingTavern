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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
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
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.components.FormBottomBar
import com.tiffles.travelingtavern.ui.settings.voice.components.NoPhoneVoices
import com.tiffles.travelingtavern.ui.settings.voice.components.PhoneVoicesNotLoaded
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceLoading
import com.tiffles.travelingtavern.ui.settings.voice.components.VoicePage
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerError
import com.tiffles.travelingtavern.ui.settings.voice.components.VoiceServerErrorActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The Character voices page's taps, grouped so previews and tests stay readable. */
data class CharacterVoicesActions(
    val onBack: () -> Unit = {},
    val onShow: (VoiceService) -> Unit = {},
    val onUseThisPhone: () -> Unit = {},
    val onRetryVoices: () -> Unit = {},
    val serverError: VoiceServerErrorActions = VoiceServerErrorActions()
)

/** Settings → Voice → Character voices. Closes once This phone is in use. */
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
        actions = CharacterVoicesActions(
            onBack = onBack,
            onShow = viewModel::show,
            onUseThisPhone = viewModel::useThisPhone,
            onRetryVoices = viewModel::loadVoices,
            serverError = VoiceServerErrorActions(viewModel::retryPage, onOpenServerSettings, onOpenFullSillyTavern)
        )
    )
}

@Composable
fun CharacterVoicesContent(uiState: CharacterVoicesUiState, actions: CharacterVoicesActions, modifier: Modifier = Modifier) {
    VoicePage(
        title = stringResource(R.string.voice_characters_title),
        onBack = actions.onBack,
        modifier = modifier,
        bottomBar = { if (uiState is CharacterVoicesUiState.Content) SaveBar(uiState, actions.onUseThisPhone) }
    ) {
        when (uiState) {
            CharacterVoicesUiState.Loading -> VoiceLoading()
            is CharacterVoicesUiState.Error -> VoiceServerError(uiState.error, actions.serverError)
            is CharacterVoicesUiState.Content -> Choices(uiState, actions)
        }
    }
}

@Composable
private fun SaveBar(state: CharacterVoicesUiState.Content, onUseThisPhone: () -> Unit) {
    if (!state.offersThisPhone && state.problem == null) return
    FormBottomBar {
        state.problem?.let {
            val text = when (it) {
                VoiceSaveProblem.Failed -> R.string.voice_save_failed
                VoiceSaveProblem.Newer -> R.string.app_prompt_newer
            }
            ErrorLine(stringResource(text), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (state.offersThisPhone) {
            Button(onClick = onUseThisPhone, enabled = !state.isSaving, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(stringResource(R.string.voice_use_this_phone))
            }
        }
    }
}

@Composable
private fun Choices(state: CharacterVoicesUiState.Content, actions: CharacterVoicesActions) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        ServiceChips(state, actions.onShow)
        if (state.shown == VoiceService.None) {
            Detail(stringResource(R.string.voice_none_detail))
            return@Column
        }
        when (state.phone) {
            PhoneVoicesState.None -> NoPhoneVoices()
            PhoneVoicesState.Failed -> PhoneVoicesNotLoaded(actions.onRetryVoices)
            PhoneVoicesState.Loading, PhoneVoicesState.Ready -> Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Detail(stringResource(R.string.voice_phone_detail))
                Detail(stringResource(R.string.voice_phone_other_phones))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServiceChips(state: CharacterVoicesUiState.Content, onShow: (VoiceService) -> Unit) {
    FlowRow(
        modifier = Modifier.selectableGroup().padding(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VoiceService.entries.forEach { service ->
            val label = when (service) {
                VoiceService.None -> R.string.voice_none
                VoiceService.ThisPhone -> R.string.voice_this_phone
            }
            FilterChip(
                selected = state.shown == service,
                onClick = { onShow(service) },
                enabled = !state.isSaving,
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
            CharacterVoicesUiState.Content(VoiceService.ThisPhone, saved = VoiceService.None, phone = PhoneVoicesState.Ready),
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
                VoiceService.ThisPhone, saved = VoiceService.None, phone = PhoneVoicesState.Ready, problem = VoiceSaveProblem.Failed
            ),
            CharacterVoicesActions()
        )
    }
}
