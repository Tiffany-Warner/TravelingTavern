package com.tiffles.travelingtavern.ui.chat.visualnovel

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.visualnovel.components.VisualNovelIntroContent
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The sheet that explains visual novel mode, with and without a portrait. */
@RunWith(AndroidJUnit4::class)
class VisualNovelIntroContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val taps = mutableListOf<String>()

    private fun show(hasPortrait: Boolean) = composeRule.setContent {
        TravelingTavernTheme { VisualNovelIntroContent("Ivy", hasPortrait, onAction = { taps += "action" }, onDismiss = { taps += "dismiss" }) }
    }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))

    @Test
    fun withAPortrait_itOffersToAddPictures() {
        show(hasPortrait = true)
        text(R.string.visual_novel_intro_title).assertIsDisplayed()
        text(R.string.visual_novel_intro_what, "Ivy").assertIsDisplayed()
        text(R.string.visual_novel_intro_pictures, "Ivy").assertIsDisplayed()
        text(R.string.visual_novel_choose_picture).assertDoesNotExist()
        text(R.string.visual_novel_add_pictures).performScrollTo().performClick()
        text(R.string.visual_novel_not_now).performScrollTo().performClick()
        assertEquals(listOf("action", "dismiss"), taps)
    }

    @Test
    fun withoutAPortrait_itOffersToChooseOne() {
        show(hasPortrait = false)
        text(R.string.visual_novel_intro_no_portrait, "Ivy").assertIsDisplayed()
        text(R.string.visual_novel_intro_turn_off).assertIsDisplayed()
        text(R.string.visual_novel_add_pictures).assertDoesNotExist()
        text(R.string.visual_novel_choose_picture).performScrollTo().performClick()
        assertEquals(listOf("action"), taps)
    }
}
