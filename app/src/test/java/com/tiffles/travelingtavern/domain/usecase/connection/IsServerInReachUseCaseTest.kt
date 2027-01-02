package com.tiffles.travelingtavern.domain.usecase.connection

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class IsServerInReachUseCaseTest {

    private val address = "http://192.0.2.1:8000"
    private val tester: ConnectionTester = mockk()
    private val servers: ServerConfigRepository = mockk {
        every { observe() } returns flowOf(ServerConfig(address, "user", hasPassword = true))
        coEvery { savedPasswordFor(address, "user") } returns "pass"
    }
    private val isInReach = IsServerInReachUseCase(servers, TestConnectionUseCase(tester, servers))

    @Test
    fun `any answer from the server counts as in reach, and the saved login is used`() = runTest {
        mapOf(
            ConnectionResult.Success to true, ConnectionResult.AuthFailed to true, ConnectionResult.NotSillyTavern to true,
            ConnectionResult.Unreachable to false
        ).forEach { (answer, expected) ->
            coEvery { tester.test(address, "user", "pass") } returns answer
            assertEquals(expected, isInReach())
        }
    }

    @Test
    fun `without a saved server nothing is in reach`() = runTest {
        every { servers.observe() } returns flowOf(null)
        assertFalse(isInReach())
    }
}
