package com.tiffles.travelingtavern.ui.settings.memorybooks.prompts

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksAvailability
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPromptList
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptReload
import com.tiffles.travelingtavern.domain.model.memorybooks.PromptResetNotice
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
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

/** The sheet open over the prompt list. */
sealed interface PromptsSheet {
    /** New prompt: which prompt it starts as a copy of. */
    data object StartFrom : PromptsSheet

    /** Which profile should use [prompt]. */
    data class UseIn(val prompt: MemoryPrompt) : PromptsSheet
}

/** Something for the list screen to do once. */
sealed interface PromptsEvent {
    /** A prompt was just made: open it in the editor. */
    data class OpenNew(val key: String) : PromptsEvent
    data object Failed : PromptsEvent
}

sealed interface PromptsUiState {
    data object Loading : PromptsUiState

    /** The SillyTavern page is on an error page (unreachable, login failed…): the usual banner with Retry. */
    data class ServerError(val error: PageError) : PromptsUiState

    /** Memory Books is off or not installed. */
    data object Off : PromptsUiState

    /** No answer, or SillyTavern reported an error: Retry. */
    data object LoadFailed : PromptsUiState

    /** Memory Books' prompt file can't be read or isn't its shape: edit in full SillyTavern. */
    data object Unreadable : PromptsUiState

    /**
     * [profiles]: the profiles whose prompt the app may set. [working]: a change is being saved.
     * [reset]: Memory Books reset its prompts and the phone has a copy; [confirmRestore]: its
     * Restore asks first.
     */
    data class Ready(
        val list: MemoryPromptList,
        val profiles: List<MemoryBooksProfile> = emptyList(),
        val sheet: PromptsSheet? = null,
        val confirm: PromptConfirm? = null,
        val working: Boolean = false,
        val reset: PromptResetNotice? = null,
        val confirmRestore: Boolean = false
    ) : PromptsUiState {
        fun actionsFor(prompt: MemoryPrompt): List<PromptAction> = promptActions(prompt, list.writable)

        /** The prompts a new one can start from: those whose text the app has. */
        val startFrom: List<MemoryPrompt> get() = list.prompts.filter { it.inFile }
    }
}

/**
 * Settings → Memory Books → Memory prompts: Memory Books' summary prompts with the profiles using
 * each. Duplicate and New prompt make a copy and open it; Delete and Reset to original ask first;
 * Use in a profile sets a profile's prompt. Every change is read again from SillyTavern.
 */
@HiltViewModel
class MemoryPromptsViewModel @Inject constructor(
    private val repository: MemoryBooksSettingsRepository,
    memoryBooks: MemoryBooksRepository,
    private val page: PageRepository
) : ViewModel() {

    private sealed interface Load {
        data object Loading : Load
        data object Failed : Load
        data object Unreadable : Load
        data object Done : Load
    }

    private data class Local(
        val load: Load = Load.Loading,
        val sheet: PromptsSheet? = null,
        val confirm: PromptConfirm? = null,
        val working: Boolean = false,
        val confirmRestore: Boolean = false
    )

    private val local = MutableStateFlow(Local())
    private val profiles = MutableStateFlow<List<MemoryBooksProfile>>(emptyList())
    private val _events = Channel<PromptsEvent>(Channel.BUFFERED)
    val events: Flow<PromptsEvent> = _events.receiveAsFlow()

    /** The page reload after a prompt save, shown under the list until it is done. */
    val reload: StateFlow<PromptReload> = repository.promptReload

    val uiState: StateFlow<PromptsUiState> =
        combine(memoryBooks.available, repository.latestPrompts, local.combine(repository.promptReset, ::Pair), profiles, combine(reload, memoryBooks.availability, page.pageState, ::PageSide)) { on, list, (state, reset), editable, side ->
            when {
                side.page is PageState.Error -> PromptsUiState.ServerError(side.page.error)
                // A page reload (after a save or any other) drops Memory Books for a moment; it isn't off.
                !on && (side.reloading.reloadingPage() || side.availability == MemoryBooksAvailability.Checking) -> PromptsUiState.Loading
                !on -> PromptsUiState.Off
                state.load == Load.Failed -> PromptsUiState.LoadFailed
                state.load == Load.Unreadable -> PromptsUiState.Unreadable
                state.load == Load.Loading || list == null -> PromptsUiState.Loading
                else -> PromptsUiState.Ready(list, editable, state.sheet, state.confirm, state.working, reset, state.confirmRestore && reset != null)
            }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, PromptsUiState.Loading)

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
            val read = repository.prompts()
            profiles.value = repository.setup().getOrNull()?.profiles?.thatCanUsePrompts().orEmpty()
            local.update { it.copy(load = read.toLoad()) }
        }
    }

    private fun Result<*>.toLoad(): Load = when {
        isSuccess -> Load.Done
        failure() == MemoryBooksFailure.Unreadable -> Load.Unreadable
        else -> Load.Failed
    }

    fun onAction(prompt: MemoryPrompt, action: PromptAction) {
        when (action) {
            PromptAction.Duplicate -> copy(prompt.key, name = "")
            PromptAction.UseInProfile -> local.update { it.copy(sheet = PromptsSheet.UseIn(prompt)) }
            PromptAction.Delete, PromptAction.Reset -> local.update { it.copy(confirm = confirmFor(action, prompt)) }
        }
    }

    fun openStartFrom() = local.update { it.copy(sheet = PromptsSheet.StartFrom) }

    fun closeSheet() = local.update { it.copy(sheet = null) }

    fun cancelConfirm() = local.update { it.copy(confirm = null) }

    /** New prompt: a copy of [source] named [name] ("New prompt"), opened in the editor. */
    fun startFrom(source: MemoryPrompt, name: String) {
        local.update { it.copy(sheet = null) }
        copy(source.key, name)
    }

    private fun copy(key: String, name: String) = change {
        repository.copyPrompt(key, name).onSuccess { _events.send(PromptsEvent.OpenNew(it.key)) }
    }

    fun confirm() {
        val confirm = local.value.confirm ?: return
        change { repository.deletePrompt(confirm.prompt.key).also { local.update { it.copy(confirm = null) } } }
    }

    /** Restore on the reset banner: asks first. */
    fun askRestore() = local.update { it.copy(confirmRestore = true) }

    fun cancelRestore() = local.update { it.copy(confirmRestore = false) }

    /** Writes the phone's copy back over the reset file; the page then reloads as after any save. */
    fun restore() = change { repository.restorePrompts().also { local.update { it.copy(confirmRestore = false) } } }

    /** Keeps the reset file: it becomes the phone's copy and the banner goes. */
    fun dismissReset() {
        viewModelScope.launch { repository.dismissPromptReset() }
    }

    /** Sets [profile]'s prompt to [prompt], through the profile save (every other field stays). */
    fun useIn(prompt: MemoryPrompt, profile: MemoryBooksProfile) {
        local.update { it.copy(sheet = null) }
        change {
            repository.saveProfile(profile.ref, ProfileFields(prompt = prompt.key), makeDefault = false)
                .onSuccess { repository.prompts() }
        }
    }

    private fun change(save: suspend () -> Result<*>) {
        if (local.value.working) return
        local.update { it.copy(working = true) }
        viewModelScope.launch {
            val result = save()
            local.update { it.copy(working = false) }
            if (result.isFailure) {
                // Gone or failed: the list is read again either way.
                // A file that can no longer be read shows the can't-read screen instead of a notice.
                if (repository.prompts().toLoad() == Load.Unreadable) {
                    local.update { it.copy(load = Load.Unreadable) }
                } else {
                    _events.send(PromptsEvent.Failed)
                }
            }
        }
    }
}

/** What the page side of a Memory Books settings list depends on: a prompt reload, Memory Books' report, the page's load state. */
internal data class PageSide(val reloading: PromptReload, val availability: MemoryBooksAvailability, val page: PageState) {
    /** Memory Books isn't there yet but may be in a moment: the page is reloading, or hasn't said (a bounded wait). */
    val mayComeBack: Boolean get() = reloading.reloadingPage() || availability == MemoryBooksAvailability.Checking
}

internal fun Result<*>.failure(): MemoryBooksFailure? = (exceptionOrNull() as? MemoryBooksException)?.failure

private fun PromptReload.reloadingPage(): Boolean =
    this == PromptReload.Reloading || this == PromptReload.NextLoad
