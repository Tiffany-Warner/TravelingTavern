package com.tiffles.travelingtavern.ui.session.protection

import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 1.8b S5 and S8: the protection page's actions per status, and its dialog under the scrim. */
class ProtectionUiStateTest {

    private val holder = LeaseStatus.Holder(busy = false, connected = true)

    private fun known(extension: ExtensionState) = ProtectionStatus.Known(
        Protection(extension, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
    )

    @Test
    fun `each status has its actions`() {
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
    fun `a holder page shows the status, its actions and the dialog`() {
        val state = protectionUiState(known(ExtensionState.Installed), ExtensionDialog.ConfirmUninstall, holder)

        assertEquals(known(ExtensionState.Installed), state.status)
        assertEquals(ProtectionActions(primary = null, uninstall = true), state.actions)
        assertEquals(ExtensionDialog.ConfirmUninstall, state.dialog)
    }

    @Test
    fun `the dialog hides under the scrim, the status stays`() {
        listOf(LeaseStatus.Parked(ParkReason.Lost), LeaseStatus.VersionMismatch(), LeaseStatus.NoDocumentStart).forEach {
            val state = protectionUiState(known(ExtensionState.Installed), ExtensionDialog.ConfirmUninstall, it)

            assertEquals(known(ExtensionState.Installed), state.status)
            assertNull(it.toString(), state.dialog)
        }
    }
}
