package com.tiffles.travelingtavern.ui.characters.create.draft

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftPart
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftedText
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterContent
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.time.TimeSource

/** Draft with AI over the character form: the sheet, the results and their questions. */
@RunWith(AndroidJUnit4::class)
class DraftContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** What was tapped, in order. */
    private val taps = mutableListOf<String>()

    private val events = DraftEvents(
        onOpen = { taps += "open" },
        onIdeaChange = { taps += "idea $it" },
        onTick = { part, on -> taps += "tick $part $on" },
        onDraft = { taps += "draft" },
        onStop = { taps += "stop" },
        onBack = { taps += "back" },
        onKeep = { index, on -> taps += "keep $index $on" },
        onUse = { taps += "use" },
        onAsk = { taps += "ask $it" },
        onDiscard = { taps += "discard" },
        onWriteAgain = { taps += "again" },
        onOpenApiConnections = { taps += "api" }
    )
    private val card = CharacterCard(name = "Wren", description = "A baker.", otherGreetings = listOf("Rain.", "Snow."))
    private val asking = DraftUiState(step = DraftStep.Asking(), idea = "At night.", ticked = setOf(DraftPart.Scenario))
    private val choosing = DraftStep.Choosing(
        texts = listOf(DraftedText(DraftPart.Description, "New text."), DraftedText(DraftPart.Scenario, "A shop.", isCutOff = true)),
        missing = listOf(DraftPart.FirstMessage),
        cutOff = true
    )

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun show(draft: DraftUiState, form: CharacterCard = card) = composeRule.setContent {
        TravelingTavernTheme {
            CreateCharacterContent(
                uiState = CreateCharacterUiState(form = form, draft = draft),
                onBack = { taps += "form back" },
                onFormChange = {},
                onChangePicture = {},
                onSave = {},
                onDiscard = {},
                onKeepEditing = {},
                draftEvents = events
            )
        }
    }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(string(id, *args))

    /** The tick row named [id]; the form behind the sheet has the same names. */
    private fun row(id: Int) =
        composeRule.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and hasText(string(id)))

    private fun inDialog(id: Int) = composeRule.onNode(hasText(string(id)) and hasAnyAncestor(isDialog()))

    @Test
    fun theFormsButtonOpensTheSheet() {
        show(DraftUiState())
        text(R.string.draft_title).performClick()
        assertEquals(listOf("open"), taps)
    }

    @Test
    fun asking_saysWhatIsWritten_andReportsEdits() {
        show(asking)
        row(R.string.create_character_description).assertIsOff()
        text(R.string.draft_already_written).assertExists()
        text(R.string.draft_written_count, 2).assertExists()
        row(R.string.character_scenario).assertIsOn()
        text(R.string.draft_send_note).assertExists()

        row(R.string.character_examples).performScrollTo().performClick()
        composeRule.onNode(hasSetTextAction() and hasText("At night.")).performScrollTo().performTextInput("Open ")
        text(R.string.draft_send).performScrollTo().assertIsEnabled().performClick()
        assertEquals("tick ExampleChats true", taps.first())
        assertEquals("draft", taps.last())
    }

    @Test
    fun asking_withoutAnythingToWriteFrom_isOff() {
        show(asking.copy(idea = ""), form = CharacterCard())
        text(R.string.draft_send).performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun noAi_isOff_withALink() {
        show(asking.copy(blocker = DraftBlocker.NotConnected))
        text(R.string.draft_send).performScrollTo().assertIsNotEnabled()
        text(R.string.draft_blocked_not_connected).assertExists()
        text(R.string.chat_open_api_connections).performScrollTo().performClick()
        assertEquals(listOf("api"), taps)
    }

    @Test
    fun aReply_isOff_withoutALink() {
        show(asking.copy(blocker = DraftBlocker.ReplyRunning))
        text(R.string.draft_send).performScrollTo().assertIsNotEnabled()
        text(R.string.draft_blocked_reply).assertExists()
        text(R.string.chat_open_api_connections).assertDoesNotExist()
    }

    @Test
    fun memoryBooksWorking_isOff() {
        show(asking.copy(blocker = DraftBlocker.MemoryBooksWorking))
        text(R.string.draft_blocked_memory_books).assertExists()
    }

    @Test
    fun failure_withTheServicesWords() {
        show(asking.copy(step = DraftStep.Asking(DraftFailure(DraftFailureCause.Refused, "8192 tokens"))))
        text(R.string.draft_failed_refused).assertExists()
        text(R.string.draft_service_said, "8192 tokens").assertExists()
        text(R.string.chat_open_api_connections).assertDoesNotExist()
        text(R.string.draft_send).performScrollTo().assertIsEnabled()
    }

    @Test
    fun failure_unknown_withTheServicesWords_doesntSayNobodySaidWhy() {
        show(asking.copy(step = DraftStep.Asking(DraftFailure(DraftFailureCause.Unknown, "Bad gateway"))))
        text(R.string.draft_failed).assertExists()
        text(R.string.draft_service_said, "Bad gateway").assertExists()
        text(R.string.draft_failed_unknown).assertDoesNotExist()
    }

    @Test
    fun failure_unknown_withoutWords_saysWhatToCheck() {
        show(asking.copy(step = DraftStep.Asking(DraftFailure(DraftFailureCause.Unknown))))
        text(R.string.draft_failed_unknown).assertExists()
        text(R.string.draft_failed).assertDoesNotExist()
        composeRule.onAllNodesWithText("The AI service said:", substring = true).assertCountEquals(0)
    }

    @Test
    fun failure_ofTheKey_linksToApiConnections() {
        show(asking.copy(step = DraftStep.Asking(DraftFailure(DraftFailureCause.KeyRejected))))
        text(R.string.draft_failed_key).assertExists()
        composeRule.onAllNodesWithText("The AI service said:", substring = true).assertCountEquals(0)
        text(R.string.chat_open_api_connections).performScrollTo().performClick()
        assertEquals(listOf("api"), taps)
    }

    @Test
    fun writing_cantBeSwipedAway_butBackAndStopWork() {
        show(asking.copy(step = DraftStep.Writing(TimeSource.Monotonic.markNow())))
        text(R.string.draft_writing).assertIsDisplayed()
        text(R.string.draft_keep_open).assertIsDisplayed()
        text(R.string.draft_writing).performTouchInput { swipeDown(startY = 0f, endY = 2000f) }
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), taps)

        text(R.string.draft_stop).performClick()
        Espresso.pressBack()
        composeRule.waitForIdle()
        assertEquals(listOf("stop", "back"), taps)
    }

    @Test
    fun writing_forLong_saysSo() {
        show(asking.copy(step = DraftStep.Writing(TimeSource.Monotonic.markNow(), takingLong = true)))
        text(R.string.draft_still_writing).assertIsDisplayed()
    }

    @Test
    fun writingAgain_liesOverTheOldDrafts() {
        show(asking.copy(step = DraftStep.Writing(TimeSource.Monotonic.markNow(), over = choosing)))
        text(R.string.draft_writing).assertIsDisplayed()
        composeRule.onNodeWithText("New text.").assertExists()
    }

    @Test
    fun choosing_showsMarks_andUses() {
        show(asking.copy(step = choosing, counts = mapOf("New text." to 3)))
        text(R.string.draft_choose_title).assertIsDisplayed()
        text(R.string.draft_cut_off_banner).assertExists()
        text(R.string.draft_cut_off).assertExists()
        // Only the description had text.
        text(R.string.draft_replaces).assertExists()
        text(R.string.draft_missing, string(R.string.create_character_first_message)).assertExists()

        row(R.string.character_scenario).performScrollTo().assertIsOn().performClick()
        text(R.string.draft_use_all, 2).performClick()
        assertEquals(listOf("keep 1 false", "use"), taps)
    }

    @Test
    fun choosing_theButtonFollowsWhatIsOn() {
        show(asking.copy(step = choosing.copy(kept = setOf(0))))
        text(R.string.draft_use, 1).assertIsDisplayed()
        row(R.string.character_scenario).assertIsOff()
    }

    @Test
    fun choosing_nothingOn_isKeepNone() {
        show(asking.copy(step = choosing.copy(kept = emptySet())))
        text(R.string.draft_keep_none).assertIsEnabled().performClick()
        assertEquals(listOf("use"), taps)
    }

    @Test
    fun choosing_closeAndTryAgain() {
        show(asking.copy(step = choosing.withFailure(DraftFailure(DraftFailureCause.ServiceDown))))
        text(R.string.draft_failed_service_down).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.draft_close)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.draft_try_again)).performClick()
        assertEquals(listOf("back", "ask WriteAgain"), taps)
    }

    @Test
    fun discardQuestion() {
        show(asking.copy(step = choosing, question = DraftQuestion.Discard))
        text(R.string.draft_discard_title).assertIsDisplayed()
        inDialog(R.string.draft_keep).performClick()
        inDialog(R.string.draft_discard).performClick()
        assertEquals(listOf("ask null", "discard"), taps)
    }

    @Test
    fun writeAgainQuestion() {
        show(asking.copy(step = choosing, question = DraftQuestion.WriteAgain))
        text(R.string.draft_again_message).assertIsDisplayed()
        inDialog(R.string.draft_again).performClick()
        assertEquals(listOf("again"), taps)
    }

    @Test
    fun rawAnswer_isShownWhole_withCopyAll() {
        show(asking.copy(step = DraftStep.Raw("All of it.", cutOff = true)))
        text(R.string.draft_raw_title).assertIsDisplayed()
        text(R.string.draft_raw_intro).assertIsDisplayed()
        text(R.string.draft_cut_off_banner).assertIsDisplayed()
        composeRule.onNodeWithText("All of it.").assertIsDisplayed()
        text(R.string.draft_copy_all).assertIsEnabled()
    }
}
