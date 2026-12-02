package com.tiffles.travelingtavern.data.repository

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.tiffles.travelingtavern.data.settings.CredentialCipher
import com.tiffles.travelingtavern.data.settings.ServerCredentials
import com.tiffles.travelingtavern.domain.model.connection.PasswordUpdate
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 1.8 Change server: what a save does with the stored password (spec decision 3). */
class ServerConfigRepositoryImplTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val cipher: CredentialCipher = mockk {
        every { encrypt(any()) } answers { "enc:" + firstArg<String>() }
        every { decrypt(any()) } answers { firstArg<String>().removePrefix("enc:") }
    }

    private fun TestScope.repository() = ServerConfigRepositoryImpl(
        dataStore = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            folder.newFile("settings.preferences_pb").also { it.delete() }
        },
        cipher = cipher
    )

    @Test
    fun `replace stores the new password`() = runTest {
        val repository = repository()

        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        assertEquals(ServerCredentials("user", "pass"), repository.credentials())
        assertTrue(repository.observe().first()!!.hasPassword)
    }

    @Test
    fun `keep on the same server keeps the stored password`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        repository.save(SERVER, "user", PasswordUpdate.Keep)

        assertEquals(ServerCredentials("user", "pass"), repository.credentials())
    }

    @Test
    fun `keep on a different server clears the stored password`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        repository.save(OTHER_SERVER, "user", PasswordUpdate.Keep)

        val saved = repository.observe().first()!!
        assertEquals(OTHER_SERVER, saved.baseUrl)
        assertFalse(saved.hasPassword)
        assertNull(repository.credentials())
    }

    @Test
    fun `keep without a username clears the stored password`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        repository.save(SERVER, null, PasswordUpdate.Keep)

        assertFalse(repository.observe().first()!!.hasPassword)
    }

    @Test
    fun `keep drops a stored password that can't be decrypted`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))
        every { cipher.decrypt("enc:pass") } returns null

        repository.save(SERVER, "user", PasswordUpdate.Keep)

        assertFalse(repository.observe().first()!!.hasPassword)
    }

    @Test
    fun `keep with another username clears the stored password`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        repository.save(SERVER, "someone", PasswordUpdate.Keep)

        val saved = repository.observe().first()!!
        assertEquals("someone", saved.username)
        assertFalse(saved.hasPassword)
    }

    @Test
    fun `clear removes the stored password`() = runTest {
        val repository = repository()
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        repository.save(SERVER, "user", PasswordUpdate.Clear)

        val saved = repository.observe().first()!!
        assertEquals("user", saved.username)
        assertFalse(saved.hasPassword)
    }

    @Test
    fun `the stored password is only handed out for the saved server`() = runTest {
        val repository = repository()
        assertNull(repository.savedPasswordFor(SERVER, "user"))
        repository.save(SERVER, "user", PasswordUpdate.Replace("pass"))

        assertEquals("pass", repository.savedPasswordFor(SERVER, "user"))
        assertNull(repository.savedPasswordFor(OTHER_SERVER, "user"))
        assertNull(repository.savedPasswordFor(SERVER, "someone"))
    }

    @Test
    fun `a replaced password never shows in toString`() {
        assertFalse(PasswordUpdate.Replace("s3cret").toString().contains("s3cret"))
    }

    private companion object {
        const val SERVER = "http://192.0.2.1:8000"
        const val OTHER_SERVER = "http://192.0.2.2:8000"
    }
}
