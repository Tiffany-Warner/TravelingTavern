package com.tiffles.travelingtavern.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.domain.model.session.ExtensionState
import com.tiffles.travelingtavern.domain.model.session.Protection
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.ui.apiconnections.previewConnection
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Settings tab in stateless content: the group headers, each row's name, status line and
 * callback, and the footer's links and version.
 */
@RunWith(AndroidJUnit4::class)
class SettingsContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var personas = 0
    private var apiConnections = 0
    private var server = 0
    private var protection = 0
    private var fullSillyTavern = 0
    private var licenses = 0
    private var source = 0
    private var memoryBooks = 0
    private var appearanceOpened = 0
    private var presets = 0
    private var voice = 0
    private var picturesOpened = 0
    private var appearance by mutableStateOf<Appearance?>(null)

    private fun show(state: SettingsUiState = SettingsUiState(serverAddress = SERVER, appVersion = VERSION)) {
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    uiState = state,
                    onOpenPersonas = { personas++ },
                    onOpenApiConnections = { apiConnections++ },
                    onOpenServer = { server++ },
                    onOpenProtection = { protection++ },
                    onOpenFullSillyTavern = { fullSillyTavern++ },
                    onOpenLicenses = { licenses++ },
                    onOpenSource = { source++ },
                    onOpenMemoryBooks = { memoryBooks++ },
                    onOpenPresets = { presets++ },
                    onOpenVoice = { voice++ },
                    onOpenPictures = { picturesOpened++ },
                    appearance = appearance,
                    onOpenAppearance = { appearanceOpened++ }
                )
            }
        }
    }

    private fun known(extension: ExtensionState, version: String? = "0.2.0") = ProtectionStatus.Known(
        Protection(extension, extensionVersion = version, untestedServer = false, stVersion = "1.19.1")
    )

    private fun showProtection(status: ProtectionStatus) =
        show(SettingsUiState(serverAddress = SERVER, protection = status, appVersion = VERSION))

    @Test
    fun groupHeadersAreHeadingsAboveTheirRowsInOrder() {
        show()

        // Each header, then the group's rows: You, Connection, SillyTavern, This app.
        val order = listOf(
            R.string.settings_group_you,
            R.string.settings_personas,
            R.string.settings_group_connection,
            R.string.api_title,
            R.string.presets_title,
            R.string.voice_title,
            R.string.settings_server,
            R.string.settings_group_sillytavern,
            R.string.protection_title,
            R.string.settings_open_full,
            R.string.settings_group_this_app,
            R.string.settings_appearance
        ).map { string(it) }
        val tops = order.map { composeRule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertTrue("Settings order: $order at $tops", tops.zipWithNext().all { (above, below) -> above < below })
        listOf(
            R.string.settings_group_you,
            R.string.settings_group_connection,
            R.string.settings_group_sillytavern,
            R.string.settings_group_this_app
        ).forEach { header ->
                composeRule.onNodeWithText(string(header))
                    .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
            }
    }

    @Test
    fun memoryBooksRow_namesTheDefaultProfile_betweenConnectionAndSillyTavern() {
        show(SettingsUiState(serverAddress = SERVER, appVersion = VERSION, memoryBooks = MemoryBooksRow.Named("Main")))

        val order = listOf(R.string.settings_server, R.string.settings_group_memories, R.string.settings_memory_books, R.string.settings_group_sillytavern)
            .map { string(it) }
        val tops = order.map { composeRule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertTrue("Settings order: $order at $tops", tops.zipWithNext().all { (above, below) -> above < below })
        composeRule.onNodeWithText(string(R.string.settings_group_memories)).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText(string(R.string.settings_memory_books_default, "Main")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_memory_books)).performClick()
        assertEquals(1, memoryBooks)
    }

    @Test
    fun memoryBooksRow_isLeftOutWhileMemoryBooksIsOff() {
        show()
        composeRule.onAllNodesWithText(string(R.string.settings_memory_books)).assertCountEquals(0)
        composeRule.onAllNodesWithText(string(R.string.settings_group_memories)).assertCountEquals(0)
    }

    @Test
    fun personasRowShowsTheDefaultAndOpensPersonas() {
        show(SettingsUiState(defaultPersona = DefaultPersona.Named("Sam"), appVersion = VERSION))

        composeRule.onNodeWithText(string(R.string.settings_personas_default, "Sam")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_personas)).performClick()
        assertEquals(1, personas)
    }

    @Test
    fun personasRowWithoutADefaultSaysSo() {
        show(SettingsUiState(defaultPersona = DefaultPersona.None, appVersion = VERSION))

        composeRule.onNodeWithText(string(R.string.settings_personas_no_default)).assertIsDisplayed()
    }

    @Test
    fun personasRowIsCheckingUntilTheListArrives() {
        // Protection, the connection, the presets and the voices known, so only the Personas row says "Checking SillyTavern…".
        show(
            SettingsUiState(
                defaultPersona = DefaultPersona.Checking,
                apiConnection = ApiRowStatus(previewConnection()),
                protection = known(ExtensionState.Installed),
                presets = PresetsRow.Using("Default"),
                voice = VoiceService.None,
                pictures = PICTURES,
                appVersion = VERSION
            )
        )

        composeRule.onNodeWithText(string(R.string.settings_checking)).assertIsDisplayed()
    }

    @Test
    fun serverRowShowsTheAddressAndOpensConnect() {
        show()

        composeRule.onNodeWithText(SERVER).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_server)).performClick()
        assertEquals(1, server)
    }

    @Test
    fun serverRowAddsASavedLogin() {
        show(SettingsUiState(serverAddress = SERVER, hasLogin = true, appVersion = VERSION))

        composeRule.onNodeWithText(string(R.string.settings_server_login_saved, SERVER)).assertIsDisplayed()
    }

    @Test
    fun noSavedServerSaysSo() {
        show(SettingsUiState(serverAddress = null, appVersion = VERSION))

        composeRule.onNodeWithText(string(R.string.settings_no_server)).assertIsDisplayed()
    }

    @Test
    fun protectionRowOpensItsPage() {
        showProtection(known(ExtensionState.Installed))

        composeRule.onNodeWithText(string(R.string.protection_title)).performClick()
        assertEquals(1, protection)
    }

    @Test
    fun protectionRowStatusForEachCase() {
        val cases = listOf(
            ProtectionStatus.Checking to string(R.string.protection_checking),
            ProtectionStatus.Off(untilRestart = false) to string(R.string.protection_row_off),
            ProtectionStatus.Off(untilRestart = true) to string(R.string.protection_row_off),
            known(ExtensionState.NotInstalled, version = null) to string(R.string.protection_not_installed),
            known(ExtensionState.UpdateAvailable) to string(R.string.protection_row_update_available, "0.2.0"),
            known(ExtensionState.AppUpdateNeeded) to string(R.string.protection_update_app),
            known(ExtensionState.Installed) to string(R.string.protection_on_version, "0.2.0"),
            known(ExtensionState.Installed, version = null) to string(R.string.protection_on)
        )
        var status by mutableStateOf(cases.first().first)
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    // Personas, the connection, the preset and the voices known, so only the protection row can say "Checking SillyTavern…".
                    uiState = SettingsUiState(
                        defaultPersona = DefaultPersona.None,
                        apiConnection = ApiRowStatus(previewConnection()),
                        presets = PresetsRow.Using("Default"),
                        voice = VoiceService.None,
                        pictures = PICTURES,
                        serverAddress = SERVER,
                        protection = status,
                        appVersion = VERSION
                    ),
                    onOpenPersonas = {},
                    onOpenApiConnections = {},
                    onOpenServer = {},
                    onOpenProtection = {},
                    onOpenFullSillyTavern = {},
                    onOpenLicenses = {},
                    onOpenSource = {}
                )
            }
        }
        cases.forEach { (case, text) ->
            status = case
            composeRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun openFullSillyTavernOpensTheScreen() {
        show()

        composeRule.onNodeWithText(string(R.string.settings_open_full_detail)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_open_full)).performScrollTo().performClick()
        assertEquals(1, fullSillyTavern)
    }

    @Test
    fun footerLinksOpenLicensesAndSource() {
        show()

        composeRule.onNodeWithText(string(R.string.settings_licenses)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.settings_source_code)).performScrollTo().performClick()
        assertEquals(1, licenses)
        assertEquals(1, source)
    }

    @Test
    fun footerShowsTheAppVersion() {
        show()

        composeRule.onNodeWithText(string(R.string.settings_version_value, VERSION)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun rowsSillyTavernReportsSayNotAvailableWhileThePageFailed() {
        show(
            SettingsUiState(
                serverAddress = SERVER,
                protection = known(ExtensionState.Installed),
                sillyTavernUnavailable = true,
                appVersion = VERSION
            )
        )

        composeRule.onAllNodesWithText(string(R.string.settings_unavailable)).assertCountEquals(6)
        composeRule.onNodeWithText(string(R.string.protection_on_version, "0.2.0")).assertDoesNotExist()
        composeRule.onNodeWithText(SERVER).assertIsDisplayed()
    }

    @Test
    fun presetsRow_showsEachStatus_andOpensItsScreen() {
        var row by mutableStateOf<PresetsRow>(PresetsRow.Using("Evening"))
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    uiState = SettingsUiState(
                        defaultPersona = DefaultPersona.None,
                        apiConnection = ApiRowStatus(previewConnection()),
                        protection = known(ExtensionState.Installed),
                        appVersion = VERSION,
                        presets = row,
                        // Known, or its row says Checking too.
                        pictures = PictureSettings(),
                        voice = VoiceService.None
                    ),
                    onOpenPersonas = {},
                    onOpenApiConnections = {},
                    onOpenServer = {},
                    onOpenProtection = {},
                    onOpenFullSillyTavern = {},
                    onOpenLicenses = {},
                    onOpenSource = {},
                    onOpenPresets = { presets++ }
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.settings_presets_using, "Evening")).assertIsDisplayed().performClick()
        assertEquals(1, presets)
        row = PresetsRow.NoneInUse
        composeRule.onNodeWithText(string(R.string.settings_presets_none)).assertIsDisplayed()
        row = PresetsRow.OtherApi
        composeRule.onNodeWithText(string(R.string.settings_presets_other_api)).assertIsDisplayed()
        row = PresetsRow.Checking
        composeRule.onNodeWithText(string(R.string.settings_checking)).assertIsDisplayed()
    }

    @Test
    fun voiceRowSaysWhetherItIsSetUpAndOpensItsPage() {
        show(SettingsUiState(appVersion = VERSION, voice = VoiceService.None))
        composeRule.onNodeWithText(string(R.string.settings_voice_not_set_up)).assertIsDisplayed().performClick()
        assertEquals(1, voice)
    }

    @Test
    fun picturesRowNamesTheDefaultProfileAndOpensItsPage() {
        var pictures by mutableStateOf(PictureSettings())
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    uiState = SettingsUiState(appVersion = VERSION, voice = VoiceService.ThisPhone, pictures = pictures),
                    onOpenPersonas = {},
                    onOpenApiConnections = {},
                    onOpenServer = {},
                    onOpenProtection = {},
                    onOpenFullSillyTavern = {},
                    onOpenLicenses = {},
                    onOpenSource = {},
                    onOpenPictures = { picturesOpened++ }
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.settings_pictures_not_set_up)).assertIsDisplayed().performClick()
        assertEquals(1, picturesOpened)
        pictures = PICTURES
        composeRule.onNodeWithText("Fast").assertIsDisplayed()
        pictures = PictureSettings(isNewer = true)
        composeRule.onNodeWithText(string(R.string.app_prompt_newer)).assertIsDisplayed()
    }

    @Test
    fun voiceRowNamesThisPhone() {
        show(SettingsUiState(appVersion = VERSION, voice = VoiceService.ThisPhone))
        composeRule.onNodeWithText(string(R.string.voice_this_phone)).assertIsDisplayed()
    }

    @Test
    fun appearanceRowShowsEachChoice_andNothingWhileItIsRead() {
        show()
        val labels = mapOf(
            Appearance.SameAsPhone to R.string.settings_appearance_same_as_phone,
            Appearance.Light to R.string.settings_appearance_light,
            Appearance.Dark to R.string.settings_appearance_dark
        )
        composeRule.onNodeWithText(string(R.string.settings_appearance)).performScrollTo().assertIsDisplayed()
        labels.values.forEach { composeRule.onNodeWithText(string(it)).assertDoesNotExist() }

        labels.forEach { (choice, label) ->
            appearance = choice
            composeRule.onNodeWithText(string(label)).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun appearanceRowWorksWhileSillyTavernIsUnavailable() {
        appearance = Appearance.Dark
        show(SettingsUiState(serverAddress = SERVER, sillyTavernUnavailable = true, appVersion = VERSION))

        composeRule.onNodeWithText(string(R.string.settings_appearance_dark)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.settings_appearance)).performClick()
        assertEquals(1, appearanceOpened)
    }

    private companion object {
        const val SERVER = "192.0.2.1:8000"
        const val VERSION = "0.1.26"
        val PICTURES = PictureSettings(
            profiles = listOf(PictureProfile("a", "Fast", PictureService.OpenRouter, PictureModel("m", "M", takesPortrait = true))),
            defaultId = "a"
        )
    }

    @Test
    fun apiConnectionsRowShowsEachStatusAndOpensTheScreen() {
        var row by mutableStateOf(ApiRowStatus())
        composeRule.setContent {
            TravelingTavernTheme {
                SettingsContent(
                    uiState = SettingsUiState(
                        defaultPersona = DefaultPersona.None,
                        apiConnection = row,
                        protection = known(ExtensionState.Installed),
                        presets = PresetsRow.Using("Default"),
                        voice = VoiceService.None,
                        pictures = PICTURES,
                        appVersion = VERSION
                    ),
                    onOpenPersonas = {},
                    onOpenApiConnections = { apiConnections++ },
                    onOpenServer = {},
                    onOpenProtection = {},
                    onOpenFullSillyTavern = {},
                    onOpenLicenses = {},
                    onOpenSource = {}
                )
            }
        }
        composeRule.onNodeWithText(string(R.string.settings_checking)).assertIsDisplayed()

        row = ApiRowStatus(previewConnection())
        composeRule.onNodeWithText(string(R.string.api_status_connected_model, "mock-model")).assertIsDisplayed()

        row = ApiRowStatus(previewConnection(bypassed = true))
        composeRule.onNodeWithText(string(R.string.api_status_not_checked_model, "mock-model")).assertIsDisplayed()

        row = ApiRowStatus(previewConnection(connected = false))
        composeRule.onNodeWithText(string(R.string.api_status_not_connected)).assertIsDisplayed()

        composeRule.onNodeWithText(string(R.string.api_title)).performClick()
        assertEquals(1, apiConnections)
    }
}
