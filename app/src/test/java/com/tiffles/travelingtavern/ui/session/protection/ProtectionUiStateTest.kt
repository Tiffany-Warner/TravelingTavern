package com.tiffles.travelingtavern.ui.session.protection

import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The protection page's actions per status, and its dialog under the scrim. */
class ProtectionUiStateTest {

    private val holder = LeaseStatus.Holder(busy = false, connected = true)

    private fun known(extension: ExtensionState) = ProtectionStatus.Known(
        Protection(extension, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
    )

    @Test
    fun `each state of the protection offers its own buttons`() {
        val cases = mapOf(
            ProtectionStatus.Checking to ProtectionActions(primary = null, uninstall = false),
            ProtectionStatus.Off(untilRestart = false) to ProtectionActions(primary = null, uninstall = false),
            ProtectionStatus.Off(untilRestart = true) to ProtectionActions(primary = null, uninstall = false),
            known(ExtensionState.NotInstalled) to ProtectionActions(primary = PrimaryAction.Install, uninstall = false),
            known(ExtensionState.UpdateAvailable) to ProtectionActions(primary = PrimaryAction.Update, uninstall = true),
            known(ExtensionState.AppUpdateNeeded) to ProtectionActions(primary = PrimaryAction.GetAppUpdate, uninstall = true),
            known(ExtensionState.Installed) to ProtectionActions(primary = null, uninstall = true)
        )

        cases.forEach { (status, actions) -> assertEquals(status.toString(), actions, protectionActions(status)) }
    }

    @Test
    fun `under a page error SillyTavern isn't loaded and there are no actions`() {
        listOf(PageError.Unreachable, PageError.SignInRequired, PageError.NotStarted).forEach { error ->
            val state = protectionUiState(known(ExtensionState.UpdateAvailable), null, holder, PageState.Error(error))

            assertTrue(error.toString(), state.sillyTavernUnavailable)
            assertEquals(ProtectionActions(primary = null, uninstall = false), state.actions)
        }
    }

    @Test
    fun `a loading or ready page shows the status as usual`() {
        listOf(PageState.Loading, PageState.Ready).forEach { page ->
            val state = protectionUiState(known(ExtensionState.UpdateAvailable), null, holder, page)

            assertFalse(page.toString(), state.sillyTavernUnavailable)
            assertEquals(ProtectionActions(primary = PrimaryAction.Update, uninstall = true), state.actions)
        }
    }

    @Test
    fun `a holder page shows the status, its actions and the dialog`() {
        val state = protectionUiState(known(ExtensionState.Installed), ExtensionDialog.ConfirmUninstall, holder)

        assertEquals(known(ExtensionState.Installed), state.status)
        assertEquals(ProtectionActions(primary = null, uninstall = true), state.actions)
        assertEquals(ExtensionDialog.ConfirmUninstall, state.dialog)
    }

    @Test
    fun `an open dialog isn't shown while the app is covered, and the status still is`() {
        listOf(LeaseStatus.Parked(ParkReason.Lost), LeaseStatus.VersionMismatch(), LeaseStatus.NoDocumentStart).forEach {
            val state = protectionUiState(known(ExtensionState.Installed), ExtensionDialog.ConfirmUninstall, it)

            assertEquals(known(ExtensionState.Installed), state.status)
            assertNull(it.toString(), state.dialog)
        }
    }
}
