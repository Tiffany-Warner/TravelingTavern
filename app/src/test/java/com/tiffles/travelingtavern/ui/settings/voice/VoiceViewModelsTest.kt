package com.tiffles.travelingtavern.ui.settings.voice

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeAppPromptRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository.Companion.voices
import com.tiffles.travelingtavern.domain.model.voice.VoiceFailure
import com.tiffles.travelingtavern.domain.voicePrompts
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.chats.AppPromptKind
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.Voice
import com.tiffles.travelingtavern.domain.model.voice.VoiceChoices
import com.tiffles.travelingtavern.domain.model.voice.VoiceConnectResult
import com.tiffles.travelingtavern.domain.model.voice.VoiceModel
import com.tiffles.travelingtavern.domain.model.voice.VoiceQuality
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceSetup
import com.tiffles.travelingtavern.domain.model.voice.Voices
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceChange
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
import kotlin.time.Duration.Companion.seconds

/** The Voice pages and Edit character's row, on one fake repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class VoiceViewModelsTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val voiceRepository = FakeVoiceRepository()
    private val prompts = FakeAppPromptRepository().apply { saved = Result.success(voicePrompts()) }
    private val page = FakePageRepository()
    private val chatDisplay = object : ChatDisplayRepository {
        override val textSize = MutableStateFlow<MessageTextSize?>(null)
        override fun chooseTextSize(size: MessageTextSize) = Unit
        override val showsEmotions = MutableStateFlow<Boolean?>(false)
        override fun setShowsEmotions(isOn: Boolean) {
            showsEmotions.value = isOn
        }
    }

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun <T> TestScope.watch(flow: Flow<T>): List<T> =
        mutableListOf<T>().also { seen -> backgroundScope.launch(dispatcher) { flow.collect { seen += it } } }

    // Voice

    @Test
    fun `the Voice page shows loading, then which service is in use`() = runTest(dispatcher) {
        voiceRepository.use(null)
        val vm = VoiceSettingsViewModel(voiceRepository, prompts, page, chatDisplay)
        watch(vm.uiState)
        assertEquals(VoiceSettingsUiState.Loading, vm.uiState.value)
        voiceRepository.use(VoiceService.None)
        assertEquals(VoiceService.None, (vm.uiState.value as VoiceSettingsUiState.Content).service)
        voiceRepository.use(VoiceService.ThisPhone)
        voiceRepository.choices.value = VoiceChoices(everyone = "b")
        assertEquals(VoiceSettingsUiState.Content(VoiceService.ThisPhone, default = voices("a", "b").all[1]), vm.uiState.value)
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(VoiceSettingsUiState.Error(PageError.Unreachable), vm.uiState.value)
    }

    private fun TestScope.voicePage(saved: VoiceSettings = VoiceSettings(VoiceSetup(VoiceService.None))): VoiceSettingsViewModel {
        voiceRepository.use(VoiceService.None, saved)
        return VoiceSettingsViewModel(voiceRepository, prompts, page, chatDisplay).also { watch(it.uiState) }
    }

    private val VoiceSettingsViewModel.content get() = uiState.value as VoiceSettingsUiState.Content

    @Test
    fun `the Tone prompt shows only for a voice that follows directions`() = runTest(dispatcher) {
        assertEquals(false, voicePage().content.hasTonePrompt)
        assertEquals(true, voicePage(VoiceSettings(VoiceSetup(VoiceService.None), canDirect = true)).content.hasTonePrompt)
    }

    @Test
    fun `Show added emotions is offered for a voice that can act, and stays visible while it is on`() = runTest(dispatcher) {
        val acting = VoiceSettings(VoiceSetup(VoiceService.None), canAct = true)
        assertNull(voicePage().content.showsEmotions)
        val vm = voicePage(acting)
        assertEquals(false, vm.content.showsEmotions)
        vm.setShowsEmotions(true)
        assertEquals(true, vm.content.showsEmotions)
        assertEquals(true, voicePage().content.showsEmotions)
    }

    @Test
    fun `the prompts are marked as edited, and the marks stay when a later read fails`() = runTest(dispatcher) {
        val vm = voicePage()
        assertNull(vm.content.editedPrompts)
        vm.loadPrompts()
        assertEquals(emptySet<AppPromptKind>(), vm.content.editedPrompts)
        prompts.saved = Result.success(voicePrompts(isEdited = true))
        page.pageReady.emit(Unit)
        assertEquals(setOf(AppPromptKind.VoiceNote), vm.content.editedPrompts)
        prompts.saved = Result.failure(IllegalStateException())
        vm.loadPrompts()
        assertEquals(setOf(AppPromptKind.VoiceNote), vm.content.editedPrompts)
        assertEquals(setOf(AppPromptSet.Voice), prompts.setsRead.toSet())
    }

    // Your voice

    private fun TestScope.yourVoice(
        toText: TextService = TextService.ThisPhone,
        keys: Set<TextService> = emptySet(),
        handle: SavedStateHandle = SavedStateHandle()
    ): YourVoiceViewModel {
        voiceRepository.use(VoiceService.None, VoiceSettings(VoiceSetup(VoiceService.None), toText = toText, textKeys = keys))
        return YourVoiceViewModel(handle, voiceRepository, page).also { watch(it.uiState) }
    }

    private val YourVoiceViewModel.content get() = uiState.value as YourVoiceUiState.Content

    @Test
    fun `Your voice opens on what is in use, and tapping a chip changes only what shows`() = runTest(dispatcher) {
        val vm = yourVoice()
        assertEquals(VoiceSource.ThisPhone, vm.content.shown)
        assertTrue(vm.content.isInUse)
        vm.useThisPhone()
        vm.show(VoiceSource.Service)
        assertEquals(VoiceSource.Service, vm.content.shown)
        assertFalse(vm.content.isInUse)
        assertTrue(voiceRepository.textServices.isEmpty())

        val other = yourVoice(toText = TextService.Groq)
        assertEquals(VoiceSource.Service, other.content.shown)
        assertTrue(other.content.isInUse)
        other.pickService(TextService.Mistral)
        assertFalse(other.content.isInUse)
    }

    @Test
    fun `Use this phone saves once and closes, or stays open and says that it failed`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = yourVoice(toText = TextService.Groq, handle = handle)
        val closes = watch(vm.saved)
        vm.show(VoiceSource.ThisPhone)
        assertEquals(VoiceSource.ThisPhone, yourVoice(toText = TextService.Groq, handle = handle).content.shown)
        voiceRepository.change = VoiceServiceChange.Failed
        vm.useThisPhone()
        assertEquals(VoiceSaveProblem.Failed, vm.content.problem)
        vm.show(VoiceSource.ThisPhone)
        assertNull(vm.content.problem)

        voiceRepository.change = VoiceServiceChange.Saved
        voiceRepository.saveGate = CompletableDeferred()
        vm.useThisPhone()
        vm.useThisPhone()
        vm.show(VoiceSource.Service)
        assertTrue(vm.content.isSaving)
        assertEquals(VoiceSource.ThisPhone, vm.content.shown)
        voiceRepository.saveGate?.complete(Unit)
        assertEquals(List(2) { TextService.ThisPhone to "" }, voiceRepository.textServices)
        assertTrue(vm.content.isInUse)
        assertEquals(1, closes.size)
    }

    @Test
    fun `no service is picked at first, and one without a key can't be used`() = runTest(dispatcher) {
        val vm = yourVoice(keys = setOf(TextService.Mistral))
        assertNull(vm.content.service)
        assertFalse(vm.content.canUse(hasTypedKey = true))
        vm.pickService(TextService.Groq)
        assertFalse(vm.content.hasSavedKey)
        vm.useService()
        assertTrue(voiceRepository.textServices.isEmpty())
        vm.pickService(TextService.Mistral)
        assertTrue(vm.content.hasSavedKey)
        assertTrue(vm.content.canUse(hasTypedKey = false))
    }

    @Test
    fun `Use this service sends the typed key once, clears the field and closes`() = runTest(dispatcher) {
        val vm = yourVoice()
        val closes = watch(vm.saved)
        vm.pickService(TextService.OpenAi)
        vm.keyField.setTextAndPlaceCursorAtEnd(" abc ")
        voiceRepository.saveGate = CompletableDeferred()
        vm.useService()
        vm.useService()
        vm.pickService(TextService.Groq)
        assertEquals(YourVoiceUiState.Content(VoiceSource.Service, TextService.ThisPhone, TextService.OpenAi, isSaving = true), vm.content)
        assertEquals("", vm.keyField.text.toString())
        assertTrue(closes.isEmpty())
        voiceRepository.saveGate?.complete(Unit)
        assertEquals(listOf(TextService.OpenAi to "abc"), voiceRepository.textServices)
        assertEquals(1, closes.size)
    }

    @Test
    fun `a service with a saved key is used without typing one, and a failed save keeps the page open`() = runTest(dispatcher) {
        val vm = yourVoice(toText = TextService.ElevenLabs, keys = setOf(TextService.ElevenLabs))
        val closes = watch(vm.saved)
        assertEquals(TextService.ElevenLabs, vm.content.service)
        voiceRepository.change = VoiceServiceChange.Failed
        vm.useService()
        assertEquals(
            YourVoiceUiState.Content(
                VoiceSource.Service, TextService.ElevenLabs, TextService.ElevenLabs, hasSavedKey = true, problem = VoiceSaveProblem.Failed
            ),
            vm.content
        )
        assertTrue(closes.isEmpty())
        voiceRepository.change = VoiceServiceChange.Saved
        vm.useService()
        assertNull(vm.content.problem)
        assertEquals(1, closes.size)
        assertEquals(List(2) { TextService.ElevenLabs to "" }, voiceRepository.textServices)
    }

    @Test
    fun `a key whose save failed is back in the field and goes along with the next try`() = runTest(dispatcher) {
        val vm = yourVoice(toText = TextService.Groq, keys = setOf(TextService.Groq))
        vm.keyField.setTextAndPlaceCursorAtEnd("abc")
        voiceRepository.change = VoiceServiceChange.Failed
        vm.useService()
        assertEquals("abc", vm.keyField.text.toString())
        voiceRepository.change = VoiceServiceChange.Saved
        vm.useService()
        assertEquals("", vm.keyField.text.toString())
        assertEquals(List(2) { TextService.Groq to "abc" }, voiceRepository.textServices)
    }

    @Test
    fun `switching the service clears a typed key, and the picked service comes back after Android closed the app`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = yourVoice(handle = handle)
        vm.pickService(TextService.Groq)
        vm.keyField.setTextAndPlaceCursorAtEnd("abc")
        vm.pickService(TextService.Groq)
        assertEquals("abc", vm.keyField.text.toString())
        vm.pickService(TextService.Mistral)
        assertEquals("", vm.keyField.text.toString())
        assertEquals(TextService.Mistral, yourVoice(handle = handle).content.service)
    }

    @Test
    fun `an unreachable SillyTavern shows its error, but not while a save runs`() = runTest(dispatcher) {
        val vm = yourVoice(keys = setOf(TextService.Groq))
        vm.pickService(TextService.Groq)
        voiceRepository.saveGate = CompletableDeferred()
        vm.useService()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertTrue(vm.content.isSaving)
        voiceRepository.change = VoiceServiceChange.Failed
        voiceRepository.saveGate?.complete(Unit)
        assertEquals(YourVoiceUiState.Error(PageError.Unreachable), vm.uiState.value)
    }

    // Character voices

    private fun TestScope.characterVoices(saved: VoiceService, handle: SavedStateHandle = SavedStateHandle()): CharacterVoicesViewModel {
        voiceRepository.use(saved)
        return CharacterVoicesViewModel(handle, voiceRepository, page).also { watch(it.uiState); it.loadVoices() }
    }

    private val CharacterVoicesViewModel.content get() = uiState.value as CharacterVoicesUiState.Content

    @Test
    fun `This phone waits for its button, then the page closes`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        val closes = watch(vm.saved)
        vm.show(VoiceSource.ThisPhone)
        assertEquals(VoiceSource.ThisPhone, vm.content.shown)
        assertTrue(vm.content.offersThisPhone)
        assertEquals(emptyList<VoiceService>(), voiceRepository.services)
        vm.useThisPhone()
        assertEquals(listOf(VoiceService.ThisPhone), voiceRepository.services)
        assertEquals(1, closes.size)
        assertFalse(vm.content.offersThisPhone)
    }

    @Test
    fun `None saves at once and keeps the chosen voices, and does nothing when it is already in use`() = runTest(dispatcher) {
        val chosen = VoiceChoices("b", mapOf("Theo.png" to "c"))
        voiceRepository.choices.value = chosen
        val vm = characterVoices(VoiceService.ThisPhone)
        val closes = watch(vm.saved)
        vm.show(VoiceSource.None)
        assertEquals(listOf(VoiceService.None), voiceRepository.services)
        assertEquals(chosen, voiceRepository.choices.value)
        vm.show(VoiceSource.None)
        assertEquals(1, voiceRepository.services.size)
        assertEquals(0, closes.size)
    }

    @Test
    fun `a failed save says so and shows what is really in use`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.ThisPhone)
        voiceRepository.change = VoiceServiceChange.Failed
        vm.show(VoiceSource.None)
        assertEquals(VoiceSource.ThisPhone, vm.content.shown)
        assertEquals(VoiceSaveProblem.Failed, vm.content.problem)

        voiceRepository.use(VoiceService.None)
        voiceRepository.change = VoiceServiceChange.Newer
        vm.show(VoiceSource.ThisPhone)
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
        vm.show(VoiceSource.ThisPhone)
        vm.useThisPhone()
        vm.useThisPhone()
        vm.show(VoiceSource.None)
        assertTrue(vm.content.isSaving)
        gate.complete(Unit)
        assertEquals(listOf(VoiceService.ThisPhone), voiceRepository.services)
        assertEquals(VoiceSource.ThisPhone, vm.content.shown)
    }

    @Test
    fun `Use this phone isn't offered when the phone has no voices for its language`() = runTest(dispatcher) {
        voiceRepository.onPhone = Voices(voices("fr").all, hasPhoneLanguage = false)
        val vm = characterVoices(VoiceService.None)
        vm.show(VoiceSource.ThisPhone)
        assertEquals(PhoneVoicesState.None, vm.content.phone)
        assertFalse(vm.content.offersThisPhone)
        voiceRepository.onPhone = null
        vm.loadVoices()
        assertEquals(PhoneVoicesState.Failed, vm.content.phone)
        voiceRepository.onPhone = voices("a")
        vm.loadVoices()
        assertTrue(vm.content.offersThisPhone)
    }

    // A voice service

    private val filledIn = VoiceServiceForm(model = "a", otherAddress = "https://192.0.2.1/v1", otherModel = "tts", otherVoices = "Ann, Ben")

    @Test
    fun `no service is picked at first, and Connect is off until the picked one has what it needs`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        vm.show(VoiceSource.Service)
        assertNull(vm.content.service.service)
        assertFalse(vm.content.offersConnect)
        fun can(service: VoiceService, form: VoiceServiceForm, key: Boolean = false): Boolean {
            vm.pickService(service)
            vm.changeForm(form)
            return vm.content.service.canConnect(key)
        }
        assertFalse(can(VoiceService.ElevenLabs, filledIn))
        assertTrue(can(VoiceService.ElevenLabs, filledIn, key = true))
        assertFalse(can(VoiceService.Kokoro, filledIn))
        assertTrue(can(VoiceService.Kokoro, filledIn.copy(kokoroAddress = "127.0.0.1:8880")))
        assertFalse(can(VoiceService.OpenRouter, filledIn))
        assertTrue(can(VoiceService.OpenRouter, filledIn, key = true))
        assertFalse(can(VoiceService.OpenRouter, filledIn.copy(model = "gone"), key = true))
        assertFalse(can(VoiceService.OpenRouter, filledIn.copy(model = "b", modelVoices = " , "), key = true))
        assertTrue(can(VoiceService.OpenRouter, filledIn.copy(model = "b", modelVoices = "Ann"), key = true))
        assertTrue(can(VoiceService.Other, filledIn))
        assertFalse(can(VoiceService.Other, filledIn.copy(otherVoices = ",")))
        assertFalse(can(VoiceService.Other, filledIn.copy(otherModel = " ")))
    }

    @Test
    fun `Connect sends the key once, clears the field and closes when it worked`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        val closes = watch(vm.saved)
        vm.show(VoiceSource.Service)
        vm.pickService(VoiceService.OpenRouter)
        vm.changeForm(filledIn)
        vm.keyField.setTextAndPlaceCursorAtEnd(" a key ")
        val gate = CompletableDeferred<Unit>()
        voiceRepository.saveGate = gate
        vm.connect()
        vm.connect()
        assertEquals("", vm.keyField.text.toString())
        assertTrue(vm.content.service.isConnecting)
        vm.show(VoiceSource.None)
        vm.changeForm(VoiceServiceForm())
        gate.complete(Unit)
        assertEquals(listOf(Triple(VoiceService.OpenRouter, filledIn, "a key")), voiceRepository.connects)
        assertEquals(emptyList<VoiceService>(), voiceRepository.services)
        assertEquals(1, closes.size)
    }

    @Test
    fun `a service that can't be connected keeps the fields and says what to check`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.ThisPhone)
        val closes = watch(vm.saved)
        vm.show(VoiceSource.Service)
        vm.pickService(VoiceService.Other)
        vm.changeForm(filledIn)
        val ends = mapOf(
            VoiceConnectResult.Failed to VoiceSaveProblem.NotConnected(VoiceService.Other),
            VoiceConnectResult.MaybeBlocked to VoiceSaveProblem.NotConnected(VoiceService.Other, maybeBlocked = true),
            VoiceConnectResult.NotLocal to VoiceSaveProblem.NotLocal,
            VoiceConnectResult.Newer to VoiceSaveProblem.Newer,
            VoiceConnectResult.NotSaved to VoiceSaveProblem.Failed
        )
        ends.forEach { (result, problem) ->
            voiceRepository.connectResult = result
            vm.connect()
            assertEquals(problem, vm.content.problem)
            assertEquals(filledIn, vm.content.service.form)
            assertFalse(vm.content.isBusy)
        }
        assertEquals(VoiceService.ThisPhone, vm.content.saved)
        assertEquals(0, closes.size)
        vm.changeForm(filledIn.copy(otherModel = "tts-2"))
        assertNull(vm.content.problem)
    }

    @Test
    fun `Cancel ends a running Connect, which stays visible when the page reloads`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        vm.show(VoiceSource.Service)
        vm.pickService(VoiceService.Other)
        vm.changeForm(filledIn)
        voiceRepository.saveGate = CompletableDeferred()
        vm.connect()
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertTrue(vm.content.service.isConnecting)
        page.pageState.value = PageState.Ready
        vm.cancelConnect()
        assertEquals(1, voiceRepository.cancelled)
        assertFalse(vm.content.isBusy)
        assertNull(vm.content.problem)
    }

    @Test
    fun `a saved key counts only for the service and address it was saved for`() = runTest(dispatcher) {
        val vm = characterVoices(VoiceService.None)
        voiceRepository.use(
            VoiceService.Other,
            VoiceSettings(VoiceSetup(VoiceService.Other, filledIn), hasElevenLabsKey = true, otherKeyAddress = "https://192.0.2.1/v1")
        )
        assertEquals(VoiceSource.Service, vm.content.shown)
        assertEquals(VoiceService.Other, vm.content.service.service)
        assertTrue(vm.content.service.hasSavedKey)
        vm.changeForm(filledIn.copy(otherAddress = "https://192.0.2.2/v1"))
        assertFalse(vm.content.service.hasSavedKey)
        vm.keyField.setTextAndPlaceCursorAtEnd("key")
        vm.pickService(VoiceService.Other)
        assertEquals("key", vm.keyField.text.toString())
        vm.pickService(VoiceService.OpenRouter)
        assertEquals("", vm.keyField.text.toString())
        assertFalse(vm.content.service.hasSavedKey)
        vm.pickService(VoiceService.ElevenLabs)
        assertTrue(vm.content.service.hasSavedKey)
    }

    @Test
    fun `the fields survive Android closing the app, the key doesn't`() = runTest(dispatcher) {
        val handle = SavedStateHandle()
        val vm = characterVoices(VoiceService.None, handle)
        vm.show(VoiceSource.Service)
        vm.pickService(VoiceService.ElevenLabs)
        val form = filledIn.copy(quality = VoiceQuality.Natural, modelVoices = "x", kokoroAddress = "y")
        vm.changeForm(form)
        vm.keyField.setTextAndPlaceCursorAtEnd("secret")
        val again = characterVoices(VoiceService.None, handle)
        assertEquals(VoiceSource.Service, again.content.shown)
        assertEquals(VoiceService.ElevenLabs, again.content.service.service)
        assertEquals(form, again.content.service.form)
        assertEquals("", again.keyField.text.toString())
        assertTrue(handle.keys().none { handle.get<Any?>(it).toString().contains("secret") })
    }

    @Test
    fun `OpenRouter's models are read when they are needed, and again with Retry`() = runTest(dispatcher) {
        voiceRepository.models = null
        val vm = characterVoices(VoiceService.None)
        assertEquals(VoiceModelsState.Loading, vm.content.service.models)
        vm.show(VoiceSource.Service)
        vm.pickService(VoiceService.OpenRouter)
        assertEquals(VoiceModelsState.Failed, vm.content.service.models)
        voiceRepository.models = listOf(VoiceModel("a", "Model A", hasVoices = true))
        vm.loadModels()
        vm.changeForm(VoiceServiceForm(model = "a"))
        assertEquals("Model A", vm.content.service.model?.name)
    }

    @Test
    fun `the Voice page reads the voices again when another service is put in use`() = runTest(dispatcher) {
        val ofKokoro = Voices(listOf(Voice("bm_lewis", 1, "British, male", name = "Lewis")))
        val vm = VoiceSettingsViewModel(voiceRepository, prompts, page, chatDisplay)
        watch(vm.uiState)
        assertEquals(1, voiceRepository.loads)
        voiceRepository.ofService = ofKokoro
        voiceRepository.use(VoiceService.Kokoro)
        assertEquals(VoiceSettingsUiState.Content(VoiceService.Kokoro, ofKokoro.all[0]), vm.uiState.value)
        assertEquals(2, voiceRepository.loads)
    }

    @Test
    fun `a service's voices stay listed when reading them again fails`() = runTest(dispatcher) {
        voiceRepository.use(VoiceService.OpenRouter)
        val vm = pick()
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        assertTrue(vm.uiState.value.hasPaidSamples)
        voiceRepository.ofService = Voices(emptyList())
        vm.loadVoices()
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        voiceRepository.ofService = Voices(listOf(Voice("kore", 1, "", name = "Kore")))
        vm.loadVoices()
        assertEquals("kore", vm.list.selected)
        voiceRepository.ofService = null
        vm.loadVoices()
        assertEquals("kore", vm.list.selected)
        voiceRepository.ofService = Voices(listOf(Voice("bm_lewis", 1, "", name = "Lewis")))
        voiceRepository.use(VoiceService.Kokoro)
        assertEquals("bm_lewis", vm.list.selected)
        assertFalse(vm.uiState.value.hasPaidSamples)
    }

    // The voice list

    private val theo = CharacterSummary(id = "Theo.png", name = "Theo", avatarUrl = "", portraitUrl = "")

    private fun TestScope.pick(characterId: String? = null, handle: SavedStateHandle = SavedStateHandle()): VoicePickViewModel {
        handle[Routes.FullScreen.VoicePick.ARG_CHARACTER_ID] = characterId
        val characters = FakeCharacterRepository().apply { characters.value = listOf(theo) }
        return VoicePickViewModel(handle, voiceRepository, characters).also { watch(it.uiState); it.loadVoices() }
    }

    private val VoicePickViewModel.list get() = uiState.value.list as VoiceList.Loaded

    @Test
    fun `Default voice starts at the first voice, and Save keeps the picked one`() = runTest(dispatcher) {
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
    fun `a character starts with Default voice, and can take a voice and go back to it`() = runTest(dispatcher) {
        voiceRepository.choices.value = VoiceChoices(everyone = "b")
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
        assertEquals("a choice too", mapOf(theo.id to VoiceChoices.DEFAULT_VOICE), voiceRepository.choices.value.characters)
        assertNull(vm.list.selected)
    }

    @Test
    fun `a picked voice comes back after Android closed the app, and stays picked when saving fails`() = runTest(dispatcher) {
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
    fun `without the voices only Default voice can be saved`() = runTest(dispatcher) {
        voiceRepository.onPhone = null
        val vm = pick(theo.id)
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        assertTrue(vm.uiState.value.isDefaultPicked && vm.uiState.value.canSave)
        vm.save()
        assertEquals(mapOf(theo.id to VoiceChoices.DEFAULT_VOICE), voiceRepository.choices.value.characters)

        voiceRepository.choices.value = VoiceChoices(characters = mapOf(theo.id to "b"))
        assertFalse(vm.uiState.value.isDefaultPicked || vm.uiState.value.canSave)
        vm.save()
        assertEquals("b", voiceRepository.choices.value.characters[theo.id])
        vm.pick(null)
        assertTrue(vm.uiState.value.canSave)
        assertFalse("the default itself needs the list", pick().uiState.value.canSave)
    }

    @Test
    fun `closing the sheet drops the pick and stops the sample and the save`() = runTest(dispatcher) {
        val vm = pick(theo.id)
        val closes = watch(vm.saved)
        vm.toggleSample(null)
        assertEquals(VoiceSample(null, isPlaying = true), vm.uiState.value.sample)
        assertEquals("a", voiceRepository.samples.single().first)
        vm.toggleSample("a")
        assertEquals("a", vm.uiState.value.sample?.voiceId)
        vm.pick("c")
        vm.reset()
        assertNull(vm.uiState.value.sample)
        assertNull(vm.list.selected)

        val gate = CompletableDeferred<Unit>().also { voiceRepository.saveGate = it }
        vm.pick("c")
        vm.save()
        assertTrue(vm.uiState.value.isSaving)
        vm.reset()
        gate.complete(Unit)
        assertFalse(vm.uiState.value.isSaving)
        assertTrue(closes.isEmpty() && voiceRepository.choices.value.characters.isEmpty())
    }

    @Test
    fun `only one sample plays at a time, a second tap stops it, and a failure shows an error`() = runTest(dispatcher) {
        val vm = pick()
        vm.toggleSample("a")
        assertEquals(VoiceSample("a", isPlaying = true), vm.uiState.value.sample)
        vm.toggleSample("b")
        assertEquals("b", vm.uiState.value.sample?.voiceId)
        voiceRepository.samples[0].second.complete(VoiceFailure.Failed)
        assertEquals("b", vm.uiState.value.sample?.voiceId)
        vm.toggleSample("b")
        assertNull(vm.uiState.value.sample)
        assertNull(vm.uiState.value.problem)
        vm.toggleSample("c")
        voiceRepository.samples[2].second.complete(VoiceFailure.Failed)
        assertEquals(SampleProblem("c", VoiceFailure.Failed, VoiceService.ThisPhone), vm.uiState.value.sampleProblem)
        assertNull(vm.uiState.value.problem)
        assertNull(vm.uiState.value.sample)
    }

    @Test
    fun `a sample's problem belongs to its row, and goes with a new tap, another service and leaving`() = runTest(dispatcher) {
        voiceRepository.use(VoiceService.Kokoro)
        voiceRepository.ofService = voices("a", "b")
        val vm = pick(theo.id)
        fun fail(voiceId: String?, why: VoiceFailure) {
            vm.toggleSample(voiceId)
            assertNull("gone while it is tried", vm.uiState.value.sampleProblem)
            voiceRepository.samples.last().second.complete(why)
            assertEquals(SampleProblem(voiceId, why, VoiceService.Kokoro), vm.uiState.value.sampleProblem)
        }
        VoiceFailure.entries.forEach { fail("b", it) }
        assertEquals("one request per tap", VoiceFailure.entries.size, voiceRepository.samples.size)
        vm.toggleSample("b")
        voiceRepository.samples.last().second.complete(null)
        assertNull(vm.uiState.value.sampleProblem)

        fail(null, VoiceFailure.Unreached)
        vm.reset()
        assertNull(vm.uiState.value.sampleProblem)

        vm.pick("b")
        fail("a", VoiceFailure.Unreached)
        vm.pause()
        assertNull(vm.uiState.value.sampleProblem)
        assertEquals("what was tapped stays", "b", vm.list.selected)

        fail("a", VoiceFailure.Unreached)
        val asked = voiceRepository.samples.size
        voiceRepository.use(VoiceService.ElevenLabs)
        assertNull(vm.uiState.value.sampleProblem)
        assertEquals(VoiceService.ElevenLabs, vm.uiState.value.service)
        assertEquals("nothing is asked for by itself", asked, voiceRepository.samples.size)
    }

    @Test
    fun `voices read earlier aren't shown while it is unknown which service is in use`() = runTest(dispatcher) {
        voiceRepository.voices.value = voices("a")
        voiceRepository.onPhone = null
        voiceRepository.use(null)
        val vm = pick(theo.id)
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        voiceRepository.onPhone = voices("a")
        voiceRepository.use(VoiceService.ThisPhone)
        vm.loadVoices()
        assertEquals("a", vm.list.everyone.id)
    }

    /** A sample of Kokoro's that hasn't answered for [VoicePickViewModel.WAITING_AFTER]. */
    private fun TestScope.waiting(): VoicePickViewModel {
        voiceRepository.use(VoiceService.Kokoro)
        voiceRepository.ofService = voices("a", "b")
        voiceRepository.startGate = CompletableDeferred()
        val vm = pick(theo.id)
        vm.toggleSample("a")
        advanceTimeBy(VoicePickViewModel.WAITING_AFTER)
        assertEquals("not yet", VoiceSample("a"), vm.uiState.value.sample)
        runCurrent()
        assertEquals(VoiceSample("a", waitingFor = VoiceService.Kokoro), vm.uiState.value.sample)
        assertNull("not an error", vm.uiState.value.sampleProblem)
        return vm
    }

    @Test
    fun `after 8 seconds without sound the row says that it is waiting, until the sound starts`() = runTest(dispatcher) {
        val vm = waiting()
        voiceRepository.startGate?.complete(Unit)
        assertEquals(VoiceSample("a", isPlaying = true), vm.uiState.value.sample)
        advanceTimeBy(60.seconds)
        assertEquals("not while it plays", VoiceSample("a", isPlaying = true), vm.uiState.value.sample)
        assertEquals("one request", 1, voiceRepository.samples.size)
    }

    @Test
    fun `the waiting message goes when the sample fails or is stopped`() = runTest(dispatcher) {
        val vm = waiting()
        voiceRepository.samples.single().second.complete(VoiceFailure.Unreached)
        assertNull(vm.uiState.value.sample)
        assertEquals(SampleProblem("a", VoiceFailure.Unreached, VoiceService.Kokoro), vm.uiState.value.sampleProblem)

        vm.toggleSample("a")
        advanceTimeBy(9.seconds)
        assertEquals(VoiceService.Kokoro, vm.uiState.value.sample?.waitingFor)
        vm.toggleSample("a")
        advanceTimeBy(9.seconds)
        assertNull(vm.uiState.value.sample)
        assertNull(vm.uiState.value.sampleProblem)
    }

    @Test
    fun `the phone's own voices never show the waiting message`() = runTest(dispatcher) {
        voiceRepository.startGate = CompletableDeferred()
        val vm = pick()
        vm.toggleSample("a")
        advanceTimeBy(60.seconds)
        assertEquals(VoiceSample("a"), vm.uiState.value.sample)
    }

    @Test
    fun `with the volume off the sample plays and its row says so until the next tap`() = runTest(dispatcher) {
        voiceRepository.isVolumeOff = true
        val vm = pick()
        val expected = SampleProblem("a", VoiceFailure.VolumeOff, VoiceService.ThisPhone)
        vm.toggleSample("a")
        assertEquals(VoiceSample("a", isPlaying = true), vm.uiState.value.sample)
        assertEquals(expected, vm.uiState.value.sampleProblem)
        voiceRepository.samples.single().second.complete(null)
        assertNull(vm.uiState.value.sample)
        assertEquals(expected, vm.uiState.value.sampleProblem)
        voiceRepository.isVolumeOff = false
        vm.toggleSample("a")
        assertNull(vm.uiState.value.sampleProblem)
    }

    @Test
    fun `after setting up voices from the empty page the voices show, and nothing is picked or played`() = runTest(dispatcher) {
        voiceRepository.use(VoiceService.None)
        val vm = pick(theo.id)
        val closes = watch(vm.saved)
        assertEquals(VoiceService.None, vm.uiState.value.service)
        // Back without setting up.
        vm.pause()
        vm.loadVoices()
        assertEquals(VoiceService.None, vm.uiState.value.service)
        assertTrue("the page stays", closes.isEmpty())

        vm.pause()
        voiceRepository.ofService = voices("a", "b")
        voiceRepository.use(VoiceService.Kokoro)
        vm.loadVoices()
        assertEquals(VoiceService.Kokoro, vm.uiState.value.service)
        assertEquals(listOf("a", "b"), vm.list.voices.map { it.id })
        assertNull("Default voice", vm.list.selected)
        assertTrue(voiceRepository.samples.isEmpty() && voiceRepository.choices.value.characters.isEmpty() && closes.isEmpty())
    }

    @Test
    fun `Answer with voice notes starts off and is saved at the tap, apart from the voice`() = runTest(dispatcher) {
        val vm = pick(theo.id)
        val closes = watch(vm.saved)
        assertEquals(AnswerSwitchState(), vm.uiState.value.answers)
        val gate = CompletableDeferred<Unit>().also { voiceRepository.saveGate = it }
        vm.setAnswers(true)
        assertEquals(AnswerSwitchState(isOn = true, isSaving = true), vm.uiState.value.answers)
        vm.setAnswers(false)
        // Leaving the sheet doesn't take it back.
        vm.reset()
        gate.complete(Unit)
        assertEquals(AnswerSwitchState(isOn = true), vm.uiState.value.answers)
        assertEquals(listOf(theo.id to true), voiceRepository.answerSwitches)
        assertTrue(closes.isEmpty() && voiceRepository.choices.value.characters.isEmpty())
        vm.setAnswers(false)
        assertEquals(AnswerSwitchState(), vm.uiState.value.answers)
    }

    @Test
    fun `an Answer with voice notes change that wasn't saved moves the switch back and says why`() = runTest(dispatcher) {
        val vm = pick(theo.id)
        voiceRepository.change = VoiceServiceChange.Newer
        vm.setAnswers(true)
        assertEquals(AnswerSwitchState(problem = VoicePickProblem.Newer), vm.uiState.value.answers)
        voiceRepository.change = VoiceServiceChange.Failed
        vm.setAnswers(true)
        assertEquals(AnswerSwitchState(problem = VoicePickProblem.NotSaved), vm.uiState.value.answers)
        vm.reset()
        assertEquals(AnswerSwitchState(), vm.uiState.value.answers)
    }

    @Test
    fun `Answer with voice notes shows only for a character with voices, and warns when it may cost`() = runTest(dispatcher) {
        assertNull(pick().uiState.value.answers)
        val vm = pick(theo.id)
        val mayCharge = VoiceService.entries.associateWith { voiceRepository.use(it); vm.uiState.value.answers?.mayCharge }
        val expected = mapOf(
            VoiceService.None to null,
            VoiceService.ThisPhone to false,
            VoiceService.ElevenLabs to true,
            VoiceService.Kokoro to false,
            VoiceService.OpenRouter to true,
            VoiceService.Other to true
        )
        assertEquals(expected, mayCharge)
    }

    @Test
    fun `opening Character voices stops a running sample and a running save`() = runTest(dispatcher) {
        val vm = pick(theo.id)
        val closes = watch(vm.saved)
        vm.toggleSample("a")
        vm.pause()
        assertNull(vm.uiState.value.sample)
        val gate = CompletableDeferred<Unit>().also { voiceRepository.saveGate = it }
        vm.pick("c")
        vm.save()
        vm.pause()
        gate.complete(Unit)
        assertFalse(vm.uiState.value.isSaving)
        assertEquals("c", vm.list.selected)
        assertTrue(closes.isEmpty() && voiceRepository.choices.value.characters.isEmpty())
    }

    @Test
    fun `a list of voices that needs a key says so, and Default voice can still be saved`() = runTest(dispatcher) {
        voiceRepository.use(VoiceService.ElevenLabs)
        voiceRepository.listFailure = VoiceFailure.NoKey
        val vm = pick(theo.id)
        assertEquals(VoiceList.NoKey, vm.uiState.value.list)
        assertTrue(vm.uiState.value.canSave)
        voiceRepository.listFailure = VoiceFailure.Refused
        vm.loadVoices()
        assertEquals(VoiceList.Failed, vm.uiState.value.list)
        voiceRepository.ofService = voices("a")
        vm.loadVoices()
        assertEquals("a", vm.list.everyone.id)
    }

    @Test
    fun `the service still in use is named only while another one is shown`() {
        fun meanwhile(shown: VoiceSource, saved: VoiceService, picked: VoiceService?) =
            CharacterVoicesUiState.Content(shown, saved, service = VoiceServiceState(picked)).inUseMeanwhile
        assertEquals(VoiceService.Kokoro, meanwhile(VoiceSource.Service, VoiceService.Kokoro, VoiceService.ElevenLabs))
        assertEquals(VoiceService.ThisPhone, meanwhile(VoiceSource.Service, VoiceService.ThisPhone, VoiceService.Other))
        assertNull(meanwhile(VoiceSource.Service, VoiceService.Kokoro, VoiceService.Kokoro))
        assertNull(meanwhile(VoiceSource.Service, VoiceService.None, VoiceService.ElevenLabs))
        assertNull(meanwhile(VoiceSource.Service, VoiceService.ThisPhone, null))
        assertNull(meanwhile(VoiceSource.ThisPhone, VoiceService.Kokoro, VoiceService.ElevenLabs))
    }

    @Test
    fun `a phone without voices, without an engine, and with voices again each show their own list`() = runTest(dispatcher) {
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
}
