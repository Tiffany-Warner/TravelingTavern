package com.tiffles.travelingtavern.data.remote

/**
 * Request tag: [BasicAuthInterceptor] must not add the saved login. The connection test sends
 * exactly the login typed on Connect, so a test with the login switched off can't pass on the
 * saved login and then save without it (1.8 Change server).
 */
object SkipSavedAuth
