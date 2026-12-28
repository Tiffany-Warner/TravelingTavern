package com.tiffles.travelingtavern.ui.chat.display

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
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
import org.junit.Assert.assertTrue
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
                            onMessages = { taps += it },
                            onRoom = { taps += it },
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
    fun beforeTheSettingsAreRead_nothingIsChosenAndTheSwitchIsOff() {
        show(settings = null)
        text(R.string.visual_novel_title).assertIsNotEnabled()
        listOf(R.string.chat_display_boxes, R.string.chat_display_immersion, R.string.chat_display_half, R.string.chat_display_full)
            .forEach { text(it).assertIsNotSelected() }
    }

    @Test
    fun eachChoice_isOneOfAGroup_andATapReportsIt() {
        show(VisualNovelSettings(isOn = true, messages = MessageLook.Immersion, room = TextRoom.HalfScreen))
        text(R.string.visual_novel_title).assertIsOn()
        listOf(
            Triple(R.string.chat_display_boxes, false, MessageLook.Boxes),
            Triple(R.string.chat_display_immersion, true, MessageLook.Immersion),
            Triple(R.string.chat_display_half, true, TextRoom.HalfScreen),
            Triple(R.string.chat_display_full, false, TextRoom.FullScreen)
        ).forEach { (label, isChosen, choice) ->
            val node = text(label).performScrollTo().assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            if (isChosen) node.assertIsSelected() else node.assertIsNotSelected()
            node.performClick()
            assertEquals(choice, taps.last())
        }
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

    @Test
    fun eachLook_saysWhatItIs_andItsSampleTextIsntRead() {
        show()
        text(R.string.chat_display_boxes).performScrollTo().assert(hasText(context.getString(R.string.chat_display_boxes_line)))
        text(R.string.chat_display_immersion).performScrollTo().assert(hasText(context.getString(R.string.chat_display_immersion_line)))
        text(R.string.chat_display_look_reply).assertDoesNotExist()
    }

    @Test
    fun aTapOnTheSmallChat_picksItsLook() {
        show()
        text(R.string.chat_display_immersion).performScrollTo().performTouchInput { click(Offset(centerX, height * 0.2f)) }
        assertEquals(listOf<Any>(MessageLook.Immersion), taps)
    }

    @Test
    fun inANarrowWindowWithALargeFont_bothChoicesFitAndAreEquallyHigh() {
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.3f)) {
                TravelingTavernTheme {
                    Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                        VisualNovelSection(VisualNovelSettings(), "Ivy", ExpressionCount.Loading, VisualNovelSectionActions())
                    }
                }
            }
        }
        val (boxes, immersion) = listOf(R.string.chat_display_boxes, R.string.chat_display_immersion).map { text(it).getUnclippedBoundsInRoot() }
        assertEquals(boxes.height, immersion.height)
        assertTrue("a tile of 250 dp and the lines under it: ${boxes.height}", boxes.height >= 306.dp)
        assertTrue(immersion.right <= 320.dp)
    }
}
