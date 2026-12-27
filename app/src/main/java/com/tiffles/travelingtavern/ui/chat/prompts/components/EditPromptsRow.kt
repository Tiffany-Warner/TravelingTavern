package com.tiffles.travelingtavern.ui.chat.prompts.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The last row of a sheet whose prompts the user can change, under a divider. [inset]: from the sheet's sides, when the sheet has none itself. */
@Composable
fun EditPromptsRow(onClick: () -> Unit, modifier: Modifier = Modifier, inset: Dp = 0.dp) {
    Column(modifier = modifier) {
        HorizontalDivider(modifier = Modifier.padding(horizontal = inset, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 56.dp)
                .padding(horizontal = inset),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(stringResource(R.string.app_prompts_edit), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun EditPromptsRowPreview() {
    TravelingTavernTheme { Surface { EditPromptsRow(onClick = {}, inset = 16.dp) } }
}
