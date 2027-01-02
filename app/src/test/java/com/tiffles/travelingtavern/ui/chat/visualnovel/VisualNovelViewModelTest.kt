package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeChatBackgroundRepository
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeEmotionRepository
import com.tiffles.travelingtavern.domain.FakeVisualNovelRepository
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.LoadedAhead
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.domain.usecase.expressions.ShowExpressionUseCase
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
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

@OptIn(ExperimentalCoroutinesApi::class)
class VisualNovelViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val characters = FakeCharacterRepository().apply {
        characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "small", "large", null))
    }
    private val repository = FakeVisualNovelRepository()
    private val emotions = FakeEmotionRepository()
    private val expressions: ExpressionRepository = mockk()
    private var portrait: Rgb? = Rgb(30, 20, 40)
    private var isPlaceholder: Boolean? = false
    /** Holds back what is asked for until it is completed. */
    private var slow: CompletableDeferred<Unit>? = null
    private var looks = 0
    private val portraits = object : PortraitRepository {
        override suspend fun tint(portraitUrl: String): Rgb? {
            looks++
            slow?.await()
            return portrait
        }

        override suspend fun isPlaceholder(portraitUrl: String) = isPlaceholder.takeIf { portrait != null }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        pictures()
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun pictures(result: ExpressionsResult = ExpressionsResult.Loaded(emptyMap())) {
        coEvery { expressions.load("Ivy.png", any()) } returns result
    }

    private val backgrounds = FakeChatBackgroundRepository()

    private fun TestScope.opened() =
        VisualNovelViewModel(
            SavedStateHandle(mapOf(Routes.FullScreen.Chat.ARG_CHARACTER_ID to "Ivy.png")), characters, repository, portraits, expressions,
            ShowExpressionUseCase(expressions, emotions, ahead = mockk { coEvery { loadAhead(any()) } returns LoadedAhead.NotOnWifi }),
            backgrounds
        )
            .also {
                it.onChatShown(true)
                advanceUntilIdle()
            }

    private fun TestScope.tap(viewModel: VisualNovelViewModel) {
        viewModel.toggle()
        advanceUntilIdle()
    }

    @Test
    fun `only this character's background shows, not another character's`() = runTest(dispatcher) {
        backgrounds.set("Bob.png", "content://bob", PhotoCrop.Full)
        val viewModel = opened()
        assertNull(viewModel.uiState.value.background)
        backgrounds.set("Ivy.png", "content://ivy", PhotoCrop.Full)
        advanceUntilIdle()
        assertEquals("content://ivy", viewModel.uiState.value.background?.pictureUri)
    }

    @Test
    fun `a tap turns the mode on and off, and the portrait is only looked at while it is on`() = runTest(dispatcher) {
        val viewModel = opened()
        assertEquals(0, looks)
        tap(viewModel)
        assertTrue(viewModel.uiState.value.settings!!.isOn)
        assertEquals(Rgb(30, 20, 40), viewModel.uiState.value.tint)
        tap(viewModel)
        assertFalse(viewModel.uiState.value.settings!!.isOn)
    }

    @Test
    fun `the picture of the emotion shows while the mode is on, and the color stays the portrait's`() = runTest(dispatcher) {
        pictures(ExpressionsResult.Loaded(mapOf(Emotion.Joy to ExpressionPicture("joy", emptyList()))))
        repository.settings.value = VisualNovelSettings(isOn = true)
        val viewModel = opened()
        assertNull(viewModel.uiState.value.expression.url)
        emotions.emotions.emit(ChatEmotion("one", Emotion.Joy))
        advanceUntilIdle()
        assertEquals("joy", viewModel.uiState.value.expression.url)
        assertEquals("large", viewModel.uiState.value.shownPortraitUrl)
        assertEquals(portrait, viewModel.uiState.value.tint)
        viewModel.onChatShown(false)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), emotions.watched)
    }

    @Test
    fun `a tap does nothing until the settings have been read`() = runTest(dispatcher) {
        repository.settings.value = null
        val viewModel = opened()
        tap(viewModel)
        assertNull(repository.settings.value)
    }

    @Test
    fun `the first time the mode is turned on a sheet explains it, and never again`() = runTest(dispatcher) {
        val viewModel = opened()
        tap(viewModel)
        assertEquals(VisualNovelSheet.Intro, viewModel.uiState.value.sheet)
        assertEquals(true, repository.introSeen)
        viewModel.closeSheet()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.settings!!.isOn)

        tap(viewModel)
        tap(viewModel)
        assertNull(viewModel.uiState.value.sheet)
    }

    @Test
    fun `for a character without a portrait the first sheet offers to choose a picture`() = runTest(dispatcher) {
        isPlaceholder = true
        val viewModel = opened()
        tap(viewModel)
        assertEquals(VisualNovelSheet.IntroWithoutPortrait, viewModel.uiState.value.sheet)
    }

    @Test
    fun `a character with expression pictures needs no sheet`() = runTest(dispatcher) {
        pictures(ExpressionsResult.Loaded(mapOf(Emotion.Joy to ExpressionPicture("u", listOf("p")))))
        val viewModel = opened()
        tap(viewModel)
        assertNull(viewModel.uiState.value.sheet)
        assertEquals(false, repository.introSeen)
    }

    @Test
    fun `when the pictures couldn't be read, the first sheet waits for a later tap`() = runTest(dispatcher) {
        val viewModel = opened()
        val fine = portrait
        val failures = listOf<Pair<() -> Unit, () -> Unit>>(
            // First, since a portrait that was read is remembered.
            { portrait = null } to { portrait = fine },
            { isPlaceholder = null } to { isPlaceholder = false },
            { pictures(ExpressionsResult.Failed) } to { pictures() },
            { pictures(ExpressionsResult.NoAnswer) } to { pictures() },
            { repository.introSeen = null } to { repository.introSeen = false },
            { repository.failIntroSave = true } to { repository.failIntroSave = false }
        )
        failures.forEach { (fail, mend) ->
            fail()
            tap(viewModel)
            assertNull(viewModel.uiState.value.sheet)
            tap(viewModel)
            mend()
        }
        tap(viewModel)
        assertEquals(VisualNovelSheet.Intro, viewModel.uiState.value.sheet)
    }

    @Test
    fun `the first sheet stays away when the mode was turned off or the chat left meanwhile`() = runTest(dispatcher) {
        listOf<(VisualNovelViewModel) -> Unit>({ it.toggle() }, { it.onChatShown(false) }).forEach { leave ->
            repository.settings.value = VisualNovelSettings()
            val answer = CompletableDeferred<ExpressionsResult>()
            coEvery { expressions.load(any(), any()) } coAnswers { answer.await() }
            val viewModel = opened()
            viewModel.toggle()
            runCurrent()
            leave(viewModel)
            answer.complete(ExpressionsResult.Loaded(emptyMap()))
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.sheet)
            assertEquals(false, repository.introSeen)
        }
    }

    @Test
    fun `a picked portrait is cropped, then saved once`() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.choosePicture()
        viewModel.onPicked("content://picture")
        advanceUntilIdle()
        assertEquals("content://picture", viewModel.uiState.value.crop)
        assertNull(viewModel.uiState.value.sheet)

        viewModel.onCropped(PhotoCrop.Full)
        viewModel.onCropped(PhotoCrop.Full)
        advanceUntilIdle()
        assertEquals(listOf("content://picture"), characters.updates.map { it.second.pictureUri })
        assertNull(viewModel.uiState.value.crop)
    }

    @Test
    fun `a portrait that couldn't be saved shows a message, and another can be picked`() = runTest(dispatcher) {
        characters.updateSucceeds = false
        val viewModel = opened()
        viewModel.onPicked("content://picture")
        viewModel.onCropped(PhotoCrop.Full)
        advanceUntilIdle()
        viewModel.saveFailed.first()
        viewModel.onPicked("content://other")
        viewModel.onCropped(PhotoCrop.Full)
        advanceUntilIdle()
        assertEquals(2, characters.updates.size)
    }

    @Test
    fun `a portrait that couldn't be loaded is tried again when the chat comes back`() = runTest(dispatcher) {
        val fine = portrait
        portrait = null
        repository.settings.value = VisualNovelSettings(isOn = true)
        val viewModel = opened()
        assertNull(viewModel.uiState.value.tint)
        portrait = fine
        viewModel.onChatShown(false)
        viewModel.onChatShown(true)
        advanceUntilIdle()
        assertEquals(fine, viewModel.uiState.value.tint)
    }

    @Test
    fun `a slow portrait is asked for once, however often the chat comes back`() = runTest(dispatcher) {
        slow = CompletableDeferred()
        repository.settings.value = VisualNovelSettings(isOn = true)
        val viewModel = opened()
        repeat(3) { viewModel.onChatShown(it % 2 == 0) }
        advanceUntilIdle()
        assertEquals(1, looks)
        slow?.complete(Unit)
        advanceUntilIdle()
        assertEquals("large", viewModel.uiState.value.shownPortraitUrl)
    }

    @Test
    fun `a changed portrait replaces the old one only after it has loaded`() = runTest(dispatcher) {
        val fine = portrait
        repository.settings.value = VisualNovelSettings(isOn = true)
        val viewModel = opened()
        fun saveCard(url: String) {
            characters.characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "small", url, null))
            advanceUntilIdle()
        }
        assertEquals("large", viewModel.uiState.value.shownPortraitUrl)
        portrait = null
        saveCard("large?2")
        assertEquals("large", viewModel.uiState.value.shownPortraitUrl)
        portrait = fine
        saveCard("large?3")
        assertEquals("large?3", viewModel.uiState.value.shownPortraitUrl)
    }

    @Test
    fun `while a reply is written the portrait can't be picked`() = runTest(dispatcher) {
        val viewModel = opened()
        assertFalse(viewModel.uiState.value.isWaiting)
        characters.generatingChat.value = ChatRef("Ivy.png", "chat")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.isWaiting)
    }
}
