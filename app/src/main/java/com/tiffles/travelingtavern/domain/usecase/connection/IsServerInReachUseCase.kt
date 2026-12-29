package com.tiffles.travelingtavern.domain.usecase.connection

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Whether the saved server answers at all, whatever it says. One small request, which changes nothing. */
class IsServerInReachUseCase @Inject constructor(
    private val serverConfig: ServerConfigRepository,
    private val testConnection: TestConnectionUseCase
) {
    suspend operator fun invoke(): Boolean {
        val saved = serverConfig.observe().first() ?: return false
        return testConnection(saved.baseUrl, saved.username, password = null, useSavedPassword = true) != ConnectionResult.Unreachable
    }
}
