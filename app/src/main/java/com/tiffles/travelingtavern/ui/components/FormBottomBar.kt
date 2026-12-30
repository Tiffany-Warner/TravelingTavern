package com.tiffles.travelingtavern.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The bar at the bottom of a form, riding above the keyboard. On a short screen
 * (landscape) there is no room for both it and the text being typed, so it steps aside while the
 * keyboard is open.
 */
@Composable
fun FormBottomBar(content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().imePadding()) {
        if (isShortScreen() && isKeyboardOpen()) return@Column
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

/** Leaves a page whose changes are already kept: goes back to the form it belongs to. */
@Composable
fun DoneBar(onDone: () -> Unit) {
    FormBottomBar { Button(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.form_done)) } }
}

@Composable
private fun isShortScreen(): Boolean = LocalConfiguration.current.screenHeightDp < SHORT_SCREEN_DP

@Composable
private fun isKeyboardOpen(): Boolean {
    val ime = WindowInsets.ime
    val density = LocalDensity.current
    return remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }.value
}

/** Below this height (Android's "compact" height) a keyboard leaves room for a line or two. */
private const val SHORT_SCREEN_DP = 480

@Preview(name = "Light", showBackground = true)
@Preview(name = "Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun FormBottomBarPreview() {
    TravelingTavernTheme { Surface { FormBottomBar { Button(onClick = {}, modifier = Modifier.fillMaxWidth()) { Text("Save") } } } }
}

@Preview(name = "Done · light", showBackground = true)
@Preview(name = "Done · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun DoneBarPreview() {
    TravelingTavernTheme { Surface { DoneBar(onDone = {}) } }
}
