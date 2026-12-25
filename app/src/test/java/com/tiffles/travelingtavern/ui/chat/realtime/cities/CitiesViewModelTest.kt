package com.tiffles.travelingtavern.ui.chat.realtime.cities

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCityRepository
import com.tiffles.travelingtavern.domain.SOME_CITIES
import com.tiffles.travelingtavern.domain.TOKYO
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

    @Test
    fun `reads the list once, then finds what is typed`() = runTest {
        val vm = CitiesViewModel(SavedStateHandle(), repository)
        assertEquals(SOME_CITIES, vm.uiState.first { it.all != null }.all)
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
    fun `suggestions wait for the list, and what was typed comes back with the screen`() = runTest {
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
    fun `without the phone's list there is nothing to suggest, and it says so by an empty list`() = runTest {
        repository.fails = true
        val vm = CitiesViewModel(SavedStateHandle(), repository)
        vm.onCharacterRead("Haru", "Tokyo")
        assertEquals(CitiesUiState(all = emptyList(), suggested = emptyList()), vm.uiState.first { it.suggested != null })
    }
}
