package com.tiffles.travelingtavern.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/** Opens the app's page in the phone's settings, where its permissions are. */
internal fun Context.openAppSettings() =
    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
