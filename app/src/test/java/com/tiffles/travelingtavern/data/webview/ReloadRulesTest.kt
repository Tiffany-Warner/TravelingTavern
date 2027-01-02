package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReloadRulesTest {

    private fun loadsAgain(address: Boolean = false, login: Boolean = false, error: PageError? = null) =
        loadsAgainOnSettingsWrite(addressChanged = address, loginChanged = login, error = error)

    @Test
    fun `a saved setting that doesn't concern the server never reloads the page`() {
        assertFalse(loadsAgain())
        assertFalse(loadsAgain(error = PageError.NotStarted))
        assertFalse(loadsAgain(error = PageError.AuthFailed))
    }

    @Test
    fun `a new server address always reloads the page`() {
        assertTrue(loadsAgain(address = true))
        assertTrue(loadsAgain(address = true, error = PageError.SignInRequired))
    }

    @Test
    fun `a new login reloads a page with an error, but not one the user may be typing in`() {
        assertTrue(loadsAgain(login = true, error = PageError.AuthFailed))
        assertFalse(loadsAgain(login = true))
        assertFalse(loadsAgain(login = true, error = PageError.SignInRequired))
        assertFalse(loadsAgain(login = true, error = PageError.SetupNeeded))
    }
}
