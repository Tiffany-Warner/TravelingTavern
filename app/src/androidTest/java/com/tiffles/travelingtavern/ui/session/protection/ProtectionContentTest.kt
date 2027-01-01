package com.tiffles.travelingtavern.ui.session.protection

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.ProjectLinks
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Overwrite protection page in stateless content: each state's status and buttons, the
 * install / update dialogs and the uninstall confirmation and results.
 */
@RunWith(AndroidJUnit4::class)
class ProtectionContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var back = 0
    private var installs = 0
    private var updates = 0
    private var appUpdates = 0
    private var uninstalls = 0
    private var confirms = 0
    private var updateInstead = 0
    private var dismisses = 0

    private fun known(extension: ExtensionState, version: String? = "0.2.0", untested: Boolean = false, stVersion: String? = "1.19.1") =
        ProtectionStatus.Known(Protection(extension, extensionVersion = version, untestedServer = untested, stVersion = stVersion))

    private fun show(status: ProtectionStatus, dialog: ExtensionDialog? = null) =
        show(ProtectionUiState(status = status, actions = protectionActions(status), dialog = dialog))

    private fun show(uiState: ProtectionUiState) {
        composeRule.setContent {
            TravelingTavernTheme {
                ProtectionContent(
                    uiState = uiState,
                    onBack = { back++ },
                    onInstall = { installs++ },
                    onUpdate = { updates++ },
                    onGetAppUpdate = { appUpdates++ },
                    onUninstall = { uninstalls++ },
                    onConfirm = { confirms++ },
                    onUpdateInstead = { updateInstead++ },
                    onDismissDialog = { dismisses++ }
                )
            }
        }
    }

    private fun assertNoActions() {
        listOf(R.string.protection_install, R.string.protection_update, R.string.protection_get_app_update, R.string.protection_uninstall)
            .forEach { composeRule.onNodeWithText(string(it)).assertDoesNotExist() }
    }

    @Test
    fun sillyTavernNotLoaded_saysSoWithNoButtons() {
        val status = known(ExtensionState.UpdateAvailable)
        show(ProtectionUiState(status = status, actions = ProtectionActions(primary = null, uninstall = false), sillyTavernUnavailable = true))

        composeRule.onNodeWithText(string(R.string.settings_unavailable)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_checking)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_update_available)).assertDoesNotExist()
        assertNoActions()
    }

    @Test
    fun titleExplanationAndBack() {
        show(known(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.protection_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_explanation_lease)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_explanation_extension)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.protection_back)).performClick()
        assertEquals(1, back)
    }

    @Test
    fun checkingShowsNoActions() {
        show(ProtectionStatus.Checking)

        composeRule.onNodeWithText(string(R.string.protection_checking)).assertIsDisplayed()
        assertNoActions()
    }

    @Test
    fun turnedOffPointsToTheBanner() {
        show(ProtectionStatus.Off(untilRestart = false))

        composeRule.onNodeWithText(string(R.string.protection_page_off)).assertIsDisplayed()
        assertNoActions()
    }

    @Test
    fun continueWithoutProtectionIsOffUntilRestart() {
        show(ProtectionStatus.Off(untilRestart = true))

        composeRule.onNodeWithText(string(R.string.protection_page_off_until_restart)).assertIsDisplayed()
        assertNoActions()
    }

    @Test
    fun notInstalledOffersOnlyInstall() {
        show(known(ExtensionState.NotInstalled, version = null))

        composeRule.onNodeWithText(string(R.string.protection_not_installed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_uninstall)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_install)).performClick()
        assertEquals(1, installs)
    }

    @Test
    fun olderExtensionOffersUpdateAndUninstall() {
        show(known(ExtensionState.UpdateAvailable, version = "0.1.0"))

        composeRule.onNodeWithText(string(R.string.protection_update_available)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_extension_version, "0.1.0")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_update)).performClick()
        composeRule.onNodeWithText(string(R.string.protection_uninstall)).performClick()
        assertEquals(1, updates)
        assertEquals(1, uninstalls)
    }

    @Test
    fun newerExtensionLinksToTheAppReleaseAndOffersUninstall() {
        show(known(ExtensionState.AppUpdateNeeded))

        composeRule.onNodeWithText(string(R.string.protection_update_app)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_get_app_update)).performClick()
        composeRule.onNodeWithText(string(R.string.protection_uninstall)).assertIsDisplayed()
        assertEquals(1, appUpdates)
    }

    @Test
    fun onShowsTheVersionAndOnlyUninstall() {
        show(known(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.protection_on)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_extension_version, "0.2.0")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_install)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_update)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.protection_uninstall)).performClick()
        assertEquals(1, uninstalls)
    }

    @Test
    fun noReportedVersionLeavesTheVersionOut() {
        show(known(ExtensionState.Installed, version = null))

        // The line's words without a number: no version line, whatever it would say.
        composeRule.onNodeWithText(string(R.string.protection_extension_version, ""), substring = true).assertDoesNotExist()
    }

    @Test
    fun untestedServerNamesTheVersion() {
        show(known(ExtensionState.Installed, untested = true, stVersion = "1.20.0"))

        composeRule.onNodeWithText(string(R.string.protection_untested, "1.20.0")).assertIsDisplayed()
    }

    @Test
    fun uninstallConfirmationConfirms() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.ConfirmUninstall)

        composeRule.onNodeWithText(string(R.string.protection_confirm_uninstall_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_confirm_uninstall_text)).assertIsDisplayed()
        // The dialog's Uninstall: the page's own Uninstall button sits under the dialog.
        composeRule.onAllNodesWithText(string(R.string.protection_uninstall)).onLast().performClick()
        assertEquals(1, confirms)
        assertEquals(0, dismisses)
    }

    @Test
    fun uninstallConfirmationCancelRunsNothing() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.ConfirmUninstall)

        composeRule.onNodeWithText(string(R.string.protection_cancel)).performClick()
        assertEquals(1, dismisses)
        assertEquals(0, confirms)
    }

    @Test
    fun uninstallWorkingShowsItsText() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.Working(ExtensionWork.Uninstall))

        composeRule.onNodeWithText(string(R.string.protection_uninstalling)).assertIsDisplayed()
    }

    @Test
    fun uninstallResults() {
        show(known(ExtensionState.NotInstalled, version = null), dialog = ExtensionDialog.Done(ExtensionOutcome.Uninstalled))
        composeRule.onNodeWithText(string(R.string.protection_uninstalled_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_uninstalled_text)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_ok)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun uninstallNotFoundExplainsAllUsers() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.Done(ExtensionOutcome.UninstallNotFound))

        composeRule.onNodeWithText(string(R.string.protection_uninstall_not_found)).assertIsDisplayed()
    }

    @Test
    fun uninstallFailureSaysWhereToFinish() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.Done(ExtensionOutcome.UninstallFailed))

        composeRule.onNodeWithText(string(R.string.protection_uninstall_failed_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_uninstall_failed_text)).assertIsDisplayed()
    }

    @Test
    fun installConfirmationRunsOrCancels() {
        show(known(ExtensionState.NotInstalled, version = null), dialog = ExtensionDialog.ConfirmInstall)

        composeRule.onNodeWithText(string(R.string.protection_confirm_install_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_cancel)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun installedResultAsksToReloadOtherDevices() {
        show(known(ExtensionState.Installed), dialog = ExtensionDialog.Done(ExtensionOutcome.Installed))

        composeRule.onNodeWithText(string(R.string.protection_reload_other_devices)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.protection_ok)).performClick()
        assertEquals(1, dismisses)
    }

    @Test
    fun installFailureShowsTheRepoAddress() {
        show(known(ExtensionState.NotInstalled, version = null), dialog = ExtensionDialog.Done(ExtensionOutcome.InstallFailed))

        composeRule.onNodeWithText(ProjectLinks.EXTENSION_REPO_URL).assertIsDisplayed()
    }

    @Test
    fun updateFailureIsPlainText() {
        show(known(ExtensionState.UpdateAvailable), dialog = ExtensionDialog.Done(ExtensionOutcome.UpdateFailed))

        composeRule.onNodeWithText(string(R.string.protection_update_failed_text)).assertIsDisplayed()
        composeRule.onNodeWithText(ProjectLinks.EXTENSION_REPO_URL).assertDoesNotExist()
    }

    @Test
    fun alreadyInstalledOffersUpdate() {
        show(known(ExtensionState.NotInstalled, version = null), dialog = ExtensionDialog.Done(ExtensionOutcome.AlreadyInstalled))

        composeRule.onNodeWithText(string(R.string.protection_already_installed_title)).assertIsDisplayed()
        // The dialog's Update: the page offers Install here, not Update, so this is the only one.
        composeRule.onNodeWithText(string(R.string.protection_update)).performClick()
        assertEquals(1, updateInstead)
    }
}
