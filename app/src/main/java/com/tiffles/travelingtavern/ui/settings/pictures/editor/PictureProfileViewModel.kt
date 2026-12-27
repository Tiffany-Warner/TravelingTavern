package com.tiffles.travelingtavern.ui.settings.pictures.editor

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.pictures.MomentDescriber
import com.tiffles.travelingtavern.domain.model.pictures.PictureChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureModel
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.pictures.PictureShape
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PictureRepository
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/**
 * What is filled in for a profile. [service] and [model] are null until one is picked; full SillyTavern's setup never has a model.
 * [describer]: the connection profile that describes the moment; null: the chat's AI.
 */
data class PictureProfileDraft(
    val name: String = "",
    val service: PictureService? = null,
    val model: PictureModel? = null,
    val shape: PictureShape = PictureShape.Tall,
    val style: String = "",
    val describer: String? = null
)

enum class PictureProfileProblem { NameTaken, Newer, Failed, NotDeleted }

enum class PictureProfileDialog { Delete, Discard }

sealed interface PictureProfileUiState {
    data object Loading : PictureProfileUiState

    data class Error(val error: PageError) : PictureProfileUiState

    /**
     * [savedName]: the profile's name in SillyTavern; null while it isn't saved there, so there is nothing to delete or
     * duplicate. [canDuplicate]: there is room for one more. [hasSavedKey]: SillyTavern has a key for the picked service.
     * [describers]: the connection profiles that can describe the moment.
     */
    data class Content(
        val draft: PictureProfileDraft = PictureProfileDraft(),
        val savedName: String? = null,
        val isDefault: Boolean = false,
        val canDuplicate: Boolean = false,
        val hasSavedKey: Boolean = false,
        val describers: List<MomentDescriber> = emptyList(),
        val isWorking: Boolean = false,
        val problem: PictureProfileProblem? = null,
        val dialog: PictureProfileDialog? = null
    ) : PictureProfileUiState {
        val isSaved: Boolean get() = savedName != null

        /** The connection profile that was picked isn't in SillyTavern anymore. */
        val isDescriberGone: Boolean get() = draft.describer != null && describers.none { it.id == draft.describer }

        /** [hasTypedKey]: there is something in the key field, which isn't in this state. */
        fun canSave(hasTypedKey: Boolean): Boolean = !isWorking && draft.name.isNotBlank() && when (draft.service?.hasModels) {
            null -> false
            true -> draft.model != null && (hasTypedKey || hasSavedKey)
            false -> true
        }
    }
}

/**
 * The editor of a picture profile, or of a new one. What is filled in survives Android closing the app, except the key.
 * When the profile is changed elsewhere meanwhile, only what the user changed here stays.
 * Duplicate goes on with a copy, which is only saved by Save.
 */
@HiltViewModel
class PictureProfileViewModel @Inject constructor(
    private val savedStateHandle: SavedStateHandle,
    private val pictures: PictureRepository,
    private val page: PageRepository
) : ViewModel() {

    /**
     * The API key field. Not in the UI state or saved anywhere, and emptied by every save. A save that failed puts the key
     * back, so trying again can't quietly go on without it.
     */
    val keyField = TextFieldState()

    private val local = MutableStateFlow(
        LocalState(id = savedStateHandle[KEY_ID] ?: startId(), draft = savedStateHandle.draft(KEY_DRAFT), base = savedStateHandle.draft(KEY_BASE))
    )

    // A channel: the end of a save during a rotation waits for the screen.
    private val _closed = Channel<Unit>(Channel.BUFFERED)

    /** The profile was saved or deleted, or its changes were thrown away: back to the list. */
    val closed: Flow<Unit> = _closed.receiveAsFlow()

    // Eagerly: the model page, over this one, hands its pick over while nobody watches the state.
    val uiState: StateFlow<PictureProfileUiState> = combine(page.pageState, pictures.settings, local) { state, settings, local ->
        when {
            settings != null && local.draft != null -> contentOf(settings, local, local.draft)
            state is PageState.Error -> PictureProfileUiState.Error(state.error)
            else -> PictureProfileUiState.Loading
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, PictureProfileUiState.Loading)

    init {
        viewModelScope.launch {
            pictures.settings.filterNotNull().collect(::follow)
        }
    }

    fun retryPage() = page.retry()

    fun setName(name: String) = edit { it.copy(name = name) }

    /** A service from the sheet. The model and the key that was typed belong to the one before; an empty name gets its name. */
    fun pickService(service: PictureService) = edit { draft ->
        if (service == draft.service) return@edit draft
        keyField.clearText()
        val name = draft.name.ifBlank { pictures.settings.value?.freeName(service.title) ?: service.title }
        draft.copy(name = name, service = service, model = null)
    }

    /** [service]: the one [model] was picked from, whatever the profile changed to elsewhere meanwhile. */
    fun pickModel(service: PictureService, model: PictureModel) = edit { it.copy(service = service, model = model) }

    fun setShape(shape: PictureShape) = edit { it.copy(shape = shape) }

    fun setStyle(style: String) = edit { it.copy(style = style) }

    /** Who describes the moment: the connection profile [id], or null for the chat's AI. */
    fun setDescriber(id: String?) = edit { it.copy(describer = id) }

    fun save() {
        val now = content() ?: return
        val key = keyField.text.toString().trim()
        if (!now.canSave(key.isNotEmpty())) return
        val profile = now.draft.toProfile(local.value.id) ?: return
        if (pictures.settings.value?.isNameTaken(profile.name, profile.id) == true) {
            local.update { it.copy(problem = PictureProfileProblem.NameTaken) }
            return
        }
        keyField.clearText()
        work(closes = true) {
            pictures.save(profile, key).also { if (it != PictureChange.Saved) putKeyBack(key, profile.service) }
        }
    }

    fun useByDefault() {
        val now = content() ?: return
        if (now.isSaved && !now.isDefault) work(closes = false) { pictures.makeDefault(local.value.id) }
    }

    fun duplicate() {
        val now = content() ?: return
        val name = pictures.settings.value?.freeName(now.draft.name.trim()) ?: return
        if (!now.canDuplicate || now.isWorking) return
        val id = newId()
        local.update { it.copy(id = id, problem = null) }
        keep(now.draft.copy(name = name), base = null)
    }

    fun askToDelete() {
        if (content()?.let { it.isSaved && !it.isWorking } == true) show(PictureProfileDialog.Delete)
    }

    fun delete() {
        if (content()?.dialog != PictureProfileDialog.Delete) return
        show(null)
        work(closes = true, failure = PictureProfileProblem.NotDeleted) { pictures.delete(local.value.id) }
    }

    /** Back: asks first when something would be lost. While something is saved it waits for that. */
    fun back() {
        val now = content()
        when {
            now?.isWorking == true -> Unit
            now != null && hasChanges(now.draft) -> show(PictureProfileDialog.Discard)
            else -> close()
        }
    }

    fun discard() {
        show(null)
        close()
    }

    fun closeDialog() = show(null)

    private fun hasChanges(draft: PictureProfileDraft): Boolean {
        return draft != (local.value.base ?: PictureProfileDraft()) || keyField.text.isNotBlank()
    }

    private fun putKeyBack(key: String, service: PictureService) {
        if (keyField.text.isEmpty() && local.value.draft?.service == service) keyField.setTextAndPlaceCursorAtEnd(key)
    }

    /**
     * Takes over the profile as SillyTavern has it now, except what the user changed. One that was deleted elsewhere closes
     * the editor, or with changes goes on as a new one. Not during a change: [settings] may hold values that end up unsaved.
     */
    private fun follow(settings: PictureSettings) {
        val now = local.value
        if (now.isWorking || !settings.isSupported || settings.isNewer) return
        val saved = settings.profile(now.id)?.toDraft()
        val draft = now.draft
        when {
            draft == null -> keep(saved ?: PictureProfileDraft(), base = saved)
            saved == now.base -> Unit
            saved != null -> keep(draft.following(now.base ?: PictureProfileDraft(), saved, keyField.text.isNotBlank()), base = saved)
            hasChanges(draft) -> {
                val id = newId()
                local.update { it.copy(id = id) }
                keep(draft, base = null)
            }
            else -> close()
        }
    }

    private fun work(
        closes: Boolean,
        failure: PictureProfileProblem = PictureProfileProblem.Failed,
        change: suspend () -> PictureChange
    ) {
        if (local.value.isWorking) return
        local.update { it.copy(isWorking = true, problem = null) }
        viewModelScope.launch {
            val problem = change().problem(failure)
            local.update { it.copy(isWorking = false, problem = problem) }
            if (closes && problem == null) close() else pictures.settings.value?.let(::follow)
        }
    }

    private fun close() {
        _closed.trySend(Unit)
    }

    private fun show(dialog: PictureProfileDialog?) = local.update { it.copy(dialog = dialog) }

    private fun edit(change: (PictureProfileDraft) -> PictureProfileDraft) {
        val now = local.value
        if (now.draft == null || now.isWorking) return
        keep(change(now.draft), now.base)
        local.update { it.copy(problem = null) }
    }

    private fun keep(draft: PictureProfileDraft, base: PictureProfileDraft?) {
        savedStateHandle[KEY_DRAFT] = draft.toTexts()
        savedStateHandle[KEY_BASE] = base?.toTexts()
        local.update { it.copy(draft = draft, base = base) }
    }

    private fun content(): PictureProfileUiState.Content? = uiState.value as? PictureProfileUiState.Content

    /** The profile to edit, or the id a new one will have: kept, so a save that is tried again never makes a second one. */
    private fun startId(): String =
        savedStateHandle.get<String>(Routes.FullScreen.PictureProfile.ARG_ID)?.also { savedStateHandle[KEY_ID] = it } ?: newId()

    private fun newId(): String = UUID.randomUUID().toString().also { savedStateHandle[KEY_ID] = it }

    private data class LocalState(
        val id: String,
        /** Null until SillyTavern reported the profile. */
        val draft: PictureProfileDraft?,
        /** The profile as SillyTavern had it when [draft] last followed it; null for one it doesn't have. */
        val base: PictureProfileDraft?,
        val isWorking: Boolean = false,
        val problem: PictureProfileProblem? = null,
        val dialog: PictureProfileDialog? = null
    )

    private companion object {
        const val KEY_ID = "pictureProfileId"

        fun contentOf(settings: PictureSettings, local: LocalState, draft: PictureProfileDraft): PictureProfileUiState.Content {
            val saved = settings.profile(local.id)
            return PictureProfileUiState.Content(
                draft = draft,
                savedName = saved?.name,
                isDefault = saved != null && settings.defaultId == local.id,
                canDuplicate = saved != null && settings.hasRoom,
                hasSavedKey = draft.service in settings.keys,
                describers = settings.describers,
                isWorking = local.isWorking,
                problem = local.problem,
                dialog = local.dialog
            )
        }
    }
}

/** [failure]: what to say when it failed. */
private fun PictureChange.problem(failure: PictureProfileProblem): PictureProfileProblem? = when (this) {
    PictureChange.Saved -> null
    PictureChange.Newer -> PictureProfileProblem.Newer
    PictureChange.Failed -> failure
}

private fun PictureProfile.toDraft() = PictureProfileDraft(name, service, model.takeIf { service.hasModels }, shape, style, describer)

private fun PictureProfileDraft.toProfile(id: String): PictureProfile? {
    val service = service ?: return null
    if (!service.hasModels) return PictureProfile(id, name.trim(), service, PictureModel.None, describer = describer)
    return PictureProfile(id, name.trim(), service, model ?: return null, shape, style.trim(), describer)
}

/**
 * This draft with [saved]'s values where the user left [base]'s. Service and model go together, and stay when a key for
 * the service was typed ([hasTypedKey]).
 */
private fun PictureProfileDraft.following(base: PictureProfileDraft, saved: PictureProfileDraft, hasTypedKey: Boolean): PictureProfileDraft {
    val keepsModel = hasTypedKey || service != base.service || model != base.model
    return PictureProfileDraft(
        name = if (name == base.name) saved.name else name,
        service = if (keepsModel) service else saved.service,
        model = if (keepsModel) model else saved.model,
        shape = if (shape == base.shape) saved.shape else shape,
        style = if (style == base.style) saved.style else style,
        describer = if (describer == base.describer) saved.describer else describer
    )
}

private const val KEY_DRAFT = "pictureProfileDraft"
private const val KEY_BASE = "pictureProfileBase"

/** The draft as a list of texts, which Android can keep. */
private fun PictureProfileDraft.toTexts(): ArrayList<String> = arrayListOf(
    name, shape.name, style, service?.name.orEmpty(), model?.id.orEmpty(), model?.name.orEmpty(), (model?.takesPortrait == true).toString(),
    (model?.answersText == true).toString(), describer.orEmpty()
)

private fun SavedStateHandle.draft(key: String): PictureProfileDraft? {
    val texts = get<ArrayList<String>>(key) ?: return null
    val (name, shape, style, service, modelId) = texts
    val (modelName, takesPortrait, answersText) = texts.drop(MODEL_NAME_AT)
    return PictureProfileDraft(
        name = name,
        service = PictureService.entries.firstOrNull { it.name == service },
        model = if (modelId.isEmpty()) null else PictureModel(modelId, modelName, takesPortrait.toBoolean(), answersText.toBoolean()),
        shape = PictureShape.valueOf(shape),
        style = style,
        // Missing in a draft that an older version of the app kept.
        describer = texts.getOrNull(DESCRIBER_AT)?.ifEmpty { null }
    )
}

private const val MODEL_NAME_AT = 5
private const val DESCRIBER_AT = 8
