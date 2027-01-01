package com.tiffles.travelingtavern.ui.settings.presets.rules

import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.presets.PresetRules
import com.tiffles.travelingtavern.domain.model.presets.RuleChange
import com.tiffles.travelingtavern.domain.model.presets.RuleEffect
import com.tiffles.travelingtavern.domain.model.presets.RulePlace
import com.tiffles.travelingtavern.domain.model.presets.TextRule
import com.tiffles.travelingtavern.ui.settings.presets.TextRulesUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TextRulesPageTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var clipboard: Clipboard
    private val calls = mutableListOf<String>()
    private var state by mutableStateOf<TextRulesUiState>(TextRulesUiState.Loading)
    private val resources = InstrumentationRegistry.getInstrumentation().targetContext.resources

    private fun text(id: Int, vararg args: Any) = resources.getString(id, *args)
    private fun node(id: Int, vararg args: Any) = composeRule.onNodeWithText(text(id, *args))

    private fun show(uiState: TextRulesUiState) {
        state = uiState
        composeRule.setContent {
            clipboard = LocalClipboard.current
            TravelingTavernTheme {
                TextRulesPage(state, onSwitch = { calls += "switch $it" }, onRetry = { calls += "retry" }, onBack = { calls += "back" })
            }
        }
    }

    private fun showRule(rule: TextRule) = show(TextRulesUiState.Content(PresetRules(listOf(rule)), on = false))

    @Test
    fun theSwitch_reportsATap_andBackLeaves() {
        show(TextRulesUiState.Content(PresetRules(offInFile = 2), on = false))
        node(R.string.text_rules_use_line).assertIsDisplayed()
        composeRule.onNodeWithText(resources.getQuantityString(R.plurals.text_rules_off_in_file, 2, 2)).assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOff().performClick()
        composeRule.onNodeWithContentDescription(text(R.string.chat_back)).performClick()
        Espresso.pressBack()
        assertEquals(listOf("switch true", "back", "back"), calls)
    }

    @Test
    fun theSwitch_isOffWhileSomethingIsWrittenOrItChanges() {
        val content = TextRulesUiState.Content(PresetRules(), on = true)
        show(content.copy(generating = true))
        node(R.string.presets_generating).assertIsDisplayed()
        composeRule.onNode(isToggleable()).assertIsOn().assertIsNotEnabled()
        state = content.copy(isChanging = true)
        composeRule.onNode(isToggleable()).assertIsNotEnabled()
    }

    @Test
    fun notLoaded_canBeTriedAgain() {
        show(TextRulesUiState.LoadFailed)
        node(R.string.text_rules_failed).assertIsDisplayed()
        node(R.string.text_rules_try_again).performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun aCard_saysWhatWhereAndForHowLong() {
        val places = listOf(RulePlace.YourMessages, RulePlace.Replies, RulePlace.Thinking)
        showRule(TextRule("Quotes", RuleChange.Changes, places, RuleEffect.Saved, hosts = listOf("a.example.com", "b.example.com")))
        composeRule.onNodeWithText("Quotes").assertIsDisplayed()
        composeRule.onNodeWithText("Changes the text it finds in your messages, the AI's replies and the AI's thinking.").assertIsDisplayed()
        node(R.string.text_rule_saved).assertIsDisplayed()
        node(R.string.text_rule_link, "a.example.com and b.example.com").assertIsDisplayed()
    }

    @Test
    fun aRuleThatSaysLittle_getsNoGuesses() {
        showRule(TextRule(null, change = null, places = emptyList(), effect = RuleEffect.ShownAndSent))
        node(R.string.text_rule_no_name).assertIsDisplayed()
        node(R.string.text_rule_shown_and_sent).assertIsDisplayed()
        composeRule.onAllNodes(hasText("the text it finds", substring = true)).assertCountEquals(0)
    }

    @Test
    fun eachKindOfRule_hasItsLine() {
        showRule(TextRule("x", RuleChange.Removes, emptyList(), RuleEffect.Shown))
        fun assertLines(rule: TextRule, vararg lines: String) {
            state = TextRulesUiState.Content(PresetRules(listOf(rule)), on = false)
            lines.forEach { composeRule.onNodeWithText(it).assertIsDisplayed() }
        }
        val inReplies = listOf(RulePlace.Replies)
        assertLines(TextRule("x", RuleChange.Removes, emptyList(), RuleEffect.Shown), "Removes the text it finds.", "Only changes what you see.")
        assertLines(TextRule("x", RuleChange.OwnLayout, inReplies, RuleEffect.Sent), "Replaces the text it finds in the AI's replies with its own layout.", "Only changes what the AI gets.")
        assertLines(
            TextRule("x", RuleChange.Replaces, listOf(RulePlace.SlashCommands, RulePlace.LorebookEntries), RuleEffect.Shown, hosts = listOf("a", "b", "c", "d")),
            "Replaces the text it finds in slash commands and lorebook entries with other text.",
            "Contains a link to a, b, c and more."
        )
    }

    @Test
    fun theExactRule_unfoldsAsPlainText_andFoldsAgain() {
        val html = "<b onclick=\"x()\">\$1</b>"
        showRule(
            TextRule("x", RuleChange.OwnLayout, emptyList(), RuleEffect.Shown, finds = "/a/g", replacesWith = html, leavesOut = listOf("[", "]"), newestMessage = 0, oldestMessage = 4)
        )
        composeRule.onNodeWithText("/a/g").assertDoesNotExist()
        node(R.string.text_rule_show).performClick()
        listOf("/a/g", html, "[\n]", text(R.string.text_rule_newest, 0), text(R.string.text_rule_oldest, 4)).forEach {
            composeRule.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        node(R.string.text_rule_hide).performScrollTo().performClick()
        composeRule.onNodeWithText("/a/g").assertDoesNotExist()
    }

    @Test
    fun anEmptyReplacement_saysNothing() {
        showRule(TextRule("x", RuleChange.Removes, emptyList(), RuleEffect.Shown, finds = "a", replacesWith = ""))
        node(R.string.text_rule_show).performClick()
        node(R.string.text_rule_nothing).assertIsDisplayed()
    }

    @Test
    fun aHugeRule_isCutUntilAskedFor_andThenOpensInParts() {
        showRule(TextRule("x", RuleChange.Replaces, emptyList(), RuleEffect.Shown, finds = "f".repeat(2_000), replacesWith = "a".repeat(2_000) + "b".repeat(3_000_000)))
        node(R.string.text_rule_show).performClick()
        composeRule.onNodeWithText("a".repeat(2_000)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.text_rule_show_all)).assertCountEquals(1)
        node(R.string.text_rule_show_all).performScrollTo().performClick()
        node(R.string.text_rule_show_all).assertDoesNotExist()
        composeRule.onAllNodesWithText("a".repeat(2_000)).onFirst().assertExists()
    }

    @Test
    fun aLongRule_isCutAtALineOrAWholeEmoji() {
        showRule(TextRule("x", RuleChange.Replaces, emptyList(), RuleEffect.Shown, finds = "a".repeat(1_999) + "🌙b", replacesWith = "c".repeat(1_500) + "\n" + "d".repeat(900)))
        node(R.string.text_rule_show).performClick()
        composeRule.onNodeWithText("a".repeat(1_999)).assertExists()
        composeRule.onNodeWithText("c".repeat(1_500)).assertExists()
        composeRule.onAllNodesWithText(text(R.string.text_rule_show_all)).onFirst().performScrollTo().performClick()
        composeRule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("🌙b"))
    }

    @Test
    fun aLongRulesParts_leaveOutTheBreakBetweenThem_butKeepTheOthers() {
        val first = "c".repeat(1_500) + "\n"
        val last = "d".repeat(900) + "\n"
        showRule(TextRule("x", RuleChange.Replaces, emptyList(), RuleEffect.Shown, finds = "a", replacesWith = first + "\n" + last))
        node(R.string.text_rule_show).performClick()
        node(R.string.text_rule_show_all).performScrollTo().performClick()
        composeRule.onNodeWithText(first).assertExists()
        composeRule.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(last))
    }

    private fun copied(): String? = runBlocking { clipboard.getClipEntry() }?.clipData?.getItemAt(0)?.text?.toString()

    private fun copy(id: Int) = composeRule.onNodeWithContentDescription(text(id))

    @Test
    fun copyTakesTheWholeText_alsoWhenOnlyItsStartShows() {
        val finds = "/^<b>\\s*\n/g"
        val long = "c".repeat(1_500) + "\n" + "d".repeat(4_000) + "\n"
        showRule(TextRule("x", RuleChange.Replaces, emptyList(), RuleEffect.Shown, finds = finds, replacesWith = long))
        node(R.string.text_rule_show).performClick()
        copy(R.string.text_rule_copy_finds).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(finds, copied())
        copy(R.string.text_rule_copy_replaces_with).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(long, copied())
        node(R.string.text_rule_copy_too_long).assertDoesNotExist()
    }

    @Test
    fun anEmptyReplacementHasNoCopy() {
        showRule(TextRule("x", RuleChange.Removes, emptyList(), RuleEffect.Shown, finds = "f", replacesWith = ""))
        node(R.string.text_rule_show).performClick()
        copy(R.string.text_rule_copy_finds).performScrollTo().assertIsDisplayed()
        copy(R.string.text_rule_copy_replaces_with).assertDoesNotExist()
    }

    /** Only a real Android has a clipboard with a limit; Robolectric's takes any length. */
    @Test
    fun aTextTooLongForAndroidSaysSo() {
        assumeFalse(Build.FINGERPRINT == "robolectric")
        showRule(TextRule("x", RuleChange.Removes, emptyList(), RuleEffect.Shown, finds = "f".repeat(3_000_000), replacesWith = ""))
        node(R.string.text_rule_show).performClick()
        copy(R.string.text_rule_copy_finds).performClick()
        node(R.string.text_rule_copy_too_long).performScrollTo().assertIsDisplayed()
    }
}
