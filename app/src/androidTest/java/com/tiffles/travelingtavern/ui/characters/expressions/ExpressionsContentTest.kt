package com.tiffles.travelingtavern.ui.characters.expressions

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.EmotionPreparation
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionZip
import com.tiffles.travelingtavern.ui.characters.expressions.components.ExpressionSheetActions
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A character's pictures for each emotion: the page in each of its states, its sheets and the red dialog. */
@RunWith(AndroidJUnit4::class)
class ExpressionsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<Any?>()
    private var state by mutableStateOf(ExpressionsUiState("Ivy"))

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)
    private fun plural(id: Int, count: Int, vararg args: Any) = context.resources.getQuantityString(id, count, *args)
    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))
    private fun cell(id: Int, name: String) = composeRule.onNodeWithContentDescription(string(id, name))
    private fun pictures(vararg emotions: Emotion) = emotions.associateWith { ExpressionPicture("", emptyList()) }
    private fun zip(vararg emotions: Emotion) = ExpressionZip("", emotions.associateWith { it.ordinal })

    private fun show(now: ExpressionsUiState) {
        state = now
        composeRule.setContent {
            TravelingTavernTheme {
                ExpressionsContent(
                    state = state,
                    actions = ExpressionsActions(
                        onBack = { calls += "back" },
                        onOpen = { calls += it },
                        onChooseZip = { calls += "zip" },
                        onRemove = { calls += "remove" },
                        onKeep = { calls += "keep" },
                        onRetry = { calls += "retry" },
                        onPrepareAgain = { calls += "prepare" },
                        onOpenServerSettings = { calls += "server" },
                        onOpenFullSillyTavern = { calls += "full" }
                    ),
                    sheetActions = ExpressionSheetActions(
                        onDismiss = { calls += "close" },
                        onChoosePhoto = { calls += "photo" },
                        onBrowseFiles = { calls += "files" },
                        onChange = { calls += "change" to it },
                        onRemove = { calls += "ask" to it },
                        onChooseZip = { calls += "zip" },
                        onAddZip = { calls += "add" },
                        onStopZip = { calls += "stop" }
                    )
                )
            }
        }
    }

    private fun change(now: ExpressionsUiState) = composeRule.runOnIdle { state = now }

    @Test
    fun gettingEmotionsReady_andWhatWentWrong() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy)))
        text(R.string.expressions_emotions_running).assertDoesNotExist()

        state = state.copy(preparation = EmotionPreparation.Running)
        text(R.string.expressions_emotions_running).assertIsDisplayed()
        text(R.string.expressions_emotions_running_how).assertIsDisplayed()
        text(R.string.expressions_emotions_again).assertDoesNotExist()

        state = state.copy(preparation = EmotionPreparation.Failed)
        text(R.string.expressions_emotions_failed_how).assertIsDisplayed()
        text(R.string.expressions_emotions_again).performClick()

        state = state.copy(preparation = EmotionPreparation.NoAnswer)
        text(R.string.expressions_emotions_no_answer).assertIsDisplayed()
        text(R.string.expressions_emotions_again).performClick()
        assertEquals(listOf("prepare", "prepare"), calls)
    }

    @Test
    fun sillyTavernAskingTheAi_isSaid_withTheWayToChangeIt() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy)))
        text(R.string.expressions_asks_ai).assertDoesNotExist()
        state = state.copy(asksAi = true)
        text(R.string.expressions_asks_ai).assertIsDisplayed()
        text(R.string.settings_open_full).performClick()
        assertEquals(listOf("full"), calls)
    }

    @Test
    fun theCountAboveTheEmotions() {
        show(ExpressionsUiState("Ivy", emptyMap()))
        text(R.string.expressions_none, "Ivy").assertIsDisplayed()
        change(ExpressionsUiState("Ivy", pictures(Emotion.Joy)))
        text(R.string.expressions_some, 1, "Ivy").assertIsDisplayed()
        change(ExpressionsUiState("Ivy", pictures(*Emotion.entries.toTypedArray())))
        text(R.string.expressions_all).assertIsDisplayed()
    }

    @Test
    fun eachEmotionHasItsPlace_andATapOpensIt() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Amusement)))
        cell(R.string.expressions_empty_cell, "admiration").performClick()
        cell(R.string.expressions_full_cell, "Amusement").performClick()
        val last = string(R.string.expressions_empty_cell, "neutral")
        composeRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription(last))
        composeRule.onNodeWithContentDescription(last).performClick()
        assertEquals(listOf<Any?>(Emotion.Admiration, Emotion.Amusement, Emotion.Neutral), calls)
    }

    @Test
    fun whileAPictureIsAdded_theOthersWait() {
        show(ExpressionsUiState("Ivy", emptyMap(), adding = Emotion.Admiration))
        cell(R.string.expressions_empty_cell, "amusement").assertIsNotEnabled()
        text(R.string.expressions_add_zip).assertIsNotEnabled()
        change(ExpressionsUiState("Ivy", emptyMap()))
        cell(R.string.expressions_empty_cell, "amusement").assertIsEnabled()
        text(R.string.expressions_add_zip).performClick()
        assertEquals(listOf<Any?>("zip"), calls)
    }

    @Test
    fun loadingShowsNoPlaces_andAnErrorHasRetry() {
        show(ExpressionsUiState("Ivy"))
        text(R.string.expressions_add_zip).assertDoesNotExist()
        change(ExpressionsUiState("Ivy", problem = PicturesProblem.NotLoaded))
        text(R.string.expressions_failed).assertIsDisplayed()
        text(R.string.webview_retry).performClick()
        // With pictures from before, the error is above them.
        change(ExpressionsUiState("Ivy", pictures(Emotion.Joy), problem = PicturesProblem.NotLoaded))
        text(R.string.expressions_failed).assertIsDisplayed()
        text(R.string.expressions_some, 1, "Ivy").assertIsDisplayed()
        change(ExpressionsUiState("Ivy", problem = PicturesProblem.NotConnected(PageError.Unreachable)))
        text(R.string.webview_retry).performClick()
        assertEquals(listOf<Any?>("retry", "retry"), calls)
    }

    @Test
    fun connecting_takesThePlaceOfTheBanner_andHasNothingToTap() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), problem = PicturesProblem.NotConnected(PageError.Unreachable)))
        text(R.string.webview_retry).performClick()
        text(R.string.webview_server_settings).performClick()
        assertEquals(listOf<Any?>("retry", "server"), calls)
        change(ExpressionsUiState("Ivy", pictures(Emotion.Joy), isConnecting = true))
        text(R.string.banner_connecting).assertIsDisplayed().performClick()
        text(R.string.webview_retry).assertDoesNotExist()
        text(R.string.expressions_some, 1, "Ivy").assertIsDisplayed()
        assertEquals(2, calls.size)
        // Without pictures there is the progress circle.
        change(ExpressionsUiState("Ivy", isConnecting = true))
        text(R.string.banner_connecting).assertDoesNotExist()
    }

    @Test
    fun aZipFile_saysWhenTheServerIsOutOfReach_andWhyItEnded() {
        val open = ExpressionSheet.ZipOpen(zip(Emotion.Joy, Emotion.Fear), added = setOf(Emotion.Joy), isRunning = true, number = 2)
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), sheet = open))
        text(R.string.expressions_zip_out_of_reach).assertDoesNotExist()
        change(state.copy(sheet = open.copy(isOutOfReach = true)))
        text(R.string.expressions_zip_out_of_reach).assertIsDisplayed()
        change(state.copy(sheet = open.copy(isRunning = false, hasRun = true)))
        text(R.string.expressions_zip_lost).assertDoesNotExist()
        change(state.copy(sheet = open.copy(isRunning = false, hasRun = true, lostConnection = true)))
        text(R.string.expressions_zip_lost).assertIsDisplayed()
        text(R.string.expressions_zip_rest).performClick()
        text(R.string.import_card_close).performClick()
        assertEquals(listOf<Any?>("add", "close"), calls)
    }

    @Test
    fun theInfoSheet() {
        show(ExpressionsUiState("Ivy", emptyMap()))
        composeRule.onNodeWithContentDescription(string(R.string.expressions_info)).performClick()
        text(R.string.expressions_info_zip).assertIsDisplayed()
    }

    @Test
    fun anEmptyPlace_asksWhereThePictureComesFrom() {
        show(ExpressionsUiState("Ivy", emptyMap(), sheet = ExpressionSheet.Sources(Emotion.Joy)))
        text(R.string.picture_choose_photos).performClick()
        text(R.string.picture_browse_files).performClick()
        text(R.string.picture_remove).assertDoesNotExist()
        assertEquals(listOf<Any?>("photo", "files"), calls)
    }

    @Test
    fun aPicture_canBeChangedOrRemoved_andOneThatMovesSaysSo() {
        val sheet = ExpressionSheet.Large(Emotion.Joy)
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), sheet = sheet))
        text(R.string.expressions_moving).assertDoesNotExist()
        text(R.string.expressions_change).performScrollTo().performClick()
        text(R.string.picture_remove).performScrollTo().performClick()
        change(state.copy(sheet = sheet.copy(isMoving = true)))
        text(R.string.expressions_moving).performScrollTo().assertIsDisplayed()
        assertEquals(listOf<Any?>("change" to Emotion.Joy, "ask" to Emotion.Joy), calls)
    }

    @Test
    fun removing_asksInTheRedDialog_whichWaits() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), removal = ExpressionRemoval(Emotion.Joy)))
        text(R.string.expressions_remove_title).assertIsDisplayed()
        text(R.string.expressions_remove_message).assertIsDisplayed()
        text(R.string.expressions_remove_action).performClick()
        change(state.copy(removal = ExpressionRemoval(Emotion.Joy, isWorking = true)))
        text(R.string.expressions_remove_action).assertIsNotEnabled()
        assertEquals(listOf<Any?>("remove"), calls)
    }

    @Test
    fun aZipFile_saysWhatItReplacesBeforeAdd() {
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), sheet = ExpressionSheet.ZipOpen(zip(Emotion.Joy, Emotion.Fear))))
        composeRule.onNodeWithText(plural(R.plurals.expressions_zip_found, 2, 2)).assertIsDisplayed()
        composeRule.onNodeWithText(plural(R.plurals.expressions_zip_replaces, 1, 1)).assertIsDisplayed()
        text(R.string.expressions_zip_add).performClick()
        text(R.string.import_card_cancel).performClick()
        change(state.copy(pictures = emptyMap()))
        composeRule.onNodeWithText(plural(R.plurals.expressions_zip_replaces, 1, 1)).assertDoesNotExist()
        assertEquals(listOf<Any?>("add", "close"), calls)
    }

    @Test
    fun aZipFile_waitsUntilThePicturesAreKnown() {
        show(ExpressionsUiState("Ivy", pictures = null, sheet = ExpressionSheet.ZipOpen(zip(Emotion.Joy))))
        text(R.string.expressions_zip_add).assertIsNotEnabled()
        // On the page behind it, and in the sheet.
        change(state.copy(problem = PicturesProblem.NotLoaded))
        composeRule.onAllNodesWithText(string(R.string.expressions_failed)).assertCountEquals(2)
        text(R.string.expressions_zip_add).assertIsNotEnabled()
        change(state.copy(pictures = emptyMap(), problem = null))
        text(R.string.expressions_zip_add).assertIsEnabled()
    }

    @Test
    fun aZipFile_whileItRuns_andWhatIsLeft() {
        val open = ExpressionSheet.ZipOpen(zip(Emotion.Joy, Emotion.Fear, Emotion.Love), added = setOf(Emotion.Joy), isRunning = true, number = 2)
        show(ExpressionsUiState("Ivy", pictures(Emotion.Joy), sheet = open))
        text(R.string.expressions_zip_adding, 2, 3).assertIsDisplayed()
        text(R.string.expressions_zip_stop).performClick()
        change(state.copy(sheet = open.copy(isRunning = false, hasRun = true)))
        composeRule.onNodeWithText(plural(R.plurals.expressions_zip_added, 1, 1, 3)).assertIsDisplayed()
        text(R.string.expressions_zip_rest).performClick()
        // What is left can't be used.
        change(state.copy(sheet = open.copy(isRunning = false, hasRun = true, unusable = setOf(Emotion.Fear, Emotion.Love))))
        text(R.string.expressions_zip_rest).assertDoesNotExist()
        text(R.string.import_card_close).performClick()
        assertEquals(listOf<Any?>("stop", "add", "close"), calls)
    }

    @Test
    fun aZipFile_beingOpened_andOnesThatDontWork() {
        show(ExpressionsUiState("Ivy", emptyMap(), sheet = ExpressionSheet.ZipLooking))
        text(R.string.import_card_cancel).performClick()
        listOf(
            ZipProblem.NoEmotions to R.string.expressions_zip_none,
            ZipProblem.TooLarge to R.string.expressions_zip_too_large,
            ZipProblem.Unreadable to R.string.expressions_zip_unreadable
        ).forEach { (problem, message) ->
            change(state.copy(sheet = ExpressionSheet.ZipFailed(problem)))
            text(message).assertIsDisplayed()
        }
        text(R.string.import_card_choose).performClick()
        text(R.string.import_card_close).performClick()
        assertEquals(listOf<Any?>("stop", "zip", "close"), calls)
    }
}
