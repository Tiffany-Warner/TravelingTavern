package com.tiffles.travelingtavern.domain.usecase.connection

import com.tiffles.travelingtavern.domain.model.connection.ConnectionResult
import com.tiffles.travelingtavern.domain.repository.ConnectionTester
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.repository.ServerPolicy
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TestConnectionUseCaseTest {

    private val tester: ConnectionTester = mockk()
    private var allowed = true
    private val serverConfig: ServerConfigRepository = mockk {
        coEvery { savedPasswordFor(any(), any()) } returns null
        coEvery { savedPasswordFor("http://192.0.2.1:8000", "user") } returns "saved"
    }
    private val useCase = TestConnectionUseCase(tester, ServerPolicy { allowed }, serverConfig)

    @Test
    fun `invalid url short-circuits without hitting the network`() = runTest {
        val result = useCase(rawUrl = "not a url", username = null, password = null)

        assertEquals(ConnectionResult.InvalidUrl, result)
        coVerify(exactly = 0) { tester.test(any(), any(), any()) }
    }

    @Test
    fun `a server this build doesn't allow is refused without hitting the network`() = runTest {
        allowed = false

        val result = useCase(rawUrl = "192.0.2.2:8000", username = null, password = null)

        assertEquals(ConnectionResult.ServerNotAllowed, result)
        coVerify(exactly = 0) { tester.test(any(), any(), any()) }
    }

    @Test
    fun `normalized url and credentials are passed to the tester`() = runTest {
        coEvery { tester.test("http://192.0.2.1:8000", "user", "pass") } returns ConnectionResult.Success

        val result = useCase(rawUrl = "192.0.2.1:8000/", username = "user", password = "pass")

        assertEquals(ConnectionResult.Success, result)
    }

    @Test
    fun `blank credentials are treated as none`() = runTest {
        coEvery { tester.test("http://desktop", null, null) } returns ConnectionResult.AuthRequired

        val result = useCase(rawUrl = "desktop", username = "   ", password = "")

        assertEquals(ConnectionResult.AuthRequired, result)
    }

    @Test
    fun `an empty password uses the saved one for the saved server`() = runTest {
        coEvery { tester.test("http://192.0.2.1:8000", "user", "saved") } returns ConnectionResult.Success

        val result = useCase(rawUrl = "192.0.2.1:8000", username = "user", password = "", useSavedPassword = true)

        assertEquals(ConnectionResult.Success, result)
    }

    @Test
    fun `a typed password wins over the saved one`() = runTest {
        coEvery { tester.test("http://192.0.2.1:8000", "user", "typed") } returns ConnectionResult.Success

        val result = useCase(rawUrl = "192.0.2.1:8000", username = "user", password = "typed", useSavedPassword = true)

        assertEquals(ConnectionResult.Success, result)
    }

    @Test
    fun `the saved password never goes to another server`() = runTest {
        coEvery { tester.test("http://192.0.2.2:8000", "user", null) } returns ConnectionResult.AuthFailed

        val result = useCase(rawUrl = "192.0.2.2:8000", username = "user", password = "", useSavedPassword = true)

        assertEquals(ConnectionResult.AuthFailed, result)
        coVerify(exactly = 0) { tester.test(any(), any(), "saved") }
    }

    @Test
    fun `without the flag the saved password isn't used`() = runTest {
        coEvery { tester.test("http://192.0.2.1:8000", "user", null) } returns ConnectionResult.AuthFailed

        useCase(rawUrl = "192.0.2.1:8000", username = "user", password = "")

        coVerify(exactly = 0) { serverConfig.savedPasswordFor(any(), any()) }
    }

    @Test
    fun `the saved password never goes with another username`() = runTest {
        coEvery { tester.test("http://192.0.2.1:8000", "someone", null) } returns ConnectionResult.AuthFailed

        useCase(rawUrl = "192.0.2.1:8000", username = "someone", password = "", useSavedPassword = true)

        coVerify(exactly = 0) { tester.test(any(), any(), "saved") }
    }
}
