package com.tiffles.travelingtavern.ui.session.protection

import com.tiffles.travelingtavern.domain.model.session.ExtensionOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Which extension call is running. */
enum class ExtensionWork { Install, Update, Uninstall }

/** The extension install / update (A8) or uninstall (1.8b S9) dialog on view. */
sealed interface ExtensionDialog {
    data object ConfirmInstall : ExtensionDialog

    data object ConfirmUpdate : ExtensionDialog

    /** Asked every time, no "don't ask again" (S9). */
    data object ConfirmUninstall : ExtensionDialog

    /** The call is running; the dialog can't be dismissed. */
    data class Working(val work: ExtensionWork) : ExtensionDialog

    /** How it ended. Never [ExtensionOutcome.Refused]: the pre-check's own handling shows that. */
    data class Done(val outcome: ExtensionOutcome) : ExtensionDialog
}

/**
 * The install / update / uninstall flow shared by the Overwrite protection page and the one-time
 * dialog (A8, 1.8b S9): confirmation → call → result. Each call runs only from a tap, never
 * retried. [uninstall] null: this caller offers no Uninstall (the one-time dialog). Main thread.
 */
class ExtensionActions(
    private val scope: CoroutineScope,
    private val install: suspend () -> ExtensionOutcome,
    private val update: suspend () -> ExtensionOutcome,
    private val uninstall: (suspend () -> ExtensionOutcome)? = null
) {
    private val _dialog = MutableStateFlow<ExtensionDialog?>(null)
    val dialog: StateFlow<ExtensionDialog?> = _dialog.asStateFlow()

    fun askInstall() = ask(ExtensionDialog.ConfirmInstall)

    fun askUpdate() = ask(ExtensionDialog.ConfirmUpdate)

    fun askUninstall() {
        if (uninstall != null) ask(ExtensionDialog.ConfirmUninstall)
    }

    /** The confirmation's button: runs what it asked about. */
    fun confirm() {
        when (_dialog.value) {
            ExtensionDialog.ConfirmInstall -> runInstall()
            ExtensionDialog.ConfirmUpdate -> runUpdate()
            ExtensionDialog.ConfirmUninstall -> uninstall?.let { run(ExtensionWork.Uninstall, it) }
            else -> Unit
        }
    }

    /** Install without a second confirmation: the one-time dialog already asked. */
    fun runInstall() = run(ExtensionWork.Install, install)

    /** Update without a second confirmation: "Already installed" offers it as its button. */
    fun runUpdate() = run(ExtensionWork.Update, update)

    /** Closes the dialog, except while the call runs. */
    fun dismiss() {
        if (_dialog.value !is ExtensionDialog.Working) _dialog.value = null
    }

    private fun ask(dialog: ExtensionDialog) {
        if (_dialog.value !is ExtensionDialog.Working) _dialog.value = dialog
    }

    private fun run(work: ExtensionWork, call: suspend () -> ExtensionOutcome) {
        if (_dialog.value is ExtensionDialog.Working) return
        _dialog.value = ExtensionDialog.Working(work)
        scope.launch {
            val outcome = call()
            _dialog.value = if (outcome == ExtensionOutcome.Refused) null else ExtensionDialog.Done(outcome)
        }
    }
}
