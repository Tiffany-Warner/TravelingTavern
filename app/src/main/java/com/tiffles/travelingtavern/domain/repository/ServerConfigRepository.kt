package com.tiffles.travelingtavern.domain.repository

import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import kotlinx.coroutines.flow.Flow

interface ServerConfigRepository {
    /** Emits the saved server, or null when none is configured. */
    fun observe(): Flow<ServerConfig?>

    /**
     * Saves the server at [baseUrl] (normalized) with [username] (null: no login), and does
     * [password] with the stored password (see [PasswordUpdate.Keep] for when keeping clears).
     */
    suspend fun save(baseUrl: String, username: String?, password: PasswordUpdate)

    /**
     * The stored password, only when [baseUrl] (normalized) is the saved server and [username]
     * the saved username; null otherwise. For testing a connection with a password the user left
     * empty, never for display.
     */
    suspend fun savedPasswordFor(baseUrl: String, username: String): String?

    suspend fun clear()
}
