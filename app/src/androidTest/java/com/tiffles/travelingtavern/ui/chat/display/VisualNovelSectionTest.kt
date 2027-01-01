package com.tiffles.travelingtavern.ui.chat.display

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.MessageLook
import com.tiffles.travelingtavern.domain.model.appearance.TextRoom
import com.tiffles.travelingtavern.domain.model.appearance.VisualNovelSettings
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSection
import com.tiffles.travelingtavern.ui.chat.display.components.VisualNovelSectionActions
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Visual novel mode's part of the Chat display page. */
@RunWith(AndroidJUnit4::class)
class VisualNovelSectionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val taps = mutableListOf<Any>()

    private fun show(settings: VisualNovelSettings? = VisualNovelSettings(), pictures: ExpressionCount = ExpressionCount.Added(0), name: String = "Ivy") =
        composeRule.setContent {
            TravelingTavernTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    VisualNovelSection(
                        settings, name, pictures,
                        VisualNovelSectionActions(
                            onTurn = { taps += it },
                            onOpenLook = { taps += "look" },
                            onOpenExpressions = { taps += "expressions" }
                        )
                    )
                }
            }
        }

    private fun text(id: Int, vararg args: Any) = composeRule.onNodeWithText(context.getString(id, *args))

    @Test
    fun theSwitch_showsItsStateAndReportsTheOther() {
        show()
        text(R.string.visual_novel_title).assertIsOff().performClick()
        assertEquals(listOf<Any>(true), taps)
    }

    @Test
    fun beforeTheSettingsAreRead_theSwitchIsOff() {
        show(settings = null)
        text(R.string.visual_novel_title).assertIsNotEnabled().assertIsOff()
    }

    @Test
    fun theLookRow_saysWhatIsChosen_andOpensIt_alsoWhileTheModeIsOff() {
        show(VisualNovelSettings(isOn = false, messages = MessageLook.Immersion, room = TextRoom.FullScreen))
        val chosen = context.getString(
            R.string.visual_novel_look_line, context.getString(R.string.chat_display_immersion), context.getString(R.string.chat_display_full)
        )
        text(R.string.visual_novel_look).assert(hasText(chosen)).performClick()
        assertEquals(listOf<Any>("look"), taps)
    }

    @Test
    fun whileTheModeIsOn_theSwitchIsOn_andNamesTheCharacter() {
        show(VisualNovelSettings(isOn = true))
        text(R.string.visual_novel_title).assertIsOn()
        text(R.string.visual_novel_line_name, "Ivy").assertIsDisplayed()
    }

    @Test
    fun theExpressionsRow_opensThem() {
        show()
        text(R.string.visual_novel_expressions, "Ivy").performClick()
        assertEquals(listOf<Any>("expressions"), taps)
        text(R.string.visual_novel_expressions_none, "Ivy").assertIsDisplayed()
    }

    @Test
    fun theExpressionsRow_countsThePictures() {
        show(pictures = ExpressionCount.Added(12))
        text(R.string.visual_novel_expressions_count, 12, 28).assertIsDisplayed()
    }

    @Test
    fun picturesThatCantBeRead_sayThat() {
        show(pictures = ExpressionCount.Failed)
        text(R.string.visual_novel_expressions_failed).assertIsDisplayed()
    }

    @Test
    fun whileTheCharacterIsntKnown_theirRowIsntThere() {
        show(name = "")
        text(R.string.visual_novel_expressions, "").assertDoesNotExist()
    }
}
