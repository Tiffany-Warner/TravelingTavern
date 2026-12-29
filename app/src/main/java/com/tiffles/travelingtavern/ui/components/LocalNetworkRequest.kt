package com.tiffles.travelingtavern.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * What an "Allow access" button does: asks for Android's local network permission, or opens the app's page in the
 * phone's settings once Android no longer shows the question. [onAllowed] runs when the user allowed it, in
 * either place.
 */
@Composable
fun rememberLocalNetworkRequest(onAllowed: () -> Unit): () -> Unit {
    // The permission is new in Android 17. Older versions never need it, so nothing asks there.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) return onAllowed
    val context = LocalContext.current
    val activity = LocalActivity.current
    val allowed by rememberUpdatedState(onAllowed)
    var inSettings by rememberSaveable { mutableStateOf(false) }

    fun mayAskAgain() = activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK) == true
    var couldAsk by rememberSaveable { mutableStateOf(false) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        when {
            isGranted -> allowed()
            // Refused just now: the button stays, and can ask once more.
            couldAsk || mayAskAgain() -> Unit
            else -> {
                inSettings = true
                context.openAppSettings()
            }
        }
    }
    // Not ON_RESUME: closing the question resumes the app too, before the settings open.
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        if (!inSettings) return@LifecycleEventEffect
        inSettings = false
        val isGranted = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED
        if (isGranted) allowed()
    }
    return {
        couldAsk = mayAskAgain()
        question.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
}
