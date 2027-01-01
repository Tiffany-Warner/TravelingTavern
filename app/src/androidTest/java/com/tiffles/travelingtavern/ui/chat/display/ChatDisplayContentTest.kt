package com.tiffles.travelingtavern.ui.chat.display

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageTextSize
import com.tiffles.travelingtavern.domain.model.memorybooks.DisplaySwitch
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksDisplay
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatDisplayContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val calls = mutableListOf<Pair<DisplaySwitch, Boolean>>()
    private val sizes = mutableListOf<MessageTextSize>()
    private var backs = 0
    private val display = MemoryBooksDisplay(line = true, jumpButton = false, clipButton = true)

    private fun show(memoryBooks: MemoryBooksDisplayState?, textSize: MessageTextSize? = MessageTextSize.Standard) = composeRule.setContent {
        TravelingTavernTheme {
            ChatDisplayContent(
                uiState = ChatDisplayUiState(textSize = textSize, memoryBooks = memoryBooks),
                onBack = { backs++ },
                onTextSize = { sizes += it },
                onSet = { switch, on -> calls += switch to on }
            )
        }
    }

    private fun text(id: Int) = composeRule.onNodeWithText(context.getString(id))

    private val sizeLabels = listOf(
        R.string.chat_display_font_small to MessageTextSize.Small,
        R.string.chat_display_font_standard to MessageTextSize.Standard,
        R.string.chat_display_font_large to MessageTextSize.Large,
        R.string.chat_display_font_extra_large to MessageTextSize.ExtraLarge
    )

    @Test
    fun withoutMemoryBooks_itsPartIsntThere() {
        show(memoryBooks = null)

        text(R.string.chat_display_font_size).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.chat_display_sample_speech), substring = true).performScrollTo().assertIsDisplayed()
        text(R.string.chat_display_memory_books).assertDoesNotExist()
        text(R.string.chat_display_saved_in_sillytavern).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(context.getString(R.string.chat_back)).performClick()
        assertEquals(1, backs)
    }

    @Test
    fun oneSizeIsChosen_andATapOnEachReportsIt() {
        show(memoryBooks = null, textSize = MessageTextSize.Large)

        sizeLabels.forEach { (label, size) ->
            val chip = text(label).assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            if (size == MessageTextSize.Large) chip.assertIsSelected() else chip.assertIsNotSelected()
            chip.performScrollTo().performClick()
        }
        assertEquals(sizeLabels.map { it.second }, sizes)
    }

    @Test
    fun beforeTheSavedSizeIsRead_noneIsChosen() {
        show(memoryBooks = null, textSize = null)
        sizeLabels.forEach { (label, _) -> text(label).assertIsNotSelected() }
    }

    @Test
    fun showsTheSwitches_andSaysItsSavedInSillyTavern() {
        show(MemoryBooksDisplayState(display = display))

        text(R.string.chat_display_saved_in_sillytavern).performScrollTo().assertIsDisplayed()
        text(R.string.chat_display_line).assertIsOn()
        text(R.string.chat_display_jump).assertIsOff()
        text(R.string.chat_display_clip).assertIsOn()
    }

    @Test
    fun aTapTogglesItsSwitch() {
        show(MemoryBooksDisplayState(display = display))
        text(R.string.chat_display_jump).performScrollTo().performClick()
        text(R.string.chat_display_line).performScrollTo().performClick()
        assertEquals(listOf(DisplaySwitch.JumpButton to true, DisplaySwitch.Line to false), calls)
    }

    @Test
    fun whileItsSettingsLoad_thereAreNoSwitches() {
        show(MemoryBooksDisplayState())
        text(R.string.chat_display_memory_books).performScrollTo().assertIsDisplayed()
        text(R.string.chat_display_line).assertDoesNotExist()
        text(R.string.chat_display_load_failed).assertDoesNotExist()
    }

    @Test
    fun duringAReply_theChangedSwitchSaysWhenItShows() {
        show(MemoryBooksDisplayState(display = display, waiting = DisplaySwitch.Line))
        text(R.string.chat_display_after_reply).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun clipTurnedOn_saysItShowsAfterAReload() {
        show(MemoryBooksDisplayState(display = display, clipTurnedOn = true))
        text(R.string.chat_display_clip_after_reload).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsThatCantBeRead_leaveTheFontSizeAsItIs() {
        show(MemoryBooksDisplayState(loadFailed = true))
        text(R.string.chat_display_load_failed).performScrollTo().assertIsDisplayed()
        text(R.string.chat_display_font_small).performScrollTo().performClick()
        assertEquals(listOf(MessageTextSize.Small), sizes)
    }
}
