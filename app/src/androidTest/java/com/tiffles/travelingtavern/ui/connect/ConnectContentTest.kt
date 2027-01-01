package com.tiffles.travelingtavern.ui.connect

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConnectContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    private fun show(
        state: ConnectUiState,
        onLoginEnabledChange: (Boolean) -> Unit = {},
        onPasswordChange: (String) -> Unit = {},
        onConnect: () -> Unit = {}
    ) {
        composeRule.setContent {
            TravelingTavernTheme {
                ConnectContent(
                    uiState = state,
                    onUrlChange = {}, onLoginEnabledChange = onLoginEnabledChange,
                    onUsernameChange = {}, onPasswordChange = onPasswordChange, onConnect = onConnect
                )
            }
        }
    }

    @Test
    fun connectDisabledWithoutAnAddress() {
        show(ConnectUiState())

        composeRule.onNodeWithText(string(R.string.connect_action)).assertIsNotEnabled()
    }

    @Test
    fun connectCallsBack() {
        var connected = false
        show(ConnectUiState(url = "192.0.2.1:8000"), onConnect = { connected = true })

        composeRule.onNodeWithText(string(R.string.connect_action)).performClick()
        assertTrue(connected)
    }

    @Test
    fun connectingShowsTheSpinnerTextInsteadOfTheButton() {
        show(ConnectUiState(url = "192.0.2.1:8000", status = ConnectStatus.Connecting))

        composeRule.onNodeWithText(string(R.string.connect_connecting)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_action)).assertDoesNotExist()
    }

    @Test
    fun failureShowsTheErrorAndConnectAgain() {
        show(ConnectUiState(url = "192.0.2.1:8000", status = ConnectStatus.Failed(ConnectionResult.Unreachable)))

        composeRule.onNodeWithText(string(R.string.connect_result_unreachable)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_action)).assertIsDisplayed()
    }

    @Test
    fun aServerThatAnswersOtherwiseSaysWhat() {
        var status by mutableStateOf<ConnectStatus>(ConnectStatus.Idle)
        composeRule.setContent {
            TravelingTavernTheme {
                ConnectContent(
                    uiState = ConnectUiState(url = "192.0.2.1:8000", status = status),
                    onUrlChange = {}, onLoginEnabledChange = {}, onUsernameChange = {}, onPasswordChange = {}, onConnect = {}
                )
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        listOf(
            ConnectionResult.Refused to context.getString(R.string.connect_result_refused),
            ConnectionResult.ServerError(502) to context.getString(R.string.connect_result_server_error, 502),
            ConnectionResult.Moved("https://other.example") to context.getString(R.string.connect_result_moved, "https://other.example")
        ).forEach { (result, text) ->
            status = ConnectStatus.Failed(result)
            composeRule.onNodeWithText(text).assertIsDisplayed()
        }
    }

    @Test
    fun tooManyLoginTriesSaysSo() {
        show(ConnectUiState(url = "192.0.2.1:8000", status = ConnectStatus.Failed(ConnectionResult.TooManyAttempts)))

        composeRule.onNodeWithText(string(R.string.connect_result_too_many_attempts)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_action)).assertIsDisplayed()
    }

    @Test
    fun tappingTheAuthenticationRowTurnsItOn() {
        var toggled: Boolean? = null
        show(ConnectUiState(), onLoginEnabledChange = { toggled = it })

        composeRule.onNodeWithText(string(R.string.connect_username)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.connect_requires_auth)).performClick()
        assertEquals(true, toggled)
    }

    @Test
    fun loginFieldsShowWhenAuthenticationIsOn_withoutAHintWhenNoPasswordIsSaved() {
        show(ConnectUiState(loginEnabled = true))

        composeRule.onNodeWithText(string(R.string.connect_username)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_password)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_password_keep)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.connect_password_retype)).assertDoesNotExist()
    }

    @Test
    fun typingAPasswordCallsBackWithItButNotBefore() {
        val changes = mutableListOf<String>()
        show(ConnectUiState(loginEnabled = true), onPasswordChange = { changes += it })
        composeRule.waitForIdle()
        assertEquals(emptyList<String>(), changes)

        composeRule.onNodeWithText(string(R.string.connect_password)).performTextInput("pass")
        composeRule.waitForIdle()

        assertEquals("pass", changes.last())
    }

    @Test
    fun changeServerShowsTheSavedAddressAndLogin() {
        show(ConnectUiState(url = SAVED, loginEnabled = true, username = "user", savedPasswordServer = SAVED, savedPasswordUsername = "user"))

        composeRule.onNodeWithText(SAVED).assertIsDisplayed()
        composeRule.onNodeWithText("user").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_password_keep)).assertIsDisplayed()
    }

    @Test
    fun aNewAddressAsksForThePassword() {
        show(
            ConnectUiState(
                url = "192.0.2.2:8000",
                loginEnabled = true,
                username = "user",
                savedPasswordServer = SAVED,
                savedPasswordUsername = "user"
            )
        )

        composeRule.onNodeWithText(string(R.string.connect_password_retype)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.connect_password_keep)).assertDoesNotExist()
    }

    private companion object {
        const val SAVED = "http://192.0.2.1:8000"
    }
}
