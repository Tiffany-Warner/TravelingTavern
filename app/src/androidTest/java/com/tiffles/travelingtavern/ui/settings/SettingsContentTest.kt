package com.tiffles.travelingtavern.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.Protection
import com.tiffles.travelingtavern.domain.model.ExtensionOutcome
import com.tiffles.travelingtavern.domain.model.ExtensionState
import com.tiffles.travelingtavern.domain.model.ProjectLinks
import com.tiffles.travelingtavern.ui.protection.ExtensionDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Settings tab in stateless content: the 1.8 rows (Personas, Server, Advanced, About) and A8's
 * Overwrite protection row with its install / update dialogs.
 */
@RunWith(AndroidJUnit4::class)
class SettingsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var installs = 0
    private var updates = 0
    private var appUpdates = 0
    private var confirms = 0
    private var updateInstead = 0
    private var dismisses = 0
    private var personas = 0
    private var changeServer = 0
    private var advanced = 0
    private var licenses = 0

    private fun show(
        protection: Protection?,
        dialog: ExtensionDialog? = null,
        serverUrl: String? = SERVER,
        hasLogin: Boolean = false
    ) {
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    uiState = SettingsUiState(
                        serverUrl = serverUrl,
                        hasLogin = hasLogin,
                        appVersion = VERSION,
                        protection = protection,
                        dialog = dialog
                    ),
                    onOpenPersonas = { personas++ },
                    onChangeServer = { changeServer++ },
                    onOpenAdvanced = { advanced++ },
                    onOpenLicenses = { licenses++ },
                    onInstall = { installs++ },
                    onUpdate = { updates++ },
                    onGetAppUpdate = { appUpdates++ },
                    onConfirm = { confirms++ },
                    onUpdateInstead = { updateInstead++ },
                    onDismissDialog = { dismisses++ }
                )
            }
        }
    }

    @Test
    fun personasRowOpensPersonas() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.settings_personas)).performClick()
        assertEquals(1, personas)
    }

    @Test
    fun serverShowsTheAddressAndASavedLogin() {
        show(row(ExtensionState.Installed), hasLogin = true)

        composeRule.onNodeWithText(SERVER).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_login_saved)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_no_login)).assertDoesNotExist()
    }

    @Test
    fun serverWithoutLoginSaysSo() {
        show(row(ExtensionState.Installed), hasLogin = false)

        composeRule.onNodeWithText(string(R.string.settings_no_login)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_login_saved)).assertDoesNotExist()
    }

    @Test
    fun noSavedServerSaysSo() {
        show(row(ExtensionState.Installed), serverUrl = null)

        composeRule.onNodeWithText(string(R.string.settings_no_server)).assertIsDisplayed()
    }

    @Test
    fun changeServerOpensConnect() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.settings_change_server)).performClick()
        assertEquals(1, changeServer)
    }

    @Test
    fun openFullSillyTavernOpensAdvanced() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.settings_open_full)).performScrollTo().performClick()
        assertEquals(1, advanced)
    }

    @Test
    fun aboutShowsTheAppVersion() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(VERSION).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun licensesRowOpensLicenses() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.settings_licenses)).performScrollTo().performClick()
        assertEquals(1, licenses)
    }

    private fun row(state: ExtensionState, untested: Boolean = false, stVersion: String? = "1.19.1") =
        Protection(state, extensionVersion = null, untestedServer = untested, stVersion = stVersion)

    @Test
    fun checkingShowsNoAction() {
        show(protection = null)

        composeRule.onNodeWithText(string(R.string.protection_checking)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_install)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_update)).assertDoesNotExist()
    }

    @Test
    fun notInstalledOffersInstall() {
        show(row(ExtensionState.NotInstalled))

        composeRule.onNodeWithText(string(R.string.protection_not_installed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_install)).performClick()
        assertEquals(1, installs)
    }

    @Test
    fun olderExtensionOffersUpdate() {
        show(row(ExtensionState.UpdateAvailable))

        composeRule.onNodeWithText(string(R.string.protection_update_available)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_update)).performClick()
        assertEquals(1, updates)
    }

    @Test
    fun newerExtensionLinksToTheAppRelease() {
        show(row(ExtensionState.AppUpdateNeeded))

        composeRule.onNodeWithText(string(R.string.protection_update_app)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_get_app_update)).performClick()
        assertEquals(1, appUpdates)
    }

    @Test
    fun installedHasNoAction() {
        show(row(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.protection_installed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_install)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_update)).assertDoesNotExist()
    }

    @Test
    fun untestedServerNamesTheVersion() {
        show(row(ExtensionState.Installed, untested = true, stVersion = "1.20.0"))

        composeRule.onNodeWithText(string(R.string.protection_untested, "1.20.0")).assertIsDisplayed()
    }

    @Test
    fun confirmationRunsOrCancels() {
        show(row(ExtensionState.NotInstalled), dialog = ExtensionDialog.ConfirmInstall)

        composeRule.onNodeWithText(string(R.string.protection_confirm_install_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lorebook_cancel)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun installedResultAsksToReloadTheComputer() {
        show(row(ExtensionState.Installed), dialog = ExtensionDialog.Done(ExtensionOutcome.Installed))

        composeRule.onNodeWithText(string(R.string.protection_reload_other_devices)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_ok)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun installFailureShowsTheRepoAddress() {
        show(row(ExtensionState.NotInstalled), dialog = ExtensionDialog.Done(ExtensionOutcome.InstallFailed))

        composeRule.onNodeWithText(ProjectLinks.EXTENSION_REPO_URL).assertIsDisplayed()
    }

    @Test
    fun updateFailureIsPlainText() {
        show(row(ExtensionState.UpdateAvailable), dialog = ExtensionDialog.Done(ExtensionOutcome.UpdateFailed))

        composeRule.onNodeWithText(string(R.string.protection_update_failed_text)).assertIsDisplayed()
        composeRule.onNodeWithText(ProjectLinks.EXTENSION_REPO_URL).assertDoesNotExist()
    }

    @Test
    fun alreadyInstalledOffersUpdate() {
        show(row(ExtensionState.NotInstalled), dialog = ExtensionDialog.Done(ExtensionOutcome.AlreadyInstalled))

        composeRule.onNodeWithText(string(R.string.protection_update)).performClick()
        assertEquals(1, updateInstead)
    }

    @Test
    fun upToDateSaysSo() {
        show(row(ExtensionState.UpdateAvailable), dialog = ExtensionDialog.Done(ExtensionOutcome.UpToDate))

        composeRule.onNodeWithText(string(R.string.protection_up_to_date)).assertIsDisplayed()
    }

    private companion object {
        const val SERVER = "http://192.0.2.1:8000"
        const val VERSION = "0.1.24"
    }
}
