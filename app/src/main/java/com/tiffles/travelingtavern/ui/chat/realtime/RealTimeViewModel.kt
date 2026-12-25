package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.RealTimeRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** What the Real time sheet says went wrong. */
enum class RealTimeProblem { LoadFailed, NotSaved, Busy }

/**
 * Chat's Real time sheet. [setting]: the character's, as the user last set it while that [isSaving]; null
 * until the card is read.
 */
data class RealTimeUiState(
    val isOpen: Boolean = false,
    val characterName: String = "",
    val setting: RealTime? = null,
    val isSaving: Boolean = false,
    val problem: RealTimeProblem? = null
)

/**
 * The Real time sheet: the open chat's character's setting, read from their card each time the sheet opens
 * and saved at once with every switch. Closing the sheet lets a change save to its end; the sheet opened
 * again shows what the card then has.
 */
@HiltViewModel
class RealTimeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    characters: CharacterRepository,
    private val realTime: RealTimeRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[Routes.FullScreen.Chat.ARG_CHARACTER_ID])

    private val sheet = MutableStateFlow(RealTimeUiState())

    /** Main thread only. Bumped on every open and close, so an answer reaches only the sheet that asked for it. */
    private var session = 0
    private var readJob: Job? = null

    val uiState: StateFlow<RealTimeUiState> =
        combine(sheet, characters.characters) { state, library ->
            state.copy(characterName = library?.find { it.id == characterId }?.name.orEmpty())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), RealTimeUiState())

    fun open() {
        session++
        sheet.value = RealTimeUiState(isOpen = true)
        readJob?.cancel()
        readJob = viewModelScope.launch {
            val setting = realTime.read(characterId).getOrNull()
            sheet.update { it.copy(setting = setting, problem = RealTimeProblem.LoadFailed.takeIf { setting == null }) }
        }
    }

    fun dismiss() {
        session++
        readJob?.cancel()
        sheet.value = RealTimeUiState()
    }

    fun setOn(on: Boolean) = change({ copy(isOn = on) }) { realTime.setOn(characterId, on) }

    fun setNoticesAway(on: Boolean) = change({ copy(noticesAway = on) }) { realTime.setNoticesAway(characterId, on) }

    /** Shows what [edit] makes of the setting at once, and puts the old one back when [save] fails. */
    private fun change(edit: RealTime.() -> RealTime, save: suspend () -> RealTimeChange) {
        val before = sheet.value.setting ?: return
        if (sheet.value.isSaving || before.isNewer) return
        val started = session
        sheet.update { it.copy(setting = before.edit(), isSaving = true, problem = null) }
        viewModelScope.launch {
            val result = save()
            if (session != started) return@launch
            sheet.update {
                when (result) {
                    RealTimeChange.Saved -> it.copy(isSaving = false)
                    RealTimeChange.Busy -> it.copy(setting = before, isSaving = false, problem = RealTimeProblem.Busy)
                    RealTimeChange.Newer -> it.copy(setting = RealTime(isNewer = true), isSaving = false)
                    RealTimeChange.Failed -> it.copy(setting = before, isSaving = false, problem = RealTimeProblem.NotSaved)
                }
            }
        }
    }

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}
