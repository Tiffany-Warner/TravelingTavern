package com.tiffles.travelingtavern.data.bridge

import android.util.Log
import com.tiffles.travelingtavern.data.bridge.mappers.toDomain
import com.tiffles.travelingtavern.data.session.LeaseStateStore
import com.tiffles.travelingtavern.domain.model.PageError
import com.tiffles.travelingtavern.domain.model.PageState
import com.tiffles.travelingtavern.domain.model.apiconnections.ApiConnection
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.ChatActivity
import com.tiffles.travelingtavern.domain.model.chats.ChatMindRead
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.model.lorebooks.Lorebook
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.pictures.PictureSettings
import com.tiffles.travelingtavern.domain.model.presets.Presets
import com.tiffles.travelingtavern.domain.model.voice.VoiceSettings
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

/** Everything the page has told the app through the bridge. Fed by [BridgeInstaller]. */
@Singleton
class BridgeRepository @Inject constructor(private val lease: LeaseStateStore) {

    private val _messages = MutableSharedFlow<BridgeMessage>(extraBufferCapacity = MESSAGE_BUFFER)
    private val _characters = MutableStateFlow<List<CharacterSummary>?>(null)
    private val _chatActivity = MutableStateFlow<List<ChatActivity>?>(null)
    private val _lorebooks = MutableStateFlow<List<Lorebook>?>(null)
    private val _personas = MutableStateFlow<List<Persona>?>(null)
    private val _apiConnection = MutableStateFlow<ApiConnection?>(null)
    private val _presets = MutableStateFlow<Presets?>(null)
    private val _voiceSettings = MutableStateFlow<VoiceSettings?>(null)
    private val _pictureSettings = MutableStateFlow<PictureSettings?>(null)
    private val _isReady = MutableStateFlow(false)
    private val _server = MutableStateFlow<String?>(null)
    private val _setupNeeded = MutableStateFlow(false)
    private val _isChatAtRest = MutableStateFlow(true)
    private val _pictureState = MutableStateFlow(BridgeMessage.PictureState())
    private val _generating = MutableStateFlow(false)
    private val _isEditing = MutableStateFlow(false)
    private val _stuckPage = MutableStateFlow<StuckPage?>(null)
    /** Main thread only. The message SillyTavern hasn't taken yet. */
    private var waitingMessage: BridgeMessage.SendState? = null
    private val _untakenMessages = MutableSharedFlow<BridgeMessage.SendState>(extraBufferCapacity = 4)
    private val _openChat = MutableStateFlow<ChatRef?>(null)
    private val _mindRead = MutableStateFlow<ChatMindRead?>(null)
    private val _memoryPreview = MutableStateFlow<BridgeMessage.Preview?>(null)
    private val _memoryQuestion = MutableStateFlow<BridgeMessage.MemoryQuestion?>(null)
    private val _memoryJobs = MutableStateFlow<BridgeMessage.MemoryJobs?>(null)
    private val _popupWaiting = MutableStateFlow(false)
    private val _memoryBooksOn = MutableStateFlow(false)
    private val _memoryBooksReported = MutableStateFlow(false)

    /** Every valid message, including ones handled here. One-shot events (chat changed, new message). */
    val messages: SharedFlow<BridgeMessage> = _messages.asSharedFlow()

    /** Null until the page first reports them; kept across reloads until replaced (dropped on the sign-in page). */
    val characters: StateFlow<List<CharacterSummary>?> = _characters.asStateFlow()

    /** Latest activity per chat file. Null until the page first reports it. */
    val chatActivity: StateFlow<List<ChatActivity>?> = _chatActivity.asStateFlow()

    /** Every lorebook. Null until the page first reports them. */
    val lorebooks: StateFlow<List<Lorebook>?> = _lorebooks.asStateFlow()

    /** Every persona, unsorted. Null until the page first reports them. */
    val personas: StateFlow<List<Persona>?> = _personas.asStateFlow()

    /** SillyTavern's model connection. Null until the page first reports it; kept across reloads until replaced. */
    val apiConnection: StateFlow<ApiConnection?> = _apiConnection.asStateFlow()

    /** SillyTavern's Chat Completion presets. Null until the page first reports them; kept across reloads until replaced. */
    val presets: StateFlow<Presets?> = _presets.asStateFlow()

    /** The voice settings. Null until the page first reports them; kept across reloads until replaced. */
    val voiceSettings: StateFlow<VoiceSettings?> = _voiceSettings.asStateFlow()

    /** The picture profiles. Null until the page first reports them; kept across reloads until replaced. */
    val pictureSettings: StateFlow<PictureSettings?> = _pictureSettings.asStateFlow()

    /** True once SillyTavern has loaded and the bridge is listening; false again on every reload. */
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    /**
     * The server the page that is ready came from, also without a session lease: the message's own origin,
     * so never an address that was only just saved. Null while no page [isReady]. Only to tell servers
     * apart: never log or save it.
     */
    val server: StateFlow<String?> = _server.asStateFlow()

    /**
     * True while SillyTavern's welcome popup holds its start (answered in full SillyTavern);
     * false again once it's ready and on every reload.
     */
    val setupNeeded: StateFlow<Boolean> = _setupNeeded.asStateFlow()

    /** Visual novel mode's Full screen leaves the face free now (see `VisualNovelRest`); true again on every reload. */
    val isChatAtRest: StateFlow<Boolean> = _isChatAtRest.asStateFlow()

    /** The picture the page is making; none again on every reload. */
    val pictureState: StateFlow<BridgeMessage.PictureState> = _pictureState.asStateFlow()

    /** True while SillyTavern is generating (Stop is shown); false again on every reload. */
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    /** True while a message is open in SillyTavern's editor; false again on every reload. */
    val isEditing: StateFlow<Boolean> = _isEditing.asStateFlow()

    /** What SillyTavern is stuck at, null for nothing; null again on every reload. */
    val stuckPage: StateFlow<StuckPage?> = _stuckPage.asStateFlow()

    /** The chat open in the page (null for none, a group chat, or not known yet); null again on every reload. */
    val openChat: StateFlow<ChatRef?> = _openChat.asStateFlow()

    /** Whether Mind read is on in the chat open in the page (null while not known); null again when another chat opens and on every reload. */
    val mindRead: StateFlow<ChatMindRead?> = _mindRead.asStateFlow()

    /** Memory Books' preview open in the page (null for none); null again on every reload. */
    val memoryPreview: StateFlow<BridgeMessage.Preview?> = _memoryPreview.asStateFlow()

    /** What Memory Books asks about the open chat (null for nothing); null again on every reload. */
    val memoryQuestion: StateFlow<BridgeMessage.MemoryQuestion?> = _memoryQuestion.asStateFlow()

    /** Memory Books' jobs for the page's open chat, as last reported (null for none yet); null again on every reload. */
    val memoryJobs: StateFlow<BridgeMessage.MemoryJobs?> = _memoryJobs.asStateFlow()

    /** True while a SillyTavern pop-up the app doesn't show itself waits in the page; false again on every reload. */
    val popupWaiting: StateFlow<Boolean> = _popupWaiting.asStateFlow()

    /** True while Memory Books is installed and on, as the page last said; false again on every reload. */
    val memoryBooksOn: StateFlow<Boolean> = _memoryBooksOn.asStateFlow()

    /** True once this page load has said whether Memory Books is on; false again on every reload. */
    val memoryBooksReported: StateFlow<Boolean> = _memoryBooksReported.asStateFlow()

    /** Raw JSON from the page at [server]. Invalid input is logged and dropped. */
    fun onRawMessage(raw: String, server: String? = null) {
        val message = BridgeMessageParser.parse(raw)
        if (message == null) {
            Log.w(TAG, "Dropped a malformed bridge message")
            return
        }
        if (message == BridgeMessage.Ready) _server.value = server
        onMessage(message)
    }

    /**
     * Messages of the user's that SillyTavern never took: it gave up before it read them, or the page was loaded again before
     * it did. Never sent again by the app.
     */
    val untakenMessages: SharedFlow<BridgeMessage.SendState> = _untakenMessages.asSharedFlow()

    private fun onSendState(message: BridgeMessage.SendState) {
        if (message.state == BridgeMessage.SendState.FAILED) giveBackWaiting()
        waitingMessage = message.takeIf { it.state == BridgeMessage.SendState.WAITING }
    }

    private fun giveBackWaiting() {
        waitingMessage?.let(_untakenMessages::tryEmit)
        waitingMessage = null
    }

    /** The page is reloading: nothing it said before still holds. */
    fun onPageStarted() {
        giveBackWaiting()
        _isReady.value = false
        _server.value = null
        _setupNeeded.value = false
        _generating.value = false
        _isEditing.value = false
        _isChatAtRest.value = true
        _pictureState.value = BridgeMessage.PictureState()
        _stuckPage.value = null
        _openChat.value = null
        _mindRead.value = null
        _memoryPreview.value = null
        _memoryQuestion.value = null
        _memoryJobs.value = null
        _popupWaiting.value = false
        _memoryBooksOn.value = false
        _memoryBooksReported.value = false
        lease.onPageStarted()
    }

    /**
     * The page's load state. On SillyTavern's sign-in page the signed-in account is gone (signed
     * out, or about to switch accounts), so its lists are dropped: the next account starts at
     * Loading instead of showing the last one's. Other errors and reloads keep them, so a server
     * blip doesn't empty the tabs.
     */
    fun onPageState(state: PageState) {
        if ((state as? PageState.Error)?.error != PageError.SignInRequired) return
        _characters.value = null
        _chatActivity.value = null
        _lorebooks.value = null
        _personas.value = null
        _apiConnection.value = null
        _presets.value = null
        _voiceSettings.value = null
        _pictureSettings.value = null
    }

    private fun onMessage(message: BridgeMessage) {
        Log.d(TAG, "Bridge message: ${message.logLabel()}")
        when (message) {
            BridgeMessage.Ready -> {
                _setupNeeded.value = false
                _isReady.value = true
            }
            BridgeMessage.SetupNeeded -> _setupNeeded.value = !_isReady.value
            is BridgeMessage.Characters -> _characters.value = message.items.map { it.toDomain() }
            is BridgeMessage.RecentChats -> _chatActivity.value = message.items.map { it.toDomain() }
            is BridgeMessage.Lorebooks -> _lorebooks.value = message.items.map { it.toDomain() }
            is BridgeMessage.Personas -> _personas.value = message.items.map { it.toDomain() }
            is BridgeMessage.ApiConnection -> _apiConnection.value = message.toDomain()
            is BridgeMessage.Presets -> _presets.value = message.toDomain()
            is BridgeMessage.VoiceSettings -> _voiceSettings.value = message.toDomain()
            is BridgeMessage.PictureSettings -> _pictureSettings.value = message.toDomain()
            is BridgeMessage.PictureState -> _pictureState.value = message
            is BridgeMessage.VisualNovelRest -> _isChatAtRest.value = message.rest
            is BridgeMessage.GenerationState -> _generating.value = message.running
            is BridgeMessage.EditState -> _isEditing.value = message.editing
            is BridgeMessage.SendState -> onSendState(message)
            is BridgeMessage.PageStuck -> _stuckPage.value = message.toDomain()
            is BridgeMessage.ChatChanged -> onOpenChat(chatRef(message.characterId, message.chatFile))
            is BridgeMessage.ChatOpened -> onOpenChat(chatRef(message.characterId, message.chatFile))
            is BridgeMessage.MindRead -> _mindRead.value = ChatMindRead(ChatRef(message.characterId, message.chatFile), message.on)
            is BridgeMessage.Error -> Log.w(TAG, "Bridge reported an error")
            is BridgeMessage.Preview -> _memoryPreview.value = message
            is BridgeMessage.MemoryPreviewClosed -> _memoryPreview.update { if (it?.id == message.id) null else it }
            is BridgeMessage.MemoryQuestion -> _memoryQuestion.value = message
            is BridgeMessage.MemoryQuestionClosed -> _memoryQuestion.update { if (it?.id == message.id) null else it }
            is BridgeMessage.MemoryJobs -> _memoryJobs.value = message
            is BridgeMessage.PopupWaiting -> _popupWaiting.value = message.waiting
            is BridgeMessage.MemoryBooksState -> {
                _memoryBooksOn.value = message.on
                _memoryBooksReported.value = true
            }
            is BridgeMessage.LeaseState -> lease.onLeaseState(message)
            is BridgeMessage.LeaseInfo -> lease.onLeaseInfo(message)
            BridgeMessage.ChatSaved -> lease.onChatSaved()
            is BridgeMessage.ServiceRequest -> lease.onServiceRequest(message.running)
            is BridgeMessage.LeaseNotice -> lease.onLeaseNotice(message)
            is BridgeMessage.Unknown -> Log.d(TAG, "Ignored unknown bridge message type: ${message.type}")
            is BridgeMessage.LorebookEntries, is BridgeMessage.LorebookResult, is BridgeMessage.TokenCount,
            is BridgeMessage.LorebookAdding, is BridgeMessage.ChatLorebook, is BridgeMessage.DeletableLorebook,
            is BridgeMessage.PersonaResult, is BridgeMessage.CharacterResult, is BridgeMessage.CharacterCard,
            is BridgeMessage.CharacterDraft, is BridgeMessage.ImportResult, is BridgeMessage.CharacterIds,
            is BridgeMessage.NewChatResult, is BridgeMessage.MindReadResult,
            is BridgeMessage.AppPrompts, is BridgeMessage.AppPromptResult,
            is BridgeMessage.VoiceSettingsResult, is BridgeMessage.VoiceConnectResult, is BridgeMessage.VoiceList,
            is BridgeMessage.VoiceModels, is BridgeMessage.VoiceSample, is BridgeMessage.VoiceMake, is BridgeMessage.VoiceCancel,
            is BridgeMessage.VoiceNoteResult, is BridgeMessage.VoiceTextResult,
            is BridgeMessage.VoiceNoteTapped, is BridgeMessage.VoiceSetUpTapped, is BridgeMessage.VoiceFixResult,
            is BridgeMessage.PictureSettingsResult, is BridgeMessage.PictureModels,
            is BridgeMessage.PictureResult, BridgeMessage.PictureStopped, is BridgeMessage.PictureRefused, is BridgeMessage.PictureDescribe,
            is BridgeMessage.PictureChange, is BridgeMessage.PictureSetUp, is BridgeMessage.PictureOpened, is BridgeMessage.PictureDeleted,
            is BridgeMessage.OwnPicture, is BridgeMessage.Gallery, is BridgeMessage.GalleryDeleted,
            is BridgeMessage.Expressions, is BridgeMessage.ExpressionResult,
            BridgeMessage.WindowLeftOpen, is BridgeMessage.Emotion, BridgeMessage.EmotionsReady, is BridgeMessage.EmotionsPrepared,
            is BridgeMessage.RealTime, is BridgeMessage.RealTimeResult,
            is BridgeMessage.PresetResult, is BridgeMessage.PresetNames,
            is BridgeMessage.PresetAdding, is BridgeMessage.PresetRules,
            is BridgeMessage.ConnectResult, is BridgeMessage.ExtensionResult,
            is BridgeMessage.ApiConnectResult, is BridgeMessage.ApiResult, is BridgeMessage.ApiModels,
            is BridgeMessage.ChatPlace, is BridgeMessage.MessageTapped, is BridgeMessage.LatestActionTapped,
            is BridgeMessage.ChatResult, is BridgeMessage.ImpersonateReady,
            is BridgeMessage.MemoryPreviewResult, is BridgeMessage.MemoryQuestionResult, is BridgeMessage.MemoryJobResult, is BridgeMessage.MemoryCommandOver,
            is BridgeMessage.MemoryBookChanged, is BridgeMessage.MemoryBook, is BridgeMessage.MessagePicked, is BridgeMessage.ChatDisplay,
            is BridgeMessage.MemoryBooksSettings, is BridgeMessage.MemoryPrompts, is BridgeMessage.SidePrompts,
            is BridgeMessage.SummarySources, is BridgeMessage.SummaryStarted, is BridgeMessage.SummaryFailed,
            is BridgeMessage.Reloadable, is BridgeMessage.ReloadWaiting -> Unit
        }
        _messages.tryEmit(message)
    }

    /** Type (and size for lists) only — never names or message content. */
    private fun BridgeMessage.logLabel(): String = when (this) {
        is BridgeMessage.Characters -> "characters (${items.size})"
        is BridgeMessage.RecentChats -> "recentChats (${items.size})"
        is BridgeMessage.Lorebooks -> "lorebooks (${items.size})"
        is BridgeMessage.LorebookEntries -> "lorebookEntries (${entries.size})"
        is BridgeMessage.Personas -> "personas (${items.size})"
        is BridgeMessage.PersonaResult -> if (ok) "personaResult ok" else "personaResult ${error.orEmpty()}"
        is BridgeMessage.LorebookResult -> if (ok) "lorebookResult ok" else "lorebookResult ${error.orEmpty()}"
        is BridgeMessage.LorebookAdding -> "lorebookAdding"
        is BridgeMessage.ChatLorebook -> if (ok) "chatLorebook ok memoryBooks=$memoryBooks" else "chatLorebook ${error.orEmpty()}"
        is BridgeMessage.ChatResult -> if (ok) "chatResult ok" else "chatResult ${error.orEmpty()}"
        is BridgeMessage.CharacterResult -> if (ok) "characterResult ok" else "characterResult ${error.orEmpty()}"
        is BridgeMessage.CharacterCard -> if (ok) "characterCard ok" else "characterCard ${error.orEmpty()}"
        is BridgeMessage.CharacterDraft -> if (ok) "characterDraft ok" else "characterDraft ${error.orEmpty()}"
        is BridgeMessage.ImportResult -> if (ok) "importResult ok" else "importResult ${error.orEmpty()}"
        is BridgeMessage.NewChatResult -> if (ok) "newChatResult ok" else "newChatResult ${error.orEmpty()}"
        is BridgeMessage.MindRead -> "mindRead $on"
        is BridgeMessage.MindReadResult -> if (ok) "mindReadResult ok" else "mindReadResult ${error.orEmpty()}"
        is BridgeMessage.AppPrompts -> if (ok) "appPrompts ok" else "appPrompts failed"
        is BridgeMessage.AppPromptResult -> if (ok) "appPromptResult ok" else "appPromptResult ${error.orEmpty()}"
        is BridgeMessage.VoiceSettings -> "voiceSettings $service"
        is BridgeMessage.VoiceSettingsResult -> if (ok) "voiceSettingsResult ok" else "voiceSettingsResult ${error.orEmpty()}"
        is BridgeMessage.VoiceConnectResult -> if (ok) "voiceConnectResult ok" else "voiceConnectResult ${error.orEmpty()}"
        is BridgeMessage.PictureSettings -> "pictureSettings (${profiles.size})"
        is BridgeMessage.PictureSettingsResult -> if (ok) "pictureSettingsResult ok" else "pictureSettingsResult ${error.orEmpty()}"
        is BridgeMessage.PictureModels -> "pictureModels ok=$ok (${models.size})"
        is BridgeMessage.PictureResult -> if (ok) "pictureResult ok" else "pictureResult ${error.orEmpty()}"
        is BridgeMessage.OwnPicture -> if (ok) "ownPicture ok" else "ownPicture ${error.orEmpty()}"
        is BridgeMessage.PictureState -> "pictureState making=$isMaking describing=$isDescribing ${problem?.error.orEmpty()}"
        BridgeMessage.PictureStopped -> "pictureStopped"
        BridgeMessage.WindowLeftOpen -> "windowLeftOpen"
        is BridgeMessage.PictureRefused -> "pictureRefused $error"
        is BridgeMessage.PictureDescribe -> "pictureDescribe"
        is BridgeMessage.PictureChange -> "pictureChange"
        is BridgeMessage.PictureSetUp -> "pictureSetUp selfie=$isSelfie"
        is BridgeMessage.PictureOpened -> "pictureOpened (${pictures.size})"
        is BridgeMessage.PictureDeleted -> if (ok) "pictureDeleted ok" else "pictureDeleted ${error.orEmpty()}"
        is BridgeMessage.Gallery -> if (ok) "gallery ok (${files.size})" else "gallery ${error.orEmpty()}"
        is BridgeMessage.GalleryDeleted -> "galleryDeleted ok=$ok"
        is BridgeMessage.Expressions -> if (ok) "expressions ok (${files.size})" else "expressions ${error.orEmpty()}"
        is BridgeMessage.ExpressionResult -> if (ok) "expressionResult ok" else "expressionResult ${error.orEmpty()}"
        // Not which one.
        is BridgeMessage.Emotion -> "emotion"
        is BridgeMessage.EmotionsPrepared -> if (ok) "emotionsPrepared ok" else "emotionsPrepared ${error.orEmpty()}"
        is BridgeMessage.VoiceList -> "voiceList ok=$ok (${voices.size})"
        is BridgeMessage.VoiceModels -> "voiceModels ok=$ok (${models.size})"
        is BridgeMessage.VoiceSample -> "voiceSample ok=$ok"
        is BridgeMessage.VoiceNoteResult -> if (ok) "voiceNoteResult ok" else "voiceNoteResult ${error.orEmpty()}"
        is BridgeMessage.VoiceTextResult -> "voiceTextResult ok=$ok"
        is BridgeMessage.VoiceNoteTapped -> "voiceNoteTapped $action"
        is BridgeMessage.VoiceSetUpTapped -> "voiceSetUpTapped $action"
        is BridgeMessage.VoiceFixResult -> if (ok) "voiceFixResult ok" else "voiceFixResult ${error.orEmpty()}"
        is BridgeMessage.RealTime -> if (ok) "realTime ok" else "realTime failed"
        is BridgeMessage.RealTimeResult -> if (ok) "realTimeResult ok" else "realTimeResult ${error.orEmpty()}"
        is BridgeMessage.Presets -> "presets (${names.size}) isChatCompletion=$isChatCompletion"
        is BridgeMessage.PresetResult -> if (ok) "presetResult ok" else "presetResult ${error.orEmpty()}"
        is BridgeMessage.PresetAdding -> "presetAdding"
        is BridgeMessage.PresetRules -> "presetRules ok=$ok (${rules.size}) on=$on"
        is BridgeMessage.PresetNames -> "presetNames ok=$ok hasOld=$hasOld hasNew=$hasNew"
        is BridgeMessage.CharacterIds -> if (ok) "characterIds (${ids.size})" else "characterIds failed"
        is BridgeMessage.GenerationState -> "generationState $running"
        is BridgeMessage.EditState -> "editState $editing"
        is BridgeMessage.PageStuck -> "pageStuck $cause"
        is BridgeMessage.LeaseState -> "leaseState $state ${reason.orEmpty()}"
        is BridgeMessage.LeaseNotice -> "leaseNotice $kind"
        is BridgeMessage.ConnectResult -> "connectResult $outcome connected=$connected"
        is BridgeMessage.ExtensionResult -> "extensionResult ok=$ok status=$status upToDate=$upToDate"
        // No addresses, models or key labels.
        is BridgeMessage.ApiConnection -> "apiConnection connected=$connected bypassed=$bypassed"
        is BridgeMessage.ApiConnectResult -> "apiConnectResult $outcome connected=$connected"
        is BridgeMessage.ApiResult -> "apiResult ok=$ok"
        is BridgeMessage.ApiModels -> "apiModels ok=$ok (${models.size})"
        // No titles, text or keywords.
        is BridgeMessage.MemoryPreview -> "memoryPreview $id locked=$titleLocked"
        is BridgeMessage.SummaryPreview -> "summaryPreview $id choices=$choices saved=$saved leftOver=$leftOver (${cards.size})"
        is BridgeMessage.MemoryPreviewClosed -> "memoryPreviewClosed $id"
        is BridgeMessage.MemoryPreviewResult -> if (ok) "memoryPreviewResult ok" else "memoryPreviewResult ${error.orEmpty()}"
        // No names or titles.
        is BridgeMessage.MemoryQuestion -> "memoryQuestion $id $kind"
        is BridgeMessage.MemoryQuestionClosed -> "memoryQuestionClosed $id"
        is BridgeMessage.MemoryQuestionResult -> if (ok) "memoryQuestionResult ok" else "memoryQuestionResult ${error.orEmpty()}"
        is BridgeMessage.MemoryJobs -> "memoryJobs (${jobs.size})"
        is BridgeMessage.MemoryJobResult -> if (ok) "memoryJobResult ok" else "memoryJobResult ${error.orEmpty()}"
        is BridgeMessage.MemoryBooksState -> "memoryBooksState $on"
        is BridgeMessage.MemoryBookChanged -> "memoryBookChanged"
        is BridgeMessage.MessagePicked -> "messagePicked"
        is BridgeMessage.ChatDisplay -> "chatDisplay${if (ok) "" else " failed"}"
        // No names, models or prompts.
        is BridgeMessage.MemoryBooksSettings -> if (ok) "memoryBooksSettings ok (${profiles.size})" else "memoryBooksSettings ${error.orEmpty()}"
        is BridgeMessage.MemoryPrompts -> if (ok) "memoryPrompts ok (${prompts.size})" else "memoryPrompts ${error.orEmpty()}"
        is BridgeMessage.SidePrompts -> if (ok) "sidePrompts ok (${prompts.size})" else "sidePrompts ${error.orEmpty()}"
        is BridgeMessage.ReloadWaiting -> "reloadWaiting $reason"
        is BridgeMessage.PopupWaiting -> "popupWaiting $waiting"
        is BridgeMessage.SummarySources -> if (ok) "summarySources ok (${sources.size})" else "summarySources ${error.orEmpty()}"
        is BridgeMessage.SummaryStarted -> if (ok) "summaryStarted ok jobs=$jobs" else "summaryStarted ${error.orEmpty()}"
        is BridgeMessage.MemoryBook -> if (ok) "memoryBook ok (${entries.size})" else "memoryBook ${error.orEmpty()}"
        else -> this::class.simpleName.orEmpty()
    }

    /** What was known about the chat before it goes with it. */
    private fun onOpenChat(chat: ChatRef?) {
        _openChat.value = chat
        _mindRead.update { it?.takeIf { known -> known.chat == chat } }
    }

    private fun chatRef(characterId: String?, chatFile: String?): ChatRef? =
        if (characterId != null && chatFile != null) ChatRef(characterId, chatFile) else null

    private companion object {
        const val TAG = "BridgeRepository"
        const val MESSAGE_BUFFER = 16
    }
}
