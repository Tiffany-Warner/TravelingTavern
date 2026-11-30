package com.tiffles.travelingtavern.ui.settings.components

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import com.tiffles.travelingtavern.ui.theme.extendedColors

/**
 * A row's trailing status icon (1.8b S15). Each kind has its own shape, so color is never the
 * only signal: Ok a check, Off a bar, Problem an exclamation mark. Red only for [Problem].
 */
enum class RowStatusIcon { Ok, Off, Problem }

/**
 * A group's header above its rows (1.8b S1): `labelLarge` in the secondary color, marked as a
 * heading so TalkBack can jump between groups. [first] leaves out the space above.
 */
@Composable
fun SettingsGroupHeader(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = if (first) 0.dp else 16.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

/**
 * One Settings row (1.8b S1): a 24dp icon, the name and one status line. The whole row (at least
 * 64dp tall) is the tap target, and TalkBack reads it as one item, so the icon has no description.
 * [statusIcon]: an optional trailing status icon (S15), also without a description: the status
 * line already says the state.
 */
@Composable
fun SettingsRow(
    @DrawableRes icon: Int,
    title: String,
    status: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusIcon: RowStatusIcon? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        statusIcon?.let { StatusIcon(it) }
    }
}

@Composable
private fun StatusIcon(kind: RowStatusIcon) {
    val (icon, tint) = when (kind) {
        RowStatusIcon.Ok -> R.drawable.ic_check_circle to MaterialTheme.extendedColors.statusOk
        RowStatusIcon.Off -> R.drawable.ic_do_not_disturb_on to MaterialTheme.colorScheme.onSurfaceVariant
        RowStatusIcon.Problem -> R.drawable.ic_error to MaterialTheme.colorScheme.error
    }
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier.size(20.dp)
    )
}

/**
 * The quiet footer under the list (1.8b S4): Open-source licenses, Source code and the app
 * version, small, centered and in the secondary color (no accent: quiet text is the point).
 */
@Composable
fun SettingsFooter(
    appVersion: String,
    onOpenLicenses: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        FooterLink(text = stringResource(R.string.settings_licenses), onClick = onOpenLicenses)
        FooterLink(text = stringResource(R.string.settings_source_code), onClick = onOpenSource)
        Text(
            text = stringResource(R.string.settings_version_value, appVersion),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 12.dp)
        )
    }
}

@Composable
private fun FooterLink(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 48.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium)
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsRowsPreview() {
    TravelingTavernTheme {
        Surface {
            Column {
                SettingsGroupHeader(text = "Connection", first = true)
                SettingsRow(icon = R.drawable.ic_cable, title = "API connections", status = "Connected · mock-model", onClick = {}, statusIcon = RowStatusIcon.Ok)
                SettingsRow(icon = R.drawable.ic_dns, title = "Server", status = "192.0.2.1:8000 · Login saved", onClick = {})
                SettingsGroupHeader(text = "SillyTavern")
                SettingsRow(icon = R.drawable.ic_shield, title = "Overwrite protection", status = "Off on this phone", onClick = {}, statusIcon = RowStatusIcon.Off)
                SettingsRow(icon = R.drawable.ic_shield, title = "Overwrite protection", status = "Not installed", onClick = {}, statusIcon = RowStatusIcon.Problem)
                SettingsFooter(appVersion = "0.1.28", onOpenLicenses = {}, onOpenSource = {})
            }
        }
    }
}
