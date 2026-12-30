package com.tiffles.travelingtavern.data.repository

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LastingSavesImplTest {

    @Test
    fun `the caller gets the result of its save`() = runTest(UnconfinedTestDispatcher()) {
        val saves = LastingSavesImpl(backgroundScope)
        assertEquals(Result.success(4), saves.run { Result.success(4) })
        assertTrue(saves.run { Result.failure<Int>(IllegalStateException()) }.isFailure)
    }

    @Test
    fun `a save goes on after its screen is gone, and only a failed one is told of`() = runTest(UnconfinedTestDispatcher()) {
        val saves = LastingSavesImpl(backgroundScope)
        var told = 0
        backgroundScope.launch { saves.failedLater.collect { told++ } }
        val ended = mutableListOf<Boolean>()
        for (isSaved in listOf(true, false)) {
            val answer = CompletableDeferred<Unit>()
            val screen = async {
                saves.run {
                    answer.await()
                    ended += isSaved
                    if (isSaved) Result.success(Unit) else Result.failure(IllegalStateException())
                }
            }
            screen.cancel()
            answer.complete(Unit)
        }
        assertEquals(listOf(true, false), ended)
        assertEquals(1, told)
    }

    @Test
    fun `a save that left something out is told of when its screen is gone, not before`() = runTest(UnconfinedTestDispatcher()) {
        val saves = LastingSavesImpl(backgroundScope)
        var told = 0
        backgroundScope.launch { saves.failedLater.collect { told++ } }
        assertEquals(Result.success("part"), saves.run({ it == "all" }) { Result.success("part") })
        assertEquals(0, told)
        val answer = CompletableDeferred<String>()
        async { saves.run({ it == "all" }) { Result.success(answer.await()) } }.cancel()
        answer.complete("part")
        assertEquals(1, told)
    }
}
