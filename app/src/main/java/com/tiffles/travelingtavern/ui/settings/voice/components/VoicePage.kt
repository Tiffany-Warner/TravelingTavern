package com.tiffles.travelingtavern.ui.settings.voice.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.ui.components.ConnectionBanner
import com.tiffles.travelingtavern.ui.components.EmptyState
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/** The frame of the Voice and Image generation pages, and of Chat display: a title with Back and [actions], the [content], and a [bottomBar] where one has a button. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoicePage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
                    }
                },
                actions = actions
            )
        },
        bottomBar = bottomBar,
        snackbarHost = snackbarHost
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).fillMaxSize(), content = content)
    }
}

@Composable
fun BoxScope.VoiceLoading() = CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))

/** What the banner of a SillyTavern that didn't load can ask for. */
data class VoiceServerErrorActions(
    val onRetry: () -> Unit = {},
    val onOpenServerSettings: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {}
)

@Composable
fun VoiceServerError(error: PageError, actions: VoiceServerErrorActions) = ConnectionBanner(
    error = error,
    onRetry = actions.onRetry,
    onOpenServerSettings = actions.onOpenServerSettings,
    onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
    modifier = Modifier.padding(16.dp)
)

/** The phone has no voices to use; its settings can install some. */
@Composable
fun NoPhoneVoices() {
    val context = LocalContext.current
    EmptyState(
        message = stringResource(R.string.voice_phone_none),
        actionLabel = stringResource(R.string.voice_phone_settings),
        onAction = { context.openSpeechSettings() }
    )
}

/** The voices, of the phone or of a service, couldn't be read. */
@Composable
fun VoicesNotLoaded(onRetry: () -> Unit) = EmptyState(
    message = stringResource(R.string.voice_load_failed),
    actionLabel = stringResource(R.string.voice_retry),
    onAction = onRetry
)

/** The phone's text-to-speech settings, or its settings in general where those have no page of their own. */
private fun Context.openSpeechSettings() {
    try {
        startActivity(Intent(SPEECH_SETTINGS))
    } catch (_: ActivityNotFoundException) {
        startActivity(Intent(Settings.ACTION_SETTINGS))
    }
}

/** Not in Android's public list of settings pages, but the name every phone uses. */
private const val SPEECH_SETTINGS = "com.android.settings.TTS_SETTINGS"

@Preview(name = "No voices · light", showBackground = true)
@Preview(name = "No voices · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun NoPhoneVoicesPreview() {
    TravelingTavernTheme { VoicePage(title = "Default voice", onBack = {}) { NoPhoneVoices() } }
}
