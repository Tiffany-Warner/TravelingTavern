package com.tiffles.travelingtavern.ui.chat.display.background

import androidx.lifecycle.SavedStateHandle
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeChatBackgroundRepository
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.appearance.ChatBackgroundResult
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ChatBackgroundViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeChatBackgroundRepository()
    private val characters = FakeCharacterRepository().apply {
        characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "small", "large", null))
    }
    private var isPlaceholder: Boolean? = false
    private val portraits = object : PortraitRepository {
        override suspend fun tint(portraitUrl: String): Rgb? = null
        override suspend fun isPlaceholder(portraitUrl: String) = isPlaceholder
    }
    private val crop = PhotoCrop(0.25f, 0f, 0.75f, 1f)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.opened() = ChatBackgroundViewModel(
        SavedStateHandle(mapOf(Routes.FullScreen.ChatDisplay.ARG_CHARACTER_ID to "Ivy.png")), repository, characters, portraits
    ).also {
        it.open()
        advanceUntilIdle()
    }

    private val ChatBackgroundViewModel.state get() = uiState.value

    @Test
    fun `a picked picture goes through the crop screen, then is saved and shows in the sheet`() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.onPicked("content://1")
        advanceUntilIdle()
        assertEquals(BackgroundCrop("content://1"), viewModel.state.crop)
        assertNull("nothing is saved yet", viewModel.state.background)

        viewModel.onCropped(crop)
        advanceUntilIdle()
        assertNull(viewModel.state.crop)
        assertEquals(crop, viewModel.state.background!!.crop)
        assertTrue(viewModel.state.isSheetOpen)
    }

    @Test
    fun `Cancel on the crop screen keeps the old background`() = runTest(dispatcher) {
        repository.set("Ivy.png", "content://1", crop)
        val viewModel = opened()
        viewModel.onPicked("content://2")
        viewModel.cancelCrop()
        advanceUntilIdle()
        assertEquals("content://1", viewModel.state.background!!.pictureUri)
    }

    @Test
    fun `the character's own picture can be used after cropping, and isn't offered when there is none`() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.usePortrait()
        advanceUntilIdle()
        assertEquals(BackgroundCrop("large"), viewModel.state.crop)

        isPlaceholder = true
        assertNull(opened().state.portraitUrl)
    }

    @Test
    fun `edit opens the whole picture at its last part`() = runTest(dispatcher) {
        repository.set("Ivy.png", "content://1", crop)
        val viewModel = opened()
        viewModel.edit()
        advanceUntilIdle()
        val open = viewModel.state.crop!!
        assertEquals(viewModel.state.background!!.originalUri, open.uri)
        assertEquals(crop, open.edited!!.crop)

        viewModel.onCropped(PhotoCrop.Full)
        advanceUntilIdle()
        assertEquals(PhotoCrop.Full, viewModel.state.background!!.crop)
    }

    @Test
    fun `removing asks first`() = runTest(dispatcher) {
        repository.set("Ivy.png", "content://1", crop)
        val viewModel = opened()
        viewModel.askToRemove()
        advanceUntilIdle()
        assertTrue(viewModel.state.isRemoving)
        assertNotNull(viewModel.state.background)
        viewModel.cancelRemove()
        advanceUntilIdle()
        assertNotNull(viewModel.state.background)

        viewModel.askToRemove()
        viewModel.remove()
        advanceUntilIdle()
        assertFalse(viewModel.state.isRemoving)
        assertNull(viewModel.state.background)
    }

    @Test
    fun `a failure shows in the sheet, even one that was closed, until the next try`() = runTest(dispatcher) {
        val viewModel = opened()
        mapOf(
            ChatBackgroundResult.Unreadable to ChatBackgroundProblem.Unreadable, ChatBackgroundResult.NotSaved to ChatBackgroundProblem.NotSaved
        ).forEach { (result, problem) ->
            repository.result = result
            viewModel.onPicked("content://1")
            viewModel.onCropped(crop)
            viewModel.close()
            advanceUntilIdle()
            assertEquals(problem, viewModel.state.problem)
            assertTrue(viewModel.state.isSheetOpen)
        }
        viewModel.onPicked("content://2")
        advanceUntilIdle()
        assertNull(viewModel.state.problem)

        repository.canRemove = false
        viewModel.remove()
        advanceUntilIdle()
        assertEquals(ChatBackgroundProblem.NotRemoved, viewModel.state.problem)
    }

    @Test
    fun `nothing else can be started while a picture is saved`() = runTest(dispatcher) {
        repository.slow = CompletableDeferred()
        val viewModel = opened()
        viewModel.onPicked("content://1")
        viewModel.onCropped(crop)
        advanceUntilIdle()
        assertTrue(viewModel.state.isWorking)
        viewModel.onPicked("content://2")
        viewModel.askToRemove()
        advanceUntilIdle()
        assertNull(viewModel.state.crop)
        assertFalse(viewModel.state.isRemoving)

        repository.slow!!.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.state.isWorking)
        assertEquals("content://1", viewModel.state.background!!.pictureUri)
    }
}
