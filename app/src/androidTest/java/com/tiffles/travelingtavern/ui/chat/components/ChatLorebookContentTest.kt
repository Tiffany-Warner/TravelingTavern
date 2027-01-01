package com.tiffles.travelingtavern.ui.chat.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.chat.ChatLorebookConfirm
import com.tiffles.travelingtavern.ui.chat.ChatLorebookError
import com.tiffles.travelingtavern.ui.chat.ChatLorebookNote
import com.tiffles.travelingtavern.ui.chat.ChatLorebookOption
import com.tiffles.travelingtavern.ui.chat.ChatLorebookUiState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatLorebookContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    // No image URLs: the book tile shows instead, and nothing touches the network.
    private fun card(name: String) = LorebookCard(Lorebook(name, 3, false, emptyList(), emptyList()), emptyList())

    private val options = listOf(
        ChatLorebookOption(card("Harbor City"), ChatLorebookNote.Character),
        ChatLorebookOption(card("World Rules"), ChatLorebookNote.Global),
        ChatLorebookOption(card("Old Docks"), ChatLorebookNote.None)
    )

    private val picked = mutableListOf<String>()
    private var removes = 0

    private fun show(state: ChatLorebookUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                var query by remember { mutableStateOf("") }
                ChatLorebookContent(
                    state = state,
                    query = query,
                    onQueryChange = { query = it },
                    onPick = { picked += it },
                    onRemove = { removes++ }
                )
            }
        }
    }

    private fun state(current: String? = "Quinn Memories", memoryBooks: Boolean = false, saving: String? = null) =
        ChatLorebookUiState(
            isOpen = true,
            current = current?.let(::card),
            memoryBooks = memoryBooks,
            characterName = "Mara",
            options = options,
            savingName = saving
        )

    @Test
    fun theCurrentBookShowsWithRemoveAndTheFooter() {
        show(state())
        composeRule.onNodeWithText("Quinn Memories").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_choose_other)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_footer)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_memory_books)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.chat_lorebook_remove_named, "Quinn Memories")).performClick()
        assertEquals(1, removes)
    }

    @Test
    fun theMemoryBooksLineShowsOnlyWhenItSavesHere() {
        show(state(memoryBooks = true))
        composeRule.onNodeWithText(string(R.string.chat_lorebook_memory_books)).assertIsDisplayed()
    }

    @Test
    fun noBookShowsOneLineAndNoFooter() {
        show(state(current = null))
        composeRule.onNodeWithText(string(R.string.chat_lorebook_none)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_choose)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_footer)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_remove)).assertDoesNotExist()
    }

    @Test
    fun characterAndGlobalBooksShowTheirNotesAndCanBePicked() {
        show(state())
        composeRule.onNodeWithText(string(R.string.chat_lorebook_note_character, "Mara")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_note_global)).assertIsDisplayed()
        composeRule.onNodeWithText("Harbor City").performClick()
        composeRule.onNodeWithText("World Rules").performClick()
        assertEquals(listOf("Harbor City", "World Rules"), picked)
    }

    @Test
    fun searchFiltersTheList() {
        show(state())
        composeRule.onNodeWithText(string(R.string.lorebooks_search)).performTextInput("docks")
        composeRule.onNodeWithText("Old Docks").assertIsDisplayed()
        composeRule.onNodeWithText("Harbor City").assertDoesNotExist()
    }

    @Test
    fun whileSavingThatRowSaysSavingAndNothingElseCanBePickedOrRemoved() {
        show(state(saving = "Harbor City"))
        // The row is one target, so its texts merge into one node.
        composeRule.onNode(hasText(string(R.string.chat_lorebook_saving)) and hasText("Harbor City")).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.chat_lorebook_saving)).assertCountEquals(1)
        composeRule.onNodeWithText("Old Docks").performClick()
        composeRule.onNodeWithContentDescription(string(R.string.chat_lorebook_remove_named, "Quinn Memories")).assertIsNotEnabled()
        assertEquals(emptyList<String>(), picked)
    }

    @Test
    fun removingShowsSavingInPlaceOfRemove() {
        show(state(saving = "Quinn Memories"))
        composeRule.onNodeWithText(string(R.string.chat_lorebook_saving)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.chat_lorebook_remove_named, "Quinn Memories")).assertDoesNotExist()
    }

    @Test
    fun aFailureShowsInsideTheSheet() {
        show(state().copy(error = ChatLorebookError.Busy))
        composeRule.onNodeWithText(string(R.string.chat_lorebook_busy)).assertIsDisplayed()
        composeRule.onNodeWithText("Old Docks").assertIsDisplayed()
    }

    @Test
    fun aChatThatIsntOpenShowsOnlyTheMessage() {
        show(ChatLorebookUiState(isOpen = true, error = ChatLorebookError.NotOpen))
        composeRule.onNodeWithText(string(R.string.chat_lorebook_not_open)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_choose)).assertDoesNotExist()
    }

    private fun showDialog(confirm: ChatLorebookConfirm, onConfirm: () -> Unit = {}, onDismiss: () -> Unit = {}) {
        composeRule.setContent {
            TravelingTavernTheme { ChatLorebookConfirmDialog(confirm = confirm, onConfirm = onConfirm, onDismiss = onDismiss) }
        }
    }

    @Test
    fun replaceWarnsWithTheMemoryBooksLine() {
        var confirmed = 0
        showDialog(ChatLorebookConfirm.Replace("Old Docks", "Harbor City", memoryBooks = true), onConfirm = { confirmed++ })
        composeRule.onNodeWithText(string(R.string.chat_lorebook_replace_message, "Old Docks", "Harbor City")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_replace_memory_books, "Harbor City")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_replace_action)).performClick()
        assertEquals(1, confirmed)
    }

    @Test
    fun replaceWithoutMemoryBooksHasNoMemoryBooksLine() {
        var dismissed = 0
        showDialog(ChatLorebookConfirm.Replace("Old Docks", "Harbor City", memoryBooks = false), onDismiss = { dismissed++ })
        composeRule.onNodeWithText(string(R.string.chat_lorebook_replace_memory_books, "Harbor City")).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun removeConfirmsAndKeepsTheLorebook() {
        var confirmed = 0
        showDialog(ChatLorebookConfirm.Remove("Old Docks"), onConfirm = { confirmed++ })
        composeRule.onNodeWithText(string(R.string.chat_lorebook_remove_title, "Old Docks")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_untie_message)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_lorebook_remove)).performClick()
        assertEquals(1, confirmed)
    }
}
