package com.tiffles.travelingtavern.data.webview

import com.tiffles.travelingtavern.domain.model.PageError

/**
 * Whether a write to the settings store starts the page over: only for another address, or for another
 * login while the page shows an [error]. Every write is reported, also one that has nothing to do with
 * the server, such as picking the app's colors. SillyTavern's sign-in page and its welcome popup never
 * load again for a login: the user may be typing there in full SillyTavern.
 */
internal fun loadsAgainOnSettingsWrite(addressChanged: Boolean, loginChanged: Boolean, error: PageError?): Boolean =
    addressChanged || loginChanged && error != null && error != PageError.SignInRequired && error != PageError.SetupNeeded
