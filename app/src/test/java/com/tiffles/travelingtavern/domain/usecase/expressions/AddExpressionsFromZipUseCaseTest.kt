package com.tiffles.travelingtavern.domain.usecase.expressions

import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionChange
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionFile
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AddExpressionsFromZipUseCaseTest {

    private val expressions: ExpressionRepository = mockk()
    private val picked: PickedExpressionRepository = mockk()
    private val zip = ExpressionZip("content://zip", mapOf(Emotion.Joy to 0, Emotion.Anger to 1, Emotion.Fear to 2))
    private val pictures = mutableMapOf<Emotion, PickedExpression>()
    private val sent = mutableListOf<Pair<Emotion, Boolean>>()
    private val failing = mutableSetOf<Emotion>()
    private var losesConnection = false
    private val changes = mutableListOf<Pair<Emotion?, Map<Emotion, ExpressionPicture>?>>()
    private var starts = 0

    init {
        zip.places.keys.forEach { pictures[it] = PickedExpression.Ready(ExpressionFile("webp", ByteArray(1))) }
        coEvery { picked.eachIn(zip, any(), any()) } coAnswers {
            val onPicture = thirdArg<suspend (Emotion, PickedExpression) -> Boolean>()
            for (emotion in secondArg<Set<Emotion>>()) if (!onPicture(emotion, pictures.getValue(emotion))) break
            true
        }
        coEvery { expressions.add("Ivy.png", any(), any(), any()) } answers {
            sent += secondArg<Emotion>() to arg<Boolean>(3)
            ExpressionChange(secondArg<Emotion>() !in failing, emptyMap(), lostConnection = losesConnection && secondArg<Emotion>() in failing)
        }
    }

    private suspend fun run(wanted: Set<Emotion> = zip.places.keys) = AddExpressionsFromZipUseCase(expressions, picked)(
        "Ivy.png", zip, wanted, mayReplace = setOf(Emotion.Anger), onAdding = { starts++ }, onChange = { added, now -> changes += added to now }
    )

    @Test
    fun `every picture is added, and only those the user was told about may replace one`() = runTest {
        assertEquals(ZipRun(zip.places.keys), run())
        assertEquals(listOf(Emotion.Joy to false, Emotion.Anger to true, Emotion.Fear to false), sent)
        assertEquals(3, starts)
    }

    @Test
    fun `a ZIP file that can't be opened any more is reported as unreadable`() = runTest {
        coEvery { picked.eachIn(zip, any(), any()) } returns false
        assertEquals(ZipRun(emptySet(), isReadable = false), run())
    }

    @Test
    fun `the first failure ends the run, and the rest can be added later`() = runTest {
        failing += Emotion.Anger
        assertEquals(ZipRun(setOf(Emotion.Joy)), run())
        assertEquals(listOf(Emotion.Joy, null), changes.map { it.first })
        assertEquals(2, sent.size)
        losesConnection = true
        assertEquals(ZipRun(emptySet(), lostConnection = true), run(setOf(Emotion.Anger, Emotion.Fear)))
        failing.clear()
        assertEquals(ZipRun(setOf(Emotion.Anger, Emotion.Fear)), run(zip.places.keys - Emotion.Joy))
    }

    @Test
    fun `a picture that is too large or unreadable isn't sent, and its emotion is named`() = runTest {
        pictures[Emotion.Anger] = PickedExpression.Unreadable
        assertEquals(ZipRun(setOf(Emotion.Joy), Emotion.Anger), run())
        pictures[Emotion.Anger] = PickedExpression.TooLarge
        assertEquals(ZipRun(emptySet(), Emotion.Anger), run(setOf(Emotion.Anger, Emotion.Fear)))
        assertEquals(listOf(Emotion.Joy), sent.map { it.first })
    }
}
