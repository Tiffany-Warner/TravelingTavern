package com.tiffles.travelingtavern.ui.components

import android.content.ClipData
import android.util.Log
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import com.tiffles.travelingtavern.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Copies [text], read at the tap; [description] tells TalkBack what it copies. Like Chat's Copy, no notice of its own:
 * Android 13+ shows one. [onResult]: false when Android didn't take the text, which happens with one of about a million
 * characters.
 */
@Composable
fun CopyButton(description: String, text: () -> String, onResult: (Boolean) -> Unit = {}) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    IconButton(onClick = {
        val copied = text()
        scope.launch {
            val isCopied = try {
                clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, copied)))
                true
            } catch (e: RuntimeException) {
                if (e is CancellationException) throw e
                Log.w(TAG, "Couldn't copy ${copied.length} characters: ${e.javaClass.simpleName}")
                false
            }
            onResult(isCopied)
        }
    }) {
        Icon(painterResource(R.drawable.ic_content_copy), contentDescription = description, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private const val TAG = "CopyButton"
