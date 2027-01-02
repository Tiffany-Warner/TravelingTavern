package com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksProfile
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryBooksSetup
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPrompt
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileConnection
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileFields
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileLock
import com.tiffles.travelingtavern.domain.model.memorybooks.ProfileRules
import com.tiffles.travelingtavern.domain.repository.MemoryBooksException
import com.tiffles.travelingtavern.domain.repository.MemoryBooksFailure
import com.tiffles.travelingtavern.domain.repository.MemoryBooksSettingsRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.ui.components.EditorDraft
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.round
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.serialization.Serializable

/** Editing a profile, or a new one copied from it (New profile from the default, Duplicate from any). */
enum class ProfileEditorMode { Edit, New, Duplicate }

/** The choice sheet open over the editor. */
enum class ProfileEditorPicker { Connection, Prompt }

/** The fields the editor shows, as typed. [temperature] is shown even when the profile has none (0.7, Memory Books' own). */
@Serializable
data class ProfileDraft(
    val name: String,
    val connection: ProfileConnection,
    val model: String,
    val temperature: Double,
    val prompt: String?,
    val makeDefault: Boolean
)

/** What was changed and not saved, with the profile's fields as they were loaded. */
@Serializable
private data class UnsavedProfile(val draft: ProfileDraft, val original: ProfileDraft)

/** What the editor lets the user change. */
data class ProfileAccess(val name: Boolean, val connection: Boolean, val prompt: Boolean, val makeDefault: Boolean)

/** What the editor says it can't change, and why. */
enum class ProfileNote { Builtin, OwnKey, BoundConnection, Unknown, CopyKeepsConnection, LastProfile }

/** Something for the screen to do once. */
enum class ProfileEditorEvent { Done, Failed, Gone }

sealed interface ProfileEditorUiState {
    data object Loading : ProfileEditorUiState
    data object LoadFailed : ProfileEditorUiState

    /** The profile isn't at its place in Memory Books' list any more (changed in SillyTavern). */
    data object Gone : ProfileEditorUiState

    /**
     * [source]: the profile edited, or the one a new profile copies. [prompts]: null when Memory
     * Books' prompt file can't be read.
     */
    data class Editing(
        val mode: ProfileEditorMode,
        val source: MemoryBooksProfile,
        val draft: ProfileDraft,
        val original: ProfileDraft,
        val access: ProfileAccess,
        val notes: List<ProfileNote>,
        val providers: List<ProfileConnection.Provider>,
        val prompts: List<MemoryPrompt>?,
        val canDelete: Boolean,
        val picker: ProfileEditorPicker? = null,
        val isWorking: Boolean = false,
        val showDiscard: Boolean = false,
        val confirmDelete: Boolean = false
    ) : ProfileEditorUiState {
        val hasChanges: Boolean get() = draft != original
        val canSave: Boolean get() = !isWorking && draft.name.isNotBlank() && (mode != ProfileEditorMode.Edit || hasChanges)

        /** Model and temperature belong to the connection; SillyTavern's own has them in SillyTavern. */
        val showsModel: Boolean get() = draft.connection != ProfileConnection.SameAsSillyTavern

        /**
         * Same as SillyTavern and Memory Books' providers. Custom only for a profile that has it already:
         * a new Custom connection needs an address, set in full SillyTavern (as Full Manual, never offered).
         */
        val connectionChoices: List<ProfileConnection>
            get() = listOf(ProfileConnection.SameAsSillyTavern) + providers +
                listOf(ProfileConnection.Custom).filter { it == original.connection }

        /** The prompt file's prompts; the profile's own key too (named by its key) when the file doesn't list it. */
        val promptChoices: List<MemoryPrompt>
            get() {
                val listed = prompts.orEmpty()
                val missing = draft.prompt?.takeIf { key -> key.isNotEmpty() && listed.none { it.key == key } }
                return listed + listOfNotNull(missing?.let { MemoryPrompt(it, it) })
            }
    }
}

/**
 * The profile editor: name, connection with model and temperature, memory prompt and the Default
 * switch. Saving changes only what the editor shows and keeps every other field of the profile;
 * a new profile is a copy of its source with every field, saved only on Save. Read-only profiles
 * (their own API key, a bound SillyTavern connection) show their fields off, with Edit in full SillyTavern.
 */
@HiltViewModel
class ProfileEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: MemoryBooksSettingsRepository,
    page: PageRepository
) : ViewModel() {

    private val mode = when (savedStateHandle.get<String>(Routes.FullScreen.MemoryBooksProfile.ARG_MODE)) {
        Routes.FullScreen.MemoryBooksProfile.MODE_NEW -> ProfileEditorMode.New
        Routes.FullScreen.MemoryBooksProfile.MODE_DUPLICATE -> ProfileEditorMode.Duplicate
        else -> ProfileEditorMode.Edit
    }
    private val index: Int = checkNotNull(savedStateHandle[Routes.FullScreen.MemoryBooksProfile.ARG_INDEX])
    private val key: String = checkNotNull(savedStateHandle[Routes.FullScreen.MemoryBooksProfile.ARG_KEY])

    /** Memory Books' profiles when the editor opened: a new profile is one whose key isn't among them. */
    private var profilesAtOpen: List<MemoryBooksProfile> = emptyList()

    private val unsaved = EditorDraft(savedStateHandle, UnsavedProfile.serializer())

    private val _uiState = MutableStateFlow<ProfileEditorUiState>(ProfileEditorUiState.Loading)
    val uiState: StateFlow<ProfileEditorUiState> = _uiState.asStateFlow()

    private val _events = Channel<ProfileEditorEvent>(Channel.BUFFERED)
    val events: Flow<ProfileEditorEvent> = _events.receiveAsFlow()

    init {
        load()
        // Retry in the connection banner loads the page; the editor then loads by itself.
        viewModelScope.launch { page.pageReady.collect { if (_uiState.value is ProfileEditorUiState.LoadFailed) load() } }
        viewModelScope.launch {
            _uiState.filterIsInstance<ProfileEditorUiState.Editing>().collect { state -> unsaved.keep(if (state.hasChanges) state.unsaved() else null) }
        }
    }

    fun retry() = load()

    private fun load() {
        _uiState.value = ProfileEditorUiState.Loading
        viewModelScope.launch {
            val setup = repository.setup().getOrElse {
                _uiState.value = ProfileEditorUiState.LoadFailed
                return@launch
            }
            profilesAtOpen = setup.profiles
            val prompts = repository.prompts().getOrNull()?.prompts
            val source = setup.profiles.firstOrNull { it.index == index && it.key == key }
            _uiState.value = source?.let { editingState(mode, it, setup, prompts).withUnsaved() } ?: ProfileEditorUiState.Gone
        }
    }

    private fun ProfileEditorUiState.Editing.unsaved() = UnsavedProfile(draft, original)

    private fun ProfileEditorUiState.Editing.withUnsaved(): ProfileEditorUiState.Editing =
        unsaved.read()?.let { copy(draft = it.draft, original = it.original) } ?: this

    /** The temperature keeps one decimal, as the slider shows it. */
    fun update(draft: ProfileDraft) =
        updateEditing { it.copy(draft = draft.copy(temperature = tenths(draft.temperature))) }

    fun openPicker(picker: ProfileEditorPicker) = updateEditing { it.copy(picker = picker) }

    fun closePicker() = updateEditing { it.copy(picker = null) }

    fun save() {
        val state = _uiState.value as? ProfileEditorUiState.Editing ?: return
        if (!state.canSave) return
        _uiState.value = state.copy(isWorking = true)
        val fields = state.fieldsToSave()
        val makeDefault = state.draft.makeDefault && !state.original.makeDefault
        viewModelScope.launch {
            val result = when (state.mode) {
                ProfileEditorMode.Edit ->
                    if (fields == ProfileFields() && !makeDefault) Result.success(Unit)
                    else repository.saveProfile(state.source.ref, fields, makeDefault).map { }
                ProfileEditorMode.New, ProfileEditorMode.Duplicate ->
                    repository.createProfile(state.source.ref, fields, state.draft.makeDefault).map { }
                        .recoverIfSaved(fields.name)
            }
            finish(result)
        }
    }

    fun requestDelete() = updateEditing { it.copy(confirmDelete = true) }

    fun cancelDelete() = updateEditing { it.copy(confirmDelete = false) }

    fun delete() {
        val state = _uiState.value as? ProfileEditorUiState.Editing ?: return
        if (state.isWorking || !state.canDelete) return
        _uiState.value = state.copy(isWorking = true, confirmDelete = false)
        viewModelScope.launch { finish(repository.deleteProfile(state.source.ref).map { }) }
    }

    /** Back: asks first when changes would be thrown away; never waits. */
    fun back() {
        val state = _uiState.value
        if (state is ProfileEditorUiState.Editing && state.hasChanges && !state.isWorking) {
            _uiState.value = state.copy(showDiscard = true)
        } else {
            _events.trySend(ProfileEditorEvent.Done)
        }
    }

    fun keepEditing() = updateEditing { it.copy(showDiscard = false) }

    fun discard() {
        updateEditing { it.copy(showDiscard = false) }
        _events.trySend(ProfileEditorEvent.Done)
    }

    /**
     * A new profile whose answer didn't come may still have been saved by the page. It counts as saved
     * when Memory Books now has a profile with a key it didn't have when the editor opened, named as the
     * page names it ([name] made unique), so a second Save can't make a copy of it.
     */
    private suspend fun Result<Unit>.recoverIfSaved(name: String?): Result<Unit> {
        val failure = exceptionOrNull() as? MemoryBooksException ?: return this
        if (failure.failure != MemoryBooksFailure.Failed || name == null) return this
        val known = profilesAtOpen.map { it.key }.toSet()
        val expected = ProfileRules.newName(name, profilesAtOpen)
        val saved = repository.setup().getOrNull()?.profiles?.any { it.key !in known && it.name == expected } == true
        return if (saved) Result.success(Unit) else this
    }

    private suspend fun finish(result: Result<Unit>) {
        result.fold(
            onSuccess = { _events.send(ProfileEditorEvent.Done) },
            onFailure = {
                updateEditing { it.copy(isWorking = false) }
                val gone = (it as? MemoryBooksException)?.failure == MemoryBooksFailure.Gone
                _events.send(if (gone) ProfileEditorEvent.Gone else ProfileEditorEvent.Failed)
            }
        )
    }

    private fun updateEditing(change: (ProfileEditorUiState.Editing) -> ProfileEditorUiState.Editing) =
        _uiState.update { if (it is ProfileEditorUiState.Editing) change(it) else it }

    internal companion object {
        /** Memory Books' own temperature for a profile without one. */
        const val DEFAULT_TEMPERATURE = 0.7
    }
}

/**
 * The editor for [source] in [mode]: what it shows, what may change, and why not. A new profile
 * starts with [source]'s fields and a name Memory Books doesn't have yet.
 */
internal fun editingState(
    mode: ProfileEditorMode,
    source: MemoryBooksProfile,
    setup: MemoryBooksSetup,
    prompts: List<MemoryPrompt>?
): ProfileEditorUiState.Editing {
    val editing = mode == ProfileEditorMode.Edit
    val isDefault = editing && setup.isDefault(source)
    val name = when (mode) {
        ProfileEditorMode.Edit -> source.name
        ProfileEditorMode.New -> ProfileRules.newName(ProfileRules.NEW_NAME, setup.profiles)
        ProfileEditorMode.Duplicate -> ProfileRules.newName(ProfileRules.copyName(source.name), setup.profiles)
    }
    val draft = ProfileDraft(
        name = name,
        connection = source.connection,
        model = source.model.orEmpty(),
        temperature = tenths(source.temperature ?: ProfileEditorViewModel.DEFAULT_TEMPERATURE),
        prompt = source.prompt,
        makeDefault = isDefault
    )
    val locked = source.lock != null
    val builtinHere = editing && source.builtin
    val access = ProfileAccess(
        name = !editing || (!locked && !source.builtin),
        connection = !locked && !builtinHere,
        prompt = !locked && !source.oldCustomPrompt && prompts != null,
        makeDefault = !isDefault
    )
    return ProfileEditorUiState.Editing(
        mode = mode,
        source = source,
        draft = draft,
        original = draft,
        access = access,
        notes = notesFor(mode, source, setup),
        providers = setup.providers,
        prompts = prompts,
        canDelete = editing && ProfileRules.canDelete(source, setup.profiles)
    )
}

private fun notesFor(mode: ProfileEditorMode, source: MemoryBooksProfile, setup: MemoryBooksSetup): List<ProfileNote> = buildList {
    val editing = mode == ProfileEditorMode.Edit
    when {
        source.lock != null && !editing -> add(ProfileNote.CopyKeepsConnection)
        source.lock != null -> add(
            when (source.lock) {
                ProfileLock.OwnKey -> ProfileNote.OwnKey
                ProfileLock.BoundConnection -> ProfileNote.BoundConnection
                ProfileLock.Unknown -> ProfileNote.Unknown
            }
        )
        editing && source.builtin -> add(ProfileNote.Builtin)
    }
    if (editing && !source.builtin && setup.profiles.size <= 1) add(ProfileNote.LastProfile)
}

/**
 * The fields to send: for an edit, each field the user may change and did; for a new profile, its
 * name and each changed field (every other field is copied from the source by Memory Books' page).
 */
internal fun ProfileEditorUiState.Editing.fieldsToSave(): ProfileFields {
    val d = draft
    val o = original
    val newProfile = mode != ProfileEditorMode.Edit
    val connectionChanged = access.connection && d.connection != o.connection
    val modelShown = d.connection != ProfileConnection.SameAsSillyTavern
    return ProfileFields(
        name = d.name.trim().takeIf { access.name && (newProfile || it != o.name) },
        connection = d.connection.takeIf { connectionChanged },
        model = d.model.trim().takeIf { access.connection && modelShown && it != o.model },
        temperature = d.temperature.takeIf { access.connection && modelShown && abs(it - o.temperature) > TEMPERATURE_EPSILON },
        prompt = d.prompt.takeIf { access.prompt && it != o.prompt }
    )
}

private const val TEMPERATURE_EPSILON = 0.001

/**
 * [value] to one decimal, as the slider shows it. The editor starts from the rounded value too, so
 * a desktop temperature like 0.75 isn't sent as 0.8 unless the user moves the slider.
 */
internal fun tenths(value: Double): Double = round(value * 10) / 10.0
