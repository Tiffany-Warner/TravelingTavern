package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.ui.components.FramedPicture
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The picture: a round 96 dp avatar (a placeholder icon until one is picked). Tapping it or the
 * button opens the Picture sheet ([onChangePicture]). A picked picture shows its framed 2:3 part
 * ([pictureCrop]) the way the round avatar will; in edit mode [currentPictureUrl] is the card's own
 * picture, shown until a new one is picked.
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
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(enabled = enabled, role = Role.Image, onClickLabel = label, onClick = onChangePicture),
            contentAlignment = Alignment.Center
        ) {
            AvatarContent(pictureUri, pictureCrop, currentPictureUrl)
        }
        TextButton(onClick = onChangePicture, enabled = enabled) { Text(label) }
    }
}

/** The framed part of a picked picture, else the card's own picture, else a placeholder icon. */
@Composable
private fun AvatarContent(pictureUri: String?, pictureCrop: PhotoCrop, currentPictureUrl: String?) {
    when {
        // Drawn at the card's 2:3 and clipped by the circle, as the saved card's avatar will be.
        pictureUri != null -> FramedPicture(
            url = pictureUri,
            crop = pictureCrop,
            frameAspect = CHARACTER_PICTURE_RATIO,
            onLoaded = {},
            modifier = Modifier.requiredSize(AVATAR_SIZE, AVATAR_SIZE / CHARACTER_PICTURE_RATIO)
        )
        currentPictureUrl != null -> AsyncImage(
            model = currentPictureUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(AVATAR_SIZE)
        )
        else -> Icon(
            imageVector = Icons.Filled.Person,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(ICON_SIZE)
        )
    }
}

/** A character card's width to height (2:3, SillyTavern's 512 × 768); picked pictures are framed to it. */
const val CHARACTER_PICTURE_RATIO = 2f / 3f

private val AVATAR_SIZE = 96.dp
private val ICON_SIZE = 48.dp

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
