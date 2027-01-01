package com.tiffles.travelingtavern.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InfoIconTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    @Test
    fun theIconBesideASwitchIsItsOwnTapTarget() {
        composeRule.setContent {
            TravelingTavernTheme {
                SwitchRow(
                    label = "Turn off the originals", checked = true, onCheckedChange = { calls += "switch $it" },
                    supporting = "They stay.", info = { InfoIcon(label = "What does it do?", onClick = { calls += "info" }) }
                )
            }
        }
        composeRule.onNodeWithContentDescription("What does it do?").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText("Turn off the originals").performTouchInput { click(centerRight - Offset(20f, 0f)) }
        assertEquals(listOf("info", "switch false"), calls)
    }

    @Test
    fun theSheetShowsItsTitleParagraphsAndNote() {
        composeRule.setContent {
            TravelingTavernTheme {
                InfoSheetContent(title = "Arcs", paragraphs = listOf(AnnotatedString("One."), boldStart("Arc", ": sums up")), note = "Start small.")
            }
        }
        for (text in listOf("Arcs", "One.", "Arc: sums up", "Start small.")) composeRule.onNodeWithText(text).assertIsDisplayed()
    }
}
