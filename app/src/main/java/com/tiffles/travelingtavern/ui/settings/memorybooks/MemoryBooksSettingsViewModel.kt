package com.tiffles.travelingtavern.ui.settings.memorybooks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettingChange
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSettings
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.PageSide
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject

/** The choice sheet open over the Memory Books screen. */
enum class MemoryBooksPicker { HowOften, Hide, KeepVisible, EarlierMemories, MaxLength }

sealed interface MemoryBooksSettingsUiState {
    data object Loading : MemoryBooksSettingsUiState

    /** The SillyTavern page is on an error page (unreachable, login failed…): the usual banner with Retry. */
    data class ServerError(val error: PageError) : MemoryBooksSettingsUiState

    /** Memory Books is off or not installed (or turned off while this screen was open). */
    data object Off : MemoryBooksSettingsUiState

    data object LoadFailed : MemoryBooksSettingsUiState

    /**
     * [picker]: the choice sheet open, if any. [saveFailed]: the last change didn't save and was put
     * back. [promptCount]: how many memory prompts Memory Books has (null until read).
     * [sidePromptsOn]: how many side prompts that run by themselves are on (null until read).
     */
    data class Ready(
        val setup: MemoryBooksSetup,
        val picker: MemoryBooksPicker? = null,
        val saveFailed: Boolean = false,
        val promptCount: Int? = null,
        val sidePromptsOn: Int? = null
    ) : MemoryBooksSettingsUiState
}

/**
 * Settings → Memory Books: the Memory Books settings most likely to need changing on a phone. Every
 * change shows at once and saves at once, one at a time in the order made; a change that doesn't
 * save is put back to what SillyTavern holds (read again, else the value before).
 */
@HiltViewModel
class MemoryBooksSettingsViewModel @Inject constructor(
    private val repository: MemoryBooksSettingsRepository,
    memoryBooks: MemoryBooksRepository,
    private val page: PageRepository
) : ViewModel() {

    private val state = MutableStateFlow<MemoryBooksSettingsUiState>(MemoryBooksSettingsUiState.Loading)
    private val writes = Mutex()
    private val pending = AtomicInteger()

    val uiState: StateFlow<MemoryBooksSettingsUiState> =
        combine(
            memoryBooks.available,
            state,
            repository.latestPrompts,
            repository.latestSidePrompts,
            combine(repository.promptReload, memoryBooks.availability, page.pageState, ::PageSide)
        ) { on, current, prompts, sides, side ->
            when {
                side.page is PageState.Error -> MemoryBooksSettingsUiState.ServerError(side.page.error)
                // A page reload drops Memory Books for a moment; it isn't off.
                !on && side.mayComeBack -> MemoryBooksSettingsUiState.Loading
                !on -> MemoryBooksSettingsUiState.Off
                current is MemoryBooksSettingsUiState.Ready -> current.copy(
                    promptCount = prompts?.prompts?.size,
                    sidePromptsOn = sides?.prompts?.count { it.canSwitch && it.enabled }
                )
                else -> current
            }
        }
            .stateIn(viewModelScope, SharingStarted.Eagerly, MemoryBooksSettingsUiState.Loading)

    init {
        // Read on open and again each time Memory Books comes back (a page reload may bring changes).
        viewModelScope.launch {
            memoryBooks.available.filter { it }.collect { if (pending.get() == 0) retry() }
        }
    }

    fun retry() {
        state.value = MemoryBooksSettingsUiState.Loading
        load()
    }

    /** Reloads the SillyTavern page from the error banner. */
    fun retryPage() = page.retry()

    private var loading: Job? = null

    /** Reads the settings; a newer read replaces one still running. */
    private fun load() {
        loading?.cancel()
        loading = viewModelScope.launch {
            state.value = repository.setup().fold(
                onSuccess = { MemoryBooksSettingsUiState.Ready(it) },
                onFailure = { MemoryBooksSettingsUiState.LoadFailed }
            )
            // Only for the Memory prompts and Side prompts rows' counts: the rows open their lists either way.
            repository.prompts()
            repository.sidePrompts()
        }
    }

    fun openPicker(picker: MemoryBooksPicker) = updateReady { it.copy(picker = picker) }

    fun closePicker() = updateReady { it.copy(picker = null) }

    /** Shows [change] at once and saves it. A pick from a list closes its sheet; How often's Messages / Tokens keeps it open. */
    fun set(change: MemoryBooksSettingChange) {
        val ready = state.value as? MemoryBooksSettingsUiState.Ready ?: return
        if (!ready.setup.settings.writable) return
        val before = ready.setup
        val keepPicker = change is MemoryBooksSettingChange.Count
        state.value = ready.copy(
            setup = before.copy(settings = before.settings.with(change)),
            picker = ready.picker.takeIf { keepPicker },
            saveFailed = false
        )
        pending.incrementAndGet()
        viewModelScope.launch {
            writes.withLock {
                val result = repository.set(change)
                // A later change still waiting shows its own value until its answer comes.
                val last = pending.decrementAndGet() == 0
                result.fold(
                    onSuccess = { saved -> if (last) updateReady { it.copy(setup = saved) } },
                    onFailure = {
                        val current = repository.setup().getOrNull() ?: before
                        updateReady { it.copy(setup = current, saveFailed = true) }
                    }
                )
            }
        }
    }

    private fun updateReady(change: (MemoryBooksSettingsUiState.Ready) -> MemoryBooksSettingsUiState.Ready) =
        state.update { if (it is MemoryBooksSettingsUiState.Ready) change(it) else it }
}

/** These settings with [change] made, as they show until SillyTavern answers. */
internal fun MemoryBooksSettings.with(change: MemoryBooksSettingChange): MemoryBooksSettings = when (change) {
    is MemoryBooksSettingChange.ReviewMemories -> copy(reviewMemories = change.on)
    is MemoryBooksSettingChange.AutoMemories -> copy(autoMemories = change.on)
    is MemoryBooksSettingChange.Count -> copy(autoCount = change.count)
    is MemoryBooksSettingChange.AutoMessages -> copy(autoMessages = change.messages)
    is MemoryBooksSettingChange.AutoTokens -> copy(autoTokens = change.tokens)
    is MemoryBooksSettingChange.ReviewSummaries -> copy(reviewSummaries = change.on)
    is MemoryBooksSettingChange.Hide -> copy(hide = change.hide)
    is MemoryBooksSettingChange.KeepVisible -> copy(keepVisible = change.messages)
    is MemoryBooksSettingChange.EarlierMemories -> copy(earlierMemories = change.count)
    is MemoryBooksSettingChange.MaxLength -> copy(maxLength = change.tokens)
}
