package com.tiffles.travelingtavern.ui.apiconnections.models

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiModel
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The model list in stateless content (1.11): list, selection, taps, empty search, load and pick failures. */
@RunWith(AndroidJUnit4::class)
class ApiModelsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private val models = listOf(ApiModel("vendor/model-a", "Vendor: Model A"), ApiModel("mock-model", "mock-model"))
    private val picks = mutableListOf<String>()
    private var retries = 0

    private fun show(state: ApiModelsUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                ApiModelsContent(state, onBack = {}, onQueryChange = {}, onPick = { picks += it }, onRetry = { retries++ })
            }
        }
    }

    @Test
    fun listShowsNamesIdsAndTheCurrentModel() {
        show(ApiModelsUiState.Content(models, selectedId = "mock-model"))

        composeRule.onNodeWithText("Vendor: Model A").assertIsDisplayed()
        composeRule.onNodeWithText("vendor/model-a").assertIsDisplayed()
        composeRule.onNodeWithText("mock-model", useUnmergedTree = false).assertIsSelected()
    }

    @Test
    fun tapPicksThatModel() {
        show(ApiModelsUiState.Content(models))

        composeRule.onNodeWithText("Vendor: Model A").performClick()
        assertEquals(listOf("vendor/model-a"), picks)
    }

    @Test
    fun noTapsWhileSavingOrGenerating() {
        show(ApiModelsUiState.Content(models, generating = true))

        composeRule.onNodeWithText("Vendor: Model A").assertIsNotEnabled()
    }

    @Test
    fun emptySearchSaysSo() {
        show(ApiModelsUiState.Content(emptyList(), query = "zzz"))

        composeRule.onNodeWithText(string(R.string.api_models_empty)).assertIsDisplayed()
    }

    @Test
    fun loadFailureOffersRetry() {
        show(ApiModelsUiState.LoadFailed)

        composeRule.onNodeWithText(string(R.string.api_models_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        assertEquals(1, retries)
    }

    @Test
    fun pickFailureIsShown() {
        show(ApiModelsUiState.Content(models, pickFailed = true))

        composeRule.onNodeWithText(string(R.string.api_model_set_failed)).assertIsDisplayed()
    }
}
