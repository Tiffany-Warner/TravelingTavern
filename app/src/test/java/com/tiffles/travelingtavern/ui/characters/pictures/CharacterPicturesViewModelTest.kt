package com.tiffles.travelingtavern.ui.characters.pictures

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeAppPromptRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.character
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.ui.navigation.Routes
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsUiState
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The two choices about pictures that are saved at the tap: a character's switch, and who sets up a selfie. */
@OptIn(ExperimentalCoroutinesApi::class)
class CharacterPicturesViewModelTest {

    private val profile = PictureProfile("a", "A", PictureService.Google, PictureModel("g", "G", takesPortrait = true))
    private val pictures = FakePictureRepository(PictureSettings(profiles = listOf(profile), defaultId = "a"))
    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the offer pictures switch moves at the tap and moves back when saving fails`() = runTest(dispatcher) {
        val characters = FakeCharacterRepository()
        val vm = CharacterPicturesViewModel(
            SavedStateHandle(mapOf(Routes.FullScreen.CharacterPictures.ARG_CHARACTER_ID to "Theo.png")), characters, pictures, FakePageRepository()
        )
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        characters.characters.value = listOf(character("Mira"), character("Theo"))
        assertEquals("Theo", vm.uiState.value.name)
        assertEquals(false, vm.uiState.value.sendsWhenAsked)
        vm.setSendsWhenAsked(true)
        assertEquals(setOf("Theo.png"), pictures.settings.value?.sendWhenAsked)
        pictures.change = PictureChange.Failed
        pictures.gate = CompletableDeferred()
        vm.setSendsWhenAsked(false)
        assertEquals(false, vm.uiState.value.sendsWhenAsked)
        pictures.gate?.complete(Unit)
        assertEquals(true, vm.uiState.value.sendsWhenAsked)
        assertEquals(PictureChange.Failed, vm.uiState.value.problem)
        vm.forgetProblem()
        assertEquals(null, vm.uiState.value.problem)
        assertTrue(vm.uiState.value.isSetUp)
        assertEquals("", vm.uiState.value.looks)
        pictures.saveLooks("Mira.png", "a scar")
        pictures.change = PictureChange.Saved
        pictures.saveLooks("Theo.png", "a beard")
        assertEquals("a beard", vm.uiState.value.looks)
        assertFalse(vm.uiState.value.isLoading)
        pictures.settings.value = null
        assertTrue(vm.uiState.value.isLoading)
    }

    @Test
    fun `who sets up a selfie is saved at the tap and stays as it was when saving fails`() = runTest(dispatcher) {
        val vm = PictureSettingsViewModel(pictures, FakeAppPromptRepository(), FakePageRepository())
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        vm.setSelfieSetup(SelfieSetup.Myself)
        assertEquals(SelfieSetup.Myself, pictures.settings.value?.selfieSetup)
        pictures.change = PictureChange.Failed
        vm.setSelfieSetup(SelfieSetup.ChatAiChecked)
        val state = vm.uiState.value as PictureSettingsUiState.Content
        assertEquals(SelfieSetup.Myself, state.setup)
        assertEquals(PictureChange.Failed, state.problem)
    }
}
