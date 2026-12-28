package com.tiffles.travelingtavern.ui.chat.display

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.tiffles.travelingtavern.data.repository.MemoryBooksDisplayRepositoryImpl
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeMemoryBooksRepository
import com.tiffles.travelingtavern.domain.FakeVisualNovelRepository
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.appearance.NeutralTint
import com.tiffles.travelingtavern.domain.model.appearance.Rgb
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.domain.repository.ChatDisplayRepository
import com.tiffles.travelingtavern.domain.repository.ChatSessionRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.PortraitRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class ChatDisplayViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeMemoryBooksRepository()
    private val generating = MutableStateFlow(false)
    private val chat: ChatSessionRepository = mockk(relaxed = true) { every { generating } returns this@ChatDisplayViewModelTest.generating }

    /** Outlives the page, as the app's scope does. */
    private val appScope = CoroutineScope(dispatcher)
    private val store = ViewModelStore()

    private val chatDisplay = object : ChatDisplayRepository {
        override val textSize = MutableStateFlow<MessageTextSize?>(MessageTextSize.Standard)
        override fun chooseTextSize(size: MessageTextSize) {
            textSize.value = size
        }
    }

    private val savedState = SavedStateHandle(mapOf(Routes.FullScreen.ChatDisplay.ARG_CHARACTER_ID to "Ivy.png"))
    private val visualNovel = FakeVisualNovelRepository()
    private val expressions: ExpressionRepository = mockk { coEvery { load("Ivy.png", any()) } returns ExpressionsResult.Loaded(emptyMap()) }
    private val characters = FakeCharacterRepository().apply {
        characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "small", "large", null))
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        repository.display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = false)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private var isPlaceholder: Boolean? = false
    private val portraits = object : PortraitRepository {
        override suspend fun tint(portraitUrl: String): Rgb? = Rgb(30, 20, 40)
        override suspend fun isPlaceholder(portraitUrl: String) = isPlaceholder
    }

    private fun opened(memoryBooks: MemoryBooksRepository = repository): ChatDisplayViewModel =
        ChatDisplayViewModel(savedState, visualNovel, expressions, characters, portraits, chatDisplay, MemoryBooksDisplayRepositoryImpl(memoryBooks, chat, appScope), memoryBooks)
            .also { store.put("page", it) }

    private val ChatDisplayViewModel.memoryBooks get() = uiState.value.memoryBooks!!

    @Test
    fun `opening reads Memory Books' settings`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        assertEquals(repository.display, vm.memoryBooks.display)
    }

    @Test
    fun `without Memory Books its part isn't there and nothing is read, until it is on`() = runTest(dispatcher) {
        repository.available.value = false
        repository.failure = MemoryBooksFailure.Failed
        val vm = opened()
        advanceUntilIdle()
        assertNull(vm.uiState.value.memoryBooks)

        repository.failure = null
        repository.available.value = true
        advanceUntilIdle()
        assertFalse(vm.memoryBooks.loadFailed)
        assertEquals(repository.display, vm.memoryBooks.display)
    }

    @Test
    fun `the font size shows and a tap picks another, also when Memory Books' settings can't be read`() = runTest(dispatcher) {
        repository.failure = MemoryBooksFailure.Failed
        val vm = opened()
        advanceUntilIdle()
        assertEquals(MessageTextSize.Standard, vm.uiState.value.textSize)

        vm.setTextSize(MessageTextSize.Large)
        advanceUntilIdle()
        assertEquals(MessageTextSize.Large, vm.uiState.value.textSize)
        assertTrue(vm.memoryBooks.loadFailed)
    }

    @Test
    fun `a boundary change saves at once, then re-opens the chat once`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()

        vm.set(DisplaySwitch.JumpButton, true)
        runCurrent()
        vm.set(DisplaySwitch.Line, false)
        advanceUntilIdle()

        assertEquals(
            listOf(MemoryBooksDisplay(line = true, jumpButton = true, clipButton = false), MemoryBooksDisplay(line = false, jumpButton = true, clipButton = false)),
            repository.savedDisplays
        )
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `during a reply the switch says it shows when the reply finishes, and the chat re-opens after`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        generating.value = true

        vm.set(DisplaySwitch.Line, false)
        advanceTimeBy(5_000)
        runCurrent()

        assertEquals(DisplaySwitch.Line, vm.memoryBooks.waiting)
        coVerify(exactly = 0) { chat.reloadChat() }

        generating.value = false
        advanceUntilIdle()
        assertNull(vm.memoryBooks.waiting)
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `the chat re-opens after the reply also when the page was left`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        generating.value = true
        vm.set(DisplaySwitch.Line, false)
        runCurrent()
        store.clear()
        advanceTimeBy(5_000)
        runCurrent()
        coVerify(exactly = 0) { chat.reloadChat() }

        generating.value = false
        advanceUntilIdle()
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `a page opened again during the same reply still says that the change waits`() = runTest(dispatcher) {
        val memoryBooksDisplay = MemoryBooksDisplayRepositoryImpl(repository, chat, appScope)
        fun page() = ChatDisplayViewModel(savedState, visualNovel, expressions, characters, portraits, chatDisplay, memoryBooksDisplay, repository).also { store.put("page", it) }
        val first = page()
        advanceUntilIdle()
        generating.value = true
        first.set(DisplaySwitch.JumpButton, true)
        runCurrent()
        store.clear()

        val second = page()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(DisplaySwitch.JumpButton, second.memoryBooks.waiting)
        assertTrue(second.memoryBooks.display!!.jumpButton)
    }

    @Test
    fun `a page left while the change is still being saved re-opens the chat too`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val slow = object : MemoryBooksRepository by repository {
            override suspend fun setDisplay(display: MemoryBooksDisplay): Result<MemoryBooksDisplay> {
                gate.await()
                return repository.setDisplay(display)
            }
        }
        val vm = opened(slow)
        advanceUntilIdle()
        vm.set(DisplaySwitch.Line, false)
        runCurrent()
        store.clear()
        gate.complete(Unit)
        advanceUntilIdle()

        assertFalse(repository.display.line)
        coVerify(exactly = 1) { chat.reloadChat() }
    }

    @Test
    fun `turning the Clip button on says it shows after a reload, and doesn't re-open the chat`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()

        vm.set(DisplaySwitch.ClipButton, true)
        advanceUntilIdle()
        assertTrue(vm.memoryBooks.clipTurnedOn)

        vm.set(DisplaySwitch.ClipButton, false)
        advanceUntilIdle()
        assertFalse(vm.memoryBooks.clipTurnedOn)
        coVerify(exactly = 0) { chat.reloadChat() }
    }

    @Test
    fun `a change that isn't saved goes back and says so`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        repository.failure = MemoryBooksFailure.Failed

        vm.set(DisplaySwitch.Line, false)
        advanceUntilIdle()

        assertTrue(vm.memoryBooks.display!!.line)
        assertTrue(vm.memoryBooks.saveFailed)
        coVerify(exactly = 0) { chat.reloadChat() }
    }

    @Test
    fun `settings that can't be read say so`() = runTest(dispatcher) {
        repository.failure = MemoryBooksFailure.Failed
        val vm = opened()
        advanceUntilIdle()
        assertTrue(vm.memoryBooks.loadFailed)
    }

    @Test
    fun `visual novel mode shows as it is saved, and each choice is saved`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        assertEquals(VisualNovelSettings(), vm.uiState.value.visualNovel)
        assertEquals("Ivy", vm.uiState.value.characterName)

        vm.turnVisualNovel(true)
        vm.chooseMessages(MessageLook.Immersion)
        vm.chooseRoom(TextRoom.FullScreen)
        advanceUntilIdle()
        assertEquals(VisualNovelSettings(true, MessageLook.Immersion, TextRoom.FullScreen), vm.uiState.value.visualNovel)
    }

    @Test
    fun `the pictures are counted each time the page shows, and a failed count says so`() = runTest(dispatcher) {
        val vm = opened()
        assertEquals(ExpressionCount.Loading, vm.uiState.value.expressions)
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals(ExpressionCount.Added(0), vm.uiState.value.expressions)

        val joy = mapOf(Emotion.Joy to ExpressionPicture("u", listOf("p")))
        coEvery { expressions.load("Ivy.png", hadSome = false) } returns ExpressionsResult.Loaded(joy)
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals(ExpressionCount.Added(1), vm.uiState.value.expressions)

        coEvery { expressions.load("Ivy.png", hadSome = true) } returns ExpressionsResult.NoAnswer
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals(ExpressionCount.Failed, vm.uiState.value.expressions)
    }

    @Test
    fun `the small chats show the neutral expression, else the portrait, once it is known which`() = runTest(dispatcher) {
        val vm = opened()
        advanceUntilIdle()
        assertEquals("not the portrait first", LookSample(), vm.uiState.value.sample)
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals(LookSample("large", "large", Rgb(30, 20, 40)), vm.uiState.value.sample)

        val pictures = mapOf(Emotion.Joy to ExpressionPicture("joy", listOf("p")), Emotion.Neutral to ExpressionPicture("calm", listOf("q")))
        coEvery { expressions.load("Ivy.png", any()) } returns ExpressionsResult.Loaded(pictures)
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals("the portrait's color stays", LookSample("calm", "large", Rgb(30, 20, 40)), vm.uiState.value.sample)

        coEvery { expressions.load("Ivy.png", any()) } returns ExpressionsResult.NoAnswer
        vm.countExpressions()
        advanceUntilIdle()
        assertEquals("what was read before stays", "calm", vm.uiState.value.sample.pictureUrl)
    }

    @Test
    fun `without a portrait of their own the small chats have no picture, and one that can't be told shows`() = runTest(dispatcher) {
        isPlaceholder = true
        val vm = opened()
        vm.countExpressions()
        advanceUntilIdle()
        assertNull(vm.uiState.value.sample.pictureUrl)

        isPlaceholder = null
        coEvery { expressions.load("Ivy.png", any()) } returns ExpressionsResult.NoAnswer
        val other = opened()
        other.countExpressions()
        advanceUntilIdle()
        assertEquals("large", other.uiState.value.sample.pictureUrl)
    }
}
