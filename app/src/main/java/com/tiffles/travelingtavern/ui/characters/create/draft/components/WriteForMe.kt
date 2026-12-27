package com.tiffles.travelingtavern.ui.characters.create.draft.components

import android.content.res.Configuration
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailure
import com.tiffles.travelingtavern.domain.model.characters.draft.DraftFailureCause
import com.tiffles.travelingtavern.domain.usecase.characters.DraftBlocker
import com.tiffles.travelingtavern.ui.chat.pictures.momentTextRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Write it for me, for a text about how a character looks: what went wrong last time, the button, and what it costs or what stands in its way. */
@Composable
internal fun WriteForMe(enabled: Boolean, blocker: DraftBlocker?, failure: DraftFailure?, onWrite: () -> Unit, onOpenApiConnections: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        failure?.let { DraftFailureLine(it, onOpenApiConnections, text = stringResource(it.looksTextRes())) }
        OutlinedButton(
            onClick = onWrite,
            enabled = enabled,
            shape = MaterialTheme.shapes.medium,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Icon(painterResource(R.drawable.ic_edit), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
            Text(stringResource(R.string.looks_write))
        }
        // The failure already says the same about the connection.
        val saidAbove = blocker == DraftBlocker.NotConnected && failure?.cause == DraftFailureCause.NotConnected
        if (blocker != null && !saidAbove) {
            BlockerLine(blocker, onOpenApiConnections)
        } else {
            Text(
                stringResource(R.string.looks_write_cost),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Draft with AI's words for a failure, except where those are about the parts of a character or about the chat. */
@StringRes
private fun DraftFailure.looksTextRes(): Int = when {
    cause == DraftFailureCause.Unknown && serviceWords != null -> R.string.draft_failed
    cause == DraftFailureCause.Refused -> R.string.looks_failed_refused
    else -> cause.momentTextRes()
}

@Preview(name = "Write it for me · light", showBackground = true)
@Preview(name = "Write it for me · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun WriteForMePreview() = TravelingTavernTheme {
    Surface { WriteForMe(enabled = true, blocker = null, failure = DraftFailure(DraftFailureCause.Refused), onWrite = {}, onOpenApiConnections = {}) }
}
