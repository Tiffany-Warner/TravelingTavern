package com.tiffles.travelingtavern.ui.chat.realtime

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeCityRepository
import com.tiffles.travelingtavern.domain.FakeRealTimeRepository
import com.tiffles.travelingtavern.domain.OSAKA
import com.tiffles.travelingtavern.domain.TOKYO
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.characters.RealTime
import com.tiffles.travelingtavern.domain.model.characters.RealTimeChange
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.time.Duration.Companion.seconds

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
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to haru.id)), characters, realTime, FakeCityRepository()
    ).also { vm -> backgroundScope.launch(dispatcher) { vm.uiState.collect {} } }

    private val RealTimeViewModel.state get() = uiState.value
    private fun open(setting: RealTime?, isSaving: Boolean = false, problem: RealTimeProblem? = null, home: City? = null, clock: City? = null) =
        RealTimeUiState(isOpen = true, characterName = "Haru", setting = setting, home = home, isSaving = isSaving, problem = problem, clockCity = clock)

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
        assertEquals(open(home, problem = RealTimeProblem.NotSaved, home = TOKYO, clock = TOKYO), vm.state)
        realTime.result = RealTimeChange.Busy
        vm.setNoticesAway(false)
        assertEquals(open(home, problem = RealTimeProblem.Busy, home = TOKYO, clock = TOKYO), vm.state)
        realTime.result = RealTimeChange.Saved
        vm.setOn(false)
        assertEquals(open(home.copy(isOn = false), home = TOKYO), vm.state)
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

    private val inTokyo = RealTime(isOn = true, zone = "Asia/Tokyo", city = "Tokyo")

    /** How often the list was told to close; collecting starts now, as when the list opens. */
    private fun TestScope.closings(vm: RealTimeViewModel) = mutableListOf<Unit>().also { list ->
        backgroundScope.launch(dispatcher) { vm.homeSaved.collect { list += it } }
    }

    @Test
    fun `the clock line shows once the chat is on view, from the page's copy, only while on and with a known zone`() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.state.clockCity)
        listOf(
            inTokyo.copy(city = "Osaka") to OSAKA,
            inTokyo.copy(city = null) to TOKYO,
            inTokyo.copy(isOn = false) to null,
            inTokyo.copy(zone = "Mars/Olympus", city = "Olympus") to null,
            RealTime(isOn = true) to null
        ).forEach { (setting, clock) ->
            realTime.inPage = Result.success(setting)
            vm.onScreenShown()
            assertEquals(RealTimeUiState(characterName = "Haru", clockCity = clock), vm.state)
        }
        assertTrue("the server isn't asked", realTime.reads.isEmpty())
        realTime.inPage = Result.success(inTokyo)
        vm.onScreenShown()
        realTime.inPage = Result.failure(IllegalStateException())
        vm.onScreenShown()
        assertEquals("what was known stays", TOKYO, vm.state.clockCity)
    }

    @Test
    fun `a picked city shows at once, closes the list once saved and moves the clock line then`() = runTest(dispatcher) {
        realTime.saved = Result.success(RealTime(isOn = true, noticesAway = false))
        val vm = viewModel()
        vm.open()
        vm.onChooseHome()
        vm.onScreenLeft()
        assertTrue("open behind the list", vm.state.isOpen && vm.state.isChoosingHome)
        val closings = closings(vm)
        realTime.saveGate = CompletableDeferred()
        vm.setHome(OSAKA)
        val osaka = RealTime(isOn = true, noticesAway = false, zone = "Asia/Tokyo", city = "Osaka")
        assertEquals(open(osaka, isSaving = true, home = OSAKA).copy(isChoosingHome = true), vm.state)
        vm.setHome(TOKYO)
        assertEquals("one at a time", listOf("${haru.id} home=Asia/Tokyo/Osaka"), realTime.changes)
        assertEquals(0, closings.size)
        realTime.saveGate?.complete(Unit)
        assertEquals(1, closings.size)
        vm.onScreenResumed()
        assertEquals(open(osaka, home = OSAKA, clock = OSAKA), vm.state)

        vm.onChooseHome()
        vm.setHome(null)
        vm.onScreenResumed()
        assertEquals("${haru.id} home=null/null", realTime.changes.last())
        assertEquals(open(RealTime(isOn = true, noticesAway = false)), vm.state)
    }

    @Test
    fun `a city that isn't saved goes back and leaves the list open`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo)
        val vm = viewModel()
        vm.open()
        vm.onChooseHome()
        val closings = closings(vm)
        for ((result, problem) in listOf(RealTimeChange.Failed to RealTimeProblem.NotSaved, RealTimeChange.Busy to RealTimeProblem.Busy)) {
            realTime.result = result
            vm.setHome(OSAKA)
            assertEquals(open(inTokyo, problem = problem, home = TOKYO, clock = TOKYO).copy(isChoosingHome = true), vm.state)
        }
        assertEquals(0, closings.size)
        vm.onScreenResumed()
        assertEquals("the sheet doesn't repeat it", open(inTokyo, home = TOKYO, clock = TOKYO), vm.state)
    }

    @Test
    fun `back while a city saves - the sheet shows the end, and the next list stays open`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo)
        val vm = viewModel()
        vm.open()
        vm.onChooseHome()
        realTime.saveGate = CompletableDeferred()
        vm.setHome(OSAKA)
        vm.onScreenResumed()
        assertTrue(vm.state.isSaving && !vm.state.isChoosingHome)
        realTime.saveGate?.complete(Unit)
        assertEquals(OSAKA, vm.state.home)
        vm.onChooseHome()
        assertEquals(0, closings(vm).size)
    }

    @Test
    fun `a sheet closed while a change saves still moves the clock line`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo)
        val vm = viewModel()
        vm.open()
        realTime.saveGate = CompletableDeferred()
        vm.setOn(false)
        assertEquals("not saved yet", TOKYO, vm.state.clockCity)
        vm.onScreenLeft()
        realTime.saveGate?.complete(Unit)
        assertEquals(RealTimeUiState(characterName = "Haru"), vm.state)
    }

    @Test
    fun `the list opened by itself, after Android closed the app, reads the card`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo)
        val vm = viewModel()
        vm.onHomeListShown()
        assertEquals(open(inTokyo, home = TOKYO, clock = TOKYO).copy(isChoosingHome = true), vm.state)
        vm.onHomeListShown()
        assertEquals("once", 1, realTime.reads.size)
    }

    @Test
    fun `after a restart the read waits for the page, but not forever`() = runTest(dispatcher) {
        characters.characters.value = null
        val vm = viewModel()
        vm.onHomeListShown()
        advanceTimeBy(20.seconds)
        assertTrue("the page is still loading", realTime.reads.isEmpty())
        characters.characters.value = listOf(haru)
        assertEquals(listOf(haru.id), realTime.reads)
        assertEquals(RealTime(), vm.state.setting)

        characters.characters.value = null
        val other = viewModel()
        other.onHomeListShown()
        advanceTimeBy(31.seconds)
        assertEquals("read all the same, which says what is wrong", 2, realTime.reads.size)
    }

    @Test
    fun `back from a list that couldn't read the card tries again`() = runTest(dispatcher) {
        realTime.saved = Result.failure(IllegalStateException())
        val vm = viewModel()
        vm.onHomeListShown()
        assertEquals(RealTimeProblem.LoadFailed, vm.state.problem)
        vm.onScreenResumed()
        assertEquals("says so again", open(null, problem = RealTimeProblem.LoadFailed), vm.state)
        vm.onChooseHome()
        vm.dismiss()
        vm.onHomeListShown()
        realTime.saved = Result.success(inTokyo)
        vm.onScreenResumed()
        assertEquals(open(inTokyo, home = TOKYO, clock = TOKYO), vm.state)
    }

    @Test
    fun `the current choice is told by zone and name, and picking it only closes the list`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo.copy(city = "Osaka"))
        val vm = viewModel()
        assertEquals("not known yet", false, vm.state.isHome(null))
        vm.open()
        assertEquals(listOf(true, false, false), listOf(OSAKA, TOKYO, null).map { vm.state.isHome(it) })
        val closings = closings(vm)
        vm.setHome(OSAKA)
        assertEquals(1, closings.size)
        assertTrue(realTime.changes.isEmpty())
        realTime.result = RealTimeChange.Failed
        vm.setHome(TOKYO)
        assertEquals(listOf("${haru.id} home=Asia/Tokyo/Tokyo"), realTime.changes)
        realTime.result = RealTimeChange.Saved
        vm.setHome(OSAKA)
        assertEquals("after a failed save the old city is saved for real", "${haru.id} home=Asia/Tokyo/Osaka", realTime.changes.last())
        assertEquals(2, closings.size)

        realTime.saved = Result.success(RealTime(isOn = true, zone = "Mars/Olympus", city = "Olympus"))
        vm.open()
        assertEquals("an unknown zone isn't the user's time", false, vm.state.isHome(null))
        realTime.saved = Result.success(RealTime(isOn = true))
        vm.open()
        assertTrue(vm.state.isHome(null))
    }

    @Test
    fun `a newer version's setting takes the clock line away`() = runTest(dispatcher) {
        realTime.saved = Result.success(inTokyo)
        val vm = viewModel()
        vm.open()
        realTime.result = RealTimeChange.Newer
        vm.setOn(false)
        assertNull(vm.state.clockCity)
    }

    @Test
    fun `whether it is on is what the card has, and unknown before and with a newer version's setting`() = runTest(dispatcher) {
        val vm = viewModel()
        backgroundScope.launch(dispatcher) { vm.isOn.collect {} }
        assertNull(vm.isOn.value)
        realTime.inPage = Result.success(RealTime(isOn = false))
        vm.onScreenShown()
        assertEquals(false, vm.isOn.value)

        realTime.saved = Result.success(RealTime(isOn = false))
        vm.open()
        realTime.saveGate = CompletableDeferred()
        vm.setOn(true)
        assertEquals("not saved yet", false, vm.isOn.value)
        realTime.saveGate?.complete(Unit)
        assertEquals(true, vm.isOn.value)

        realTime.inPage = Result.success(RealTime(isNewer = true))
        vm.onScreenShown()
        assertNull(vm.isOn.value)
    }

    @Test
    fun `the clock waits for the next full minute`() {
        val time = ZonedDateTime.of(2026, 12, 25, 1, 12, 59, 999_000_000, ZoneId.of("UTC"))
        assertEquals(1.milliseconds, time.untilNextMinute())
        assertEquals(1.minutes, time.withSecond(0).withNano(0).untilNextMinute())
    }
}
