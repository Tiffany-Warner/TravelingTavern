package com.tiffles.travelingtavern.ui.chat.realtime.cities

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.CitySearch
import com.tiffles.travelingtavern.domain.model.characters.suggestCities
import com.tiffles.travelingtavern.domain.repository.CityRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * The cities to choose from. [all] and [suggested], those the character's text names, are null until worked
 * out. [found]: what the search finds; null while it has no word to look for.
 */
data class CitiesUiState(
    val all: List<City>? = null,
    val suggested: List<City>? = null,
    val found: List<City>? = null
)

/** Where does … live?: the phone's cities, read once per opening, with a search and suggestions. */
@HiltViewModel
class CitiesViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val repository: CityRepository
) : ViewModel() {

    /** On its own, so the search field always has what was just typed. */
    val query: StateFlow<String> = savedStateHandle.getStateFlow(KEY_QUERY, "")
    private val search = MutableStateFlow<CitySearch?>(null)
    private val suggested = MutableStateFlow<List<City>?>(null)
    private var suggestJob: Job? = null

    val uiState: StateFlow<CitiesUiState> = combine(query, search, suggested) { query, search, suggested ->
        CitiesUiState(all = search?.cities, suggested = suggested, found = search?.find(query))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CitiesUiState())

    private val loading: Job = viewModelScope.launch {
        search.value = withContext(Dispatchers.Default) { CitySearch(readCities()) }
    }

    /** Looks for cities in [about], the text on the card of the character called [name]. */
    fun onCharacterRead(name: String, about: String) {
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            loading.join()
            val cities = search.value?.cities.orEmpty()
            suggested.value = withContext(Dispatchers.Default) { suggestCities(cities, about, name) }
        }
    }

    fun setQuery(query: String) {
        savedStateHandle[KEY_QUERY] = query
    }

    /** Without the phone's list only the user's own time is left to choose. */
    private suspend fun readCities(): List<City> = try {
        repository.cities()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Cities not read: ${e.javaClass.simpleName}")
        emptyList()
    }

    private companion object {
        const val TAG = "CitiesViewModel"
        const val KEY_QUERY = "query"
    }
}
