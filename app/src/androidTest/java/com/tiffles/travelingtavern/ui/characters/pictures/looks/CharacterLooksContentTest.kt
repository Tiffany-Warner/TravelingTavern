package com.tiffles.travelingtavern.ui.characters.pictures.looks

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharacterLooksContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any>()
    private val empty = CharacterLooksUiState(name = "Ivy", isLoading = false, hasDescription = true)
    private val filledIn = empty.copy(text = "Curly red hair, round glasses.")

    private fun text(id: Int, vararg args: Any) =
        composeRule.onNodeWithText(InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args))

    private fun show(state: CharacterLooksUiState, fontScale: Float = 1f) = composeRule.setContent {
        val density = LocalDensity.current.density
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
            TravelingTavernTheme {
                CharacterLooksContent(
                    state,
                    CharacterLooksActions(
                        onText = { calls += it },
                        onWrite = { calls += "write" },
                        onReplace = { calls += "replace" },
                        onStop = { calls += "stop" },
                        onSave = { calls += "save" },
                        onDiscard = { calls += "discard" },
                        onCloseDialog = { calls += "close" }
                    )
                )
            }
        }
    }

    @Test
    fun empty_hasNothingToSave_andCanBeWritten() {
        show(empty)
        text(R.string.looks_only_pictures, "Ivy").assertIsDisplayed()
        text(R.string.voice_save).assertIsNotEnabled()
        text(R.string.looks_write_cost).performScrollTo().assertIsDisplayed()
        text(R.string.looks_write).performScrollTo().assertIsEnabled().performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Freckles")
        composeRule.runOnIdle { assertEquals(listOf<Any>("write", "Freckles"), calls) }
    }

    @Test
    fun filledIn_atTheLargestFont_canBeSaved() {
        show(filledIn, fontScale = 2f)
        text(R.string.voice_save).assertIsEnabled().performClick()
        text(R.string.looks_write).performScrollTo().assertIsEnabled()
        text(R.string.looks_write_cost).performScrollTo().assertIsDisplayed()
        assertEquals(listOf<Any>("save"), calls)
    }

    @Test
    fun theInfoSheet_saysWhatLooksIsFor() {
        show(empty)
        composeRule.onNodeWithContentDescription(InstrumentationRegistry.getInstrumentation().targetContext.getString(R.string.looks_info_label)).performClick()
        text(R.string.looks_info_what).assertExists()
        text(R.string.looks_info_clothes).assertExists()
    }

    @Test
    fun withoutADescription_nothingCanBeWritten() {
        show(empty.copy(hasDescription = false))
        text(R.string.looks_write).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun whileWriting_thereIsStop_andNoSave() {
        show(filledIn.copy(writing = LooksWriting()))
        text(R.string.draft_writing).performScrollTo().assertIsDisplayed()
        text(R.string.looks_write).assertDoesNotExist()
        text(R.string.voice_save).assertIsNotEnabled()
        text(R.string.draft_stop).performScrollTo().performClick()
        assertEquals(listOf<Any>("stop"), calls)
    }

    @Test
    fun aFailure_saysWhy_withoutWordsAboutParts() {
        show(empty.copy(failure = DraftFailure(DraftFailureCause.Refused)))
        text(R.string.looks_failed_refused).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun aRunningReply_isNamedInPlaceOfTheCost() {
        show(empty.copy(blocker = DraftBlocker.ReplyRunning))
        text(R.string.draft_blocked_reply).performScrollTo().assertIsDisplayed()
        text(R.string.looks_write_cost).assertDoesNotExist()
        text(R.string.looks_write).assertIsNotEnabled()
    }

    @Test
    fun replacing_isAskedFirst() {
        show(filledIn.copy(dialog = LooksDialog.Replace))
        text(R.string.looks_replace_message).assertIsDisplayed()
        text(R.string.looks_replace).performClick()
        assertEquals("replace", calls.first())
    }
}
