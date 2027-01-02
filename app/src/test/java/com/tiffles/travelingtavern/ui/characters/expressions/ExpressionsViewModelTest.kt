package com.tiffles.travelingtavern.ui.characters.expressions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.FakeCharacterRepository
import com.tiffles.travelingtavern.domain.FakeEmotionRepository
import com.tiffles.travelingtavern.domain.FakePageRepository
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionChange
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.model.expressions.ZipLook
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import com.tiffles.travelingtavern.domain.usecase.connection.IsServerInReachUseCase
import com.tiffles.travelingtavern.domain.usecase.expressions.AddExpressionsFromZipUseCase
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.navigation.Routes
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ExpressionsViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val characters = FakeCharacterRepository()
    private val page = FakePageRepository()
    private val saved = SavedStateHandle(mapOf(Routes.FullScreen.Expressions.ARG_CHARACTER_ID to "Ivy.png"))
    private val emotions = FakeEmotionRepository()
    private val events = mutableListOf<ExpressionEvent>()

    /** What SillyTavern has. */
    private val there = mutableMapOf(Emotion.Joy to picture("joy"))
    private var end: ExpressionsResult? = null
    private val loads = mutableListOf<Boolean>()
    private val sent = mutableListOf<Pair<Emotion, Boolean>>()
    private var failsAt: Emotion? = null
    private var gate: CompletableDeferred<Unit>? = null
    private var readsAfter = true

    private val expressions = object : ExpressionRepository {
        override suspend fun load(characterId: String, hadSome: Boolean): ExpressionsResult {
            assertEquals("Ivy.png", characterId)
            loads += hadSome
            return end ?: ExpressionsResult.Loaded(there.toMap())
        }

        override suspend fun add(characterId: String, emotion: Emotion, file: ExpressionFile, mayReplace: Boolean): ExpressionChange {
            sent += emotion to mayReplace
            gate?.await()
            if (emotion == failsAt) return ExpressionChange(false, there.toMap().takeIf { readsAfter }, lostConnection = losesConnection)
            there[emotion] = picture("new ${emotion.label}")
            return ExpressionChange(true, there.toMap())
        }

        override suspend fun remove(characterId: String, emotion: Emotion, picture: ExpressionPicture): ExpressionChange {
            gate?.await()
            if (emotion == failsAt) return ExpressionChange(false, there.toMap())
            there -= emotion
            return ExpressionChange(true, there.toMap())
        }
    }

    private var isInReach = true
    private val isServerInReach = mockk<IsServerInReachUseCase> { coEvery { this@mockk.invoke() } answers { isInReach } }
    private var losesConnection = false
    private var isMoving = false
    private var isShownMoving = false
    private var read: PickedExpression = PickedExpression.Ready(ExpressionFile("webp", ByteArray(1)))
    private val crops = mutableListOf<PhotoCrop>()
    private var look: ZipLook = ZipLook.None
    private var lookGate: CompletableDeferred<Unit>? = null
    private val unusable = mutableSetOf<Emotion>()

    private val picked = object : PickedExpressionRepository {
        override suspend fun isMoving(uri: String) = isMoving
        override suspend fun isShownOneMoving(url: String) = isShownMoving
        override suspend fun read(uri: String, crop: PhotoCrop) = read.also { crops += crop }
        override suspend fun lookInside(uri: String): ZipLook {
            lookGate?.await()
            return look
        }

        override suspend fun eachIn(zip: ExpressionZip, wanted: Set<Emotion>, onPicture: suspend (Emotion, PickedExpression) -> Boolean): Boolean {
            for (emotion in zip.places.keys.filter { it in wanted }) if (!onPicture(emotion, if (emotion in unusable) PickedExpression.Unreadable else read)) break
            return true
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        characters.characters.value = listOf(CharacterSummary("Ivy.png", "Ivy", "", "", null))
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun picture(name: String) = ExpressionPicture(name, listOf(name))

    private fun TestScope.viewModel() = ExpressionsViewModel(saved, characters, page, expressions, picked, AddExpressionsFromZipUseCase(expressions, picked), isServerInReach, emotions).also { vm ->
        backgroundScope.launch(dispatcher) { vm.uiState.collect {} }
        backgroundScope.launch(dispatcher) { vm.events.collect { events += it } }
        vm.onShown()
    }

    private val ExpressionsViewModel.state get() = uiState.value
    private val ExpressionsViewModel.zip get() = state.sheet as ExpressionSheet.ZipOpen

    @Test
    fun `the emotion model's setup progress shows, and Try again starts the setup again`() = runTest(dispatcher) {
        val vm = viewModel()
        assertNull(vm.state.preparation)
        EmotionPreparation.entries.forEach {
            emotions.preparation.value = it
            assertEquals(it, vm.state.preparation)
        }
        vm.prepareAgain()
        assertEquals(1, emotions.againAsked)
    }

    @Test
    fun `loading the pictures also tells whether SillyTavern itself asks the AI for emotions`() = runTest(dispatcher) {
        val vm = viewModel()
        assertFalse(vm.state.asksAi)
        end = ExpressionsResult.Loaded(there.toMap(), asksAi = true)
        vm.onShown()
        assertTrue(vm.state.asksAi)
    }

    private fun ExpressionsViewModel.pickZip(vararg emotions: Emotion) {
        look = ZipLook.Found(ExpressionZip("content://zip", emotions.withIndex().associate { it.value to it.index }))
        onZipPicked("content://zip")
    }

    @Test
    fun `the pictures that loaded stay when a later read fails`() = runTest(dispatcher) {
        val vm = viewModel()
        assertEquals("Ivy", vm.state.name)
        assertEquals(setOf(Emotion.Joy), vm.state.pictures?.keys)
        end = ExpressionsResult.Failed
        vm.onShown()
        assertEquals(PicturesProblem.NotLoaded, vm.state.problem)
        assertEquals(setOf(Emotion.Joy), vm.state.pictures?.keys)
        end = ExpressionsResult.LoginRefused
        vm.retry()
        assertTrue(vm.state.isConnecting)
        assertNull(vm.state.problem)
        advanceTimeBy(1.seconds)
        assertEquals(PicturesProblem.NotConnected(PageError.AuthFailed), vm.state.problem)
        end = null
        vm.onShown()
        assertNull(vm.state.problem)
        // Only the first asked without knowing of any.
        assertEquals(listOf(false, true, true, true), loads)
        page.pageState.value = PageState.Error(PageError.Unreachable)
        assertEquals(PicturesProblem.NotConnected(PageError.Unreachable), vm.state.problem)
    }

    @Test
    fun `a picture for an empty place is cropped first and may not replace an existing one`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.open(Emotion.Fear)
        assertEquals(ExpressionSheet.Sources(Emotion.Fear), vm.state.sheet)
        vm.onPicked("content://photo")
        assertEquals("content://photo", vm.state.crop)
        assertFalse(vm.state.isChanging)
        val crop = PhotoCrop(0f, 0f, 0.5f, 1f)
        gate = CompletableDeferred()
        vm.onCropped(crop)
        assertEquals(Emotion.Fear, vm.state.adding)
        assertNull(vm.state.crop)
        vm.open(Emotion.Anger)
        assertNull(vm.state.sheet)
        gate?.complete(Unit)
        assertNull(vm.state.adding)
        assertEquals(listOf(crop), crops)
        assertEquals(listOf(Emotion.Fear to false), sent)
        assertTrue(Emotion.Fear in vm.state.pictures.orEmpty())
        assertTrue(events.isEmpty())
    }

    @Test
    fun `a moving picture skips the crop screen and is marked as moving`() = runTest(dispatcher) {
        isMoving = true
        val vm = viewModel()
        vm.open(Emotion.Joy)
        assertEquals(ExpressionSheet.Large(Emotion.Joy), vm.state.sheet)
        isShownMoving = true
        vm.onLargeShown(Emotion.Joy)
        assertEquals(ExpressionSheet.Large(Emotion.Joy, isMoving = true), vm.state.sheet)
        vm.change(Emotion.Joy)
        vm.onPicked("content://gif")
        assertEquals(listOf(PhotoCrop.Full), crops)
        assertEquals(listOf(Emotion.Joy to true), sent)
    }

    @Test
    fun `the picked emotion is still known after Android closed the app`() = runTest(dispatcher) {
        viewModel().open(Emotion.Fear)
        val vm = viewModel()
        vm.onPicked("content://photo")
        vm.onCropped(PhotoCrop.Full)
        assertEquals(listOf(Emotion.Fear to false), sent)
    }

    @Test
    fun `a picture that couldn't be added shows a message, and a failed upload reads the list again`() = runTest(dispatcher) {
        val vm = viewModel()
        fun add() {
            vm.open(Emotion.Fear)
            vm.onPicked("x")
            vm.onCropped(PhotoCrop.Full)
        }
        failsAt = Emotion.Fear
        readsAfter = false
        add()
        assertEquals(2, loads.size)
        read = PickedExpression.TooLarge
        add()
        read = PickedExpression.Unreadable
        add()
        assertEquals(listOf(ExpressionEvent.NotAdded, ExpressionEvent.TooLarge, ExpressionEvent.NotAdded), events)
        assertEquals(1, sent.size)
    }

    @Test
    fun `removing asks first`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.askToRemove(Emotion.Joy)
        vm.keep()
        assertNull(vm.state.removal)
        failsAt = Emotion.Joy
        vm.askToRemove(Emotion.Joy)
        vm.remove()
        assertEquals(listOf(ExpressionEvent.NotRemoved), events)
        failsAt = null
        gate = CompletableDeferred()
        vm.askToRemove(Emotion.Joy)
        vm.remove()
        vm.keep()
        assertEquals(ExpressionRemoval(Emotion.Joy, isWorking = true), vm.state.removal)
        // A return to the app meanwhile: the list is read afterwards.
        val before = loads.size
        vm.onShown()
        assertEquals(before, loads.size)
        gate?.complete(Unit)
        assertNull(vm.state.removal)
        assertEquals(before + 1, loads.size)
        assertEquals(emptyMap<Emotion, ExpressionPicture>(), vm.state.pictures)
    }

    @Test
    fun `a ZIP file is only looked at, and everything is added at the tap`() = runTest(dispatcher) {
        val vm = viewModel()
        vm.pickZip(Emotion.Joy, Emotion.Fear)
        assertEquals(2, vm.zip.total)
        assertTrue(sent.isEmpty())
        vm.addZip()
        assertEquals(listOf(Emotion.Joy to true, Emotion.Fear to false), sent)
        assertNull(vm.state.sheet)

        mapOf(ZipLook.None to ZipProblem.NoEmotions, ZipLook.TooLarge to ZipProblem.TooLarge, ZipLook.Unreadable to ZipProblem.Unreadable).forEach { (now, problem) ->
            look = now
            vm.onZipPicked("x")
            assertEquals(ExpressionSheet.ZipFailed(problem), vm.state.sheet)
        }
    }

    @Test
    fun `a picture that is on its way still goes out when the page is left`() = runTest(dispatcher) {
        gate = CompletableDeferred()
        val vm = viewModel()
        vm.open(Emotion.Anger)
        vm.onPicked("content://a")
        vm.onCropped(PhotoCrop.Full)
        vm.viewModelScope.cancel()
        gate?.complete(Unit)
        assertTrue(Emotion.Anger in there)
    }

    @Test
    fun `a ZIP file is not added while the list of existing pictures couldn't be loaded`() = runTest(dispatcher) {
        end = ExpressionsResult.NoAnswer
        val vm = viewModel()
        vm.pickZip(Emotion.Joy)
        vm.addZip()
        assertTrue(sent.isEmpty())
        end = null
        vm.onShown()
        vm.addZip()
        assertEquals(listOf(Emotion.Joy to true), sent)
    }

    @Test
    fun `adding from a ZIP file stops at the first failure, and another tap adds the rest`() = runTest(dispatcher) {
        val vm = viewModel()
        failsAt = Emotion.Fear
        vm.pickZip(Emotion.Anger, Emotion.Fear, Emotion.Love)
        vm.addZip()
        assertTrue(vm.zip.hasRun && !vm.zip.isRunning)
        assertEquals(setOf(Emotion.Anger), vm.zip.added)
        assertEquals(setOf(Emotion.Fear, Emotion.Love), vm.zip.rest)
        failsAt = null
        vm.addZip()
        assertNull(vm.state.sheet)
        assertEquals(listOf(Emotion.Anger, Emotion.Fear, Emotion.Fear, Emotion.Love), sent.map { it.first })
    }

    @Test
    fun `a picture in the ZIP file that can't be used is skipped and not tried again`() = runTest(dispatcher) {
        val vm = viewModel()
        unusable += Emotion.Fear
        vm.pickZip(Emotion.Anger, Emotion.Fear, Emotion.Love)
        vm.addZip()
        assertEquals(setOf(Emotion.Love), vm.zip.rest)
        vm.addZip()
        assertEquals(emptySet<Emotion>(), vm.zip.rest)
        assertEquals(2, vm.zip.added.size)
        assertEquals(3, vm.zip.total)
    }

    @Test
    fun `Stop keeps what was added and reads the list again`() = runTest(dispatcher) {
        val vm = viewModel()
        gate = CompletableDeferred()
        vm.pickZip(Emotion.Anger, Emotion.Fear)
        vm.addZip()
        assertEquals(1, vm.zip.number)
        // Neither a swipe nor a tap on the page does anything meanwhile.
        vm.closeSheet()
        assertTrue(vm.zip.isRunning)
        val before = loads.size
        vm.stopZip()
        assertEquals(before + 1, loads.size)
        assertTrue(vm.zip.hasRun)
        assertEquals(1, sent.size)
        vm.closeSheet()
        assertNull(vm.state.sheet)

        lookGate = CompletableDeferred()
        vm.pickZip(Emotion.Anger)
        assertEquals(ExpressionSheet.ZipLooking, vm.state.sheet)
        vm.stopZip()
        lookGate?.complete(Unit)
        assertNull(vm.state.sheet)
    }

    @Test
    fun `a ZIP import that loses the connection says so until the rest is added`() = runTest(dispatcher) {
        val vm = viewModel()
        failsAt = Emotion.Fear
        losesConnection = true
        readsAfter = false
        end = ExpressionsResult.NoAnswer
        vm.pickZip(Emotion.Anger, Emotion.Fear)
        vm.addZip()
        assertTrue(vm.zip.lostConnection && vm.zip.hasRun)
        assertEquals(setOf(Emotion.Anger), vm.zip.added)
        assertEquals(PicturesProblem.NotConnected(PageError.Unreachable), vm.state.problem)
        // The list is read again by itself, a picture never is sent again.
        val before = loads.size
        advanceTimeBy(16.seconds)
        assertEquals(before + 2, loads.size)
        assertEquals(2, sent.size)

        // The server still isn't known to answer.
        gate = CompletableDeferred()
        isInReach = false
        vm.addZip()
        assertTrue(vm.zip.isRunning && vm.zip.isOutOfReach && !vm.zip.lostConnection)
        val during = loads.size
        advanceTimeBy(60.seconds)
        assertEquals("no list during a change", during, loads.size)
        assertEquals(3, sent.size)
        failsAt = null
        end = null
        gate?.complete(Unit)
        assertNull(vm.state.sheet)
        assertNull(vm.state.problem)
    }

    @Test
    fun `a slow upload only says the server is out of reach when the server doesn't answer`() = runTest(dispatcher) {
        val vm = viewModel()
        gate = CompletableDeferred()
        vm.pickZip(Emotion.Anger, Emotion.Fear)
        vm.addZip()
        advanceTimeBy(11.seconds)
        assertFalse(vm.zip.isOutOfReach)
        isInReach = false
        advanceTimeBy(10.seconds)
        assertTrue(vm.zip.isOutOfReach)
        isInReach = true
        advanceTimeBy(10.seconds)
        assertFalse(vm.zip.isOutOfReach)
        isInReach = false
        advanceTimeBy(10.seconds)
        vm.stopZip()
        assertFalse(vm.zip.isOutOfReach || vm.zip.lostConnection)
    }
}
