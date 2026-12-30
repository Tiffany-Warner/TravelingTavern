package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * Inline banner at the top of a tab when the server can't be used, with the actions that can
 * fix it. Not shown at all while connected.
 */
@Composable
fun ConnectionBanner(
    error: PageError,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier
) {
    InlineBanner(
        modifier = modifier,
        actionsBelow = error == PageError.LocalNetworkBlocked,
        actions = {
            BannerAction(
                error = error,
                onRetry = onRetry,
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = onOpenFullSillyTavern
            )
        }
    ) {
        Text(text = error.bannerText(), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun BannerAction(
    error: PageError,
    onRetry: () -> Unit,
    onOpenServerSettings: () -> Unit,
    onOpenFullSillyTavern: () -> Unit
) {
    when (error) {
        // Tailscale may just be off (Retry), or the saved address may be wrong — e.g. the
        // server's IP changed — and Server settings is the only way to change it.
        PageError.Unreachable, PageError.Slow -> Row {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.webview_retry)) }
            TextButton(onClick = onOpenServerSettings) { Text(stringResource(R.string.webview_server_settings)) }
        }
        // No Row: these two are under the text and may wrap.
        PageError.LocalNetworkBlocked -> {
            TextButton(onClick = rememberLocalNetworkRequest(onAllowed = onRetry)) { Text(stringResource(R.string.local_network_allow)) }
            TextButton(onClick = onOpenServerSettings) { Text(stringResource(R.string.webview_server_settings)) }
        }
        is PageError.HttpError -> TextButton(onClick = onRetry) {
            Text(stringResource(R.string.webview_retry))
        }
        PageError.AuthFailed -> TextButton(onClick = onOpenServerSettings) {
            Text(stringResource(R.string.webview_server_settings))
        }
        // The sign-in page shows in full SillyTavern; signing in there loads SillyTavern for the app too.
        PageError.SignInRequired -> TextButton(onClick = onOpenFullSillyTavern) {
            Text(stringResource(R.string.webview_open_full))
        }
        // Another try may start it; full SillyTavern shows what the page itself shows.
        PageError.NotStarted -> Row {
            TextButton(onClick = onRetry) { Text(stringResource(R.string.webview_retry)) }
            TextButton(onClick = onOpenFullSillyTavern) { Text(stringResource(R.string.webview_open_full)) }
        }
        // Its welcome popup shows only in full SillyTavern; answering it there starts SillyTavern for the app too.
        // No Retry: a reload shows the same popup.
        PageError.SetupNeeded -> TextButton(onClick = onOpenFullSillyTavern) {
            Text(stringResource(R.string.webview_open_full))
        }
        // Only a WebView update from the Play Store helps; nothing in the app can.
        PageError.WebViewOutdated -> Unit
    }
}

@Composable
private fun PageError.bannerText(): String = when (this) {
    PageError.Unreachable -> stringResource(R.string.banner_unreachable)
    PageError.LocalNetworkBlocked -> stringResource(R.string.banner_local_network_blocked)
    PageError.AuthFailed -> stringResource(R.string.banner_auth_failed)
    is PageError.HttpError -> stringResource(R.string.webview_error_http, code)
    PageError.WebViewOutdated -> stringResource(R.string.webview_error_outdated)
    PageError.SignInRequired -> stringResource(R.string.banner_sign_in)
    PageError.NotStarted -> stringResource(R.string.banner_not_started)
    PageError.Slow -> stringResource(R.string.page_slow)
    PageError.SetupNeeded -> stringResource(R.string.setup_needed)
}

@Preview(name = "Unreachable · light", showBackground = true)
@Preview(name = "Unreachable · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectionBannerUnreachablePreview() {
    TravelingTavernTheme {
        ConnectionBanner(error = PageError.Unreachable, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {})
    }
}

@Preview(name = "Local network missing", showBackground = true)
@Preview(name = "Local network missing · large text", showBackground = true, fontScale = 1.3f)
@Composable
private fun ConnectionBannerLocalNetworkPreview() {
    TravelingTavernTheme {
        ConnectionBanner(error = PageError.LocalNetworkBlocked, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {})
    }
}

@Preview(name = "Login failed", showBackground = true)
@Composable
private fun ConnectionBannerAuthPreview() {
    TravelingTavernTheme {
        ConnectionBanner(error = PageError.AuthFailed, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {})
    }
}

@Preview(name = "Sign in · light", showBackground = true)
@Preview(name = "Sign in · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectionBannerSignInPreview() {
    TravelingTavernTheme {
        ConnectionBanner(
            error = PageError.SignInRequired,
            onRetry = {},
            onOpenServerSettings = {},
            onOpenFullSillyTavern = {}
        )
    }
}

@Preview(name = "Setup needed · light", showBackground = true)
@Preview(name = "Setup needed · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectionBannerSetupNeededPreview() {
    TravelingTavernTheme {
        ConnectionBanner(error = PageError.SetupNeeded, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {})
    }
}

@Preview(name = "Didn't start", showBackground = true)
@Composable
private fun ConnectionBannerNotStartedPreview() {
    TravelingTavernTheme {
        ConnectionBanner(error = PageError.NotStarted, onRetry = {}, onOpenServerSettings = {}, onOpenFullSillyTavern = {})
    }
}
