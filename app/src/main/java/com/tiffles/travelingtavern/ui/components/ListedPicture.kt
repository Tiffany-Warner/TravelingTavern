package com.tiffles.travelingtavern.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.tiffles.travelingtavern.R

/**
 * One of a list of pictures from SillyTavern, at [url]: fills its place, cropped from its top. An icon when it can't be loaded; it is
 * tried again when [reads], how often the list was read, changes. [onShown]: it has loaded. The caller says to TalkBack what it is.
 */
@Composable
fun ListedPicture(url: String, reads: Int, modifier: Modifier = Modifier, onShown: () -> Unit = {}) {
    var tries by remember(url) { mutableIntStateOf(0) }
    var isFailed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(reads) {
        if (isFailed) {
            isFailed = false
            tries++
        }
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (isFailed) {
            Icon(painterResource(R.drawable.ic_broken_image), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AsyncImage(
            model = ImageRequest.Builder(LocalContext.current).data(url).memoryCacheKeyExtra("try", "$tries").build(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            alignment = Alignment.TopCenter,
            onSuccess = {
                isFailed = false
                onShown()
            },
            onError = { isFailed = true },
            modifier = Modifier.fillMaxSize()
        )
    }
}
