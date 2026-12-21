package com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.SidePromptList
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PageSide
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.failure
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Something for the side prompt list to do once. */
sealed interface SidePromptsEvent {
    data object Failed : SidePromptsEvent
}

sealed interface SidePromptsUiState {
    data object Loading : SidePromptsUiState

    /** The SillyTavern page is on an error page (unreachable, login failed…): the usual banner with Retry. */
    data class ServerError(val error: PageError) : SidePromptsUiState

    /** Memory Books is off or not installed. */
    data object Off : SidePromptsUiState

    /** No answer, or SillyTavern reported an error: Retry. */
    data object LoadFailed : SidePromptsUiState

    /** Memory Books' side prompt file can't be read or isn't its shape: edit in full SillyTavern. */
    data object Unreadable : SidePromptsUiState

    /**
     * [switching]: a switch being saved, the prompt's key and the state asked for (shown until the
     * answer). [working]: a change is being saved. [reset]: Memory Books reset its side prompts and
     * the phone has a copy; [confirmRestore]: its Restore asks first.
     */
    data class Ready(
        val list: SidePromptList,
        val switching: Pair<String, Boolean>? = null,
        val working: Boolean = false,
        val reset: PromptResetNotice? = null,
        val confirmRestore: Boolean = false
    ) : SidePromptsUiState {
        /** On or off as the row shows it: the state asked for while its switch saves. */
        fun shownEnabled(prompt: SidePrompt): Boolean = switching?.takeIf { it.first == prompt.key }?.second ?: prompt.enabled

        /** A switch can change now: a Memory Books version the app may write, and nothing else saving. */
        val canSwitch: Boolean get() = list.writable && !working
    }
}

/**
 * Settings → Memory Books → Side prompts: Memory Books' side prompts, when each runs, and a switch
 * on each that runs by itself. A switch saves at once; one that doesn't save is read again. Every
 * change is read again from SillyTavern.
 */
@HiltViewModel
class SidePromptsViewModel @Inject constructor(
    private val repository: MemoryBooksSettingsRepository,
    memoryBooks: MemoryBooksRepository,
    private val page: PageRepository
) : ViewModel() {

    private enum class Load { Loading, Failed, Unreadable, Done }

    private data class Local(
        val load: Load = Load.Loading,
        val switching: Pair<String, Boolean>? = null,
        val working: Boolean = false,
        val confirmRestore: Boolean = false
    )

    private val local = MutableStateFlow(Local())
    private val _events = Channel<SidePromptsEvent>(Channel.BUFFERED)
    val events: Flow<SidePromptsEvent> = _events.receiveAsFlow()

    /** The page reload after a side prompt save, shown under the list until it is done. */
    val reload: StateFlow<PromptReload> = repository.promptReload

    val uiState: StateFlow<SidePromptsUiState> =
        combine(memoryBooks.available, repository.latestSidePrompts, local, repository.sidePromptReset, combine(reload, memoryBooks.availability, page.pageState, ::PageSide)) { on, list, state, reset, side ->
            when {
                side.page is PageState.Error -> SidePromptsUiState.ServerError(side.page.error)
                // A page reload (after a save or any other) drops Memory Books for a moment; it isn't off.
                !on && (side.reloading == PromptReload.Reloading || side.reloading == PromptReload.NextLoad || side.availability == MemoryBooksAvailability.Checking) -> SidePromptsUiState.Loading
                !on -> SidePromptsUiState.Off
                state.load == Load.Failed -> SidePromptsUiState.LoadFailed
                state.load == Load.Unreadable -> SidePromptsUiState.Unreadable
                state.load == Load.Loading || list == null -> SidePromptsUiState.Loading
                else -> SidePromptsUiState.Ready(list, state.switching, state.working, reset, state.confirmRestore && reset != null)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SidePromptsUiState.Loading)

    init {
        // Read on open and again each time Memory Books comes back (a page reload may bring changes).
        viewModelScope.launch { memoryBooks.available.filter { it }.collect { load() } }
    }

    fun retry() = load()

    /** Reloads the SillyTavern page from the error banner. */
    fun retryPage() = page.retry()

    private fun load() {
        local.update { it.copy(load = Load.Loading) }
        viewModelScope.launch {
            val read = repository.sidePrompts()
            local.update { it.copy(load = read.toLoad()) }
        }
    }

    private fun Result<*>.toLoad(): Load = when {
        isSuccess -> Load.Done
        failure() == MemoryBooksFailure.Unreadable -> Load.Unreadable
        else -> Load.Failed
    }

    /** Turns [prompt] on or off; only one that runs by itself, one change at a time. */
    fun setEnabled(prompt: SidePrompt, enabled: Boolean) {
        if (!prompt.canSwitch) return
        change(switching = prompt.key to enabled) { repository.setSidePromptEnabled(prompt.key, enabled) }
    }

    /** Restore on the reset banner: asks first. */
    fun askRestore() = local.update { it.copy(confirmRestore = true) }

    fun cancelRestore() = local.update { it.copy(confirmRestore = false) }

    /** Writes the phone's copy back over the reset file; the page then reloads as after any save. */
    fun restore() = change { repository.restoreSidePrompts().also { local.update { it.copy(confirmRestore = false) } } }

    /** Keeps the reset file: it becomes the phone's copy and the banner goes. */
    fun dismissReset() {
        viewModelScope.launch { repository.dismissSidePromptReset() }
    }

    private fun change(switching: Pair<String, Boolean>? = null, save: suspend () -> Result<*>) {
        if (local.value.working) return
        local.update { it.copy(working = true, switching = switching) }
        viewModelScope.launch {
            val result = save()
            local.update { it.copy(working = false, switching = null) }
            if (result.isFailure) {
                // Refused or failed: the list is read again either way, so every switch shows SillyTavern's state.
                // A file that can no longer be read shows the can't-read screen instead of a notice.
                if (repository.sidePrompts().toLoad() == Load.Unreadable) {
                    local.update { it.copy(load = Load.Unreadable) }
                } else {
                    _events.send(SidePromptsEvent.Failed)
                }
            }
        }
    }
}
