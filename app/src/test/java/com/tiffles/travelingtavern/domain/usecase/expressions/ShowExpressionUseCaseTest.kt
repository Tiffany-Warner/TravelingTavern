package com.tiffles.travelingtavern.domain.usecase.expressions

import com.tiffles.travelingtavern.domain.FakeEmotionRepository
import com.tiffles.travelingtavern.domain.model.expressions.ChatEmotion
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.LoadedAhead
import com.tiffles.travelingtavern.domain.repository.PictureAheadRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShowExpressionUseCaseTest {

    private var there: ExpressionsResult = pictures(Emotion.Neutral, Emotion.Joy)
    private val reads = mutableListOf<Boolean>()
    private var slow: CompletableDeferred<Unit>? = null
    private val expressions = mockk<ExpressionRepository> {
        coEvery { load("Ivy.png", any()) } coAnswers {
            reads += secondArg<Boolean>()
            slow?.await()
            there
        }
    }
    private val emotions = FakeEmotionRepository()
    private val loaded = mutableListOf<String>()
    private var isOnWifi = false
    private val broken = mutableSetOf<String>()
    private val ahead = object : PictureAheadRepository {
        override suspend fun loadAhead(url: String): LoadedAhead {
            if (!isOnWifi) return LoadedAhead.NotOnWifi
            loaded += url
            return if (url in broken) LoadedAhead.Failed else LoadedAhead.Done
        }
    }
    private val isOn = MutableStateFlow(true)
    private val isShown = MutableStateFlow(true)
    private val shown = mutableListOf<ShownExpression>()

    private fun pictures(vararg all: Emotion, version: Int = 1) =
        ExpressionsResult.Loaded(all.associateWith { ExpressionPicture("${it.label}?t=$version", emptyList()) })

    private fun TestScope.start() {
        backgroundScope.launch { ShowExpressionUseCase(expressions, emotions, ahead)("Ivy.png", isOn, isShown).collect { shown += it } }
        runCurrent()
    }

    private fun TestScope.says(emotion: Emotion?, chatFile: String = "one") {
        emotions.emotions.tryEmit(ChatEmotion(chatFile, emotion))
        runCurrent()
    }

    private fun TestScope.comesBack() {
        isShown.value = false
        runCurrent()
        isShown.value = true
        runCurrent()
    }

    private val now get() = shown.last().url

    @Test
    fun `the picture of the emotion shows, else the neutral one, else the portrait`() = runTest {
        start()
        assertEquals("neutral?t=1", now)
        says(Emotion.Joy)
        assertEquals("joy?t=1", now)
        says(Emotion.Anger)
        assertEquals("neutral?t=1", now)

        there = pictures(Emotion.Joy)
        comesBack()
        assertEquals(null, now)
        assertEquals(true, shown.last().isKnown)
        says(Emotion.Joy)
        assertEquals("joy?t=1", now)
    }

    @Test
    fun `an unknown emotion keeps the picture, and a newly opened chat starts at neutral`() = runTest {
        start()
        says(null)
        says(Emotion.Joy)
        says(null)
        assertEquals("joy?t=1", now)
        says(null, chatFile = "two")
        assertEquals("neutral?t=1", now)
    }

    @Test
    fun `nothing is read or watched while visual novel mode is off`() = runTest {
        isOn.value = false
        start()
        advanceTimeBy(5_000)
        assertEquals(emptyList<Boolean>(), reads)
        assertEquals(0, emotions.starts)
        isOn.value = true
        runCurrent()
        assertEquals(1, reads.size)
        assertEquals(listOf("Ivy.png"), emotions.watched)
        isOn.value = false
        runCurrent()
        assertEquals(emptyList<String>(), emotions.watched)
    }

    @Test
    fun `no emotion is watched while the chat is off screen or the character has no pictures`() = runTest {
        there = pictures()
        start()
        assertEquals(0, emotions.starts)
        assertEquals(ShownExpression(isKnown = true), shown.last())
        there = pictures(Emotion.Joy)
        comesBack()
        assertEquals(1, emotions.starts)
        isShown.value = false
        runCurrent()
        assertEquals(emptyList<String>(), emotions.watched)
    }

    @Test
    fun `back in the chat, pictures that were changed or removed are up to date, and the emotion is still known`() = runTest {
        start()
        says(Emotion.Joy)
        there = pictures(Emotion.Neutral, Emotion.Joy, version = 2)
        comesBack()
        assertEquals("joy?t=2", now)
        assertEquals(listOf(false, true), reads)
        there = pictures(Emotion.Neutral, version = 2)
        comesBack()
        assertEquals("neutral?t=2", now)
    }

    @Test
    fun `when reading the pictures again fails, the old ones stay`() = runTest {
        start()
        says(Emotion.Joy)
        listOf(ExpressionsResult.NoAnswer, ExpressionsResult.LoginRefused, ExpressionsResult.Failed).forEach {
            there = it
            comesBack()
            assertEquals("joy?t=1", now)
        }
    }

    @Test
    fun `the portrait waits about a second for the expression pictures, then shows`() = runTest {
        slow = CompletableDeferred()
        start()
        assertEquals(false, shown.last().isKnown)
        advanceTimeBy(1_100)
        assertEquals(ShownExpression(isKnown = true), shown.last())
        slow?.complete(Unit)
        runCurrent()
        assertEquals("neutral?t=1", now)

        there = ExpressionsResult.NoAnswer
        shown.clear()
        start()
        assertEquals(ShownExpression(isKnown = true), shown.last())
    }

    @Test
    fun `pictures that couldn't be read while the chat opened are read again when it shows`() = runTest {
        there = ExpressionsResult.NoAnswer
        isShown.value = false
        start()
        assertEquals(1, reads.size)
        there = pictures(Emotion.Neutral)
        isShown.value = true
        runCurrent()
        assertEquals("neutral?t=1", now)
        assertEquals(2, reads.size)
    }

    @Test
    fun `a picture that fails to load ahead doesn't stop the others, and is tried again at the next visit`() = runTest {
        there = pictures(Emotion.Neutral, Emotion.Joy, Emotion.Anger)
        isOnWifi = true
        broken += "joy?t=1"
        start()
        assertEquals(setOf("joy?t=1", "anger?t=1"), loaded.toSet())
        loaded.clear()
        comesBack()
        assertEquals(listOf("joy?t=1"), loaded)
    }

    @Test
    fun `the other pictures are loaded ahead once each, and only on Wi-Fi`() = runTest {
        there = pictures(Emotion.Neutral, Emotion.Joy, Emotion.Anger)
        start()
        assertEquals(emptyList<String>(), loaded)
        isOnWifi = true
        comesBack()
        assertEquals(setOf("joy?t=1", "anger?t=1"), loaded.toSet())
        comesBack()
        assertEquals(2, loaded.size)
        isOnWifi = false
        there = pictures(Emotion.Neutral, Emotion.Joy, version = 2)
        comesBack()
        assertEquals(2, loaded.size)
    }
}
