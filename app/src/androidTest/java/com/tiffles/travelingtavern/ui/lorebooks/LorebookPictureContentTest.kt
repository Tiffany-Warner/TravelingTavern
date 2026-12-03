package com.tiffles.travelingtavern.ui.lorebooks

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookCard
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.ui.components.PictureOptions
import com.tiffles.travelingtavern.ui.lorebooks.components.LorebookCoverTags
import com.tiffles.travelingtavern.ui.lorebooks.components.LorebookGridCard
import com.tiffles.travelingtavern.ui.lorebooks.components.PictureCharacterList
import com.tiffles.travelingtavern.ui.lorebooks.components.RemovePictureDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LorebookPictureContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    // No image URLs: the initial shows instead, and nothing touches the network.
    private fun character(name: String) = CharacterSummary("$name.png", name, "", "", null)

    private fun card(coverUrl: String?, crop: PhotoCrop? = null) =
        LorebookCard(Lorebook("Eldoria", 4, false, emptyList(), emptyList()), emptyList(), coverUrl, coverCrop = crop)

    private fun showCard(coverUrl: String?, crop: PhotoCrop? = null) {
        composeRule.setContent { TravelingTavernTheme { LorebookGridCard(card(coverUrl, crop), onClick = {}) } }
    }

    @Test
    fun aCardWithoutAPictureShowsTheBookTile() {
        showCard(coverUrl = null)

        composeRule.onNodeWithTag(LorebookCoverTags.BOOK_TILE, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(LorebookCoverTags.PICTURE, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithText("Eldoria").assertIsDisplayed()
    }

    @Test
    fun aCardWithAPictureThatWontLoadKeepsTheBookTile() {
        // A local file that doesn't exist: fails at once, without the network.
        showCard(coverUrl = "file:///nonexistent/cover.jpg")

        composeRule.onNodeWithTag(LorebookCoverTags.PICTURE, useUnmergedTree = true).assertExists()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LorebookCoverTags.BOOK_TILE, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFramedCardWithAPictureThatWontLoadKeepsTheBookTile() {
        showCard(coverUrl = "file:///nonexistent/cover.jpg", crop = PhotoCrop(0f, 0f, 1f, 0.5f))

        composeRule.onNodeWithTag(LorebookCoverTags.PICTURE, useUnmergedTree = true).assertExists()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(LorebookCoverTags.BOOK_TILE, useUnmergedTree = true).assertExists()
    }

    @Test
    fun removeShowsOnlyWhenThereIsAPicture() {
        composeRule.setContent {
            TravelingTavernTheme { PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}, onUseCharacter = {}, onRemove = null) }
        }

        composeRule.onNodeWithText(string(R.string.picture_choose_photos)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_browse_files)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_use_character)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_remove)).assertDoesNotExist()
    }

    @Test
    fun optionsReportTheirTaps() {
        val taps = mutableListOf<String>()
        composeRule.setContent {
            TravelingTavernTheme {
                PictureOptions(
                    isWorking = false,
                    onChoosePhoto = { taps += "photo" },
                    onBrowseFiles = { taps += "files" },
                    onUseCharacter = { taps += "character" },
                    onRemove = { taps += "remove" }
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.picture_choose_photos)).performClick()
        composeRule.onNodeWithText(string(R.string.picture_browse_files)).performClick()
        composeRule.onNodeWithText(string(R.string.picture_use_character)).performClick()
        composeRule.onNodeWithText(string(R.string.picture_remove)).performClick()

        assertEquals(listOf("photo", "files", "character", "remove"), taps)
    }

    @Test
    fun optionsAreDisabledWhileWorking() {
        composeRule.setContent {
            TravelingTavernTheme { PictureOptions(isWorking = true, onChoosePhoto = {}, onBrowseFiles = {}, onUseCharacter = {}, onRemove = {}) }
        }

        composeRule.onNodeWithText(string(R.string.picture_choose_photos)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.picture_browse_files)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.picture_use_character)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.picture_remove)).assertIsNotEnabled()
    }

    @Test
    fun withoutCharacterOrRemoveOnlyThePhotoRowsShow() {
        composeRule.setContent {
            TravelingTavernTheme { PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}) }
        }

        composeRule.onNodeWithText(string(R.string.picture_choose_photos)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_browse_files)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_use_character)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.picture_remove)).assertDoesNotExist()
    }

    @Test
    fun useDefaultShowsOnlyWhenPassedAndReportsItsTap() {
        var taps = 0
        composeRule.setContent {
            TravelingTavernTheme { PictureOptions(isWorking = false, onChoosePhoto = {}, onBrowseFiles = {}, onUseDefault = { taps++ }) }
        }

        composeRule.onNodeWithText(string(R.string.picture_use_default)).performClick()
        composeRule.onNodeWithText(string(R.string.picture_remove)).assertDoesNotExist()

        assertEquals(1, taps)
    }

    private fun showDetail(coverUrl: String?, onPictureClick: () -> Unit = {}) {
        composeRule.setContent {
            TravelingTavernTheme {
                LorebookDetailContent(
                    name = "Eldoria",
                    uiState = LorebookDetailUiState.Success(
                        name = "Eldoria",
                        entries = emptyList(),
                        isGlobal = false,
                        characters = emptyList(),
                        personaNames = emptyList(),
                        isWorking = false,
                        coverUrl = coverUrl
                    ),
                    onBack = {}, onGlobalChange = {}, onEntryClick = {}, onAddEntry = {},
                    onPictureClick = onPictureClick, onDeleteClick = {}, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {}
                )
            }
        }
    }

    @Test
    fun theDetailScreenShowsTheBookTileWithoutAPicture() {
        showDetail(coverUrl = null)

        composeRule.onNodeWithTag(LorebookCoverTags.BOOK_TILE, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag(LorebookCoverTags.PICTURE, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun tappingTheDetailPictureCallsOnPictureClick() {
        var taps = 0
        showDetail(coverUrl = "file:///nonexistent/cover.jpg", onPictureClick = { taps++ })

        composeRule.onNodeWithTag(LorebookCoverTags.PICTURE, useUnmergedTree = true).assertExists()
        composeRule.onNodeWithContentDescription(string(R.string.picture_change))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .performClick()

        assertEquals(1, taps)
    }

    @Test
    fun theDetailMenuHasNoPictureItem() {
        showDetail(coverUrl = null)

        composeRule.onNodeWithContentDescription(string(R.string.lorebook_more_options)).performClick()

        composeRule.onNodeWithText(string(R.string.lorebook_delete)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.picture_title)).assertDoesNotExist()
    }

    @Test
    fun characterListReportsThePickedCharacter() {
        val picked = mutableListOf<CharacterSummary>()
        val bob = character("Bob")
        composeRule.setContent {
            TravelingTavernTheme {
                PictureCharacterList(characters = listOf(character("Seraphina"), bob), isWorking = false, onPick = { picked += it })
            }
        }

        composeRule.onNodeWithText("Bob").performClick()

        assertEquals(listOf(bob), picked)
    }

    @Test
    fun anEmptyCharacterListSaysSo() {
        composeRule.setContent {
            TravelingTavernTheme { PictureCharacterList(characters = emptyList(), isWorking = false, onPick = {}) }
        }

        composeRule.onNodeWithText(string(R.string.lorebook_picture_no_characters)).assertIsDisplayed()
    }

    @Test
    fun removeDialogConfirmsAndHoldsWhileWorking() {
        var confirmed = 0
        composeRule.setContent {
            TravelingTavernTheme { RemovePictureDialog(lorebookName = "Eldoria", isPhoto = false, isWorking = false, onConfirm = { confirmed++ }, onDismiss = {}) }
        }

        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_warning, "Eldoria")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_character_message)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_action)).assertIsEnabled().performClick()

        assertEquals(1, confirmed)
    }

    @Test
    fun removeDialogButtonsAreDisabledWhileWorking() {
        composeRule.setContent {
            TravelingTavernTheme { RemovePictureDialog(lorebookName = "Eldoria", isPhoto = true, isWorking = true, onConfirm = {}, onDismiss = {}) }
        }

        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_action)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).assertIsNotEnabled()
    }

    @Test
    fun removeDialogForAPhotoSaysTheFileIsDeleted() {
        composeRule.setContent {
            TravelingTavernTheme { RemovePictureDialog(lorebookName = "Eldoria", isPhoto = true, isWorking = false, onConfirm = {}, onDismiss = {}) }
        }

        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_photo_message)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_picture_remove_character_message)).assertDoesNotExist()
    }
}
