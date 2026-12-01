package com.tiffles.travelingtavern.ui.createcharacter.components

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The optional picture: a round 96 dp avatar (a placeholder icon until one is picked). Tapping it
 * or the button picks one with the system photo picker; a picked one can be removed. In edit mode
 * [currentPictureUrl] is the card's own picture, shown until a new one is picked; Remove only
 * drops the new pick (1.10b EC8).
 */
@Composable
fun CharacterPictureField(
    pictureUri: String?,
    enabled: Boolean,
    onPick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    currentPictureUrl: String? = null
) {
    val shown = pictureUri ?: currentPictureUrl
    val pickLabel = stringResource(
        if (shown == null) R.string.create_character_picture else R.string.create_character_change_picture
    )
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(AVATAR_SIZE)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(enabled = enabled, role = Role.Image, onClickLabel = pickLabel, onClick = onPick),
            contentAlignment = Alignment.Center
        ) {
            if (shown == null) {
                Icon(
                    imageVector = Icons.Filled.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(ICON_SIZE)
                )
            } else {
                AsyncImage(
                    model = shown,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(AVATAR_SIZE)
                )
            }
        }
        Row {
            TextButton(onClick = onPick, enabled = enabled) { Text(pickLabel) }
            if (pictureUri != null) {
                TextButton(onClick = onRemove, enabled = enabled) {
                    Text(stringResource(R.string.create_character_remove_picture))
                }
            }
        }
    }
}

private val AVATAR_SIZE = 96.dp
private val ICON_SIZE = 48.dp

@Preview(name = "No picture · light", showBackground = true)
@Preview(name = "No picture · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterPictureFieldEmptyPreview() {
    TravelingTavernTheme {
        CharacterPictureField(pictureUri = null, enabled = true, onPick = {}, onRemove = {})
    }
}

@Preview(name = "Picked", showBackground = true)
@Composable
private fun CharacterPictureFieldPickedPreview() {
    TravelingTavernTheme {
        CharacterPictureField(pictureUri = "content://preview/picture", enabled = true, onPick = {}, onRemove = {})
    }
}
