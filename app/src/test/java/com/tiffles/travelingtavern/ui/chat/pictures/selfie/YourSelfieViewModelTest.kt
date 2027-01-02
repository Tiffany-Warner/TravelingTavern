package com.tiffles.travelingtavern.ui.chat.pictures.selfie

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeChatPictureRepository
import com.tiffles.travelingtavern.domain.FakeChatSessionRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.OpenChat
import com.tiffles.travelingtavern.domain.model.pictures.MomentToCheck
import com.tiffles.travelingtavern.domain.model.pictures.PictureKind
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureStart
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieDetails
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class YourSelfieViewModelTest {

    private val chat = ChatRef("Theo.png", "Theo - 1")
    private val pictures = FakeChatPictureRepository()
    private val profiles = FakePictureRepository(
        PictureSettings(lastOutfits = mapOf("Theo.png" to "a grey coat"), selfiePosition = "{{char}} looks at the viewer.")
    )
    private val chats = FakeChatSessionRepository()
    private val characters = FakeCharacterRepository().apply {
        characters.value = listOf(CharacterSummary("Theo.png", "Theo", avatarUrl = "", portraitUrl = ""))
    }
    private val check = MomentToCheck("p1", chat, "a", isSelfie = true, outfit = "a red scarf", scene = "on a pier")

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = YourSelfieViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to chat.characterId)), characters, profiles, pictures, chats
    )

    @Test
    fun `an own selfie starts with the last outfit, the saved Looks and an empty scene`() = runTest {
        profiles.saveLooks("Theo.png", "round glasses")
        val vm = viewModel()
        vm.setUp(chat.chatFile, "a")
        val state = checkNotNull(vm.uiState.value)
        assertEquals("a grey coat", state.outfit)
        assertEquals("", state.scene)
        assertEquals("round glasses", state.looks)
        assertEquals("Theo looks at the viewer.", state.position)
        assertFalse(state.isWrittenByAi)
        vm.setScene(" by the sea ")
        vm.setLooks("a beard")
        vm.make()
        val details = SelfieDetails("a grey coat", "by the sea", "a beard", position = null, isOwn = true)
        assertEquals("the page fills in a position nobody changed", listOf(chat to PictureWish(PictureKind.Selfie, "a", selfie = details)), pictures.made)
        assertNull(vm.uiState.value)
        assertEquals("only for this selfie", "round glasses", profiles.settings.value?.looks?.get("Theo.png"))
    }

    @Test
    fun `a selfie needs an outfit or a scene`() = runTest {
        val vm = viewModel()
        vm.setUp(chat.chatFile, "a")
        vm.setOutfit(" ")
        assertFalse(checkNotNull(vm.uiState.value).canMake)
        vm.make()
        assertTrue(pictures.made.isEmpty())
    }

    @Test
    fun `what the chat AI wrote is used as the user edited it`() = runTest {
        profiles.saveLooks("Theo.png", "round glasses")
        pictures.toCheck.value = check
        val vm = viewModel()
        assertTrue(checkNotNull(vm.uiState.value).isWrittenByAi)
        vm.setOutfit("a blue scarf")
        vm.setPosition("Theo looks away.")
        vm.make()
        val details = pictures.made.single().second.selfie
        assertEquals(SelfieDetails("a blue scarf", "on a pier", "round glasses", "Theo looks away."), details)
        assertTrue(pictures.dropped.isEmpty())
    }

    @Test
    fun `the sheet knows when a connection profile wrote the text instead of the chat AI`() = runTest {
        val profile = PictureProfile("a", "Good", PictureService.Google, PictureModel("m", "M", takesPortrait = true))
        for (describer in listOf(null, "c")) {
            profiles.settings.value = PictureSettings(profiles = listOf(profile.copy(describer = describer)))
            pictures.toCheck.value = check
            assertEquals(describer != null, viewModel().uiState.value?.isByProfile)
        }
    }

    @Test
    fun `closing the sheet makes no picture and drops what the AI wrote`() = runTest {
        pictures.toCheck.value = check
        val vm = viewModel()
        vm.close()
        assertNull(vm.uiState.value)
        assertTrue(pictures.made.isEmpty())
        assertEquals(listOf("p1"), pictures.dropped)
        vm.setUp(chat.chatFile, "a")
        vm.close()
        assertEquals(1, pictures.dropped.size)
    }

    @Test
    fun `closing the sheet while the picture starts drops the AI's text only when none is made`() = runTest {
        for ((start, dropped) in listOf(PictureStart.Busy to 1, PictureStart.Begun to 1)) {
            pictures.toCheck.value = check
            pictures.start = start
            pictures.gate = CompletableDeferred()
            val vm = viewModel()
            vm.make()
            vm.close()
            pictures.gate?.complete(Unit)
            assertNull(vm.uiState.value)
            assertEquals(dropped, pictures.dropped.size)
        }
    }

    @Test
    fun `a picture that isn't a selfie has one text, which is sent as its description`() = runTest {
        pictures.toCheck.value = check.copy(isSelfie = false, outfit = "", scene = "a red truck")
        val vm = viewModel()
        assertNull(checkNotNull(vm.uiState.value).position)
        vm.make()
        assertEquals(PictureWish(PictureKind.Other, "a", "a red truck", isCharacterInIt = false, isAskedFor = true), pictures.made.single().second)
    }

    @Test
    fun `a picture that couldn't be started says why and keeps the texts, and two taps ask once`() = runTest {
        val vm = viewModel()
        vm.setUp(chat.chatFile, "a")
        vm.setScene("by the sea")
        pictures.start = PictureStart.Busy
        pictures.gate = CompletableDeferred()
        vm.make()
        vm.make()
        vm.setScene("changed too late")
        pictures.gate?.complete(Unit)
        assertEquals(PictureStart.Busy, vm.uiState.value?.problem)
        assertEquals("by the sea", vm.uiState.value?.scene)
        assertEquals(1, pictures.made.size)
    }

    @Test
    fun `the sheet closes when the chat changes, and doesn't show another character's text`() = runTest {
        val vm = viewModel()
        vm.setUp(chat.chatFile, "a")
        chats.chatChanges.emit(OpenChat("Theo.png", "Theo - 2"))
        assertNull(vm.uiState.value)
        pictures.toCheck.value = check.copy(chat = ChatRef("Ann.png", "Ann - 1"))
        assertNull(vm.uiState.value)
    }
}
