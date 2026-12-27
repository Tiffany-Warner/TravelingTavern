package com.tiffles.travelingtavern.ui.chat.scene

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.FakeSceneRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.MindReadChange
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SceneViewModelTest {

    private val scene = FakeSceneRepository()
    private val characters = FakeCharacterRepository()
    private val voices = FakeVoiceRepository(service = null)
    private val pictures = FakePictureRepository(null)
    private val theo = character("Theo")
    private val first = ChatRef(theo.id, "Theo - 1")
    private val second = ChatRef(theo.id, "Theo - 2")
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(theo)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel() = SceneViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to theo.id)), characters, scene, voices, pictures
    ).also { vm -> backgroundScope.launch(dispatcher) { vm.uiState.collect {} } }

    private fun page(chat: ChatRef, on: Boolean) {
        scene.mindRead.value = ChatMindRead(chat, on)
    }

    private val SceneViewModel.state get() = uiState.value

    @Test
    fun `pictures can be made unless SillyTavern is too old`() = runTest(dispatcher) {
        val vm = viewModel()
        assertTrue(vm.state.canHavePictures)
        pictures.settings.value = PictureSettings(isSupported = false)
        assertFalse(vm.state.canHavePictures)
        pictures.settings.value = PictureSettings()
        assertTrue(vm.state.canHavePictures)
    }

    @Test
    fun `voice notes need character voices, and stop when Chat is left`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.state.hasVoices)
        voices.service.value = VoiceService.None
        assertFalse(vm.state.hasVoices)
        voices.service.value = VoiceService.ThisPhone
        assertTrue(vm.state.hasVoices)
        vm.onChatLeft()
        assertEquals(1, voices.stops)
    }

    @Test
    fun `whose voice it is follows the choice, the service and the list`() = runTest(dispatcher) {
        voices.service.value = VoiceService.Kokoro
        val vm = viewModel()
        assertEquals(CharacterVoice.NotChosen, vm.state.voice)
        voices.chooseForCharacter(theo.id, null)
        assertEquals(CharacterVoice.Default, vm.state.voice)
        vm.open()
        assertEquals("no name to read", 0, voices.loads)

        voices.chooseForCharacter(theo.id, "b")
        assertEquals(CharacterVoice.Own(null), vm.state.voice)
        voices.ofService = FakeVoiceRepository.voices("a", "b")
        vm.open()
        assertEquals(1, voices.loads)
        assertEquals("b", (vm.state.voice as CharacterVoice.Own).voice?.id)
        voices.voices.value = FakeVoiceRepository.voices("a")
        assertEquals("a voice that is gone", CharacterVoice.Default, vm.state.voice)

        voices.choices.value = VoiceChoices()
        assertEquals("another service", CharacterVoice.NotChosen, vm.state.voice)
    }

    @Test
    fun `the voice sheet says what it was open for, once`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openVoiceSheet(VoiceSheetUse.GetVoiceNote, "Theo - 1")
        assertEquals(VoiceSheetUse.GetVoiceNote, vm.state.voiceSheet)
        assertTrue(vm.onVoiceSaved("Theo - 1"))
        assertNull(vm.state.voiceSheet)
        assertFalse("closed already", vm.onVoiceSaved("Theo - 1"))

        vm.openVoiceSheet(VoiceSheetUse.Change, "Theo - 1")
        assertFalse("only a change", vm.onVoiceSaved("Theo - 1"))
    }

    @Test
    fun `a voice saved after another chat opened, or after the sheet closed, asks for nothing`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.openVoiceSheet(VoiceSheetUse.GetVoiceNote, "Theo - 1")
        assertFalse(vm.onVoiceSaved("Theo - 2"))
        assertNull(vm.state.voiceSheet)

        vm.openVoiceSheet(VoiceSheetUse.GetVoiceNote, "Theo - 1")
        vm.closeVoiceSheet()
        assertFalse(vm.onVoiceSaved("Theo - 1"))

        vm.openVoiceSheet(VoiceSheetUse.GetVoiceNote, null)
        assertFalse("no chat is known", vm.onVoiceSaved(null))
    }

    @Test
    fun `voices that were set up go on only in the chat it began in, once`() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.takeSetUp("Theo - 1", isSetUp = true))
        vm.onSetUpVoices("Theo - 1")
        assertNull(vm.takeSetUp("Theo - 2", isSetUp = true))
        assertNull("forgotten", vm.takeSetUp("Theo - 1", isSetUp = true))
        vm.onSetUpVoices("Theo - 1")
        assertEquals(VoiceSheetUse.GetVoiceNote, vm.takeSetUp("Theo - 1", isSetUp = true))
        assertNull(vm.takeSetUp("Theo - 1", isSetUp = true))
        vm.onSetUpVoices("Theo - 1")
        assertNull("Back without setting them up", vm.takeSetUp("Theo - 1", isSetUp = false))
    }

    @Test
    fun `a tap on a card's setup button is passed on, and no sheet opens afterwards`() = runTest(dispatcher) {
        val vm = viewModel()
        var taps = 0
        backgroundScope.launch(dispatcher) { vm.setUpTaps.collect { taps++ } }
        voices.setUpTaps.tryEmit(Unit)
        assertEquals(1, taps)
        assertNull(vm.takeSetUp("Theo - 1", isSetUp = true))
        assertFalse(vm.isVoiceSheetOpen)
    }

    @Test
    fun `the voice sheet that led to Character voices opens again, in its own chat only`() = runTest(dispatcher) {
        voices.use(VoiceService.Kokoro)
        val vm = viewModel()
        for (use in VoiceSheetUse.entries) for (isSetUp in listOf(false, true)) {
            vm.openVoiceSheet(use, "Theo - 1")
            vm.onSetUpVoicesFromSheet()
            assertFalse(vm.isVoiceSheetOpen)
            vm.onSetUpVoicesFromSheet()
            assertEquals(use, vm.takeSetUp("Theo - 1", isSetUp))
            assertNull("once", vm.takeSetUp("Theo - 1", isSetUp))
        }
        vm.openVoiceSheet(VoiceSheetUse.Change, "Theo - 1")
        vm.onSetUpVoicesFromSheet()
        assertNull("another chat", vm.takeSetUp("Theo - 2", isSetUp = false))

        vm.openVoiceSheet(VoiceSheetUse.Change, "Theo - 1")
        vm.onSetUpVoicesFromSheet()
        voices.use(VoiceService.None)
        assertNull("no voices any more", vm.takeSetUp("Theo - 1", isSetUp = false))
    }

    @Test
    fun `the chip follows the open chat and is off while its state is unknown`() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.state.mindRead)
        page(first, true)
        assertEquals(true, vm.state.mindRead)
        page(second, false)
        assertEquals(false, vm.state.mindRead)
        page(ChatRef("Mara.png", "Mara - 1"), true)
        assertNull("another character's chat", vm.state.mindRead)
        assertEquals("nothing is asked while the sheet is closed", 0, scene.requests)
    }

    @Test
    fun `opened before the state is known it asks once, and the switch waits for the answer`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        assertTrue(vm.state.isOpen)
        assertFalse(vm.state.canSwitch)
        assertNull(vm.state.problem)
        assertEquals(1, scene.requests)
        vm.setMindRead(true)
        assertTrue("nothing to change yet", scene.changes.isEmpty())

        page(first, true)
        assertTrue(vm.state.canSwitch)
        advanceTimeBy(SceneViewModel.LOAD_LIMIT * 2)
        assertNull(vm.state.problem)
    }

    @Test
    fun `no answer in 10 seconds says so, and a late one still counts`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        advanceTimeBy(SceneViewModel.LOAD_LIMIT - 1.milliseconds)
        runCurrent()
        assertNull(vm.state.problem)
        advanceTimeBy(2.milliseconds)
        assertEquals(SceneProblem.LoadFailed, vm.state.problem)
        assertFalse(vm.state.canSwitch)

        page(first, false)
        assertNull(vm.state.problem)
        assertTrue(vm.state.canSwitch)
    }

    @Test
    fun `opening again asks again`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        advanceTimeBy(SceneViewModel.LOAD_LIMIT + 1.milliseconds)
        vm.dismiss()
        assertNull(vm.state.problem)
        vm.open()
        assertNull(vm.state.problem)
        assertEquals(2, scene.requests)
    }

    @Test
    fun `the switch moves right away, waits while saving, and stays`() = runTest(dispatcher) {
        val vm = viewModel()
        page(first, false)
        vm.open()
        val gate = CompletableDeferred<Unit>().also { scene.gate = it }
        vm.setMindRead(true)
        assertEquals(true, vm.state.mindRead)
        assertFalse(vm.state.canSwitch)
        vm.setMindRead(false)
        assertEquals(listOf(ChatMindRead(first, true)), scene.changes)

        gate.complete(Unit)
        assertEquals(true, vm.state.mindRead)
        assertTrue(vm.state.canSwitch)
        assertNull(vm.state.problem)
    }

    @Test
    fun `a change that fails or finds a reply running moves back and says why, until the next try`() = runTest(dispatcher) {
        val vm = viewModel()
        page(first, false)
        vm.open()
        listOf(
            MindReadChange.Failed to SceneProblem.NotSaved,
            MindReadChange.Busy to SceneProblem.Busy,
            MindReadChange.Loading to SceneProblem.ChatLoading
        ).forEach { (result, problem) ->
            scene.result = result
            vm.setMindRead(true)
            assertEquals(false, vm.state.mindRead)
            assertTrue(vm.state.canSwitch)
            assertEquals(problem, vm.state.problem)
        }
        scene.result = MindReadChange.Saved
        vm.setMindRead(true)
        assertNull(vm.state.problem)
    }

    @Test
    fun `closing the sheet lets the change finish, and a failure shows only as the real state`() = runTest(dispatcher) {
        val vm = viewModel()
        page(first, false)
        vm.open()
        val gate = CompletableDeferred<Unit>().also { scene.gate = it }
        scene.result = MindReadChange.Failed
        vm.setMindRead(true)
        vm.dismiss()
        vm.open()
        assertEquals("still saving", true, vm.state.mindRead)
        assertFalse(vm.state.canSwitch)

        gate.complete(Unit)
        assertEquals(false, vm.state.mindRead)
        assertNull(vm.state.problem)
        assertTrue(vm.state.canSwitch)
    }

    @Test
    fun `another chat opened while saving shows its own state and gets no message`() = runTest(dispatcher) {
        val vm = viewModel()
        page(first, false)
        vm.open()
        val gate = CompletableDeferred<Unit>().also { scene.gate = it }
        scene.result = MindReadChange.Failed
        vm.setMindRead(true)
        page(second, false)
        assertEquals(false, vm.state.mindRead)

        gate.complete(Unit)
        assertEquals(false, vm.state.mindRead)
        assertNull(vm.state.problem)
    }
}
