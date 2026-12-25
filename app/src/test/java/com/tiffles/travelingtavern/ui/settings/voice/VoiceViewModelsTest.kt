package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository.Companion.voices
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.PhoneVoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.ui.characters.create.CharacterVoiceRow
import com.tiffles.travelingtavern.ui.characters.create.CharacterVoiceViewModel
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The three Voice pages and Edit character's row, on one fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceViewModelsTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val voiceRepository = FakeVoiceRepository()
    private val page = FakePageRepository()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> TestScope.watch(flow: Flow<T>): List<T> =
        mutableListOf<T>().also { seen -> backgroundScope.launch(dispatcher) { flow.collect { seen += it } } }

    // Voice

    @Test
    fun `the Voice page before and after it is set up`() = runTest(dispatcher) {
        voiceRepository.service.value = null
        val vm = VoiceSettingsViewModel(voiceRepository, page)
        watch(vm.uiState)
        assertEquals(VoiceSettingsUiState.Loading, vm.uiState.value)
        voiceRepository.service.value = VoiceService.None
        assertEquals(VoiceService.None, (vm.uiState.value as VoiceSettingsUiState.Content).service)
        voiceRepository.service.value = VoiceService.ThisPhone
        voiceRepository.choices.value = PhoneVoiceChoices(everyone = "b")
        assertEquals(VoiceSettingsUiState.Content(VoiceService.ThisPhone, everyone = 2), vm.uiState.value)
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(VoiceSettingsUiState.Error(PageError.Unreachable), vm.uiState.value)
    }

    // Character voices

    private fun TestScope.characterVoices(saved: VoiceService): CharacterVoicesViewModel {
        voiceRepository.service.value = saved
        return CharacterVoicesViewModel(voiceRepository, page).also { watch(it.uiState); it.loadVoices() }
    }

    private val CharacterVoicesViewModel.content get() = uiState.value as CharacterVoicesUiState.Content

    @Test
    fun `This phone waits for its button, then the page closes`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        val closes = watch(vm.saved)
        vm.show(VoiceService.ThisPhone)
        assertEquals(VoiceService.ThisPhone, vm.content.shown)
        assertTrue(vm.content.offersThisPhone)
        assertEquals(emptyList<VoiceService>(), voiceRepository.services)
        vm.useThisPhone()
        assertEquals(listOf(VoiceService.ThisPhone), voiceRepository.services)
        assertEquals(1, closes.size)
        assertFalse(vm.content.offersThisPhone)
    }

    @Test
    fun `None saves at once and keeps the chosen voices, but not when it is already so`() = runTest(dispatcher) {
        val chosen = PhoneVoiceChoices("b", mapOf("Theo.png" to "c"))
        voiceRepository.choices.value = chosen
        val vm = characterVoices(VoiceService.ThisPhone)
        val closes = watch(vm.saved)
        vm.show(VoiceService.None)
        assertEquals(listOf(VoiceService.None), voiceRepository.services)
        assertEquals(chosen, voiceRepository.choices.value)
        vm.show(VoiceService.None)
        assertEquals(1, voiceRepository.services.size)
        assertEquals(0, closes.size)
    }

    @Test
    fun `a failed save says so and shows what is really in use`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.ThisPhone)
        voiceRepository.change = VoiceServiceChange.Failed
        vm.show(VoiceService.None)
        assertEquals(VoiceService.ThisPhone, vm.content.shown)
        assertEquals(VoiceSaveProblem.Failed, vm.content.problem)

        voiceRepository.service.value = VoiceService.None
        voiceRepository.change = VoiceServiceChange.Newer
        vm.show(VoiceService.ThisPhone)
        assertNull(vm.content.problem)
        vm.useThisPhone()
        assertEquals(VoiceSaveProblem.Newer, vm.content.problem)
        assertTrue(vm.content.offersThisPhone)
    }

    @Test
    fun `nothing else can be tapped while it saves`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        val gate = CompletableDeferred<Unit>()
        voiceRepository.saveGate = gate
        vm.show(VoiceService.ThisPhone)
        vm.useThisPhone()
        vm.useThisPhone()
        vm.show(VoiceService.None)
        assertTrue(vm.content.isSaving)
        gate.complete(Unit)
        assertEquals(listOf(VoiceService.ThisPhone), voiceRepository.services)
        assertEquals(VoiceService.ThisPhone, vm.content.shown)
    }

    @Test
    fun `a phone without voices for its language, or without an engine, offers no button`() = runTest(dispatcher) {
        voiceRepository.onPhone = PhoneVoices(voices("fr").all, hasPhoneLanguage = false)
        val vm = characterVoices(VoiceService.None)
        vm.show(VoiceService.ThisPhone)
        assertEquals(PhoneVoicesState.None, vm.content.phone)
        assertFalse(vm.content.offersThisPhone)
        voiceRepository.onPhone = null
        vm.loadVoices()
        assertEquals(PhoneVoicesState.Failed, vm.content.phone)
        voiceRepository.onPhone = voices("a")
        vm.loadVoices()
        assertTrue(vm.content.offersThisPhone)
    }

    // The voice list

    private val theo = CharacterSummary(id = "Theo.png", name = "Theo", avatarUrl = "", portraitUrl = "", lastChatAt = null)

    private fun TestScope.pick(characterId: String? = null, handle: SavedStateHandle = SavedStateHandle()): VoicePickViewModel {
        handle[Routes.FullScreen.VoicePick.ARG_CHARACTER_ID] = characterId
        val characters = FakeCharacterRepository().apply { characters.value = listOf(theo) }
        return VoicePickViewModel(handle, voiceRepository, characters).also { watch(it.uiState); it.loadVoices() }
    }

    private val VoicePickViewModel.list get() = uiState.value.list as VoiceList.Loaded

    @Test
    fun `the voice for everyone starts at the first, and Save keeps the pick`() = runTest(dispatcher) {
        val vm = pick()
        val closes = watch(vm.saved)
        assertNull(vm.uiState.value.characterName)
        assertEquals("a", vm.list.selected)
        vm.pick("c")
        assertEquals("c", vm.list.selected)
        assertNull(voiceRepository.choices.value.everyone)
        vm.save()
        assertEquals("c", voiceRepository.choices.value.everyone)
        assertEquals(1, closes.size)
    }

    @Test
    fun `a character starts at Same as everyone, takes a voice and gives it back`() = runTest(dispatcher) {
        voiceRepository.choices.value = PhoneVoiceChoices(everyone = "b")
        val vm = pick(theo.id)
        assertEquals("Theo", vm.uiState.value.characterName)
        assertNull(vm.list.selected)
        assertEquals(2, vm.list.everyone.number)
        vm.pick("c")
        vm.save()
        assertEquals(mapOf(theo.id to "c"), voiceRepository.choices.value.characters)
        vm.pick(null)
        assertNull(vm.list.selected)
        vm.save()
        assertEquals(emptyMap<String, String>(), voiceRepository.choices.value.characters)
    }

    @Test
    fun `a pick survives Android closing the app, and a failed save`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        pick(theo.id, handle).pick("b")
        val vm = pick(theo.id, handle)
        assertEquals("b", vm.list.selected)
        voiceRepository.canStore = false
        vm.save()
        assertEquals(VoicePickProblem.NotSaved, vm.uiState.value.problem)
        assertEquals("b", vm.list.selected)
        assertFalse(vm.uiState.value.isSaving)
    }

    @Test
    fun `one sample at a time, a second tap stops it, and a failure is said`() = runTest(dispatcher) {
        val vm = pick()
        vm.toggleSample("a")
        assertEquals(VoiceSample("a", isPlaying = true), vm.uiState.value.sample)
        vm.toggleSample("b")
        assertEquals("b", vm.uiState.value.sample?.voiceId)
        voiceRepository.samples[0].second.complete(false)
        assertEquals("b", vm.uiState.value.sample?.voiceId)
        vm.toggleSample("b")
        assertNull(vm.uiState.value.sample)
        assertNull(vm.uiState.value.problem)
        vm.toggleSample("c")
        voiceRepository.samples[2].second.complete(false)
        assertEquals(VoicePickProblem.SampleFailed, vm.uiState.value.problem)
        assertNull(vm.uiState.value.sample)
    }

    @Test
    fun `no voices, no engine, then voices again`() = runTest(dispatcher) {
        voiceRepository.onPhone = voices()
        val vm = pick()
        assertEquals(VoiceList.None, vm.uiState.value.list)
        voiceRepository.onPhone = null
        vm.loadVoices()
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        voiceRepository.onPhone = voices("a")
        vm.loadVoices()
        assertEquals("a", vm.list.selected)
    }

    // Edit character's row

    @Test
    fun `the row in Edit character shows only once there are voices, for a character that exists`() = runTest(dispatcher) {
        voiceRepository.service.value = VoiceService.None
        val vm = CharacterVoiceViewModel(voiceRepository)
        watch(vm.row)
        vm.onCharacter(theo.id)
        assertEquals(CharacterVoiceRow.Hidden, vm.row.value)
        voiceRepository.service.value = VoiceService.ThisPhone
        assertEquals(CharacterVoiceRow.SameAsEveryone, vm.row.value)
        voiceRepository.choices.value = PhoneVoiceChoices(characters = mapOf(theo.id to "c"))
        assertEquals(CharacterVoiceRow.Own(3), vm.row.value)
        vm.onCharacter(null)
        assertEquals(CharacterVoiceRow.Hidden, vm.row.value)
    }
}
