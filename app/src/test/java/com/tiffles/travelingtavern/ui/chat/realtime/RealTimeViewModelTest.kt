package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeRealTimeRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalCoroutinesApi::class)
class RealTimeViewModelTest {

    private val realTime = FakeRealTimeRepository()
    private val characters = FakeCharacterRepository()
    private val haru = character("Haru")
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(haru)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = RealTimeViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to haru.id)), characters, realTime
    ).also { vm -> backgroundScope.launch(dispatcher) { vm.uiState.collect {} } }

    private val RealTimeViewModel.state get() = uiState.value
    private fun open(setting: RealTime?, isSaving: Boolean = false, problem: RealTimeProblem? = null) =
        RealTimeUiState(isOpen = true, characterName = "Haru", setting = setting, isSaving = isSaving, problem = problem)

    @Test
    fun `reads the card each time it opens, and nothing before`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(realTime.reads.isEmpty())
        realTime.readGate = CompletableDeferred()
        vm.open()
        assertEquals(open(null), vm.state)
        vm.setOn(true)
        assertTrue("nothing to change yet", realTime.changes.isEmpty())
        realTime.readGate?.complete(Unit)
        assertEquals(open(RealTime()), vm.state)

        vm.dismiss()
        assertEquals(false, vm.state.isOpen)
        realTime.saved = Result.success(RealTime(isOn = true))
        vm.open()
        assertEquals(open(RealTime(isOn = true)), vm.state)
        assertEquals(listOf(haru.id, haru.id), realTime.reads)
    }

    @Test
    fun `a card that can't be read says so, and an answer after closing doesn't open the sheet`() = runTest(dispatcher) {
        realTime.saved = Result.failure(IllegalStateException())
        val vm = viewModel()
        vm.open()
        assertEquals(open(null, problem = RealTimeProblem.LoadFailed), vm.state)

        realTime.readGate = CompletableDeferred()
        vm.open()
        assertNull(vm.state.problem)
        vm.dismiss()
        realTime.readGate?.complete(Unit)
        assertEquals(RealTimeUiState(characterName = "Haru"), vm.state)
    }

    @Test
    fun `a switch moves at once and waits for its save`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        realTime.saveGate = CompletableDeferred()
        vm.setOn(true)
        assertEquals(open(RealTime(isOn = true), isSaving = true), vm.state)
        vm.setNoticesAway(false)
        assertEquals("one at a time", listOf("${haru.id} on=true"), realTime.changes)
        realTime.saveGate?.complete(Unit)
        assertEquals(open(RealTime(isOn = true)), vm.state)

        vm.setNoticesAway(false)
        assertEquals(open(RealTime(isOn = true, noticesAway = false)), vm.state)
        assertEquals("${haru.id} away=false", realTime.changes.last())
    }

    @Test
    fun `a change that isn't saved goes back and says why, until the next try`() = runTest(dispatcher) {
        val home = RealTime(isOn = true, zone = "Asia/Tokyo", city = "Tokyo")
        realTime.saved = Result.success(home)
        val vm = viewModel()
        vm.open()
        realTime.result = RealTimeChange.Failed
        vm.setOn(false)
        assertEquals(open(home, problem = RealTimeProblem.NotSaved), vm.state)
        realTime.result = RealTimeChange.Busy
        vm.setNoticesAway(false)
        assertEquals(open(home, problem = RealTimeProblem.Busy), vm.state)
        realTime.result = RealTimeChange.Saved
        vm.setOn(false)
        assertEquals(open(home.copy(isOn = false)), vm.state)
    }

    @Test
    fun `a newer version's setting is never changed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        realTime.result = RealTimeChange.Newer
        vm.setOn(true)
        assertEquals(open(RealTime(isNewer = true)), vm.state)
        vm.setOn(true)
        assertEquals(1, realTime.changes.size)
    }

    @Test
    fun `closed while saving, the result reaches neither the closed sheet nor the next one`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        val first = CompletableDeferred<Unit>()
        realTime.saveGate = first
        realTime.result = RealTimeChange.Failed
        vm.setOn(true)
        vm.dismiss()
        realTime.saved = Result.success(RealTime(isOn = true))
        vm.open()
        first.complete(Unit)
        assertEquals(open(RealTime(isOn = true)), vm.state)
    }

    @Test
    fun `the clock waits for the next full minute`() {
        val time = ZonedDateTime.of(2026, 12, 25, 1, 12, 59, 999_000_000, ZoneId.of("UTC"))
        assertEquals(1.milliseconds, time.untilNextMinute())
        assertEquals(1.minutes, time.withSecond(0).withNano(0).untilNextMinute())
    }
}
