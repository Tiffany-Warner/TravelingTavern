package com.tiffles.travelingtavern.ui.characters.lorebooks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.ui.characters.lorebooks.components.AddLorebooksContent
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CharacterLorebooksContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

    // No image URLs: the book tile shows instead, and nothing touches the network.
    private fun card(name: String, entries: Int = 3, global: Boolean = false) =
        LorebookCard(Lorebook(name, entries, global, emptyList(), emptyList()), emptyList())

    private val mara = CharacterSummary("Mara.png", "Mara", "", "", null)

    private fun state(primary: LorebookCard? = card("Harbor City", 24), additional: List<LorebookCard> = listOf(card("Quinn Family", 9))) =
        CharacterLorebooksUiState.Success(character = mara, primary = primary, additional = additional, addOptions = emptyList())

    private val opened = mutableListOf<String>()
    private val untied = mutableListOf<String>()
    private val bannerTaps = mutableListOf<String>()
    private var adds = 0

    private fun show(state: CharacterLorebooksUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                CharacterLorebooksContent(
                    uiState = state,
                    onBack = {},
                    onOpenLorebook = { opened += it },
                    onUntie = { untied += it },
                    onAdd = { adds++ },
                    onRetry = { bannerTaps += "retry" },
                    onOpenServerSettings = { bannerTaps += "server" },
                    onOpenFullSillyTavern = {}
                )
            }
        }
    }

    // ---- Screen ---------------------------------------------------------------------------

    @Test
    fun unreachableShowsTheBanner_RetryAndServerSettingsCallBack() {
        show(CharacterLorebooksUiState.Error(PageError.Unreachable))

        composeRule.onNodeWithText(string(R.string.banner_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.webview_server_settings)).performClick()

        assertEquals(listOf("retry", "server"), bannerTaps)
    }

    @Test
    fun showsThePrimaryCardAndTheAdditionalRows() {
        show(state(additional = listOf(card("Quinn Family", 9), card("Smugglers", 15, global = true))))

        composeRule.onNodeWithText("Harbor City").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_primary_hint)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_additional_count, 2)).assertIsDisplayed()
        composeRule.onNodeWithText("Quinn Family").assertIsDisplayed()
        composeRule.onNodeWithText("15 entries · Global").assertIsDisplayed()
        composeRule.onNodeWithText("Mara").assertIsDisplayed()
    }

    @Test
    fun withoutAPrimaryItSaysSo() {
        show(state(primary = null, additional = emptyList()))

        composeRule.onNodeWithText(string(R.string.character_lorebooks_no_primary)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_no_additional)).assertIsDisplayed()
    }

    @Test
    fun anAdditionalLorebookNamedLikeAFixedRowShows() {
        show(state(additional = listOf(card("primary", 9))))

        composeRule.onNodeWithText("primary").assertIsDisplayed()
        composeRule.onNodeWithText("Harbor City").assertIsDisplayed()
    }

    @Test
    fun theCrossUntiesAnAdditionalLorebook_andTheRowOpensIt() {
        show(state())

        composeRule.onNodeWithContentDescription(string(R.string.character_lorebooks_untie, "Quinn Family")).performClick()
        composeRule.onNodeWithText("Quinn Family").performClick()

        assertEquals(listOf("Quinn Family"), untied)
        assertEquals(listOf("Quinn Family"), opened)
    }

    @Test
    fun thePrimaryMenuOffersUntie() {
        show(state())

        composeRule.onNodeWithContentDescription(string(R.string.character_lorebooks_more, "Harbor City")).performClick()
        composeRule.onNodeWithText(string(R.string.lorebook_untie_action)).performClick()

        assertEquals(listOf("Harbor City"), untied)
    }

    @Test
    fun aLorebookStillSavingCantBeUntiedAgain() {
        show(state().copy(saving = setOf("Quinn Family")))

        composeRule.onNodeWithContentDescription(string(R.string.character_lorebooks_untie, "Quinn Family")).assertIsNotEnabled()
    }

    @Test
    fun addLorebooksOpensTheSheet() {
        show(state())

        composeRule.onNodeWithText(string(R.string.character_lorebooks_add)).performClick()

        assertEquals(1, adds)
    }

    @Test
    fun aGoneCharacterSaysSo() {
        show(CharacterLorebooksUiState.NotFound)

        composeRule.onNodeWithText(string(R.string.chat_character_not_found)).assertIsDisplayed()
    }

    // ---- Add lorebooks sheet -----------------------------------------------------------------

    private val options = listOf(
        AddLorebookOption(card("Harbor City"), isTied = true, isPrimary = true),
        AddLorebookOption(card("Quinn Family"), isTied = true, isPrimary = false),
        AddLorebookOption(card("Old Docks"), isTied = false, isPrimary = false),
        AddLorebookOption(card("Weather Lore"), isTied = false, isPrimary = false)
    )

    private val added = mutableListOf<Set<String>>()

    private fun showSheet() {
        composeRule.setContent {
            var query by remember { mutableStateOf("") }
            var picked by remember { mutableStateOf(emptySet<String>()) }
            TravelingTavernTheme {
                AddLorebooksContent(
                    options = options,
                    query = query,
                    onQueryChange = { query = it },
                    picked = picked,
                    onPickedChange = { picked = it },
                    onAdd = { added += it },
                    onUntie = { untied += it }
                )
            }
        }
    }

    @Test
    fun tiedLorebooksAreChecked_thePrimaryIsLocked_andAddWaitsForAPick() {
        showSheet()

        composeRule.onNodeWithText("Harbor City").assertIsOn().assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_in_card)).assertIsDisplayed()
        composeRule.onNodeWithText("Quinn Family").assertIsOn().assertIsEnabled()
        composeRule.onNodeWithText("Old Docks").assertIsOff()
        // Nothing picked yet. The heading reads the same as the button, so find that by its role.
        composeRule.onNode(hasText(string(R.string.character_lorebooks_add)) and hasClickAction()).assertIsNotEnabled()
    }

    @Test
    fun theButtonCountsNewPicks_andAddsThem() {
        showSheet()

        composeRule.onNodeWithText("Old Docks").performClick()
        composeRule.onNodeWithText("Weather Lore").performClick()
        composeRule.onNodeWithText(string(R.string.character_lorebooks_add_count, 2)).performClick()

        assertEquals(listOf(setOf("Old Docks", "Weather Lore")), added)
    }

    @Test
    fun uncheckingATiedLorebookAsksToUntieIt() {
        showSheet()

        composeRule.onNodeWithText("Quinn Family").performClick()

        assertEquals(listOf("Quinn Family"), untied)
    }

    @Test
    fun searchKeepsOnlyMatchingLorebooks() {
        showSheet()

        composeRule.onNodeWithText(string(R.string.lorebooks_search)).performTextInput("dock")

        composeRule.onNodeWithText("Old Docks").assertIsDisplayed()
        composeRule.onNodeWithText("Quinn Family").assertDoesNotExist()
    }
}
