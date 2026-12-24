package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.ui.components.FramedPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The character's picture at the card's 2:3 (a placeholder icon until there is one) with a pencil in
 * its corner. The whole picture is the button that opens the Picture sheet ([onChangePicture]). A
 * picked picture shows its framed part ([pictureCrop]); in edit mode [currentPictureUrl] is the
 * card's own picture, shown until a new one is picked.
 */
@Composable
fun CharacterPictureField(
    pictureUri: String?,
    enabled: Boolean,
    onChangePicture: () -> Unit,
    modifier: Modifier = Modifier,
    pictureCrop: PhotoCrop = PhotoCrop.Full,
    currentPictureUrl: String? = null
) {
    val hasPicture = pictureUri != null || currentPictureUrl != null
    val label = stringResource(
        if (hasPicture) R.string.create_character_change_picture else R.string.create_character_picture
    )
    Box(
        modifier = modifier
            .size(PICTURE_WIDTH, PICTURE_WIDTH / CHARACTER_PICTURE_RATIO)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, role = Role.Button, onClick = onChangePicture)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) {
        PictureContent(pictureUri, pictureCrop, currentPictureUrl)
        PencilBadge(modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

/** The framed part of a picked picture, else the card's own picture, else a placeholder icon. */
@Composable
private fun PictureContent(pictureUri: String?, pictureCrop: PhotoCrop, currentPictureUrl: String?) {
    when {
        pictureUri != null -> FramedPicture(
            url = pictureUri,
            crop = pictureCrop,
            frameAspect = CHARACTER_PICTURE_RATIO,
            onLoaded = {},
            modifier = Modifier.fillMaxSize()
        )
        currentPictureUrl != null -> AsyncImage(
            model = currentPictureUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        else -> Icon(
            painterResource(R.drawable.ic_person_outline),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(ICON_SIZE)
        )
    }
}

@Composable
private fun PencilBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.size(BADGE_SIZE).background(MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.size(BADGE_ICON_SIZE))
    }
}

/** A character card's width to height (2:3, SillyTavern's 512 × 768); picked pictures are framed to it. */
const val CHARACTER_PICTURE_RATIO = 2f / 3f

private val PICTURE_WIDTH = 108.dp
private val ICON_SIZE = 48.dp
private val BADGE_SIZE = 32.dp
private val BADGE_ICON_SIZE = 16.dp

@Preview(name = "No picture · light", showBackground = true)
@Preview(name = "No picture · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterPictureFieldEmptyPreview() {
    TravelingTavernTheme {
        CharacterPictureField(pictureUri = null, enabled = true, onChangePicture = {})
    }
}

@Preview(name = "Picked", showBackground = true)
@Composable
private fun CharacterPictureFieldPickedPreview() {
    TravelingTavernTheme {
        CharacterPictureField(pictureUri = "content://preview/picture", enabled = true, onChangePicture = {})
    }
}
