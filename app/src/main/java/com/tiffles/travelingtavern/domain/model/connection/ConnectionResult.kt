package com.tiffles.travelingtavern.domain.model.connection

/** Outcome of testing a candidate server address. */
sealed class ConnectionResult {
    data object Success : ConnectionResult()
    data object Unreachable : ConnectionResult()

    /** Not reached, and Android's permission for the phone's own network, where the address is, is missing. */
    data object LocalNetworkBlocked : ConnectionResult()
    data object AuthRequired : ConnectionResult()
    data object AuthFailed : ConnectionResult()
    data object NotSillyTavern : ConnectionResult()
    data object InvalidUrl : ConnectionResult()

    /**
     * The server refused because of too many failed logins. Even the right password is refused
     * until the wait is over.
     */
    data object TooManyAttempts : ConnectionResult()
}
