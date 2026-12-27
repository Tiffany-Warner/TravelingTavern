package com.tiffles.travelingtavern.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.BuildConfig
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.appearance.Appearance
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.session.ProtectionStatus
import com.tiffles.travelingtavern.domain.model.connection.ServerConfig
import com.tiffles.travelingtavern.domain.repository.ApiConnectionRepository
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.repository.AppearanceRepository
import com.tiffles.travelingtavern.domain.repository.LeaseRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksRepository
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.PersonaRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.domain.repository.PresetRepository
import com.tiffles.travelingtavern.domain.repository.ServerConfigRepository
import com.tiffles.travelingtavern.domain.repository.VoiceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** The Personas row's status line. */
sealed interface DefaultPersona {
    /** SillyTavern hasn't reported the persona list yet. */
    data object Checking : DefaultPersona

    data object None : DefaultPersona

    data class Named(val name: String) : DefaultPersona
}

/** The Memory Books row: shown only while Memory Books is installed and on. */
sealed interface MemoryBooksRow {
    data object Hidden : MemoryBooksRow

    /** Its settings are being read. */
    data object Checking : MemoryBooksRow

    /** Its settings couldn't be read; the row still opens its page, which offers Retry. */
    data object Unreadable : MemoryBooksRow

    data class Named(val defaultProfile: String) : MemoryBooksRow
}

/** The Presets row's status line. */
sealed interface PresetsRow {
    /** SillyTavern hasn't reported its presets yet. */
    data object Checking : PresetsRow

    /** Another API than Chat Completion is on. */
    data object OtherApi : PresetsRow

    /** SillyTavern's settings name a preset that no longer exists. */
    data object NoneInUse : PresetsRow

    data class Using(val name: String) : PresetsRow
}

/** The API connections row's status line: null `connection` while SillyTavern hasn't reported. */
data class ApiRowStatus(val connection: ApiConnection? = null)

/**
 * The Settings list. [serverAddress]: the saved server's host and port, null when none
 * is saved. [hasLogin]: a username is saved (the password itself is never exposed).
 * [sillyTavernUnavailable]: the page failed to load, so the rows SillyTavern reports
 * (Personas, API connections, Presets, Voice, Image generation, Overwrite protection) say so instead of checking forever.
 * [memoryBooks]: the Memory Books row, with the default profile's name. [voice]: who gives the characters their
 * voices, null while SillyTavern hasn't said. [pictures]: the picture profiles, also null until then.
 */
data class SettingsUiState(
    val defaultPersona: DefaultPersona = DefaultPersona.Checking,
    val apiConnection: ApiRowStatus = ApiRowStatus(),
    val serverAddress: String? = null,
    val hasLogin: Boolean = false,
    val protection: ProtectionStatus = ProtectionStatus.Checking,
    val sillyTavernUnavailable: Boolean = false,
    val appVersion: String = "",
    val memoryBooks: MemoryBooksRow = MemoryBooksRow.Hidden,
    val presets: PresetsRow = PresetsRow.Checking,
    val voice: VoiceService? = null,
    val pictures: PictureSettings? = null
)

/** The Settings tab: one list of rows, each opening its own page, and a footer. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    serverConfig: ServerConfigRepository,
    personas: PersonaRepository,
    lease: LeaseRepository,
    apiConnections: ApiConnectionRepository,
    presets: PresetRepository,
    memoryBooks: MemoryBooksRepository,
    memoryBooksSettings: MemoryBooksSettingsRepository,
    voices: VoiceRepository,
    pictures: PictureRepository,
    private val appearanceRepository: AppearanceRepository
) : ViewModel() {

    /** Read again each time Memory Books reports on (a page load); the last known name shows meanwhile. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val memoryBooksRow: Flow<MemoryBooksRow> = memoryBooks.available.flatMapLatest { on ->
        if (!on) {
            flowOf<MemoryBooksRow>(MemoryBooksRow.Hidden)
        } else {
            flow<MemoryBooksRow> {
                if (memoryBooksSettings.latest.value == null) emit(MemoryBooksRow.Checking)
                val read = memoryBooksSettings.setup()
                if (read.isFailure && memoryBooksSettings.latest.value == null) emit(MemoryBooksRow.Unreadable)
                emitAll(memoryBooksSettings.latest.filterNotNull().map { memoryBooksRowOf(it) })
            }
        }
    }

    val uiState: StateFlow<SettingsUiState> =
        combine(
            serverConfig.observe(),
            personas.personas,
            lease.protectionStatus,
            apiConnections.connection,
            personas.pageState
        ) { config, list, protection, connection, page ->
            settingsUiState(config, list, protection, BuildConfig.VERSION_NAME, connection, page)
        }
            .combine(memoryBooksRow) { state, row -> state.copy(memoryBooks = row) }
            .combine(presets.presets) { state, list -> state.copy(presets = presetsRowOf(list)) }
            .combine(voices.service) { state, service -> state.copy(voice = service) }
            .combine(pictures.settings) { state, settings -> state.copy(pictures = settings) }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT),
                SettingsUiState(appVersion = BuildConfig.VERSION_NAME)
            )

    /**
     * The Appearance row's choice; null until it is read. On its own, not in [uiState]: that one waits
     * for SillyTavern's answers, and this row works without them.
     */
    val appearance: StateFlow<Appearance?> = appearanceRepository.appearance

    fun onAppearancePicked(appearance: Appearance) = appearanceRepository.choose(appearance)

    private companion object {
        val STOP_TIMEOUT = 5.seconds
    }
}

internal fun presetsRowOf(presets: Presets?): PresetsRow = when {
    presets == null -> PresetsRow.Checking
    !presets.isChatCompletion -> PresetsRow.OtherApi
    else -> presets.selected?.let { PresetsRow.Using(it) } ?: PresetsRow.NoneInUse
}

internal fun memoryBooksRowOf(setup: MemoryBooksSetup): MemoryBooksRow =
    setup.defaultProfile?.let { MemoryBooksRow.Named(it.name) } ?: MemoryBooksRow.Unreadable

internal fun settingsUiState(
    config: ServerConfig?,
    personas: List<Persona>?,
    protection: ProtectionStatus,
    appVersion: String,
    connection: ApiConnection? = null,
    page: PageState = PageState.Ready
) = SettingsUiState(
    defaultPersona = when {
        personas == null -> DefaultPersona.Checking
        else -> personas.firstOrNull { it.isDefault }?.let { DefaultPersona.Named(it.name) } ?: DefaultPersona.None
    },
    apiConnection = ApiRowStatus(connection),
    serverAddress = config?.baseUrl?.substringAfter("://"),
    hasLogin = config?.username != null,
    protection = protection,
    sillyTavernUnavailable = page is PageState.Error,
    appVersion = appVersion
)
