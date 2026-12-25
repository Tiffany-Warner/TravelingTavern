package com.tiffles.travelingtavern.ui.settings.voice

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/**
 * Character voices: None, This phone or a voice service. None saves at once, This phone with its button, a service with
 * Connect, which tries it first. What was filled in and the chosen voices stay for later.
 */
@HiltViewModel
class CharacterVoicesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val voices: VoiceRepository,
    private val page: PageRepository
) : ViewModel() {

    /** The API key field. Not in the UI state or saved anywhere, and emptied by every Connect. */
    val keyField = TextFieldState()

    private val local = MutableStateFlow(restored())
    private var loading: Job? = null
    private var loadingModels: Job? = null
    private var connecting: Job? = null

    // A channel: the end of a save during a rotation waits for the screen.
    private val _saved = Channel<Unit>(Channel.BUFFERED)

    /** This phone or a service is in use now: back to the Voice page, which has the voices. */
    val saved: Flow<Unit> = _saved.receiveAsFlow()

    val uiState: StateFlow<CharacterVoicesUiState> =
        combine(page.pageState, voices.settings, local) { state, settings, local ->
            when {
                state is PageState.Error && local.connecting == null -> CharacterVoicesUiState.Error(state.error)
                settings == null -> CharacterVoicesUiState.Loading
                else -> contentOf(settings, local)
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), CharacterVoicesUiState.Loading)

    init {
        viewModelScope.launch {
            uiState.map { (it as? CharacterVoicesUiState.Content)?.service?.service }.distinctUntilChanged()
                .collect { if (it == VoiceService.OpenRouter && local.value.models !is VoiceModelsState.Loaded) loadModels() }
        }
    }

    fun retryPage() = page.retry()

    /** Asks for the phone's voices, also again when the user comes back from the phone's settings. */
    fun loadVoices() {
        if (loading?.isActive == true) return
        loading = viewModelScope.launch {
            local.update { if (it.phone == PhoneVoicesState.Failed) it.copy(phone = PhoneVoicesState.Loading) else it }
            val found = voices.loadPhoneVoices().fold(
                onSuccess = { if (it.hasPhoneLanguage) PhoneVoicesState.Ready else PhoneVoicesState.None },
                onFailure = { PhoneVoicesState.Failed }
            )
            local.update { it.copy(phone = found) }
        }
    }

    fun loadModels() {
        if (loadingModels?.isActive == true) return
        loadingModels = viewModelScope.launch {
            local.update { it.copy(models = VoiceModelsState.Loading) }
            val models = voices.loadModels().fold({ VoiceModelsState.Loaded(it) }, { VoiceModelsState.Failed })
            local.update { it.copy(models = models) }
        }
    }

    /** A tap on a chip. */
    fun show(source: VoiceSource) {
        if (local.value.isBusy) return
        edit { it.copy(shown = source) }
        if (source == VoiceSource.None && voices.service.value != VoiceService.None) save(VoiceService.None)
    }

    /** A service from the sheet. A key that was typed for another one goes. */
    fun pickService(service: VoiceService) {
        if (local.value.isBusy) return
        if (service != content()?.service?.service) keyField.clearText()
        edit { it.copy(picked = service) }
    }

    /** What was typed or picked in the fields. */
    fun changeForm(form: VoiceServiceForm) {
        if (!local.value.isBusy) edit { it.copy(form = form) }
    }

    fun useThisPhone() {
        if (!local.value.isBusy) save(VoiceService.ThisPhone)
    }

    fun connect() {
        val state = content()?.service ?: return
        val service = state.service ?: return
        val key = keyField.text.toString().trim()
        if (local.value.isBusy || !state.canConnect(key.isNotEmpty())) return
        keyField.clearText()
        // Kept, so what the page reports meanwhile doesn't change the fields.
        edit { it.copy(connecting = service, picked = service, form = state.form) }
        connecting = viewModelScope.launch {
            val result = voices.connect(service, state.form, key)
            local.update { it.copy(connecting = null, problem = problemOf(result, service)) }
            if (result == VoiceConnectResult.Connected) _saved.send(Unit)
        }
    }

    fun cancelConnect() {
        connecting?.cancel()
        local.update { it.copy(connecting = null) }
    }

    private fun problemOf(result: VoiceConnectResult, service: VoiceService): VoiceSaveProblem? = when (result) {
        VoiceConnectResult.Connected -> null
        VoiceConnectResult.Failed -> VoiceSaveProblem.NotConnected(service)
        VoiceConnectResult.NotLocal -> VoiceSaveProblem.NotLocal
        VoiceConnectResult.Newer -> VoiceSaveProblem.Newer
        VoiceConnectResult.NotSaved -> VoiceSaveProblem.Failed
    }

    private fun save(service: VoiceService) {
        local.update { it.copy(isSaving = true, problem = null) }
        viewModelScope.launch {
            val problem = when (voices.setService(service)) {
                VoiceServiceChange.Saved -> null
                VoiceServiceChange.Newer -> VoiceSaveProblem.Newer
                VoiceServiceChange.Failed -> VoiceSaveProblem.Failed
            }
            // None that wasn't saved goes back to what is in use; This phone stays open, with its button.
            val shown = VoiceSource.of(service).takeUnless { problem != null && service == VoiceService.None }
            edit { it.copy(isSaving = false, problem = problem, shown = shown) }
            if (problem == null && service == VoiceService.ThisPhone) _saved.send(Unit)
        }
    }

    private fun content(): CharacterVoicesUiState.Content? = uiState.value as? CharacterVoicesUiState.Content

    private fun contentOf(settings: VoiceSettings, local: LocalState): CharacterVoicesUiState.Content {
        val saved = settings.setup.service
        val service = local.picked ?: saved.takeIf { it.isOutsidePhone }
        val form = local.form ?: settings.setup.form
        return CharacterVoicesUiState.Content(
            shown = local.shown ?: VoiceSource.of(saved),
            saved = saved,
            phone = local.phone,
            service = VoiceServiceState(
                service = service,
                form = form,
                hasSavedKey = service != null && settings.hasKeyFor(service, form),
                models = local.models,
                isConnecting = local.connecting != null
            ),
            isSaving = local.isSaving,
            problem = local.problem
        )
    }

    /** A change by the user: what was wrong before no longer counts, and Android closing the app doesn't lose it. */
    private fun edit(change: (LocalState) -> LocalState) {
        local.update { change(it.copy(problem = null)) }
        val now = local.value
        savedStateHandle[KEY_SHOWN] = now.shown?.name
        savedStateHandle[KEY_PICKED] = now.picked?.name
        savedStateHandle[KEY_FORM] = now.form?.toStrings()
    }

    private fun restored() = LocalState(
        shown = savedStateHandle.get<String>(KEY_SHOWN)?.let(VoiceSource::valueOf),
        picked = savedStateHandle.get<String>(KEY_PICKED)?.let(VoiceService::valueOf),
        form = savedStateHandle.get<ArrayList<String>>(KEY_FORM)?.toForm()
    )

    private fun VoiceServiceForm.toStrings() =
        arrayListOf(quality.name, model, modelVoices, kokoroAddress, otherAddress, otherModel, otherVoices)

    private fun List<String>.toForm() = VoiceServiceForm(
        quality = VoiceQuality.valueOf(this[0]),
        model = this[1],
        modelVoices = this[2],
        kokoroAddress = this[3],
        otherAddress = this[4],
        otherModel = this[5],
        otherVoices = this[6]
    )

    private data class LocalState(
        /** The chip the user tapped; null: the one in use. */
        val shown: VoiceSource? = null,
        /** The service the user picked; null: the one in use. */
        val picked: VoiceService? = null,
        /** The fields once the user changed one; null: as saved. */
        val form: VoiceServiceForm? = null,
        val phone: PhoneVoicesState = PhoneVoicesState.Loading,
        val models: VoiceModelsState = VoiceModelsState.Loading,
        val isSaving: Boolean = false,
        /** The service that is being tried. */
        val connecting: VoiceService? = null,
        val problem: VoiceSaveProblem? = null
    ) {
        val isBusy: Boolean get() = isSaving || connecting != null
    }

    private companion object {
        const val KEY_SHOWN = "shownVoices"
        const val KEY_PICKED = "pickedService"
        const val KEY_FORM = "voiceServiceForm"
        val STOP_TIMEOUT = 5.seconds
    }
}
