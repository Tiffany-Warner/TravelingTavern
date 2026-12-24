package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.LorebookKeywords
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeywordChipsFieldTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val line get() = composeRule.onNodeWithContentDescription(context.getString(R.string.entry_keywords_add_label))

    private var keywords by mutableStateOf(emptyList<String>())
    private var added by mutableStateOf(emptySet<String>())
    private var lineText = ""
    private lateinit var clipboard: Clipboard

    /** A stand-in for the entry ViewModel's keyword handling, using the same split and merge. */
    private fun show(initial: List<String> = emptyList()) {
        keywords = initial
        composeRule.setContent {
            clipboard = LocalClipboard.current
            TravelingTavernTheme {
                KeywordChipsField(
                    keywords = keywords,
                    line = "",
                    keepVisible = added,
                    onType = { text, pasted ->
                        val (done, rest) = if (pasted) LorebookKeywords.Tokens(LorebookKeywords.split(text), "")
                        else LorebookKeywords.takeFinished(text)
                        add(done)
                        rest.trimStart().also { lineText = it }
                    },
                    onCommit = {
                        add(LorebookKeywords.split(lineText))
                        lineText = ""
                    },
                    onRemove = { keywords = keywords - it },
                    onEdit = {
                        add(LorebookKeywords.split(lineText))
                        keywords = keywords - it
                        lineText = it
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                )
            }
        }
    }

    private fun add(new: List<String>) {
        val merged = LorebookKeywords.merge(keywords, new)
        added = added + merged.drop(keywords.size)
        keywords = merged
    }

    /** Types one character at a time, as a keyboard does (one multi-character input reads as a paste). */
    private fun type(text: String) = text.forEach { line.performTextInput(it.toString()) }

    private fun removeLabel(keyword: String) = context.getString(R.string.entry_keyword_remove, keyword)

    @Test
    fun enterAddsTheTypedKeyword() {
        show()

        type("forest")
        line.performImeAction()

        assertEquals(listOf("forest"), keywords)
        composeRule.onNodeWithContentDescription(removeLabel("forest")).assertIsDisplayed()
        line.assert(hasText(""))
    }

    @Test
    fun aCommaAddsTheKeywordAndKeepsTypingInTheLine() {
        show()

        type("forest, gla")

        assertEquals(listOf("forest"), keywords)
        line.assert(hasText("gla"))
    }

    @Test
    fun aRegexWithACommaIsntSplit() {
        show()

        type("/a,b/i, c")
        line.performImeAction()

        assertEquals(listOf("/a,b/i", "c"), keywords)
    }

    @Test
    fun aPastedListAddsEveryKeyword() {
        show()

        line.performTextInput("a, b, c")

        assertEquals(listOf("a", "b", "c"), keywords)
        line.assert(hasText(""))
    }

    @Test
    fun aDuplicateIsSkipped() {
        show(listOf("Wood"))

        type("wood,")

        assertEquals(listOf("Wood"), keywords)
    }

    @Test
    fun theCrossDropsAKeyword() {
        show(listOf("wood", "forest"))

        composeRule.onNodeWithContentDescription(removeLabel("wood")).performClick()

        assertEquals(listOf("forest"), keywords)
        composeRule.onNodeWithContentDescription(removeLabel("wood")).assertDoesNotExist()
    }

    @Test
    fun tappingAKeywordPutsItBackInTheLine() {
        show(listOf("wood", "forest"))

        composeRule.onNodeWithText("wood").performClick()

        assertEquals(listOf("forest"), keywords)
        line.assert(hasText("wood"))
    }

    @Test
    fun manyKeywordsCollapseToTwoRowsWithMoreAndShowLess() {
        val many = (1..30).map { "keyword number $it" }
        show(many)

        composeRule.onNodeWithContentDescription(removeLabel(many.first())).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(removeLabel(many.last())).assertDoesNotExist()

        more().performClick()
        composeRule.onNodeWithContentDescription(removeLabel(many.last())).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.entry_keywords_less)).performClick()

        composeRule.onNodeWithContentDescription(removeLabel(many.last())).assertDoesNotExist()
        more().assertExists()
    }

    @Test
    fun aFewKeywordsShowWithoutMore() {
        show(listOf("wood", "forest"))

        more().assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.entry_keywords_less)).assertDoesNotExist()
    }

    @Test
    fun aKeywordAddedWhileCollapsedStaysVisible() {
        show((1..30).map { "keyword number $it" })

        type("zebra,")

        composeRule.onNodeWithContentDescription(removeLabel("zebra")).assertIsDisplayed()
        more().assertExists()
    }

    @Test
    fun copyShowsOnlyWithKeywords() {
        show()
        copy().assertDoesNotExist()

        type("forest,")

        copy().assertIsDisplayed()
    }

    @Test
    fun copyPutsTheChipsOnTheClipboardButNotTheLine() {
        show(listOf("wood", "/a,b/i", "old bridge"))
        type("unfinished")

        copy().performClick()
        composeRule.waitForIdle()

        val clip = runBlocking { clipboard.getClipEntry() }
        assertEquals("wood, /a,b/i, old bridge", clip?.clipData?.getItemAt(0)?.text?.toString())
    }

    private fun copy() = composeRule.onNodeWithContentDescription(context.getString(R.string.entry_keywords_copy))

    /** The "+N more" chip, which TalkBack reads as "Show N more keywords". */
    private fun more() = composeRule.onNode(hasContentDescription("more keyword", substring = true))
}
