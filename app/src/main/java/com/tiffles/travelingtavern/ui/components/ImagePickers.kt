package com.tiffles.travelingtavern.ui.components

import android.content.ActivityNotFoundException
import android.net.Uri
import android.util.Log
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

/**
 * Two ways to pick one image, both handing its content URI to the same callback:
 * [choosePhoto] opens Android's photo picker (photos and screenshots), [browseFiles] the system
 * file browser (`ACTION_OPEN_DOCUMENT`, images only), for pictures in Downloads, Documents or
 * any other folder. Neither needs a permission; the app gets read access to the one picked file.
 */
class ImagePickers internal constructor(
    private val photoPicker: ManagedActivityResultLauncher<PickVisualMediaRequest, Uri?>,
    private val fileBrowser: ManagedActivityResultLauncher<Array<String>, Uri?>
) {
    fun choosePhoto() = launchPicker { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    fun browseFiles() = launchPicker { fileBrowser.launch(arrayOf(IMAGE_TYPES)) }

    private companion object {
        const val IMAGE_TYPES = "image/*"
    }
}

private const val TAG = "ImagePickers"

/** A device without the system picker or file browser just does nothing, instead of crashing. */
private fun launchPicker(start: () -> Unit) {
    try {
        start()
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "No app to pick a file with", e)
    }
}

/** Remembers [ImagePickers] whose picked image (a content URI string) goes to [onPicked]; a cancel calls nothing. */
@Composable
fun rememberImagePickers(onPicked: (String) -> Unit): ImagePickers {
    val callback by rememberUpdatedState(onPicked)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) callback(uri.toString())
    }
    val fileBrowser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) callback(uri.toString())
    }
    return remember(photoPicker, fileBrowser) { ImagePickers(photoPicker, fileBrowser) }
}

/**
 * Remembers what opens the system file browser for one file of any type, a character card; its content
 * URI goes to [onPicked], a cancel calls nothing. Cards come as several kinds, some without a type of
 * their own on Android, so the file's name decides later.
 */
@Composable
fun rememberCardFilePicker(onPicked: (String) -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onPicked)
    val browser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) callback(uri.toString())
    }
    return remember(browser) { { launchPicker { browser.launch(arrayOf("*/*")) } } }
}
