package com.tiffles.travelingtavern.ui.characters.create.draft.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.ui.components.ErrorLine
import com.tiffles.travelingtavern.ui.characters.create.draft.isAboutConnection
import com.tiffles.travelingtavern.ui.characters.create.draft.textRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Why there is no draft ([text]), with the AI service's own words and the way to API connections when they help. */
@Composable
fun DraftFailureLine(
    failure: DraftFailure,
    onOpenApiConnections: () -> Unit,
    modifier: Modifier = Modifier,
    text: String = stringResource(failure.textRes())
) {
    ErrorLine(
        text = text,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        failure.serviceWords?.let {
            Text(
                stringResource(R.string.draft_service_said, it),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (failure.cause.isAboutConnection) ApiConnectionsLink(onOpenApiConnections)
    }
}

@Composable
fun ApiConnectionsLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 4.dp), modifier = Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(R.string.chat_open_api_connections))
    }
}

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DraftFailureLinePreview() {
    TravelingTavernTheme {
        Surface {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                DraftFailureLine(DraftFailure(DraftFailureCause.Refused, "maximum context length is 8192 tokens"), onOpenApiConnections = {})
                DraftFailureLine(DraftFailure(DraftFailureCause.KeyRejected), onOpenApiConnections = {})
            }
        }
    }
}
