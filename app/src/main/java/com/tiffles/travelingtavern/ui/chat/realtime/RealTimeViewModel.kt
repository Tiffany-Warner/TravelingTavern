package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.CityRepository
import com.tiffles.travelingtavern.domain.repository.RealTimeRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** What the Real time sheet says went wrong. */
enum class RealTimeProblem { LoadFailed, NotSaved, Busy }

/**
 * Chat's Real time sheet, with the list of cities behind it ([isChoosingHome] while that covers Chat), and the
 * clock line. [setting]: the character's, as the user last set it while that [isSaving]; null until the card is
 * read. [home]: the city in it, null for the user's own time. [clockCity]: whose time stands under the name in
 * Chat, as last known to be saved; null for no clock line.
 */
data class RealTimeUiState(
    val isOpen: Boolean = false,
    val isChoosingHome: Boolean = false,
    val characterName: String = "",
    val setting: RealTime? = null,
    val home: City? = null,
    val isSaving: Boolean = false,
    val problem: RealTimeProblem? = null,
    val clockCity: City? = null
) {
    /** Whether [city] is the current choice, by zone and name; null is the user's own time. */
    fun isHome(city: City?): Boolean = setting != null && if (city == null) setting.zone == null else city.isSamePlace(home)
}

/**
 * The Real time sheet, over Chat or over Edit character: the character's setting, read from their card each time the sheet opens
 * and saved at once with every switch and every city picked from the list. Closing the sheet lets a change
 * save to its end; the sheet opened again shows what the card then has.
 */
@HiltViewModel
class RealTimeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val characters: CharacterRepository,
    private val realTime: RealTimeRepository,
    private val cities: CityRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedStateHandle[ARG_CHARACTER_ID])

    private val sheet = MutableStateFlow(RealTimeUiState())

    /** What the card is known to have; null until it was read once. */
    private val saved = MutableStateFlow<Saved?>(null)

    private val homeSavedChannel = Channel<Unit>(Channel.BUFFERED)

    /** The picked city is saved, or was the choice already: the list is done. */
    val homeSaved: Flow<Unit> = homeSavedChannel.receiveAsFlow()

    /** Main thread only. Bumped on every open and close, so an answer reaches only the sheet that asked for it. */
    private var session = 0
    private var readJob: Job? = null

    val uiState: StateFlow<RealTimeUiState> =
        combine(sheet, saved, characters.characters) { state, saved, library ->
            state.copy(
                characterName = library?.find { it.id == characterId }?.name.orEmpty(),
                clockCity = saved?.home.takeIf { saved?.setting?.isOn == true }
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), RealTimeUiState())

    /** Whether the character knows the real time, as last known to be saved; null while that isn't known. */
    val isOn: StateFlow<Boolean?> = saved.map { it?.setting?.takeIf { setting -> !setting.isNewer }?.isOn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    /** The screen under the sheet is on view, perhaps after a page load or another screen: reads what it shows of the setting. */
    fun onScreenShown() {
        viewModelScope.launch {
            val setting = realTime.current(characterId).getOrNull() ?: return@launch
            saved.value = Saved(setting, homeIn(setting))
        }
    }

    fun open() = open(pageWait = Duration.ZERO)

    /** [pageWait]: how long a page that is still loading may take before the read, with its own shorter limit, starts. */
    private fun open(pageWait: Duration) {
        session++
        sheet.value = RealTimeUiState(isOpen = true)
        readJob?.cancel()
        readJob = viewModelScope.launch {
            withTimeoutOrNull(pageWait) { characters.characters.first { it != null } }
            val setting = realTime.read(characterId).getOrNull()
            val home = setting?.let { homeIn(it) }
            if (setting != null) saved.value = Saved(setting, home)
            sheet.update { it.copy(setting = setting, home = home, problem = RealTimeProblem.LoadFailed.takeIf { setting == null }) }
        }
    }

    /** The list of cities is about to cover the screen: the sheet steps aside and stays open behind it. */
    fun onChooseHome() {
        // An end of an earlier list that nobody saw must not close this one.
        while (homeSavedChannel.tryReceive().isSuccess) Unit
        sheet.update { it.copy(isChoosingHome = true, problem = null) }
    }

    /** The list is on view. After Android closed the app behind it, the sheet starts over from the card. */
    fun onHomeListShown() {
        if (sheet.value.isOpen) return
        open(pageWait = PAGE_WAIT)
        // The read may have failed at once: its problem stays.
        sheet.update { it.copy(isChoosingHome = true) }
    }

    /** The screen is on view again, so the sheet is too. A card the list couldn't read is tried again. */
    fun onScreenResumed() {
        val state = sheet.value
        when {
            !state.isChoosingHome -> Unit
            state.problem == RealTimeProblem.LoadFailed -> open()
            else -> sheet.update { it.copy(isChoosingHome = false, problem = null) }
        }
    }

    /** The screen made way for another one, which closes the sheet, but for its own list. */
    fun onScreenLeft() {
        if (!sheet.value.isChoosingHome) dismiss()
    }

    fun dismiss() {
        session++
        readJob?.cancel()
        sheet.value = RealTimeUiState()
    }

    fun setOn(on: Boolean) = change({ copy(setting = setting.copy(isOn = on)) }) { realTime.setOn(characterId, on) }

    fun setNoticesAway(on: Boolean) =
        change({ copy(setting = setting.copy(noticesAway = on)) }) { realTime.setNoticesAway(characterId, on) }

    /** Moves the character to [city], or to the user's own time when null. [homeSaved] follows once it is saved. */
    fun setHome(city: City?) {
        val state = sheet.value
        // After a save without an answer the card may have the other city all the same, so this one is saved again.
        if (state.isHome(city) && !state.isSaving && state.problem != RealTimeProblem.NotSaved) {
            homeSavedChannel.trySend(Unit)
            return
        }
        change(
            edit = { Saved(setting.copy(zone = city?.zone, city = city?.name), city) },
            onSaved = { homeSavedChannel.trySend(Unit) }
        ) { realTime.setHome(characterId, city) }
    }

    /** Shows what [edit] makes of the setting at once, and puts the old one back when [save] fails. */
    private fun change(edit: Saved.() -> Saved, onSaved: () -> Unit = {}, save: suspend () -> RealTimeChange) {
        val state = sheet.value
        val before = Saved(state.setting ?: return, state.home)
        if (state.isSaving || before.setting.isNewer) return
        val after = before.edit()
        val started = session
        sheet.update { it.copy(setting = after.setting, home = after.home, isSaving = true, problem = null) }
        viewModelScope.launch {
            val result = save()
            // The clock line follows also when the sheet was closed meanwhile.
            when (result) {
                RealTimeChange.Saved -> saved.value = after
                RealTimeChange.Newer -> saved.value = null
                RealTimeChange.Busy, RealTimeChange.Failed -> Unit
            }
            if (session != started) return@launch
            sheet.update {
                when (result) {
                    RealTimeChange.Saved -> it.copy(isSaving = false)
                    RealTimeChange.Busy -> it.back(before, RealTimeProblem.Busy)
                    RealTimeChange.Newer -> it.copy(setting = RealTime(isNewer = true), home = null, isSaving = false)
                    RealTimeChange.Failed -> it.back(before, RealTimeProblem.NotSaved)
                }
            }
            if (result == RealTimeChange.Saved) onSaved()
        }
    }

    private fun RealTimeUiState.back(before: Saved, problem: RealTimeProblem) =
        copy(setting = before.setting, home = before.home, isSaving = false, problem = problem)

    private suspend fun homeIn(setting: RealTime): City? = cities.find(setting.zone, setting.city)

    /** A setting with the city in it. */
    private data class Saved(val setting: RealTime, val home: City?)

    private companion object {
        /** The same on both screens that have the sheet. */
        const val ARG_CHARACTER_ID = Routes.FullScreen.Chat.ARG_CHARACTER_ID
        val STOP_TIMEOUT = 5.seconds
        val PAGE_WAIT = 30.seconds
    }
}
