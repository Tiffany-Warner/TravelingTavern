package com.tiffles.travelingtavern.domain.usecase.connection

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.normalizeServerUrl
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import javax.inject.Inject

/** Normalizes the typed address, then asks the server whether it is SillyTavern. */
class TestConnectionUseCase @Inject constructor(
    private val connectionTester: ConnectionTester,
    private val serverConfig: ServerConfigRepository
) {
    /**
     * [useSavedPassword]: Changing the server with the password left empty tests with the stored
     * password instead, and only for the saved server and username (the repository checks).
     */
    suspend operator fun invoke(
        rawUrl: String,
        username: String?,
        password: String?,
        useSavedPassword: Boolean = false
    ): ConnectionResult {
        val baseUrl = normalizeServerUrl(rawUrl) ?: return ConnectionResult.InvalidUrl
        val user = username?.takeIf { it.isNotBlank() }
        val typed = password?.takeIf { it.isNotEmpty() }
        val effective = typed ?: if (useSavedPassword && user != null) serverConfig.savedPasswordFor(baseUrl, user) else null
        return connectionTester.test(baseUrl = baseUrl, username = user, password = effective)
    }
}
