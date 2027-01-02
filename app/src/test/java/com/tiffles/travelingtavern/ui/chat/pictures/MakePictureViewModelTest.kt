package com.tiffles.travelingtavern.ui.chat.pictures

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeChatPictureRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.pictures.PictureCardTap
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MakePictureViewModelTest {

    private val good = PictureProfile("good", "Good", PictureService.Google, PictureModel("g", "G", takesPortrait = true))
    private val words = PictureProfile("words", "Words", PictureService.OpenRouter, PictureModel("w", "W", takesPortrait = false))
    private val pictures = FakeChatPictureRepository()
    private val profiles = FakePictureRepository(PictureSettings(profiles = listOf(good, words), defaultId = "good"))
    private val chats = FakeChatSessionRepository()
    private val dispatcher = UnconfinedTestDispatcher()
    private val events = mutableListOf<MakePictureEvent>()
    private val chat = ChatRef("Theo.png", "Theo - 1")

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() = MakePictureViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to chat.characterId)),
        FakeCharacterRepository(), profiles, pictures, chats
    ).also { vm ->
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
    }

    private val MakePictureViewModel.state get() = uiState.value

    @Test
    fun `the sheet opens with a selfie and the default profile picked`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        assertTrue(vm.state.isOpen)
        assertEquals(PictureKind.Selfie, vm.state.kind)
        vm.make(chat.chatFile)
        assertEquals(listOf(chat to PictureWish(PictureKind.Selfie, "good")), pictures.made)
        assertFalse(vm.state.isOpen)
        assertTrue(events.isEmpty())
    }

    @Test
    fun `the sheet knows whether this character's Looks are filled in`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.state.hasLooks)
        profiles.saveLooks("Mira.png", "a scar")
        assertFalse(vm.state.hasLooks)
        profiles.saveLooks(chat.characterId, "a beard")
        assertTrue(vm.state.hasLooks)
    }

    @Test
    fun `a picked profile is used for one picture, then the default is picked again`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        vm.pickProfile("words")
        vm.dismiss()
        vm.open()
        assertEquals(words, vm.state.profile)
        vm.make(chat.chatFile)
        assertEquals("words", pictures.made.single().second.profileId)
        assertEquals(good, vm.state.profile)
        assertEquals("good", profiles.settings.value?.defaultId)
    }

    @Test
    fun `when the picked profile is deleted, the default is picked`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pickProfile("words")
        profiles.settings.value = PictureSettings(profiles = listOf(good), defaultId = "good")
        assertEquals(good, vm.state.profile)
    }

    @Test
    fun `Describe it needs words, and they stay while the sheet is closed`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open()
        vm.pickKind(PictureKind.Other)
        vm.describe("  ")
        assertFalse(vm.state.canMake)
        vm.make(chat.chatFile)
        assertTrue(pictures.made.isEmpty())
        vm.describe(" a red boat ")
        vm.setCharacterInIt(false)
        vm.dismiss()
        vm.open()
        assertEquals(" a red boat ", vm.state.description)
        vm.make(chat.chatFile)
        assertEquals(PictureWish(PictureKind.Other, "good", "a red boat", isCharacterInIt = false), pictures.made.single().second)
        // The service can still refuse it: then the user wants to reword it.
        assertFalse(vm.state.isOpen)
        assertEquals(" a red boat ", vm.state.description)
        assertEquals(PictureKind.Other, vm.state.kind)
    }

    @Test
    fun `switching to another chat clears the description`() = runTest(dispatcher) {
        val vm = viewModel()
        chats.chatChanges.emit(OpenChat(chat.characterId, chat.chatFile))
        vm.pickKind(PictureKind.Other)
        vm.describe("a red boat")
        chats.chatChanges.emit(OpenChat(chat.characterId, chat.chatFile))
        assertEquals("a red boat", vm.state.description)
        chats.chatChanges.emit(OpenChat(chat.characterId, "Theo - 2"))
        assertEquals("", vm.state.description)
    }

    @Test
    fun `every refusal is told once and keeps what was typed`() = runTest(dispatcher) {
        val vm = viewModel()
        (PictureStart.entries - PictureStart.Begun).forEach { refusal ->
            events.clear()
            pictures.start = refusal
            vm.open()
            vm.pickKind(PictureKind.Other)
            vm.describe("a red boat")
            vm.make(chat.chatFile)
            assertEquals(listOf(MakePictureEvent.NotBegun(refusal)), events)
            assertFalse(vm.state.isOpen)
            assertEquals("a red boat", vm.state.description)
        }
        assertEquals(1, chats.reloadCalls)
        assertEquals(PictureStart.entries.size - 1, pictures.made.size)
    }

    @Test
    fun `two taps make one picture, and nothing can be changed while it starts`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>().also { pictures.gate = it }
        val vm = viewModel()
        vm.open()
        vm.make(chat.chatFile)
        assertTrue(vm.state.isStarting)
        vm.make(chat.chatFile)
        vm.pickKind(PictureKind.Scene)
        assertEquals(PictureKind.Selfie, vm.state.kind)
        gate.complete(Unit)
        assertEquals(1, pictures.made.size)
        assertFalse(vm.state.isStarting)
    }

    @Test
    fun `no picture is made while another one is being made, or without a profile`() = runTest(dispatcher) {
        val vm = viewModel()
        pictures.isMaking.value = true
        assertFalse(vm.state.canMake)
        vm.make(chat.chatFile)
        pictures.isMaking.value = false
        profiles.settings.value = PictureSettings()
        assertNull(vm.state.profile)
        vm.make(chat.chatFile)
        assertTrue(pictures.made.isEmpty())
    }

    @Test
    fun `a notice says when the model can't be given the portrait, unless the character isn't in the picture`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.state.isPortraitLeftOut)
        vm.pickProfile("words")
        assertTrue(vm.state.isPortraitLeftOut)
        vm.pickKind(PictureKind.Scene)
        assertTrue(vm.state.isPortraitLeftOut)
        vm.pickKind(PictureKind.Other)
        assertTrue(vm.state.isPortraitLeftOut)
        vm.setCharacterInIt(false)
        assertFalse(vm.state.isPortraitLeftOut)
    }

    @Test
    fun `Stop, a refusal and Describe it on a picture's card in the chat reach the screen`() = runTest(dispatcher) {
        val vm = viewModel()
        pictures.cardTaps.emit(PictureCardTap.Stopped)
        pictures.cardTaps.emit(PictureCardTap.Refused(PictureStart.Busy))
        assertEquals(listOf(MakePictureEvent.Stopped, MakePictureEvent.NotBegun(PictureStart.Busy)), events)
        assertFalse(vm.state.isOpen)
        pictures.cardTaps.emit(PictureCardTap.DescribeIt(isAskedFor = false, isCharacterInIt = true))
        assertTrue(vm.state.isOpen)
        assertEquals(PictureKind.Other, vm.state.kind)
        assertTrue(vm.state.isCharacterInIt)
    }

    @Test
    fun `a picture the user asked for in the chat stays marked as asked for when they describe it`() = runTest(dispatcher) {
        val vm = viewModel()
        pictures.cardTaps.emit(PictureCardTap.DescribeIt(isAskedFor = true, isCharacterInIt = false))
        vm.describe("a red truck")
        vm.make(chat.chatFile)
        val wish = pictures.made.single().second
        assertTrue(wish.isAskedFor)
        assertFalse(wish.isCharacterInIt)
    }

    @Test
    fun `a selfie that the user sets up opens its own sheet and makes nothing yet`() = runTest(dispatcher) {
        profiles.settings.value = profiles.settings.value?.copy(selfieSetup = SelfieSetup.Myself)
        val vm = viewModel()
        vm.open()
        vm.pickProfile("words")
        vm.make(chat.chatFile)
        assertEquals(listOf<MakePictureEvent>(MakePictureEvent.SetUpSelfie(chat.chatFile, "words")), events)
        assertTrue(pictures.made.isEmpty())
        assertFalse(vm.state.isOpen)
        // Only a selfie: the scene is always the chat AI's.
        vm.pickKind(PictureKind.Scene)
        vm.make(chat.chatFile)
        assertEquals(PictureKind.Scene, pictures.made.single().second.kind)
    }

    @Test
    fun `the button under a reply opens the selfie sheet or Describe it`() = runTest(dispatcher) {
        val vm = viewModel()
        pictures.cardTaps.emit(PictureCardTap.SetUp(chat, isSelfie = true))
        assertEquals(listOf<MakePictureEvent>(MakePictureEvent.SetUpSelfie(chat.chatFile, "good")), events)
        assertFalse(vm.state.isOpen)
        pictures.cardTaps.emit(PictureCardTap.SetUp(chat, isSelfie = false))
        assertEquals(PictureKind.Other, vm.state.kind)
        vm.describe("a truck")
        vm.make(chat.chatFile)
        assertEquals(PictureWish(PictureKind.Other, "good", "a truck", isCharacterInIt = false, isAskedFor = true), pictures.made.single().second)
        // Opened from the Scene sheet again, it is no answer to a question.
        vm.open()
        vm.describe("a boat")
        vm.make(chat.chatFile)
        assertEquals(PictureWish(PictureKind.Other, "good", "a boat"), pictures.made.last().second)
    }
}
