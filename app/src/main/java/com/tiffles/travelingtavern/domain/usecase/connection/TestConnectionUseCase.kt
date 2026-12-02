package com.tiffles.travelingtavern.domain.usecase.connection

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.normalizeServerUrl
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.repository.ServerPolicy
import javax.inject.Inject

/**
 * Normalizes the typed address, checks this build may use it, then asks the server whether
 * it is SillyTavern.
 */
class TestConnectionUseCase @Inject constructor(
    private val connectionTester: ConnectionTester,
    private val serverPolicy: ServerPolicy,
    private val serverConfig: ServerConfigRepository
) {
    /**
     * [useSavedPassword]: Change server (1.8) with the password left empty tests with the stored
     * password instead, and only for the saved server and username (the repository checks).
     */
    suspend operator fun invoke(
        rawUrl: String,
        username: String?,
        password: String?,
        useSavedPassword: Boolean = false
    ): ConnectionResult {
        val baseUrl = normalizeServerUrl(rawUrl) ?: return ConnectionResult.InvalidUrl
        if (!serverPolicy.allows(baseUrl)) return ConnectionResult.ServerNotAllowed
        val user = username?.takeIf { it.isNotBlank() }
        val typed = password?.takeIf { it.isNotEmpty() }
        val effective = typed ?: if (useSavedPassword && user != null) serverConfig.savedPasswordFor(baseUrl, user) else null
        return connectionTester.test(baseUrl = baseUrl, username = user, password = effective)
    }
}
