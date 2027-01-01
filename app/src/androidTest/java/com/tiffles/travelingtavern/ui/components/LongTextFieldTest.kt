package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LongTextFieldTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val longText = (1..60).joinToString("\n") { "Line $it of a long description" }

    @Test
    fun tapNearTheEndOfAFieldTallerThanTheScreenStaysThere() {
        val scroll = ScrollState(0)
        composeRule.setContent {
            TravelingTavernTheme {
                Column(Modifier.height(300.dp).verticalScroll(scroll)) {
                    LongTextField(
                        value = longText,
                        onValueChange = {},
                        label = "Description",
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        composeRule.runOnIdle { runBlocking { scroll.scrollTo(scroll.maxValue) } }
        val atEnd = composeRule.runOnIdle { scroll.value }
        assertTrue("the field must be taller than the screen", atEnd > 0)

        // A tap 100 dp above the field's bottom edge, inside the visible part, near the end of the text.
        composeRule.onNode(hasSetTextAction()).performTouchInput {
            click(Offset(centerX, height - 100.dp.toPx()))
        }
        composeRule.waitForIdle()

        val after = composeRule.runOnIdle { scroll.value }
        assertTrue("jumped from $atEnd to $after", after >= atEnd - 50)
    }

    @Test
    fun aFullFieldCutsAPasteWhereItGoesIn_neverHalfAnEmoji() {
        var value by mutableStateOf("ab yz")
        composeRule.setContent {
            TravelingTavernTheme { LongTextField(value = value, onValueChange = { value = it }, label = "Prompt", minLines = 4, maxLength = 8) }
        }
        val field = composeRule.onNode(hasSetTextAction())
        field.performTextInputSelection(TextRange(3))
        field.performTextInput("12345")
        composeRule.runOnIdle { assertEquals("ab 123yz", value) }
        field.performTextInput("4")
        composeRule.runOnIdle { assertEquals("a full field takes nothing more", "ab 123yz", value) }

        // In place of "123", with room for one and a half emoji.
        field.performTextInputSelection(TextRange(3, 6))
        field.performTextInput("💭💭")
        composeRule.runOnIdle { assertEquals("ab 💭yz", value) }
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.MaxTextLength, 8))
    }

    @Test
    fun aValueFromOutsideReplacesTheTextAndEditsGoOut() {
        var value by mutableStateOf("")
        val sent = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                LongTextField(
                    value = value,
                    onValueChange = {
                        sent += it
                        value = it
                    },
                    label = "Description",
                    minLines = 4
                )
            }
        }

        composeRule.runOnIdle { value = "Loaded text" }
        composeRule.onNode(hasSetTextAction()).assertTextEquals("Description", "Loaded text")
        assertEquals(emptyList<String>(), composeRule.runOnIdle { sent.toList() })

        composeRule.onNode(hasSetTextAction()).performTextInput(" and more")
        composeRule.waitForIdle()
        assertEquals("Loaded text and more", composeRule.runOnIdle { value })
    }

    @Test
    fun aReadOnlyFieldOffersNoTyping() {
        composeRule.setContent {
            TravelingTavernTheme {
                LongTextField(
                    value = "Saving",
                    onValueChange = {},
                    label = "Description",
                    minLines = 4,
                    readOnly = true
                )
            }
        }

        composeRule.onNodeWithText("Saving").assertExists()
        composeRule.onNode(hasSetTextAction()).assertDoesNotExist()
    }

    @Test
    fun lateEchoesOfOlderEditsLeaveTextAndCursorAlone() {
        var value by mutableStateOf("Start")
        val sent = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                // The screen hands edits back only when the test says so, like a ViewModel falling behind.
                LongTextField(value = value, onValueChange = { sent += it }, label = "Description", minLines = 4)
            }
        }
        val field = composeRule.onNode(hasSetTextAction())

        field.performTextInput(" one")
        composeRule.waitForIdle()
        field.performTextInput(" two")
        composeRule.waitForIdle()
        assertEquals(listOf("Start one", "Start one two"), composeRule.runOnIdle { sent.toList() })
        field.performTextInputSelection(TextRange(3))

        composeRule.runOnIdle { value = sent[0] }
        composeRule.runOnIdle { value = sent[1] }

        field.assertTextEquals("Description", "Start one two")
        field.assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(3)))
        assertEquals(2, composeRule.runOnIdle { sent.size })
    }
}
