package com.tiffles.travelingtavern.ui.settings.licenses

import android.content.res.Configuration
import androidx.annotation.RawRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.session.ProjectLinks
import com.tiffles.travelingtavern.ui.components.openInBrowser
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Open-source licenses (1.8): the app's own AGPL-3.0-only notice first (copyright, no warranty, a
 * link to the source; AGPL section 5(d)), then each third-party notice. Static content, so no ViewModel.
 */
@Composable
fun LicensesScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    LicensesContent(
        notices = OpenSourceNotices.all,
        onBack = onBack,
        onOpenSource = { context.openInBrowser(ProjectLinks.APP_SOURCE_URL) },
        modifier = modifier
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesContent(
    notices: List<OpenSourceNotice>,
    onBack: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.licenses_back))
                    }
                },
                title = { Text(stringResource(R.string.licenses_title)) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            AppLicenseSection(onOpenSource = onOpenSource)
            Text(
                text = stringResource(R.string.licenses_third_party),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp).semantics { heading() }
            )
            notices.forEach { NoticeCard(it) }
        }
    }
}

/** The app's own license: name, license, copyright, the no-warranty notice, the source link and the full text. */
@Composable
private fun AppLicenseSection(onOpenSource: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        Text(stringResource(R.string.licenses_app_license), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.licenses_app_copyright), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.licenses_app_notice), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onOpenSource, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(stringResource(R.string.licenses_source))
        }
        ExpandableLicenseText(R.raw.license_agpl_3_0, of = stringResource(R.string.app_name))
    }
}

@Composable
private fun NoticeCard(notice: OpenSourceNotice) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(notice.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(notice.licenseName, style = MaterialTheme.typography.bodyLarge)
            Text(
                notice.usedFor,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ExpandableLicenseText(notice.text, of = notice.name)
        }
    }
}

/**
 * Show / Hide license for the entry named [of] (TalkBack hears which one). The text is read from
 * the raw resource on IO, only once it's shown.
 */
@Composable
private fun ExpandableLicenseText(@RawRes text: Int, of: String) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    val action = stringResource(if (expanded) R.string.licenses_hide_for else R.string.licenses_show_for, of)
    TextButton(
        onClick = { expanded = !expanded },
        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = action }
    ) {
        Text(stringResource(if (expanded) R.string.licenses_hide else R.string.licenses_show))
    }
    if (expanded) {
        val resources = LocalContext.current.resources
        val body by produceState(initialValue = "", text) {
            value = withContext(Dispatchers.IO) { resources.openRawResource(text).bufferedReader().use { it.readText() } }
        }
        Text(body, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun LicensesContentPreview() {
    TravelingTavernTheme {
        LicensesContent(notices = OpenSourceNotices.all, onBack = {}, onOpenSource = {})
    }
}
