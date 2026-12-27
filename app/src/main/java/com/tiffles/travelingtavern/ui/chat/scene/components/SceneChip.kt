package com.tiffles.travelingtavern.ui.chat.scene.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.chat.components.InputBarChip
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** "Scene" beside the persona chip; in the accent container while Mind read is on. */
@Composable
fun SceneChip(mindReadOn: Boolean, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    InputBarChip(
        icon = R.drawable.ic_movie,
        label = stringResource(R.string.scene_title),
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
        isOn = mindReadOn,
        description = stringResource(if (mindReadOn) R.string.scene_chip_mind_read_on else R.string.scene_title)
    )
}

@Preview(name = "Scene chip · light", showBackground = true)
@Preview(name = "Scene chip · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SceneChipPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                SceneChip(mindReadOn = false, enabled = true, onClick = {})
                SceneChip(mindReadOn = true, enabled = true, onClick = {})
                SceneChip(mindReadOn = true, enabled = false, onClick = {})
            }
        }
    }
}
