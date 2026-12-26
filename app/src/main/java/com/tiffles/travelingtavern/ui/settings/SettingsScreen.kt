package com.tiffles.travelingtavern.ui.settings

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.ProjectLinks
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.ui.apiconnections.components.statusText
import com.tiffles.travelingtavern.ui.apiconnections.previewConnection
import com.tiffles.travelingtavern.ui.components.SettingsGroupHeader
import com.tiffles.travelingtavern.ui.components.openInBrowser
import com.tiffles.travelingtavern.ui.settings.components.AppearanceSheet
import com.tiffles.travelingtavern.ui.settings.components.SettingsFooter
import com.tiffles.travelingtavern.ui.settings.components.SettingsRow
import com.tiffles.travelingtavern.ui.settings.components.appearanceLabel
import com.tiffles.travelingtavern.ui.settings.voice.components.nameRes
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme

/**
 * The Settings tab: large rows in groups (You, Connection, Memories while Memory Books is on,
 * SillyTavern, This app), each opening its own page (Appearance: a sheet), and a quiet footer. The tab's label lives only in `R.string.tab_settings`.
 */
@Composable
fun SettingsScreen(
    onOpenPersonas: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenProtection: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenMemoryBooks: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenPictures: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    var choosingAppearance by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    SettingsContent(
        uiState = uiState,
        onOpenPersonas = onOpenPersonas,
        onOpenApiConnections = onOpenApiConnections,
        onOpenServer = onOpenServer,
        onOpenProtection = onOpenProtection,
        onOpenFullSillyTavern = onOpenFullSillyTavern,
        onOpenLicenses = onOpenLicenses,
        onOpenSource = { context.openInBrowser(ProjectLinks.APP_SOURCE_URL) },
        onOpenMemoryBooks = onOpenMemoryBooks,
        onOpenPresets = onOpenPresets,
        onOpenVoice = onOpenVoice,
        onOpenPictures = onOpenPictures,
        appearance = appearance,
        onOpenAppearance = { choosingAppearance = true },
        modifier = modifier
    )
    if (choosingAppearance) {
        AppearanceSheet(
            selected = appearance,
            onPick = {
                // Closed first: new colors recreate the activity, which would open the sheet again.
                choosingAppearance = false
                viewModel.onAppearancePicked(it)
            },
            onDismiss = { choosingAppearance = false }
        )
    }
}

/** Stateless: the grouped Settings rows and the footer. [appearance]: null while the saved choice is read. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onOpenPersonas: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onOpenServer: () -> Unit,
    onOpenProtection: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenSource: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMemoryBooks: () -> Unit = {},
    onOpenPresets: () -> Unit = {},
    onOpenVoice: () -> Unit = {},
    onOpenPictures: () -> Unit = {},
    appearance: Appearance? = null,
    onOpenAppearance: () -> Unit = {}
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(stringResource(R.string.tab_settings)) }) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
        ) {
            YouGroup(uiState, onOpenPersonas)
            ConnectionGroup(uiState, onOpenApiConnections, onOpenPresets, onOpenVoice, onOpenPictures, onOpenServer)
            MemoriesGroup(uiState.memoryBooks, onOpenMemoryBooks)
            SillyTavernGroup(uiState, onOpenProtection, onOpenFullSillyTavern)
            ThisAppGroup(appearance, onOpenAppearance)
            SettingsFooter(
                appVersion = uiState.appVersion,
                onOpenLicenses = onOpenLicenses,
                onOpenSource = onOpenSource,
                modifier = Modifier.padding(top = 24.dp)
            )
        }
    }
}

/** You: Personas. The first group, so no space above its header. */
@Composable
private fun YouGroup(uiState: SettingsUiState, onOpenPersonas: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_you), first = true)
    SettingsRow(
        icon = R.drawable.ic_person_outline,
        title = stringResource(R.string.settings_personas),
        status = unavailableOr(uiState) { personaStatus(uiState.defaultPersona) },
        onClick = onOpenPersonas
    )
}

/** Connection: API connections (with its status icon), Presets, Voice, Image generation and Server. */
@Composable
private fun ConnectionGroup(
    uiState: SettingsUiState,
    onOpenApiConnections: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenVoice: () -> Unit,
    onOpenPictures: () -> Unit,
    onOpenServer: () -> Unit
) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_connection))
    SettingsRow(
        icon = R.drawable.ic_cable,
        title = stringResource(R.string.api_title),
        status = unavailableOr(uiState) { apiStatus(uiState.apiConnection) },
        onClick = onOpenApiConnections,
        statusIcon = apiIcon(uiState.apiConnection).takeUnless { uiState.sillyTavernUnavailable }
    )
    SettingsRow(
        icon = R.drawable.ic_description,
        title = stringResource(R.string.presets_title),
        status = unavailableOr(uiState) { presetsStatus(uiState.presets) },
        onClick = onOpenPresets
    )
    SettingsRow(
        icon = R.drawable.ic_mic,
        title = stringResource(R.string.voice_title),
        status = unavailableOr(uiState) { voiceStatus(uiState.voice) },
        onClick = onOpenVoice
    )
    SettingsRow(
        icon = R.drawable.ic_image,
        title = stringResource(R.string.pictures_title),
        status = unavailableOr(uiState) { picturesStatus(uiState.pictures) },
        onClick = onOpenPictures
    )
    SettingsRow(
        icon = R.drawable.ic_dns,
        title = stringResource(R.string.settings_server),
        status = serverStatus(uiState.serverAddress, uiState.hasLogin),
        onClick = onOpenServer
    )
}

/** Memories: the Memory Books row, only while Memory Books is installed and on. */
@Composable
private fun MemoriesGroup(row: MemoryBooksRow, onOpenMemoryBooks: () -> Unit) {
    val status = when (row) {
        MemoryBooksRow.Hidden -> return
        MemoryBooksRow.Checking -> stringResource(R.string.settings_checking)
        MemoryBooksRow.Unreadable -> stringResource(R.string.settings_memory_books_unreadable)
        is MemoryBooksRow.Named -> stringResource(R.string.settings_memory_books_default, row.defaultProfile)
    }
    SettingsGroupHeader(text = stringResource(R.string.settings_group_memories))
    SettingsRow(
        icon = R.drawable.ic_book_outline,
        title = stringResource(R.string.settings_memory_books),
        status = status,
        onClick = onOpenMemoryBooks
    )
}

/** SillyTavern: Overwrite protection (with its status icon) and the escape hatch last. */
@Composable
private fun SillyTavernGroup(uiState: SettingsUiState, onOpenProtection: () -> Unit, onOpenFullSillyTavern: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_sillytavern))
    SettingsRow(
        icon = R.drawable.ic_shield,
        title = stringResource(R.string.protection_title),
        status = unavailableOr(uiState) { protectionRowStatus(uiState.protection) },
        onClick = onOpenProtection,
        statusIcon = protectionIcon(uiState.protection).takeUnless { uiState.sillyTavernUnavailable }
    )
    SettingsRow(
        icon = R.drawable.ic_tune,
        title = stringResource(R.string.settings_open_full),
        status = stringResource(R.string.settings_open_full_detail),
        onClick = onOpenFullSillyTavern
    )
}

/** This app: Appearance. It never needs SillyTavern. */
@Composable
private fun ThisAppGroup(appearance: Appearance?, onOpenAppearance: () -> Unit) {
    SettingsGroupHeader(text = stringResource(R.string.settings_group_this_app))
    SettingsRow(
        icon = R.drawable.ic_contrast,
        title = stringResource(R.string.settings_appearance),
        status = appearance?.let { appearanceLabel(it) }.orEmpty(),
        onClick = onOpenAppearance
    )
}

/** "Not available: SillyTavern isn't loaded" while the page failed to load, else the row's own [status]. */
@Composable
private fun unavailableOr(uiState: SettingsUiState, status: @Composable () -> String): String =
    if (uiState.sillyTavernUnavailable) stringResource(R.string.settings_unavailable) else status()

/** "Connected · {model}" / "Not checked · {model}" / "Not connected"; "Checking SillyTavern…" until it reports. */
@Composable
private fun apiStatus(row: ApiRowStatus): String {
    val connection = row.connection ?: return stringResource(R.string.settings_checking)
    return statusText(connection.status, connection.model)
}

@Composable
private fun presetsStatus(presets: PresetsRow): String = when (presets) {
    PresetsRow.Checking -> stringResource(R.string.settings_checking)
    PresetsRow.OtherApi -> stringResource(R.string.settings_presets_other_api)
    PresetsRow.NoneInUse -> stringResource(R.string.settings_presets_none)
    is PresetsRow.Using -> stringResource(R.string.settings_presets_using, presets.name)
}

@Composable
private fun voiceStatus(service: VoiceService?): String = stringResource(
    when (service) {
        null -> R.string.settings_checking
        VoiceService.None -> R.string.settings_voice_not_set_up
        else -> service.nameRes()
    }
)

@Composable
private fun picturesStatus(pictures: PictureSettings?): String = when {
    pictures == null -> stringResource(R.string.settings_checking)
    pictures.isNewer -> stringResource(R.string.app_prompt_newer)
    else -> pictures.default?.name ?: stringResource(R.string.settings_pictures_not_set_up)
}

@Composable
private fun personaStatus(persona: DefaultPersona): String = when (persona) {
    DefaultPersona.Checking -> stringResource(R.string.settings_checking)
    DefaultPersona.None -> stringResource(R.string.settings_personas_no_default)
    is DefaultPersona.Named -> stringResource(R.string.settings_personas_default, persona.name)
}

/** The saved address, plus " · Login saved" when a username is saved (never the password). */
@Composable
private fun serverStatus(address: String?, hasLogin: Boolean): String = when {
    address == null -> stringResource(R.string.settings_no_server)
    hasLogin -> stringResource(R.string.settings_server_login_saved, address)
    else -> address
}

/** The row's status line; the version part is left out when the extension didn't report one. */
@Composable
private fun protectionRowStatus(status: ProtectionStatus): String = when (status) {
    is ProtectionStatus.Off -> stringResource(R.string.protection_row_off)
    ProtectionStatus.Checking -> stringResource(R.string.protection_checking)
    is ProtectionStatus.Known -> knownRowStatus(status.protection)
}

@Composable
private fun knownRowStatus(protection: Protection): String {
    val version = protection.extensionVersion
    return when (protection.extension) {
        ExtensionState.NotInstalled -> stringResource(R.string.protection_not_installed)
        ExtensionState.UpdateAvailable -> if (version != null) {
            stringResource(R.string.protection_row_update_available, version)
        } else {
            stringResource(R.string.protection_update_available)
        }
        ExtensionState.AppUpdateNeeded -> stringResource(R.string.protection_update_app)
        ExtensionState.Installed -> if (version != null) {
            stringResource(R.string.protection_on_version, version)
        } else {
            stringResource(R.string.protection_on)
        }
    }
}

@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentOkPreview() {
    SettingsPreview(
        apiConnection = ApiRowStatus(previewConnection()),
        protection = ProtectionStatus.Known(
            Protection(ExtensionState.Installed, extensionVersion = "0.2.0", untestedServer = false, stVersion = "1.19.1")
        )
    )
}

/** Off (API not connected, protection off on this phone) and Problem (extension not installed) are two rows. */
@Preview(showBackground = true)
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun SettingsContentOffAndProblemPreview() {
    SettingsPreview(
        apiConnection = ApiRowStatus(previewConnection(connected = false)),
        protection = ProtectionStatus.Known(
            Protection(ExtensionState.NotInstalled, extensionVersion = null, untestedServer = false, stVersion = "1.19.1")
        )
    )
}

/** The page failed to load: the rows SillyTavern reports say so, with no status icons. */
@Preview(showBackground = true)
@Composable
private fun SettingsContentUnavailablePreview() {
    SettingsPreview(
        apiConnection = ApiRowStatus(previewConnection()),
        protection = ProtectionStatus.Checking,
        sillyTavernUnavailable = true
    )
}

@Composable
private fun SettingsPreview(
    apiConnection: ApiRowStatus,
    protection: ProtectionStatus,
    sillyTavernUnavailable: Boolean = false
) {
    TravelingTavernTheme {
        SettingsContent(
            uiState = SettingsUiState(
                defaultPersona = DefaultPersona.Named("Sam"),
                apiConnection = apiConnection,
                serverAddress = "192.0.2.1:8000",
                hasLogin = true,
                protection = protection,
                sillyTavernUnavailable = sillyTavernUnavailable,
                appVersion = "0.1.28",
                presets = PresetsRow.Using("Default"),
                voice = VoiceService.ThisPhone,
                memoryBooks = if (sillyTavernUnavailable) MemoryBooksRow.Hidden else MemoryBooksRow.Named("Main")
            ),
            onOpenPersonas = {},
            onOpenApiConnections = {},
            onOpenServer = {},
            onOpenProtection = {},
            onOpenFullSillyTavern = {},
            onOpenLicenses = {},
            onOpenSource = {},
            appearance = Appearance.SameAsPhone
        )
    }
}
