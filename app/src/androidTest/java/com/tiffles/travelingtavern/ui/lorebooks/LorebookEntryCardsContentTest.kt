package com.tiffles.travelingtavern.ui.lorebooks

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookEntry
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LorebookEntryCardsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val opened = mutableListOf<Int?>()

    private fun show(entries: List<LorebookEntry>) {
        composeRule.setContent {
            TravelingTavernTheme {
                LorebookDetailContent(
                    name = "Harbor City",
                    uiState = LorebookDetailUiState.Success("Harbor City", entries, false, emptyList(), emptyList(), false),
                    onBack = {}, onGlobalChange = {}, onEntryClick = { opened += it }, onAddEntry = {}, onPictureClick = {},
                    onDeleteClick = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
                )
            }
        }
    }

    @Test
    fun aCardShowsTheTitleKeywordsAndPreview() {
        show(listOf(LorebookEntry(0, "Lantern Market", listOf("lanterns", "night market"), "A night market under the bridge.", true)))

        composeRule.onNodeWithText("Lantern Market").assertIsDisplayed()
        composeRule.onNodeWithText("lanterns").assertIsDisplayed()
        composeRule.onNodeWithText("night market").assertIsDisplayed()
        composeRule.onNodeWithText("A night market under the bridge.").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.lorebook_entry_off)).assertDoesNotExist()
    }

    @Test
    fun anEntryThatIsOffSaysSo() {
        show(listOf(LorebookEntry(1, "Tide Bells", listOf("bells"), "Rung at high tide.", false)))

        composeRule.onNodeWithText(context.getString(R.string.lorebook_entry_off)).assertIsDisplayed()
    }

    @Test
    fun anUntitledEntryShowsUntitled() {
        show(listOf(LorebookEntry(2, "", emptyList(), "No title here.", true)))

        composeRule.onNodeWithText(context.getString(R.string.lorebook_untitled_entry)).assertIsDisplayed()
    }

    @Test
    fun tappingAnywhereOnTheCardOpensThatEntry() {
        show(
            listOf(
                LorebookEntry(0, "Lantern Market", listOf("lanterns"), "A night market.", true),
                LorebookEntry(7, "Harbor Watch", listOf("guards"), "The city guard.", true)
            )
        )

        composeRule.onNodeWithText("The city guard.").performClick()
        composeRule.onNodeWithText("lanterns").performClick()

        assertEquals(listOf<Int?>(7, 0), opened)
    }

    @Test
    fun unreachableShowsTheBanner_RetryAndServerSettingsCallBack() {
        val calls = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                LorebookDetailContent(
                    name = "Eldoria",
                    uiState = LorebookDetailUiState.Error(PageError.Unreachable),
                    onBack = {}, onGlobalChange = {}, onEntryClick = {}, onAddEntry = {}, onPictureClick = {}, onDeleteClick = {},
                    onRetry = { calls += "retry" }, onOpenServerSettings = { calls += "server" }, onOpenFullSillyTavern = {}
                )
            }
        }

        composeRule.onNodeWithText(context.getString(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(context.getString(R.string.webview_server_settings)).performClick()

        assertEquals(listOf("retry", "server"), calls)
    }
}
