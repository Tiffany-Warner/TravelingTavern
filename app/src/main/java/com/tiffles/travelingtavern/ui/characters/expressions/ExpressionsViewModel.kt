package com.tiffles.travelingtavern.ui.characters.expressions

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PhotoCrop
import com.tiffles.travelingtavern.domain.model.expressions.Emotion
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionPicture
import com.tiffles.travelingtavern.domain.model.expressions.ExpressionsResult
import com.tiffles.travelingtavern.domain.model.expressions.PickedExpression
import com.tiffles.travelingtavern.domain.model.expressions.ZipLook
import com.tiffles.travelingtavern.domain.repository.CharacterRepository
import com.tiffles.travelingtavern.domain.repository.EmotionRepository
import com.tiffles.travelingtavern.domain.repository.ExpressionRepository
import com.tiffles.travelingtavern.domain.repository.PageRepository
import com.tiffles.travelingtavern.domain.repository.PickedExpressionRepository
import com.tiffles.travelingtavern.domain.usecase.connection.IsServerInReachUseCase
import com.tiffles.travelingtavern.domain.usecase.expressions.AddExpressionsFromZipUseCase
import com.tiffles.travelingtavern.ui.components.PicturesProblem
import com.tiffles.travelingtavern.ui.components.PicturesReader
import com.tiffles.travelingtavern.ui.navigation.Routes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import kotlin.time.Duration.Companion.seconds

/** A character's pictures for each emotion: adding one or many, changing and removing. */
@HiltViewModel
class ExpressionsViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    characters: CharacterRepository,
    page: PageRepository,
    private val expressions: ExpressionRepository,
    private val picked: PickedExpressionRepository,
    private val addFromZip: AddExpressionsFromZipUseCase,
    private val isServerInReach: IsServerInReachUseCase,
    private val emotions: EmotionRepository
) : ViewModel() {

    private val characterId: String = checkNotNull(savedState[Routes.FullScreen.Expressions.ARG_CHARACTER_ID])

    private val state = MutableStateFlow(ExpressionsUiState())

    private val reader = PicturesReader(viewModelScope, page, isChanging = { state.value.isChanging }, read = ::read)

    val uiState: StateFlow<ExpressionsUiState> = combine(
        state, characters.characters, reader.status, emotions.preparation
    ) { now, library, status, preparation ->
        now.copy(
            name = library?.find { it.id == characterId }?.name.orEmpty(),
            problem = status.problem,
            isConnecting = status.isConnecting,
            preparation = preparation
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), ExpressionsUiState())

    private val _events = Channel<ExpressionEvent>(Channel.BUFFERED)
    val events: Flow<ExpressionEvent> = _events.receiveAsFlow()

    private var zipWork: Job? = null

    fun onShown() = reader.onShown()

    fun onHidden() = reader.onHidden()

    fun retry() = reader.retry()

    /** What was read before stays meanwhile, and also when it fails. */
    private suspend fun read(): PicturesProblem? =
        when (val result = expressions.load(characterId, hadSome = !state.value.pictures.isNullOrEmpty())) {
            is ExpressionsResult.Loaded -> {
                state.update { it.withPictures(result.pictures).copy(asksAi = result.asksAi) }
                null
            }
            ExpressionsResult.NoAnswer -> PicturesProblem.NotConnected(PageError.Unreachable)
            ExpressionsResult.LoginRefused -> PicturesProblem.NotConnected(PageError.AuthFailed)
            ExpressionsResult.Failed -> PicturesProblem.NotLoaded
        }

    /** Try again, after emotions didn't get ready. */
    fun prepareAgain() = emotions.prepareAgain()

    /** A tap on the cell of [emotion]. */
    fun open(emotion: Emotion) {
        val now = state.value
        val pictures = now.pictures ?: return
        if (now.isChanging) return
        val picture = pictures[emotion] ?: return chooseFor(emotion, replaces = false)
        state.value = now.copy(sheet = ExpressionSheet.Large(emotion))
        lookIfMoving(emotion, picture.url)
    }

    /** The picture for [emotion] has arrived in its sheet: only then the phone can tell whether it moves. */
    fun onLargeShown(emotion: Emotion) {
        state.value.pictures?.get(emotion)?.let { lookIfMoving(emotion, it.url) }
    }

    private fun lookIfMoving(emotion: Emotion, url: String) {
        viewModelScope.launch {
            if (!picked.isShownOneMoving(url)) return@launch
            state.update { if (it.sheet == ExpressionSheet.Large(emotion)) it.copy(sheet = ExpressionSheet.Large(emotion, isMoving = true)) else it }
        }
    }

    /** Change picture. */
    fun change(emotion: Emotion) = chooseFor(emotion, replaces = true)

    /** [replaces]: the user knows that there is one. Kept, as Android may close the app while a picture is picked. */
    private fun chooseFor(emotion: Emotion, replaces: Boolean) {
        savedState[PICK_FOR] = emotion.name
        savedState[PICK_REPLACES] = replaces
        state.update { it.copy(sheet = ExpressionSheet.Sources(emotion)) }
    }

    fun closeSheet() = state.update { if (it.isChanging) it else it.copy(sheet = null) }

    /** The user picked the picture at [uri]. One that moves is sent as it is, any other goes to the crop screen. */
    fun onPicked(uri: String) {
        val emotion = pickFor() ?: return
        if (state.value.isChanging) return
        startAdding(emotion)
        viewModelScope.launch {
            if (picked.isMoving(uri)) sendToTheEnd(emotion, uri, PhotoCrop.Full) else endChange { it.copy(adding = null, crop = uri) }
        }
    }

    fun onCropped(crop: PhotoCrop) {
        val uri = state.value.crop ?: return
        val emotion = pickFor() ?: return
        startAdding(emotion)
        viewModelScope.launch { sendToTheEnd(emotion, uri, crop) }
    }

    fun cancelCrop() = state.update { it.copy(crop = null) }

    private fun pickFor(): Emotion? = savedState.get<String>(PICK_FOR)?.let { name -> Emotion.entries.find { it.name == name } }

    private fun startAdding(emotion: Emotion) {
        reader.onChangeStarts()
        state.update { it.copy(sheet = null, crop = null, adding = emotion) }
    }

    /** Also when the user leaves the page meanwhile: nothing would tell them that the picture wasn't added. */
    private suspend fun sendToTheEnd(emotion: Emotion, uri: String, crop: PhotoCrop) =
        withContext(NonCancellable) { send(emotion, uri, crop) }

    private suspend fun send(emotion: Emotion, uri: String, crop: PhotoCrop) {
        val event = when (val picture = picked.read(uri, crop)) {
            is PickedExpression.Ready -> {
                val change = expressions.add(characterId, emotion, picture.file, mayReplace = savedState[PICK_REPLACES] ?: false)
                noteChange(change.now)
                ExpressionEvent.NotAdded.takeUnless { change.isDone }
            }
            PickedExpression.TooLarge -> ExpressionEvent.TooLarge
            PickedExpression.Unreadable -> ExpressionEvent.NotAdded
        }
        endChange { it.copy(adding = null) }
        event?.let(_events::trySend)
    }

    fun askToRemove(emotion: Emotion) = state.update { if (it.isChanging) it else it.copy(sheet = null, removal = ExpressionRemoval(emotion)) }

    fun keep() = state.update { if (it.isChanging) it else it.copy(removal = null) }

    fun remove() {
        val now = state.value
        val removal = now.removal ?: return
        if (now.isChanging) return
        val picture = now.pictures?.get(removal.emotion) ?: return keep()
        reader.onChangeStarts()
        state.update { it.copy(removal = removal.copy(isWorking = true)) }
        viewModelScope.launch {
            val change = expressions.remove(characterId, removal.emotion, picture)
            noteChange(change.now)
            endChange { it.copy(removal = null) }
            if (!change.isDone) _events.trySend(ExpressionEvent.NotRemoved)
        }
    }

    /** The user picked the ZIP file at [uri]: looks inside. */
    fun onZipPicked(uri: String) {
        if (state.value.isChanging) return
        zipWork?.cancel()
        state.update { it.copy(sheet = ExpressionSheet.ZipLooking) }
        zipWork = viewModelScope.launch {
            val sheet = when (val look = picked.lookInside(uri)) {
                is ZipLook.Found -> ExpressionSheet.ZipOpen(look.zip)
                ZipLook.None -> ExpressionSheet.ZipFailed(ZipProblem.NoEmotions)
                ZipLook.TooLarge -> ExpressionSheet.ZipFailed(ZipProblem.TooLarge)
                ZipLook.Unreadable -> ExpressionSheet.ZipFailed(ZipProblem.Unreadable)
            }
            state.update { if (it.sheet == ExpressionSheet.ZipLooking) it.copy(sheet = sheet) else it }
        }
    }

    /** Add, or Add the rest. */
    fun addZip() {
        val now = state.value
        val open = now.sheet as? ExpressionSheet.ZipOpen ?: return
        val pictures = now.pictures ?: return
        if (now.isChanging || open.rest.isEmpty()) return
        reader.onChangeStarts()
        val isOutOfReach = reader.isOutOfReach
        state.update {
            it.copy(sheet = open.copy(isRunning = true, number = open.added.size + 1, isOutOfReach = isOutOfReach, lostConnection = false))
        }
        zipWork = viewModelScope.launch {
            val watch = launch { watchServer() }
            val run = addFromZip(
                characterId = characterId,
                zip = open.zip,
                wanted = open.rest,
                // The sheet said how many these are.
                mayReplace = open.rest intersect pictures.keys,
                onAdding = { updateZip { it.copy(number = it.added.size + 1) } },
                onChange = { added, pictures ->
                    noteChange(pictures)
                    if (pictures != null) updateZip { it.copy(isOutOfReach = false) }
                    if (added != null) updateZip { it.copy(added = it.added + added) }
                }
            )
            watch.cancel()
            val hasAdded = run.added.isNotEmpty() || open.added.isNotEmpty()
            if (run.isReadable || hasAdded) endZip { it.copy(unusable = it.unusable + setOfNotNull(run.unusable), lostConnection = run.lostConnection) }
            else endChange { it.copy(sheet = ExpressionSheet.ZipFailed(ZipProblem.Unreadable)) }
        }
    }

    /** While a picture takes long: looks whether the server can be reached at all, for the line in the sheet. */
    private suspend fun watchServer() {
        state.map { (it.sheet as? ExpressionSheet.ZipOpen)?.number }.distinctUntilChanged().collectLatest {
            if ((state.value.sheet as? ExpressionSheet.ZipOpen)?.isOutOfReach != true) delay(LONG_FOR_ONE)
            while (true) {
                if (reader.isShown) isServerInReach().let { isInReach -> updateZip { it.copy(isOutOfReach = !isInReach) } }
                delay(LONG_FOR_ONE)
            }
        }
    }

    /** Stop, or Cancel while the phone looks inside. What was added stays. */
    fun stopZip() {
        zipWork?.cancel()
        if (state.value.sheet == ExpressionSheet.ZipLooking) return closeSheet()
        // The picture that was on its way may have arrived.
        reader.readAfterChange()
        endZip { it }
    }

    /** Closes the sheet when every picture was added, else says how many were. */
    private fun endZip(change: (ExpressionSheet.ZipOpen) -> ExpressionSheet.ZipOpen) = endChange { now ->
        val open = (now.sheet as? ExpressionSheet.ZipOpen)?.let(change) ?: return@endChange now
        now.copy(sheet = if (open.added.size == open.total) null else open.copy(isRunning = false, hasRun = true, isOutOfReach = false))
    }

    private fun updateZip(change: (ExpressionSheet.ZipOpen) -> ExpressionSheet.ZipOpen) =
        state.update { now -> (now.sheet as? ExpressionSheet.ZipOpen)?.let { now.copy(sheet = change(it)) } ?: now }

    /** [pictures]: what SillyTavern has after a change; null when that couldn't be read. */
    private fun noteChange(pictures: Map<Emotion, ExpressionPicture>?) {
        if (pictures == null) return reader.readAfterChange()
        state.update { it.withPictures(pictures) }
        reader.onReadWithChange()
    }

    private fun endChange(end: (ExpressionsUiState) -> ExpressionsUiState) {
        state.update(end)
        reader.onChangeEnds()
    }

    private companion object {
        const val PICK_FOR = "pickFor"
        const val PICK_REPLACES = "pickReplaces"
        val STOP_TIMEOUT = 5.seconds

        /** Most pictures are added sooner. */
        val LONG_FOR_ONE = 10.seconds
    }
}

/** With [now] as its pictures. What was open for one that is gone closes. */
private fun ExpressionsUiState.withPictures(now: Map<Emotion, ExpressionPicture>): ExpressionsUiState = copy(
    pictures = now,
    reads = reads + 1,
    sheet = sheet.takeUnless { it is ExpressionSheet.Large && it.emotion !in now },
    removal = removal.takeUnless { it != null && !it.isWorking && it.emotion !in now }
)
