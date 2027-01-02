package com.tiffles.travelingtavern.ui.chat.realtime.cities

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCityRepository
import com.tiffles.travelingtavern.domain.SOME_CITIES
import com.tiffles.travelingtavern.domain.TOKYO
import com.tiffles.travelingtavern.domain.model.characters.citiesByCountry
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CitiesViewModelTest {

    private val repository = FakeCityRepository()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        mockkStatic(Log::class)
        every { Log.w(any(), any<String>()) } returns 0
    }

    @After
    fun tearDown() {
        unmockkStatic(Log::class)
        Dispatchers.resetMain()
    }

    /** The list is read on another thread, so the state can have it a moment before it has what is open. */
    private suspend fun CitiesViewModel.awaitOpen(country: String) {
        uiState.first { it.countries != null && it.found == null && it.open == setOf(country) }
    }

    @Test
    fun `reads the list once, then finds what is typed`() = runTest {
        val vm = CitiesViewModel(SavedStateHandle(), repository)
        assertEquals(citiesByCountry(SOME_CITIES), vm.uiState.first { it.countries != null }.countries)
        assertNull(vm.uiState.value.found)
        vm.setQuery("tok")
        assertEquals("tok", vm.query.value)
        assertEquals(listOf(TOKYO), vm.uiState.first { it.found != null }.found)
        vm.setQuery("Riverdale")
        assertEquals(emptyList<Any>(), vm.uiState.first { it.found?.isEmpty() == true }.found)
        vm.setQuery("")
        assertNull(vm.uiState.first { it.found == null }.found)
        assertEquals(1, repository.reads)
    }

    @Test
    fun `suggested cities appear once the list is loaded, and the typed search comes back with the screen`() = runTest {
        repository.gate = CompletableDeferred()
        val vm = CitiesViewModel(SavedStateHandle(mapOf("query" to "jap")), repository)
        vm.onCharacterRead("Haru", "A baker in Tokyo")
        assertEquals(CitiesUiState(), vm.uiState.value)
        repository.gate?.complete(Unit)
        val state = vm.uiState.first { it.suggested != null }
        assertEquals(listOf(TOKYO), state.suggested)
        assertEquals(listOf("Osaka", "Tokyo"), state.found?.map { it.name })
        assertEquals("jap", vm.query.value)
    }

    @Test
    fun `the chosen city's country starts open, and opened countries stay open after a search`() = runTest {
        val saved = SavedStateHandle()
        val vm = CitiesViewModel(saved, repository)
        vm.onHomeRead(TOKYO)
        vm.awaitOpen("Japan")
        vm.toggleCountry("Canada")
        vm.toggleCountry("Japan")
        vm.setQuery("tok")
        vm.setQuery("")
        vm.awaitOpen("Canada")
        val again = CitiesViewModel(saved, repository)
        again.onHomeRead(TOKYO)
        again.awaitOpen("Canada")
    }

    @Test
    fun `when the phone's list can't be read, the list and the suggestions are empty`() = runTest {
        repository.fails = true
        val vm = CitiesViewModel(SavedStateHandle(), repository)
        vm.onCharacterRead("Haru", "Tokyo")
        assertEquals(CitiesUiState(countries = emptyList(), suggested = emptyList()), vm.uiState.first { it.suggested != null })
    }
}
