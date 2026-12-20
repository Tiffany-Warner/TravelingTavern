package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRules
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What a profile card's ⋮ offers. */
enum class ProfileAction { MakeDefault, Duplicate, Delete }

sealed interface ProfilesUiState {
    data object Loading : ProfilesUiState

    /** Memory Books is off or not installed. */
    data object Off : ProfilesUiState

    data object LoadFailed : ProfilesUiState

    /**
     * [promptNames]: each summary prompt's name by key (empty when the prompt file can't be read).
     * [confirmDelete]: the profile whose Delete asks first. [working]: a change is being saved.
     */
    data class Ready(
        val setup: MemoryBooksSetup,
        val promptNames: Map<String, String> = emptyMap(),
        val confirmDelete: MemoryBooksProfile? = null,
        val working: Boolean = false
    ) : ProfilesUiState {
        fun actionsFor(profile: MemoryBooksProfile): List<ProfileAction> = profileActions(profile, setup)
    }
}

/**
 * Make default unless it is the default; Duplicate always; Delete by Memory Books' rules. None for a
 * profile without a key: every change checks the key, so the page would refuse them all.
 */
internal fun profileActions(profile: MemoryBooksProfile, setup: MemoryBooksSetup): List<ProfileAction> = buildList {
    if (!profile.canOpen) return@buildList
    if (!setup.isDefault(profile)) add(ProfileAction.MakeDefault)
    add(ProfileAction.Duplicate)
    if (ProfileRules.canDelete(profile, setup.profiles)) add(ProfileAction.Delete)
}

/** The editor finds a profile by its index and key; one without a key (Memory Books adds keys on load) can't open. */
internal val MemoryBooksProfile.canOpen: Boolean get() = key.isNotEmpty()

/**
 * Settings → Memory Books → Profiles: Memory Books' profiles, the default marked. Make default and
 * Delete (after its dialog) save at once; the list follows every save, here or in the editor.
 */
@HiltViewModel
class MemoryBooksProfilesViewModel @Inject constructor(
    private val repository: MemoryBooksSettingsRepository,
    memoryBooks: MemoryBooksRepository
) : ViewModel() {

    private data class Local(
        val loading: Boolean = true,
        val failed: Boolean = false,
        val confirmDelete: MemoryBooksProfile? = null,
        val working: Boolean = false
    )

    private val local = MutableStateFlow(Local())
    private val promptNames = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _actionFailed = Channel<Unit>(Channel.BUFFERED)

    /** One-shot: Make default or Delete didn't save. */
    val actionFailed: Flow<Unit> = _actionFailed.receiveAsFlow()

    val uiState: StateFlow<ProfilesUiState> =
        combine(memoryBooks.available, repository.latest, local, promptNames) { on, setup, state, names ->
            when {
                !on -> ProfilesUiState.Off
                state.failed -> ProfilesUiState.LoadFailed
                setup == null || state.loading -> ProfilesUiState.Loading
                else -> ProfilesUiState.Ready(setup, names, state.confirmDelete, state.working)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, ProfilesUiState.Loading)

    init {
        load()
    }

    fun retry() = load()

    private fun load() {
        local.update { it.copy(loading = true, failed = false) }
        viewModelScope.launch {
            val read = repository.setup()
            promptNames.value = repository.prompts().getOrNull()?.prompts?.associate { it.key to it.name }.orEmpty()
            local.update { it.copy(loading = false, failed = read.isFailure) }
        }
    }

    fun makeDefault(profile: MemoryBooksProfile) = change { repository.makeDefault(profile.ref) }

    fun requestDelete(profile: MemoryBooksProfile) = local.update { it.copy(confirmDelete = profile) }

    fun cancelDelete() = local.update { it.copy(confirmDelete = null) }

    fun delete() {
        val profile = local.value.confirmDelete ?: return
        change { repository.deleteProfile(profile.ref) }
    }

    private fun change(save: suspend () -> Result<MemoryBooksSetup>) {
        if (local.value.working) return
        local.update { it.copy(working = true) }
        viewModelScope.launch {
            val result = save()
            local.update { it.copy(working = false, confirmDelete = null) }
            // A profile that moved or went since it was read: the list is read again either way.
            if (result.isFailure) {
                repository.setup()
                _actionFailed.send(Unit)
            }
        }
    }
}
