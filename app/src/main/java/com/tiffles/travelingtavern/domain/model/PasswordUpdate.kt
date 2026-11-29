package com.tiffles.travelingtavern.domain.model

/** What saving the server does with the stored password (1.8 Change server). */
sealed interface PasswordUpdate {

    /**
     * Keep the stored password. Only honored while the address stays on the saved server and a
     * username is saved; otherwise the stored password is cleared, so it never follows the user
     * to another machine.
     */
    data object Keep : PasswordUpdate

    /** Store [password] instead. */
    class Replace(val password: String) : PasswordUpdate {
        override fun equals(other: Any?) = other is Replace && other.password == password

        override fun hashCode() = password.hashCode()

        /** Never prints the password (logs, test failures). */
        override fun toString() = "Replace(password=•••)"
    }

    /** Remove the stored password. */
    data object Clear : PasswordUpdate
}
