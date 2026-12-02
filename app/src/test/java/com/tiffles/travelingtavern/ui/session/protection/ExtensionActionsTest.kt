package com.tiffles.travelingtavern.ui.session.protection

import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A8 and 1.8b S9: confirmation → call → result, shared by the protection page and the one-time dialog. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExtensionActionsTest {

    private var installs = 0
    private var updates = 0
    private var installOutcome = ExtensionOutcome.Installed
    private var updateOutcome = ExtensionOutcome.Updated
    private var uninstalls = 0
    private var uninstallOutcome = ExtensionOutcome.Uninstalled

    private fun TestScope.actions(gate: CompletableDeferred<Unit>? = null) = ExtensionActions(
        scope = backgroundScope,
        install = { gate?.await(); installs++; installOutcome },
        update = { updates++; updateOutcome },
        uninstall = { uninstalls++; uninstallOutcome }
    )

    @Test
    fun `install asks first, then runs on confirm and shows the result`() = runTest {
        val actions = actions()

        actions.askInstall()
        assertEquals(ExtensionDialog.ConfirmInstall, actions.dialog.value)
        assertEquals(0, installs)

        actions.confirm()
        runCurrent()
        assertEquals(1, installs)
        assertEquals(ExtensionDialog.Done(ExtensionOutcome.Installed), actions.dialog.value)
    }

    @Test
    fun `cancelling the confirmation runs nothing`() = runTest {
        val actions = actions()

        actions.askUpdate()
        actions.dismiss()
        runCurrent()

        assertNull(actions.dialog.value)
        assertEquals(0, updates)
    }

    @Test
    fun `while working the dialog can't be dismissed or started again`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val actions = actions(gate)

        actions.runInstall()
        runCurrent()
        assertEquals(ExtensionDialog.Working(ExtensionWork.Install), actions.dialog.value)

        actions.dismiss()
        actions.runInstall()
        actions.askUpdate()
        assertEquals(ExtensionDialog.Working(ExtensionWork.Install), actions.dialog.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals(1, installs)
    }

    @Test
    fun `refused by the pre-check closes the dialog`() = runTest {
        installOutcome = ExtensionOutcome.Refused
        val actions = actions()

        actions.runInstall()
        runCurrent()

        assertNull(actions.dialog.value)
    }

    @Test
    fun `already installed offers Update, which runs without another confirmation`() = runTest {
        installOutcome = ExtensionOutcome.AlreadyInstalled
        updateOutcome = ExtensionOutcome.UpToDate
        val actions = actions()

        actions.runInstall()
        runCurrent()
        assertEquals(ExtensionDialog.Done(ExtensionOutcome.AlreadyInstalled), actions.dialog.value)

        actions.runUpdate()
        runCurrent()
        assertEquals(1, updates)
        assertEquals(ExtensionDialog.Done(ExtensionOutcome.UpToDate), actions.dialog.value)
    }

    @Test
    fun `uninstall always asks first, then runs on confirm and shows the result`() = runTest {
        val actions = actions()

        actions.askUninstall()
        assertEquals(ExtensionDialog.ConfirmUninstall, actions.dialog.value)
        assertEquals(0, uninstalls)

        actions.confirm()
        runCurrent()
        assertEquals(1, uninstalls)
        assertEquals(ExtensionDialog.Done(ExtensionOutcome.Uninstalled), actions.dialog.value)
    }

    @Test
    fun `cancelling the uninstall confirmation runs nothing`() = runTest {
        val actions = actions()

        actions.askUninstall()
        actions.dismiss()
        runCurrent()

        assertNull(actions.dialog.value)
        assertEquals(0, uninstalls)
    }

    @Test
    fun `uninstall shows its own working state, then 404 and failures as results`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val actions = ExtensionActions(
            scope = backgroundScope,
            install = { installOutcome },
            update = { updateOutcome },
            uninstall = { gate.await(); uninstallOutcome }
        )
        uninstallOutcome = ExtensionOutcome.UninstallNotFound

        actions.askUninstall()
        actions.confirm()
        runCurrent()
        assertEquals(ExtensionDialog.Working(ExtensionWork.Uninstall), actions.dialog.value)

        gate.complete(Unit)
        runCurrent()
        assertEquals(ExtensionDialog.Done(ExtensionOutcome.UninstallNotFound), actions.dialog.value)
    }

    @Test
    fun `uninstall refused by the pre-check closes the dialog`() = runTest {
        uninstallOutcome = ExtensionOutcome.Refused
        val actions = actions()

        actions.askUninstall()
        actions.confirm()
        runCurrent()

        assertNull(actions.dialog.value)
    }

    @Test
    fun `without an uninstall action, asking for one shows nothing`() = runTest {
        val actions = ExtensionActions(backgroundScope, { installOutcome }, { updateOutcome })

        actions.askUninstall()

        assertNull(actions.dialog.value)
    }
}
