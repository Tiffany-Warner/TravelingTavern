package com.tiffles.travelingtavern.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri

/** Opens [url] in the browser; does nothing (logged) when no app can open it. */
fun Context.openInBrowser(url: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.w("ExternalLinks", "No app to open a link", e)
    }
}
