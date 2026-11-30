package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * API connections in stateless content (1.11): each status, the keyed and address forms, the
 * saved-key line, "Set up in Advanced", Connect enabled and disabled, each inline error and the
 * discard dialog.
 */
@RunWith(AndroidJUnit4::class)
class ApiConnectionsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var connects = 0
    private var discards = 0
    private var keepEditing = 0
    private var retries = 0

    private fun show(state: ApiConnectionsUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(
                    uiState = state,
                    keyField = TextFieldState(),
                    actions = ApiConnectionsActions(
                        onRetry = { retries++ },
                        onConnect = { connects++ },
                        onDiscard = { discards++ },
                        onKeepEditing = { keepEditing++ }
                    )
                )
            }
        }
    }

    private fun openRouter(connected: Boolean = false) =
        previewContent(previewConnection(source = "openrouter", connected = connected))

    @Test
    fun connectedStatusNamesTheModel() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_status_connected_model, "mock-model")).assertIsDisplayed()
    }

    @Test
    fun notCheckedStatusAddsTheTestMessageHint() {
        show(previewContent(previewConnection(bypassed = true)))

        composeRule.onNodeWithText(string(R.string.api_status_not_checked_model, "mock-model")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_not_checked_hint)).assertIsDisplayed()
    }

    @Test
    fun notConnectedAndConnectingStatuses() {
        show(openRouter().copy(connecting = true))

        composeRule.onNodeWithText(string(R.string.api_status_connecting)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()
    }

    @Test
    fun notConnectedStatus() {
        show(openRouter())

        composeRule.onNodeWithText(string(R.string.api_status_not_connected)).assertIsDisplayed()
    }

    @Test
    fun addressFormShowsAddressAndTypedModel() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_field_address)).assertIsDisplayed()
        composeRule.onNodeWithText("http://192.0.2.1:5001/v1").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_key_optional)).assertIsDisplayed()
    }

    @Test
    fun keyedFormShowsTheSavedKeyLabelAndWaitsForAConnectionForModels() {
        show(openRouter())

        composeRule.onNodeWithText(string(R.string.api_field_key)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_key_saved_label, "home")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_model_connect_first)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_address)).assertDoesNotExist()
    }

    @Test
    fun sourceWithOtherSetupSaysSetUpInAdvanced() {
        val content = previewContent()
        show(content.copy(setup = content.connection.chatSources.first { it.id == "azure_openai" }))

        composeRule.onNodeWithText(string(R.string.api_set_up_in_advanced, "Azure OpenAI")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()
    }

    @Test
    fun apiWithoutAFormSaysSetUpInAdvanced() {
        val content = previewContent()
        show(content.copy(api = content.connection.apis.first { it.id == "koboldhorde" }))

        composeRule.onNodeWithText(string(R.string.api_set_up_in_advanced, "AI Horde")).assertIsDisplayed()
    }

    @Test
    fun connectEnabledWithACompleteFormAndTapped() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsEnabled().performClick()
        assertEquals(1, connects)
    }

    @Test
    fun connectDisabledWhileGenerating() {
        show(previewContent().copy(generating = true))

        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()
    }

    @Test
    fun eachInlineError() {
        val errors = listOf(
            ApiConnectionsError.CheckKey to string(R.string.api_error_check_key),
            ApiConnectionsError.Unreachable("http://192.0.2.1:5001/v1") to string(R.string.api_error_unreachable, "http://192.0.2.1:5001/v1"),
            ApiConnectionsError.KeySaveFailed to string(R.string.api_error_key_save)
        )
        var error by mutableStateOf(errors.first().first)
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(previewContent().copy(error = error), TextFieldState(), ApiConnectionsActions())
            }
        }
        errors.forEach { (case, text) ->
            error = case
            composeRule.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun discardDialogButtons() {
        show(previewContent().copy(showDiscard = true))

        composeRule.onNodeWithText(string(R.string.api_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_keep_editing)).performClick()
        composeRule.onNodeWithText(string(R.string.api_discard)).performClick()
        assertEquals(1, keepEditing)
        assertEquals(1, discards)
    }

    @Test
    fun pageErrorShowsTheBannerWithRetry() {
        show(ApiConnectionsUiState.Error(PageError.Unreachable))

        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        assertEquals(1, retries)
    }
}
