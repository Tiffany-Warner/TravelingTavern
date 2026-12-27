package com.tiffles.travelingtavern.ui.characters.create

import com.tiffles.travelingtavern.domain.FakePictureRepository
import com.tiffles.travelingtavern.domain.FakeVoiceRepository
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CharacterMenuViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the menu has pictures and voices only once they are set up`() = runTest(dispatcher) {
        val pictures = FakePictureRepository(PictureSettings())
        val voices = FakeVoiceRepository()
        val vm = CharacterMenuViewModel(pictures, voices)
        backgroundScope.launch(dispatcher) { vm.items.collect {} }
        voices.service.value = VoiceService.None
        assertEquals(CharacterMenuItems(), vm.items.value)
        val profile = PictureProfile("a", "A", PictureService.Google, PictureModel("g", "G", takesPortrait = true))
        pictures.settings.value = PictureSettings(profiles = listOf(profile), defaultId = "a")
        assertEquals(CharacterMenuItems(hasPictures = true), vm.items.value)
        voices.service.value = VoiceService.ThisPhone
        assertEquals(CharacterMenuItems(hasPictures = true, hasVoice = true), vm.items.value)
    }
}
