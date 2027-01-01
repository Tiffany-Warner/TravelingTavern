package com.tiffles.travelingtavern.ui.settings.presets

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.presets.PresetFile
import com.tiffles.travelingtavern.domain.model.presets.PresetImportFailure
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import com.tiffles.travelingtavern.ui.settings.presets.components.ImportEvents
import com.tiffles.travelingtavern.ui.settings.presets.components.ImportPresetSheet
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ImportPresetSheetTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()
    private var content by mutableStateOf(PresetsUiState.Content(listOf("Default"), selected = "Default"))
    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    private fun node(id: Int) = composeRule.onNodeWithText(resources.getString(id))
    private fun plural(id: Int, count: Int) = resources.getQuantityString(id, count, count)

    private fun naming(vararg effects: RuleEffect, name: String = "Mine") = ImportStep.Naming(
        PresetFile("Mine.json", ByteArray(0), PresetRules(effects.map { TextRule("Hide", RuleChange.Removes, emptyList(), it) })),
        name
    )

    private fun show(step: ImportStep, generating: Boolean = false) {
        content = content.copy(importing = step, generating = generating)
        composeRule.setContent {
            TravelingTavernTheme {
                ImportPresetSheet(
                    content,
                    ImportEvents(
                        onNameChange = ::rename, onUseRulesChange = { calls += "rules $it" }, onSeeRules = { calls += "see" },
                        onAdd = { calls += "add $it" }, onChooseFile = { calls += "file" }, onClose = { calls += "close" }
                    )
                )
            }
        }
    }

    /** The field keeps what is typed, as it does in the app. */
    private fun rename(name: String) {
        calls += "name $name"
        content = content.copy(importing = (content.importing as ImportStep.Naming).copy(name = name))
    }

    @Test
    fun withoutRules_thereIsNoSwitch_andBothButtonsAdd() {
        show(naming())
        node(R.string.presets_add_title).assertIsDisplayed()
        node(R.string.presets_add_same).assertIsDisplayed()
        node(R.string.presets_use_rules).assertDoesNotExist()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("Night")
        Espresso.closeSoftKeyboard()
        node(R.string.presets_add_and_use).assertIsEnabled().performClick()
        node(R.string.presets_only_add).assertIsEnabled().performClick()
        assertEquals(listOf("name Night", "add true", "add false"), calls)
    }

    @Test
    fun oneRule_hasItsOwnWords_andItsSwitchIsOff() {
        show(naming(RuleEffect.Shown))
        composeRule.onNodeWithText(plural(R.plurals.presets_comes_with_rules, 1)).performScrollTo().assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOff().performClick()
        composeRule.onNodeWithText(plural(R.plurals.presets_see_rules, 1)).performScrollTo().performClick()
        assertEquals(listOf("rules true", "see"), calls)
    }

    @Test
    fun rulesThatRewriteMessages_areCounted() {
        val saved = RuleEffect.Saved
        fun line(count: Int, saving: String) = composeRule.onNodeWithText(plural(R.plurals.presets_comes_with_rules, count) + " " + saving)
        show(naming(saved))
        line(1, resources.getString(R.string.presets_only_rule_saving)).assertExists()
        content = content.copy(importing = naming(saved, RuleEffect.Shown, RuleEffect.Sent, RuleEffect.ShownAndSent))
        line(4, plural(R.plurals.presets_rules_saving, 1)).assertExists()
        content = content.copy(importing = naming(saved, saved, RuleEffect.Shown))
        line(3, plural(R.plurals.presets_rules_saving, 2)).assertExists()
    }

    @Test
    fun anEmptyOrTakenName_saysSo_andTurnsBothButtonsOff() {
        show(naming(name = " "))
        listOf(" " to R.string.preset_name_empty, "default" to R.string.preset_name_taken).forEach { (name, message) ->
            content = content.copy(importing = naming(name = name))
            node(message).assertIsDisplayed()
            node(R.string.presets_add_and_use).assertIsNotEnabled()
            node(R.string.presets_only_add).assertIsNotEnabled()
        }
    }

    @Test
    fun aReplyThatStarts_saysToWait() {
        show(naming(), generating = true)
        node(R.string.presets_generating).assertIsDisplayed()
        node(R.string.presets_add_and_use).assertIsNotEnabled()
    }

    @Test
    fun adding_canBeCancelled_alsoWithBack() {
        composeRule.mainClock.autoAdvance = false
        show(ImportStep.Adding)
        composeRule.mainClock.advanceTimeBy(1_000)
        node(R.string.presets_import).assertIsDisplayed()
        node(R.string.presets_adding).assertIsDisplayed()
        node(R.string.import_card_cancel).performClick()
        Espresso.pressBack()
        composeRule.mainClock.advanceTimeBy(1_000)
        assertEquals(listOf("close", "close"), calls)
    }

    @Test
    fun eachFailure_hasItsText_andAnotherTry() {
        val texts = mapOf(
            PresetImportFailure.NotAPreset to R.string.presets_not_a_preset,
            PresetImportFailure.ForTextCompletion to R.string.presets_for_text_completion,
            PresetImportFailure.IsCharacter to R.string.presets_is_character,
            PresetImportFailure.TooBig to R.string.presets_too_big,
            PresetImportFailure.Unreadable to R.string.import_card_unreadable,
            PresetImportFailure.Generating to R.string.presets_generating,
            PresetImportFailure.NotAdded to R.string.presets_not_added,
            PresetImportFailure.NothingAdded to R.string.import_card_nothing_added,
            PresetImportFailure.MaybeAdded to R.string.presets_no_answer
        )
        show(ImportStep.Failed(PresetImportFailure.NotAPreset))
        PresetImportFailure.entries.forEach {
            content = content.copy(importing = ImportStep.Failed(it))
            node(texts.getValue(it)).assertIsDisplayed()
        }
        node(R.string.import_card_choose).performClick()
        node(R.string.import_card_close).performClick()
        assertEquals(listOf("file", "close"), calls)
    }

    @Test
    fun whileTheFileOpens_thereIsNoSheet() {
        show(ImportStep.Opening)
        node(R.string.presets_import).assertDoesNotExist()
    }
}
