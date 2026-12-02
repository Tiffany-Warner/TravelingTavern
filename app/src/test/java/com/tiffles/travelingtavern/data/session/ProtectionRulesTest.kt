package com.tiffles.travelingtavern.data.session

import com.tiffles.travelingtavern.data.bridge.BridgeMessage
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.LeaseStatus
import com.tiffles.travelingtavern.domain.model.session.ParkReason
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A8 and 1.8b S7: the Overwrite protection status and the one-time dialog, from `leaseInfo`. */
class ProtectionRulesTest {

    private fun info(extensionLeaseVersion: Int?, untested: Boolean = false, stVersion: String? = "1.19.1") =
        BridgeMessage.LeaseInfo(
            leaseVersion = 2,
            extensionVersion = extensionLeaseVersion?.let { "0.2.0" },
            extensionLeaseVersion = extensionLeaseVersion,
            stVersion = stVersion,
            untestedServer = untested
        )

    private fun protection(info: BridgeMessage.LeaseInfo) = toProtection(info, bridgeReady = true, appLeaseVersion = 2)

    @Test
    fun `each leaseInfo case maps to its row`() {
        assertEquals(ExtensionState.NotInstalled, protection(info(null))?.extension)
        assertEquals(ExtensionState.UpdateAvailable, protection(info(1))?.extension)
        assertEquals(ExtensionState.AppUpdateNeeded, protection(info(3))?.extension)
        assertEquals(ExtensionState.Installed, protection(info(2))?.extension)
    }

    @Test
    fun `untested server carries the SillyTavern version`() {
        val row = protection(info(2, untested = true, stVersion = "1.20.0"))

        assertEquals(
            Protection(ExtensionState.Installed, extensionVersion = "0.2.0", untestedServer = true, stVersion = "1.20.0"),
            row
        )
    }

    @Test
    fun `not known before leaseInfo or before the bridge is ready`() {
        assertNull(toProtection(null, bridgeReady = true, appLeaseVersion = 2))
        // Before APP_READY, "no extension" may only mean it hasn't announced itself yet (D37).
        assertNull(toProtection(info(null), bridgeReady = false, appLeaseVersion = 2))
    }

    @Test
    fun `the extension's own version is carried, null when leaseInfo has none`() {
        assertEquals("0.2.0", protection(info(2))?.extensionVersion)
        assertNull(protection(info(2).copy(extensionVersion = null))?.extensionVersion)
        assertNull(protection(info(null))?.extensionVersion)
    }

    private val notInstalled =
        Protection(ExtensionState.NotInstalled, extensionVersion = null, untestedServer = false, stVersion = "1.19.1")
    private val holder = LeaseStatus.Holder(busy = false, connected = true)

    @Test
    fun `prompt is due on a holder page with no extension, once`() {
        assertTrue(isExtensionPromptDue(notInstalled, holder, unprotected = false, shown = false))
        assertFalse(isExtensionPromptDue(notInstalled, holder, unprotected = false, shown = true))
    }

    @Test
    fun `no prompt when an extension is reported or nothing is known yet`() {
        ExtensionState.entries.filter { it != ExtensionState.NotInstalled }.forEach {
            assertFalse(isExtensionPromptDue(notInstalled.copy(extension = it), holder, unprotected = false, shown = false))
        }
        assertFalse(isExtensionPromptDue(null, holder, unprotected = false, shown = false))
    }

    @Test
    fun `no prompt over the scrim, restart, no document start, unprotected or before a report`() {
        listOf(
            LeaseStatus.Parked(ParkReason.Held),
            LeaseStatus.VersionMismatch(),
            LeaseStatus.NoDocumentStart,
            LeaseStatus.Unprotected,
            LeaseStatus.NotReported
        ).forEach { assertFalse(it.toString(), isExtensionPromptDue(notInstalled, it, unprotected = false, shown = false)) }
        assertFalse(isExtensionPromptDue(notInstalled, holder, unprotected = true, shown = false))
    }

    private val installed = notInstalled.copy(extension = ExtensionState.Installed, extensionVersion = "0.2.0")

    @Test
    fun `status is checking while protection isn't known`() {
        assertEquals(ProtectionStatus.Checking, toProtectionStatus(null, holder, unprotected = false))
    }

    @Test
    fun `status carries the known protection`() {
        assertEquals(ProtectionStatus.Known(installed), toProtectionStatus(installed, holder, unprotected = false))
        assertEquals(ProtectionStatus.Known(notInstalled), toProtectionStatus(notInstalled, holder, unprotected = false))
    }

    @Test
    fun `turned off in this page wins over the extension state, and over not known yet`() {
        val off = ProtectionStatus.Off(untilRestart = false)
        assertEquals(off, toProtectionStatus(installed, LeaseStatus.Off, unprotected = false))
        assertEquals(off, toProtectionStatus(notInstalled, LeaseStatus.Off, unprotected = false))
        assertEquals(off, toProtectionStatus(null, LeaseStatus.Off, unprotected = false))
        // Continue without protection, then the extension's lease loaded and was turned off: its banner has the button.
        assertEquals(off, toProtectionStatus(installed, LeaseStatus.Off, unprotected = true))
    }

    @Test
    fun `continue without protection is off until the app restarts, even with no leaseInfo`() {
        val off = ProtectionStatus.Off(untilRestart = true)
        assertEquals(off, toProtectionStatus(installed, LeaseStatus.Unprotected, unprotected = true))
        // Loaded without the lease: no leaseInfo ever comes (spec decision 7: "Off on this phone" wins).
        assertEquals(off, toProtectionStatus(null, LeaseStatus.Unprotected, unprotected = true))
    }
}
