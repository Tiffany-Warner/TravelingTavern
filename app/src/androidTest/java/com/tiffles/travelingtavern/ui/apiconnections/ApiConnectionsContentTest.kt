package com.tiffles.travelingtavern.ui.apiconnections

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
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
 * API connections in stateless content: each status, the keyed and address forms, the
 * saved-key line, "Set up in full SillyTavern" with its button, Connect enabled and disabled, each inline error and the
 * discard dialog.
 */
@RunWith(AndroidJUnit4::class)
class ApiConnectionsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var connects = 0
    private val answers = mutableListOf<String>()
    private var discards = 0
    private var keepEditing = 0
    private var retries = 0
    private var keyToggles = 0
    private var fullOpens = 0

    private fun show(state: ApiConnectionsUiState, keyField: TextFieldState = TextFieldState()) {
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(
                    uiState = state,
                    keyField = keyField,
                    actions = ApiConnectionsActions(
                        onRetry = { retries++ },
                        onConnect = { connects++ },
                        onConnectUnencrypted = { answers += "yes" },
                        onDismissUnencrypted = { answers += "no" },
                        onToggleKeyVisible = { keyToggles++ },
                        onOpenFullSillyTavern = { fullOpens++ },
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
    fun aKeyWithoutEncryptionIsAskedAboutFirst() {
        show(openRouter().copy(confirmUnencrypted = true))

        composeRule.onNodeWithText(string(R.string.api_unencrypted_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()
        composeRule.onNode(hasText(string(R.string.api_connect)) and hasAnyAncestor(isDialog())).performClick()
        assertEquals(listOf("no", "yes"), answers)
    }

    @Test
    fun notCheckedStatusAddsTheTestMessageHint() {
        show(previewContent(previewConnection(bypassed = true)))

        composeRule.onNodeWithText(string(R.string.api_status_not_checked_model, "mock-model")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_not_checked_hint)).assertIsDisplayed()
    }

    @Test
    fun connectingSaysSo_andConnectWaits() {
        show(openRouter().copy(connecting = true))

        composeRule.onNodeWithText(string(R.string.api_status_connecting)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()
    }

    @Test
    fun connectedAddressFormShowsAddressAndModel() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_status_connected_model, "mock-model")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_address)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("http://192.0.2.1:5001/v1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_key_optional)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun keyedFormShowsTheSavedKeyLabelAndWaitsForAConnectionForModels() {
        show(openRouter())

        composeRule.onNodeWithText(string(R.string.api_status_not_connected)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_key)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_key_saved_label, "home")).assertIsDisplayed()
        // A saved key only: no eye, so there is nothing to show.
        composeRule.onNodeWithContentDescription(string(R.string.api_key_show)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.api_model_connect_first)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_field_address)).assertDoesNotExist()
    }

    @Test
    fun keyEyeMasksByDefaultAndOffersShow() {
        show(openRouter().copy(keyTyped = true), TextFieldState(TYPED_KEY))

        // The semantics tree holds the field's text and the password flag in both modes, so the
        // mask itself is checked on the device; here: the eye, its label and its tap.
        composeRule.onNodeWithText(TYPED_KEY).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        composeRule.onNodeWithContentDescription(string(R.string.api_key_hide)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.api_key_show)).performClick()
        assertEquals(1, keyToggles)
    }

    @Test
    fun keyEyeWhenVisibleOffersHide() {
        show(openRouter().copy(keyTyped = true, keyVisible = true), TextFieldState(TYPED_KEY))

        composeRule.onNodeWithContentDescription(string(R.string.api_key_show)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.api_key_hide)).performClick()
        assertEquals(1, keyToggles)
    }

    @Test
    fun sourceWithOtherSetupSaysSetUpInFullSillyTavernAndOpensIt() {
        val content = previewContent()
        show(content.copy(setup = content.connection.chatSources.first { it.id == "azure_openai" }))

        composeRule.onNodeWithText(string(R.string.api_set_up_in_full, "Azure OpenAI")).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_open_full)).performScrollTo().performClick()
        assertEquals(1, fullOpens)
    }

    @Test
    fun apiWithoutAFormSaysSetUpInFullSillyTavernAndOpensIt() {
        val content = previewContent()
        show(content.copy(api = content.connection.apis.first { it.id == "koboldhorde" }))

        composeRule.onNodeWithText(string(R.string.api_set_up_in_full, "AI Horde")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_open_full)).performClick()
        assertEquals(1, fullOpens)
    }

    @Test
    fun connectEnabledWithACompleteFormAndTapped() {
        show(previewContent())

        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsEnabled().performClick()
        assertEquals(1, connects)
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
    fun aNewErrorScrollsTheBannerIntoView() {
        var state by mutableStateOf(previewContent())
        composeRule.setContent {
            // Short enough that the form must scroll, whatever the device's screen.
            TravelingTavernTheme {
                ApiConnectionsContent(state, TextFieldState(), ApiConnectionsActions(), modifier = Modifier.height(SHORT_SCREEN))
            }
        }
        composeRule.onNodeWithText(string(R.string.api_full_note)).performScrollTo()

        state = previewContent().copy(error = ApiConnectionsError.CheckKey)

        composeRule.onNodeWithText(string(R.string.api_error_check_key)).assertIsDisplayed()
    }

    @Test
    fun discardDialogButtons() {
        show(previewContent().copy(showDiscard = true))

        composeRule.onNodeWithText(string(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_keep_editing)).performClick()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()
        assertEquals(1, keepEditing)
        assertEquals(1, discards)
    }

    @Test
    fun testMessageEnabledWhileConnectedWithItsCostLine() {
        var tests = 0
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(previewContent(), TextFieldState(), ApiConnectionsActions(onTestMessage = { tests++ }))
            }
        }

        composeRule.onNodeWithText(string(R.string.api_test_message_note)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.api_test_message)).assertIsEnabled().performClick()
        assertEquals(1, tests)
    }

    @Test
    fun testMessageAndConnectWaitWhileGenerating_andTestMessageWithoutAConnection() {
        var state by mutableStateOf<ApiConnectionsUiState>(openRouter())
        composeRule.setContent {
            TravelingTavernTheme { ApiConnectionsContent(state, TextFieldState(), ApiConnectionsActions()) }
        }
        composeRule.onNodeWithText(string(R.string.api_test_message)).assertIsNotEnabled()

        state = previewContent().copy(generating = true)
        composeRule.onNodeWithText(string(R.string.api_test_message)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.api_connect)).assertIsNotEnabled()

        state = previewContent().copy(testing = true)
        composeRule.onNodeWithText(string(R.string.api_test_sending)).assertIsNotEnabled()
    }

    @Test
    fun modelRowOpensTheListOnceConnected() {
        var opened = 0
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(
                    openRouter(connected = true).copy(model = "vendor/model-a"),
                    TextFieldState(),
                    ApiConnectionsActions(onOpenModels = { opened++ })
                )
            }
        }

        composeRule.onNodeWithText("vendor/model-a").performScrollTo().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun autoConnectRowTogglesFromItsText() {
        val changes = mutableListOf<Boolean>()
        composeRule.setContent {
            TravelingTavernTheme {
                ApiConnectionsContent(
                    previewContent().copy(autoConnect = true),
                    TextFieldState(),
                    ApiConnectionsActions(onAutoConnectChange = { changes += it })
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.api_auto_connect)).performScrollTo().performClick()
        assertEquals(listOf(false), changes)
    }

    @Test
    fun pageErrorShowsTheBannerWithRetry() {
        show(ApiConnectionsUiState.Error(PageError.Unreachable))

        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        assertEquals(1, retries)
    }

    private companion object {
        val SHORT_SCREEN = 420.dp

        /** Not a key: a placeholder that only has to be findable as text. */
        const val TYPED_KEY = "typed-placeholder"
    }
}
