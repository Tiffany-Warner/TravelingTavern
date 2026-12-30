package com.tiffles.travelingtavern.ui.characters.create.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.characters.create.CharacterMenuItems
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** What the menu opens, and Delete character. [onRealTime]: null where the Real time sheet can't open. */
data class CharacterMenuActions(
    val onLorebooks: () -> Unit = {},
    val onGallery: () -> Unit = {},
    val onExpressions: () -> Unit = {},
    val onPictures: () -> Unit = {},
    val onRealTime: (() -> Unit)? = null,
    val onVoice: () -> Unit = {},
    val onDelete: () -> Unit = {}
)

/**
 * ⋮ in Edit character: what is saved apart from the form, for the character who is still called [name] until the form is
 * saved. Picture settings shows only once there are pictures; Voice always, as its page has the way
 * to set voices up. Delete character, in red, comes last and is off while a reply generates. Nothing
 * opens while the form is being saved ([enabled] is false then).
 */
@Composable
fun CharacterMenu(name: String, items: CharacterMenuItems, enabled: Boolean, actions: CharacterMenuActions) {
    var expanded by remember { mutableStateOf(false) }

    /** One item: closes the menu, then calls [onClick]. */
    @Composable
    fun Item(@StringRes label: Int, @DrawableRes icon: Int, onClick: () -> Unit) = DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
        enabled = enabled,
        onClick = {
            expanded = false
            onClick()
        }
    )

    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.character_menu, name))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Item(R.string.character_menu_lorebooks, R.drawable.ic_book_outline, actions.onLorebooks)
            Item(R.string.gallery_title, R.drawable.ic_photo_library, actions.onGallery)
            Item(R.string.expressions_title, R.drawable.ic_mood, actions.onExpressions)
            if (items.hasPictures) Item(R.string.character_picture_settings, R.drawable.ic_image, actions.onPictures)
            actions.onRealTime?.let { Item(R.string.real_time_title, R.drawable.ic_schedule, it) }
            Item(R.string.voice_title, R.drawable.ic_mic, actions.onVoice)
            DeleteItem(enabled = enabled && items.canDelete) {
                expanded = false
                actions.onDelete()
            }
        }
    }
}

@Composable
private fun DeleteItem(enabled: Boolean, onClick: () -> Unit) {
    val red = MaterialTheme.colorScheme.error
    DropdownMenuItem(
        text = { Text(stringResource(R.string.delete_character_menu)) },
        leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null) },
        enabled = enabled,
        colors = MenuDefaults.itemColors(textColor = red, leadingIconColor = red),
        onClick = onClick
    )
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun CharacterMenuPreview() = TravelingTavernTheme {
    Surface { CharacterMenu("Ivy", CharacterMenuItems(hasPictures = true), enabled = true, CharacterMenuActions(onRealTime = {})) }
}
