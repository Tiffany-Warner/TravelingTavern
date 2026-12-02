package com.tiffles.travelingtavern.ui.characters.list

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharactersContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    // No image URLs: the initial shows instead, and nothing touches the network.
    private fun character(name: String) = CharacterSummary("$name.png", name, "", "", null)

    private fun show(
        state: CharactersUiState,
        initialQuery: String = "",
        onQueryChange: (String) -> Unit = {},
        onCharacterClick: (String) -> Unit = {},
        onCreateCharacter: () -> Unit = {},
        onOpenFullSillyTavern: () -> Unit = {},
        onRetry: () -> Unit = {},
        onEditCharacter: (String) -> Unit = {},
        options: CharacterOptionsState = CharacterOptionsState(),
        onLongPress: (CharacterSummary) -> Unit = {},
        onDismissOptions: () -> Unit = {},
        onDeleteCharacter: () -> Unit = {},
        onConfirmDelete: () -> Unit = {},
        onDismissDelete: () -> Unit = {}
    ) {
        composeRule.setContent {
            var query by remember { mutableStateOf(initialQuery) }
            TravelingTavernTheme {
                CharactersContent(
                    uiState = state,
                    query = query,
                    onQueryChange = {
                        query = it
                        onQueryChange(it)
                    },
                    onCharacterClick = onCharacterClick,
                    onCreateCharacter = onCreateCharacter,
                    onOpenFullSillyTavern = onOpenFullSillyTavern,
                    onRetry = onRetry,
                    onOpenServerSettings = {},
                    onEditCharacter = onEditCharacter,
                    options = options,
                    onCharacterLongPress = onLongPress,
                    onDismissOptions = onDismissOptions,
                    onDeleteCharacter = onDeleteCharacter,
                    onConfirmDelete = onConfirmDelete,
                    onDismissDelete = onDismissDelete
                )
            }
        }
    }

    @Test
    fun gridShowsNames_andTapOpensThatCharacter() {
        var opened: String? = null
        show(CharactersUiState.Success(listOf(character("Bob"), character("Seraphina")), ""), onCharacterClick = { opened = it })

        composeRule.onNodeWithText("Bob").assertIsDisplayed()
        composeRule.onNodeWithText("Seraphina").performClick()
        assertEquals("Seraphina.png", opened)
    }

    @Test
    fun searchOpensAField_typingReportsTheQuery_closingClearsIt() {
        val queries = mutableListOf<String>()
        show(CharactersUiState.Success(listOf(character("Bob")), ""), onQueryChange = { queries += it })

        composeRule.onNodeWithContentDescription(string(R.string.characters_search)).performClick()
        composeRule.onNodeWithText(string(R.string.characters_search)).performTextInput("bo")
        composeRule.onNodeWithContentDescription(string(R.string.characters_close_search)).performClick()

        assertEquals(listOf("bo", ""), queries)
        composeRule.onNodeWithText(string(R.string.tab_characters)).assertIsDisplayed()
    }

    @Test
    fun noMatchesSaysSo() {
        show(CharactersUiState.Success(emptyList(), "zed"), initialQuery = "zed")

        composeRule.onNodeWithText(string(R.string.characters_no_matches, "zed")).assertIsDisplayed()
    }

    @Test
    fun emptyLibraryOffersFullSillyTavern() {
        var opened = false
        show(CharactersUiState.Empty, onOpenFullSillyTavern = { opened = true })

        composeRule.onNodeWithText(string(R.string.characters_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.characters_open_full)).performClick()
        assertEquals(true, opened)
    }

    @Test
    fun fabOpensCreateACharacter() {
        var created = false
        show(CharactersUiState.Success(listOf(character("Bob")), ""), onCreateCharacter = { created = true })

        composeRule.onNodeWithContentDescription(string(R.string.characters_add)).performClick()

        assertEquals(true, created)
    }

    @Test
    fun errorBannerRetries() {
        var retried = false
        show(CharactersUiState.Error(PageError.Unreachable), onRetry = { retried = true })

        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        assertEquals(true, retried)
    }

    // Long-press options: Edit character and Delete character

    private val bob = character("Bob")
    private val seraphina = character("Seraphina")

    @Test
    fun longPressReportsThatCharacter_andATapStillOpensTheChat() {
        var pressed: CharacterSummary? = null
        var opened: String? = null
        show(
            CharactersUiState.Success(listOf(bob, seraphina), ""),
            onCharacterClick = { opened = it },
            onLongPress = { pressed = it }
        )

        composeRule.onNodeWithText("Seraphina").performTouchInput { longClick() }
        assertEquals(seraphina, pressed)
        assertEquals(null, opened)

        composeRule.onNodeWithText("Bob").performClick()
        assertEquals("Bob.png", opened)
    }

    @Test
    fun optionsEditClosesTheSheetAndCallsBackWithThatCharacter() {
        var edited: String? = null
        var dismissed = 0
        show(
            CharactersUiState.Success(listOf(bob, seraphina), ""),
            options = CharacterOptionsState(optionsFor = seraphina),
            onEditCharacter = { edited = it },
            onDismissOptions = { dismissed++ }
        )

        composeRule.onNodeWithText(string(R.string.edit_character_menu)).performClick()

        assertEquals("Seraphina.png", edited)
        assertEquals(1, dismissed)
    }

    @Test
    fun optionsShowDeleteCharacter_whichCallsBack() {
        var deletes = 0
        show(
            CharactersUiState.Success(listOf(bob), ""),
            options = CharacterOptionsState(optionsFor = bob),
            onDeleteCharacter = { deletes++ }
        )

        composeRule.onNodeWithText(string(R.string.delete_character_menu)).performClick()

        assertEquals(1, deletes)
    }

    @Test
    fun optionsDeleteCharacterIsDisabledWhileAReplyGenerates() {
        var deletes = 0
        show(
            CharactersUiState.Success(listOf(bob), ""),
            options = CharacterOptionsState(optionsFor = bob, canDelete = false),
            onDeleteCharacter = { deletes++ }
        )

        composeRule.onNode(hasClickAction() and hasText(string(R.string.delete_character_menu))).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.delete_character_menu)).performClick()
        assertEquals(0, deletes)
    }

    @Test
    fun deleteDialogNamesWhatGoes_DeleteConfirms_CancelDismisses() {
        var confirms = 0
        var dismisses = 0
        show(
            CharactersUiState.Success(listOf(bob), ""),
            options = CharacterOptionsState(confirmDeleteFor = bob),
            onConfirmDelete = { confirms++ },
            onDismissDelete = { dismisses++ }
        )

        composeRule.onNodeWithText(string(R.string.delete_character_title, "Bob")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.delete_character_warning, "Bob")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.delete_character_message)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.delete_character_confirm)).performClick()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()

        assertEquals(1, confirms)
        assertEquals(1, dismisses)
    }

    @Test
    fun deleteDialogButtonsAreDisabledWhileDeleting() {
        show(
            CharactersUiState.Success(listOf(bob), ""),
            options = CharacterOptionsState(confirmDeleteFor = bob, isDeleting = true)
        )

        composeRule.onNodeWithText(string(R.string.delete_character_confirm)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).assertIsNotEnabled()
    }

    @Test
    fun deleteDialogDeleteIsDisabledWhileAReplyGenerates_butCancelWorks() {
        var dismisses = 0
        show(
            CharactersUiState.Success(listOf(bob), ""),
            options = CharacterOptionsState(confirmDeleteFor = bob, canDelete = false),
            onDismissDelete = { dismisses++ }
        )

        composeRule.onNodeWithText(string(R.string.delete_character_confirm)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun cardAnnouncesItsLongPressAsCharacterOptions() {
        show(CharactersUiState.Success(listOf(character("Bob")), ""))

        val action = composeRule.onNodeWithText("Bob").fetchSemanticsNode().config[SemanticsActions.OnLongClick]
        assertEquals(string(R.string.characters_options_label), action.label)
    }
}
