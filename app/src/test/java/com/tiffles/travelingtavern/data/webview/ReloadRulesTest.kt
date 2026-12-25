package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReloadRulesTest {

    private fun loadsAgain(address: Boolean = false, login: Boolean = false, error: PageError? = null) =
        loadsAgainOnSettingsWrite(addressChanged = address, loginChanged = login, error = error)

    @Test
    fun `a write that has nothing to do with the server never loads the page again`() {
        assertFalse(loadsAgain())
        assertFalse(loadsAgain(error = PageError.NotStarted))
        assertFalse(loadsAgain(error = PageError.AuthFailed))
    }

    @Test
    fun `a new address always does`() {
        assertTrue(loadsAgain(address = true))
        assertTrue(loadsAgain(address = true, error = PageError.SignInRequired))
    }

    @Test
    fun `a new login loads an error page again, but not a page the user may be typing in`() {
        assertTrue(loadsAgain(login = true, error = PageError.AuthFailed))
        assertFalse(loadsAgain(login = true))
        assertFalse(loadsAgain(login = true, error = PageError.SignInRequired))
        assertFalse(loadsAgain(login = true, error = PageError.SetupNeeded))
    }
}
