package com.tiffles.travelingtavern.data.remote

/**
 * Marks a request so [BasicAuthInterceptor] doesn't add the saved login. The connection test uses
 * it so it tests only the login typed on Connect: a test with the login switched off can't pass on
 * the saved login and then save without it.
 */
object SkipSavedAuth
