package com.tiffles.travelingtavern.ui.apiconnections.models

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiActionOutcome
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface ApiModelsUiState {
    data object Loading : ApiModelsUiState

    /** SillyTavern has no list loaded for its selected setup (or didn't answer). */
    data object LoadFailed : ApiModelsUiState

    /**
     * [models] match [query] (name or id, any case). [selectedId] is SillyTavern's current model.
     * [saving]: a pick is on its way; [generating]: a reply runs, so picks wait.
     */
    data class Content(
        val models: List<ApiModel>,
        val query: String = "",
        val selectedId: String? = null,
        val saving: Boolean = false,
        val generating: Boolean = false,
        val pickFailed: Boolean = false
    ) : ApiModelsUiState {
        val canPick: Boolean get() = !saving && !generating
    }
}

sealed interface ApiModelsEvent {
    data object Close : ApiModelsEvent
}

private data class ModelsLocal(
    val models: List<ApiModel>? = null,
    val loadFailed: Boolean = false,
    val query: String = "",
    val saving: Boolean = false,
    val pickFailed: Boolean = false
)

/**
 * The model list: SillyTavern's own options for its selected setup, searchable. A tap
 * picks the model through SillyTavern and closes the list.
 */
@HiltViewModel
class ApiModelsViewModel @Inject constructor(
    private val repository: ApiConnectionRepository
) : ViewModel() {

    private val local = MutableStateFlow(ModelsLocal())

    private val _events = Channel<ApiModelsEvent>(Channel.BUFFERED)
    val events: Flow<ApiModelsEvent> = _events.receiveAsFlow()

    val uiState: StateFlow<ApiModelsUiState> =
        combine(local, repository.connection, repository.generating) { state, connection, generating ->
            val models = state.models
            when {
                state.loadFailed -> ApiModelsUiState.LoadFailed
                models == null -> ApiModelsUiState.Loading
                else -> ApiModelsUiState.Content(
                    models = models.filter { it.matches(state.query) },
                    query = state.query,
                    selectedId = connection?.model,
                    saving = state.saving,
                    generating = generating,
                    pickFailed = state.pickFailed
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ApiModelsUiState.Loading)

    init {
        load()
    }

    fun retry() = load()

    fun setQuery(query: String) = local.update { it.copy(query = query) }

    fun pick(id: String) {
        val content = uiState.value as? ApiModelsUiState.Content ?: return
        if (!content.canPick) return
        local.update { it.copy(saving = true, pickFailed = false) }
        viewModelScope.launch {
            when (repository.setModel(id)) {
                ApiActionOutcome.Done -> _events.send(ApiModelsEvent.Close)
                ApiActionOutcome.Failed -> local.update { it.copy(saving = false, pickFailed = true) }
                // The parked scrim already says why.
                ApiActionOutcome.Refused -> local.update { it.copy(saving = false) }
            }
        }
    }

    private fun load() {
        local.update { it.copy(models = null, loadFailed = false) }
        viewModelScope.launch {
            repository.models()
                .onSuccess { models -> local.update { it.copy(models = models) } }
                .onFailure { local.update { it.copy(loadFailed = true) } }
        }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

private fun ApiModel.matches(query: String): Boolean =
    query.isBlank() || name.contains(query.trim(), ignoreCase = true) || id.contains(query.trim(), ignoreCase = true)
