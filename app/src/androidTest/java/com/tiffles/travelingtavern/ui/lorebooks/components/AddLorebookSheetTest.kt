package com.tiffles.travelingtavern.ui.lorebooks.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookImportFailure
import com.tiffles.travelingtavern.domain.usecase.lorebooks.LorebookNameCheck
import com.tiffles.travelingtavern.ui.lorebooks.AddLorebookStep
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddLorebookSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** What was tapped or typed, in order. */
    private val taps = mutableListOf<String>()
    private var step by mutableStateOf<AddLorebookStep?>(null)
    private var nameCheck by mutableStateOf(LorebookNameCheck.Ok)

    private fun string(id: Int, vararg args: Any) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private fun naming(entries: Int, name: String = "Kingdoms", taken: String? = null) =
        AddLorebookStep.Naming(LorebookFile("x.json", ByteArray(0), entries, isCardFormat = false), name, taken)

    private fun show(first: AddLorebookStep) {
        step = first
        composeRule.setContent {
            TravelingTavernTheme {
                AddLorebookSheet(
                    step,
                    nameCheck,
                    AddLorebookEvents(
                        onMakeNew = { taps += "new" },
                        onChooseFile = { taps += "file" },
                        onNameChange = {
                            taps += it
                            step = naming(34, it)
                        },
                        onImport = { taps += "import" },
                        onClose = { taps += "close" }
                    )
                )
            }
        }
    }

    private fun tap(id: Int) = composeRule.onNodeWithText(string(id)).performClick()

    private fun importButton() = composeRule.onNode(hasText(string(R.string.lorebooks_import_action)) and hasClickAction())

    @Test
    fun bothWaysToAddCanBeTapped() {
        show(AddLorebookStep.Choosing)

        composeRule.onNodeWithText(string(R.string.lorebooks_add_title)).assertIsDisplayed()
        tap(R.string.add_character_new)
        tap(R.string.lorebooks_import)

        assertEquals(listOf("new", "file"), taps)
    }

    @Test
    fun theNameSheetCountsTheEntries() {
        show(naming(0))
        composeRule.onNodeWithText("No entries").assertIsDisplayed()
        step = naming(1)
        composeRule.onNodeWithText("1 entry").assertIsDisplayed()
        step = naming(34)
        composeRule.onNodeWithText("34 entries").assertIsDisplayed()
        step = naming(51, "Eldoria (2)", taken = "Eldoria")
        composeRule.onNodeWithText("51 entries. You already have a lorebook called Eldoria. It stays as it is.").assertIsDisplayed()
    }

    @Test
    fun theNameCanBeChangedImportedAndCancelled() {
        show(naming(34))

        composeRule.onNode(hasSetTextAction()).performTextReplacement("North")
        importButton().assertIsEnabled().performClick()
        tap(R.string.import_card_cancel)

        assertEquals(listOf("North", "import", "close"), taps)
    }

    @Test
    fun aTakenOrEmptyNameCannotBeImported() {
        nameCheck = LorebookNameCheck.Taken
        show(naming(34, "eldoria"))
        composeRule.onNodeWithText(string(R.string.lorebooks_name_taken)).assertIsDisplayed()
        importButton().assertIsNotEnabled()

        nameCheck = LorebookNameCheck.Empty
        composeRule.onNodeWithText(string(R.string.preset_name_empty)).assertIsDisplayed()
        importButton().assertIsNotEnabled()
    }

    @Test
    fun importingCanBeCancelledWithTheButtonAndBack() {
        show(AddLorebookStep.Importing)

        composeRule.onNodeWithText(string(R.string.import_card_importing)).assertIsDisplayed()
        tap(R.string.import_card_cancel)
        Espresso.pressBack()
        composeRule.waitForIdle()

        assertEquals(listOf("close", "close"), taps)
    }

    @Test
    fun nothingIsOpenWhileTheFileIsRead() {
        show(AddLorebookStep.Opening)
        composeRule.onAllNodesWithText(string(R.string.lorebooks_import)).assertCountEquals(0)
    }

    @Test
    fun everyFailureHasItsTextAndTwoWaysOn() {
        val texts = mapOf(
            LorebookImportFailure.IsCharacter to R.string.lorebooks_import_is_character,
            LorebookImportFailure.IsPicture to R.string.lorebooks_import_is_picture,
            LorebookImportFailure.NotALorebook to R.string.lorebooks_import_no_lorebook,
            LorebookImportFailure.TooBig to R.string.presets_too_big,
            LorebookImportFailure.Unreadable to R.string.import_card_unreadable,
            LorebookImportFailure.NotAdded to R.string.lorebooks_import_not_added,
            LorebookImportFailure.NothingAdded to R.string.import_card_nothing_added,
            LorebookImportFailure.MaybeAdded to R.string.lorebooks_import_no_answer
        )
        show(AddLorebookStep.Failed(LorebookImportFailure.IsCharacter))

        LorebookImportFailure.entries.forEach { failure ->
            step = AddLorebookStep.Failed(failure)
            composeRule.onNodeWithText(string(texts.getValue(failure))).assertIsDisplayed()
        }
        tap(R.string.import_card_choose)
        tap(R.string.import_card_close)

        assertEquals(listOf("file", "close"), taps)
    }
}
