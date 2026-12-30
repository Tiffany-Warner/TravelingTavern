package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** Why a character's pictures couldn't be read. */
sealed interface PicturesProblem {
    data class NotConnected(val error: PageError) : PicturesProblem

    /** SillyTavern answered with an error. */
    data object NotLoaded : PicturesProblem
}

/** [problem] above the pictures that were read before; [failed]: the text for one that SillyTavern answered with. */
@Composable
fun PicturesProblemBanner(
    problem: PicturesProblem,
    failed: String,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (problem) {
        is PicturesProblem.NotConnected -> ConnectionBanner(problem.error, onRetry, onOpenServerSettings, onOpenFullSillyTavern, modifier)
        PicturesProblem.NotLoaded -> InlineBanner(
            modifier = modifier,
            actions = { TextButton(onClick = onRetry) { Text(stringResource(R.string.webview_retry)) } }
        ) { Text(failed, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** In place of [PicturesProblemBanner] while the pictures are read again. */
@Composable
fun ConnectingBanner(modifier: Modifier = Modifier) = InlineBanner(
    modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    tone = BannerTone.Neutral,
    actions = {
        // As high as the other banner's buttons, so that the page doesn't jump.
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
    }
) { Text(stringResource(R.string.banner_connecting), style = MaterialTheme.typography.bodyMedium) }

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PicturesProblemBannerPreview() = TravelingTavernTheme {
    Surface {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PicturesProblemBanner(PicturesProblem.NotConnected(PageError.Unreachable), "", {}, {}, {})
            PicturesProblemBanner(PicturesProblem.NotLoaded, "Couldn't load the gallery.", {}, {}, {})
            ConnectingBanner()
        }
    }
}
