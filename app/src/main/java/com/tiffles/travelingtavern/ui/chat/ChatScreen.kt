package com.tiffles.travelingtavern.ui.chat

import android.content.ClipData
import android.content.res.Resources
import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.characters.City
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.chats.SceneAction
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.ui.chat.components.ChatInputBar
import com.tiffles.travelingtavern.ui.chat.components.ChatLorebookSheet
import com.tiffles.travelingtavern.ui.characters.pictures.CharacterPicturesViewModel
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitch
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitchActions
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitchSheetHost
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitchState
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitches
import com.tiffles.travelingtavern.ui.chat.components.ChatMenuSheet
import com.tiffles.travelingtavern.ui.chat.components.ChatMenuState
import com.tiffles.travelingtavern.ui.chat.components.SwitchStatus
import com.tiffles.travelingtavern.ui.chat.components.ChooseMessagesBar
import com.tiffles.travelingtavern.ui.chat.components.ChooseMessagesHint
import com.tiffles.travelingtavern.ui.chat.components.ChooseMessagesTopBar
import com.tiffles.travelingtavern.ui.chat.components.MessageActionsSheet
import com.tiffles.travelingtavern.ui.chat.components.MemoryWaitingBanner
import com.tiffles.travelingtavern.ui.chat.components.ModelConnectionBanner
import com.tiffles.travelingtavern.ui.chat.pictures.ChatPictures
import com.tiffles.travelingtavern.ui.chat.pictures.MakePictureHost
import com.tiffles.travelingtavern.ui.chat.pictures.MakePictureViewModel
import com.tiffles.travelingtavern.ui.chat.pictures.change.ChangePictureViewModel
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureViewModel
import com.tiffles.travelingtavern.ui.chat.pictures.selfie.YourSelfieHost
import com.tiffles.travelingtavern.ui.chat.pictures.selfie.YourSelfieViewModel
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeViewModel
import com.tiffles.travelingtavern.ui.chat.realtime.components.ClockLine
import com.tiffles.travelingtavern.ui.chat.realtime.components.RealTimeSheetHost
import com.tiffles.travelingtavern.ui.chat.scene.SceneViewModel
import com.tiffles.travelingtavern.ui.chat.scene.VoiceSheetUse
import com.tiffles.travelingtavern.ui.chat.scene.components.CharacterVoiceSheetHost
import com.tiffles.travelingtavern.ui.chat.scene.components.SceneSheet
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatStage
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatStageEffect
import com.tiffles.travelingtavern.ui.chat.visualnovel.VisualNovelHost
import com.tiffles.travelingtavern.ui.chat.visualnovel.VisualNovelViewModel
import com.tiffles.travelingtavern.ui.chat.visualnovel.backgroundOf
import com.tiffles.travelingtavern.ui.chat.visualnovel.components.VisualNovelToggle
import com.tiffles.travelingtavern.ui.chat.visualnovel.isTallEnoughForPicture
import com.tiffles.travelingtavern.ui.chat.visualnovel.sceneOf
import com.tiffles.travelingtavern.ui.chat.voice.FixRecordedTextHost
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteHost
import com.tiffles.travelingtavern.ui.chat.voice.FixVoiceNoteViewModel
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteEffects
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteUiState
import com.tiffles.travelingtavern.ui.chat.voice.VoiceNoteViewModel
import com.tiffles.travelingtavern.ui.chat.voice.components.VoiceNoteActions
import com.tiffles.travelingtavern.ui.chat.voice.mayRecord
import com.tiffles.travelingtavern.ui.components.StuckPageBanner
import com.tiffles.travelingtavern.ui.components.CharacterAvatar
import com.tiffles.travelingtavern.ui.components.dialogs.ChatLorebookChoice
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteChatDialog
import com.tiffles.travelingtavern.ui.components.dialogs.ConfirmDeleteSheet
import com.tiffles.travelingtavern.ui.memorybooks.jobs.MemoryJobNotice
import com.tiffles.travelingtavern.ui.memorybooks.jobs.MemoryJobsAction
import com.tiffles.travelingtavern.ui.memorybooks.jobs.MemoryJobsViewModel
import com.tiffles.travelingtavern.ui.memorybooks.jobs.components.MemoryJobNoticeBanner
import com.tiffles.travelingtavern.ui.memorybooks.questions.MemoryQuestionHost
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEffect
import com.tiffles.travelingtavern.ui.memorybooks.review.MemoryReviewEndNotice
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
import com.tiffles.travelingtavern.ui.navigation.ChatChromeHeight
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickViewModel
import com.tiffles.travelingtavern.ui.theme.AppColors
import com.tiffles.travelingtavern.ui.theme.OnPictureTheme
import com.tiffles.travelingtavern.ui.webview.WebViewBackHandler
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter

/** The callbacks [ChatContent] needs, grouped so previews and tests stay readable. */
data class ChatActions(
    val onBack: () -> Unit = {},
    val onInputChange: (String) -> Unit = {},
    val onSend: () -> Unit = {},
    val onWriteForMe: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onFinishEdit: (save: Boolean) -> Unit = {},
    val onMessageAction: (MessageAction) -> Unit = {},
    val onSheetDismissed: () -> Unit = {},
    val onStartNewChat: () -> Unit = {},
    val onContinueInNewChat: () -> Unit = {},
    val onRestartChat: () -> Unit = {},
    val onEditCharacter: () -> Unit = {},
    val onOpenGallery: () -> Unit = {},
    val onOpenLorebook: () -> Unit = {},
    val onOpenRealTime: () -> Unit = {},
    val onOpenAutoVoice: () -> Unit = {},
    val onOpenAutoPictures: () -> Unit = {},
    val onConfirm: () -> Unit = {},
    val onConfirmationDismissed: () -> Unit = {},
    val onDeleteLorebookChange: (Boolean) -> Unit = {},
    val onInputBarHeightChange: (Dp) -> Unit = {},
    val onPersonaClick: () -> Unit = {},
    val onSceneClick: () -> Unit = {},
    val onConnectModel: () -> Unit = {},
    val onOpenApiConnections: () -> Unit = {},
    val onRetryOpen: () -> Unit = {},
    val onOpenAnyway: () -> Unit = {},
    val onOpenFullSillyTavern: () -> Unit = {},
    val onRefreshStuckPage: () -> Unit = {},
    val onOpenWaitingMemoryChat: () -> Unit = {},
    val onCloseJobNotice: (jobId: String) -> Unit = {},
    val onOpenMemories: () -> Unit = {},
    val onStopPicking: () -> Unit = {},
    val onClearPick: () -> Unit = {},
    val onMakePickedMemory: () -> Unit = {},
    val onOpenChatDisplay: () -> Unit = {},
    val onToggleVisualNovel: () -> Unit = {},
    val voiceNote: VoiceNoteActions = VoiceNoteActions()
)

/**
 * One character's chat: a top bar and the native input bar around the shared SillyTavern
 * WebView, which the app shell draws behind this screen (the middle is transparent on purpose). [onStageChange]: what the
 * shell shows behind it, null once this screen is gone.
 */
@Composable
fun ChatScreen(
    onBack: () -> Unit,
    onInputBarHeightChange: (Dp) -> Unit,
    onStageChange: (ChatStage?) -> Unit,
    onOpenPersonas: () -> Unit,
    onOpenApiConnections: () -> Unit,
    onEditCharacter: (characterId: String) -> Unit,
    onOpenGallery: (characterId: String) -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    onOpenReview: (PendingReview) -> Unit,
    onOpenChat: (characterId: String, chatFile: String) -> Unit,
    onOpenMemories: (characterId: String, chatFile: String) -> Unit,
    onMakeSummary: (characterId: String, chatFile: String, kind: SummaryKind?) -> Unit,
    onContinueInNewChat: (characterId: String, chatFile: String) -> Unit,
    onOpenChatDisplay: (characterId: String) -> Unit,
    onOpenExpressions: (characterId: String) -> Unit,
    onOpenPrompts: (AppPromptSet) -> Unit,
    onOpenCities: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onSetUpVoices: () -> Unit,
    onSetUpPictures: () -> Unit,
    onOpenPicture: () -> Unit,
    reviewEnd: ReviewMemoryEnd?,
    onReviewEndShown: () -> Unit,
    startPicking: Boolean,
    onStartPickingTaken: () -> Unit,
    voicesSetUp: Boolean,
    onVoicesSetUpTaken: () -> Unit,
    makePicture: Boolean,
    onMakePictureTaken: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
    lorebookViewModel: ChatLorebookViewModel = hiltViewModel(),
    memoryReviewViewModel: ChatMemoryReviewViewModel = hiltViewModel(),
    memoryJobsViewModel: MemoryJobsViewModel = hiltViewModel(),
    pickViewModel: ChatPickViewModel = hiltViewModel(),
    sceneViewModel: SceneViewModel = hiltViewModel(),
    voicePickViewModel: VoicePickViewModel = hiltViewModel(),
    characterPicturesViewModel: CharacterPicturesViewModel = hiltViewModel(),
    realTimeViewModel: RealTimeViewModel = hiltViewModel(),
    voiceNoteViewModel: VoiceNoteViewModel = hiltViewModel(),
    fixVoiceNoteViewModel: FixVoiceNoteViewModel = hiltViewModel(),
    pictureViewModel: MakePictureViewModel = hiltViewModel(),
    yourSelfieViewModel: YourSelfieViewModel = hiltViewModel(),
    largePictureViewModel: LargePictureViewModel = hiltViewModel(),
    changePictureViewModel: ChangePictureViewModel = hiltViewModel(),
    visualNovelViewModel: VisualNovelViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lorebookChoice by viewModel.lorebookChoice.collectAsStateWithLifecycle()
    val lorebookState by lorebookViewModel.uiState.collectAsStateWithLifecycle()
    val waitingReview by memoryReviewViewModel.waiting.collectAsStateWithLifecycle()
    val memoryJobs by memoryJobsViewModel.uiState.collectAsStateWithLifecycle()
    val picking by pickViewModel.uiState.collectAsStateWithLifecycle()
    val scene by sceneViewModel.uiState.collectAsStateWithLifecycle()
    val voiceNote by voiceNoteViewModel.uiState.collectAsStateWithLifecycle()
    val realTime by realTimeViewModel.uiState.collectAsStateWithLifecycle()
    val realTimeOn by realTimeViewModel.isOn.collectAsStateWithLifecycle()
    val voicePick by voicePickViewModel.uiState.collectAsStateWithLifecycle()
    val characterPictures by characterPicturesViewModel.uiState.collectAsStateWithLifecycle()
    val switchState = CharacterSwitchState(voicePick, scene.voice, characterPictures)
    var openSwitch by rememberSaveable { mutableStateOf<CharacterSwitch?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    val chatShown = uiState is ChatUiState.Ready
    val visualNovel by visualNovelViewModel.uiState.collectAsStateWithLifecycle()
    val pictureScene = visualNovel.sceneOf(uiState, isPicking = picking != null, isTallEnough = isTallEnoughForPicture())
    val stage = ChatStage(pictureScene, visualNovel.tint, isPicking = picking != null, viewModel.characterId, visualNovel.backgroundOf(uiState))
    ChatStageEffect(stage, onStageChange)
    VisualNovelHost(visualNovel, visualNovelViewModel, chatShown, snackbarHostState, onAddPictures = { onOpenExpressions(viewModel.characterId) })
    LaunchedEffect(chatShown) {
        memoryReviewViewModel.onChatShown(chatShown)
        if (chatShown) realTimeViewModel.onScreenShown()
    }
    ChatEventsEffect(viewModel, snackbarHostState, onOpenApiConnections)
    val context = LocalContext.current
    VoiceNoteEffects(
        viewModel = voiceNoteViewModel,
        isBarShown = chatShown && picking == null,
        snackbarHostState = snackbarHostState,
        chatFile = { viewModel.followedChatFile },
        onSent = viewModel::onVoiceNoteSent,
        onOpenApiConnections = onOpenApiConnections
    )
    (uiState as? ChatUiState.Ready)?.let { FixRecordedTextHost(voiceNote, characterName = it.character.name, voiceNoteViewModel) }
    FixVoiceNoteHost(
        viewModel = fixVoiceNoteViewModel,
        recorder = voiceNoteViewModel,
        snackbarHostState = snackbarHostState,
        chatFile = { viewModel.followedChatFile },
        onReplyAsked = viewModel::onVoiceNoteSent,
        onOpenApiConnections = onOpenApiConnections
    )
    MakePictureHost(
        viewModel = pictureViewModel,
        isChatReady = chatShown,
        snackbarHostState = snackbarHostState,
        chatFile = { viewModel.followedChatFile },
        onSetUpSelfie = yourSelfieViewModel::setUp,
        onSetUpPictures = onSetUpPictures,
        onOpenApiConnections = onOpenApiConnections
    )
    if (chatShown) YourSelfieHost(yourSelfieViewModel)
    ChatPictures(largePictureViewModel, changePictureViewModel, onOpenPicture)
    MemoryReviewEffect(memoryReviewViewModel, onOpenReview)
    MemoryReviewEndNotice(reviewEnd, snackbarHostState, onReviewEndShown)
    val activity = LocalActivity.current
    LifecycleStartEffect(viewModel) {
        viewModel.onScreenVisible(true)
        onStopOrDispose {
            viewModel.onScreenVisible(false)
            // Its button is out of sight then. A rotation doesn't leave Chat.
            if (activity?.isChangingConfigurations != true) sceneViewModel.onChatLeft()
        }
    }
    // System Back leaves the same way as the top bar's arrow (to the Chats tab when the chat was
    // opened by link). Registered first so the page's own Back, while it has history, wins.
    BackHandler(onBack = onBack)
    WebViewBackHandler()
    // Registered last, so while choosing messages Back ends that first.
    BackHandler(enabled = picking != null, onBack = pickViewModel::stop)
    val firstLabel = stringResource(R.string.choose_messages_first)
    val lastLabel = stringResource(R.string.choose_messages_last)
    val beginPicking = { viewModel.followedChatFile?.let { pickViewModel.start(it, firstLabel, lastLabel) } }
    MemoryQuestionHost(isShown = chatShown && picking == null, snackbarHostState, onChooseMessages = { beginPicking() }, onMakeSummary = onMakeSummary)
    ChooseMessagesEffects(pickViewModel, snackbarHostState, startPicking && chatShown, onStart = { beginPicking(); onStartPickingTaken() })
    if (scene.isOpen) {
        SceneSheet(
            state = scene,
            onMindReadChange = sceneViewModel::setMindRead,
            onAction = viewModel::onSceneAction,
            onEditPrompts = { onOpenPrompts(AppPromptSet.Scene) },
            onSetUpVoices = {
                sceneViewModel.onSetUpVoices(viewModel.followedChatFile)
                onSetUpVoices()
            },
            onOpenVoiceSheet = { use -> openVoiceSheet(use, viewModel, sceneViewModel, voicePickViewModel) },
            onDismiss = sceneViewModel::dismiss
        )
    }
    CharacterVoiceSheetHost(
        use = scene.voiceSheet,
        viewModel = voicePickViewModel,
        // Closed in the meantime, or another chat is open: nothing is asked for.
        onSaved = { if (sceneViewModel.onVoiceSaved(viewModel.followedChatFile)) viewModel.onSceneAction(SceneAction.VoiceNote) },
        onOpenCharacterVoices = {
            voicePickViewModel.pause()
            sceneViewModel.onSetUpVoicesFromSheet()
            onSetUpVoices()
        },
        onDismiss = { closeVoiceSheet(sceneViewModel, voicePickViewModel) }
    )
    VoiceSetUpEffect(sceneViewModel, onSetUpVoices)
    DisposableEffect(sceneViewModel, voicePickViewModel) {
        // Another screen over Chat: a save that still runs must not ask for a voice note later. A rotation keeps the sheet.
        onDispose {
            if (activity?.isChangingConfigurations != true && sceneViewModel.isVoiceSheetOpen) closeVoiceSheet(sceneViewModel, voicePickViewModel)
        }
    }
    // Only once Chat is really back: a back gesture that is let go shows it for a moment too.
    LifecycleResumeEffect(voicesSetUp, chatShown) {
        if (chatShown) {
            val use = sceneViewModel.takeSetUp(viewModel.followedChatFile, isSetUp = voicesSetUp)
            when {
                use == null -> Unit
                voicesSetUp -> openVoiceSheet(use, viewModel, sceneViewModel, voicePickViewModel)
                // The sheet that was left, with what was tapped in it.
                else -> sceneViewModel.openVoiceSheet(use, viewModel.followedChatFile)
            }
            if (voicesSetUp) onVoicesSetUpTaken()
        }
        onPauseOrDispose {}
    }
    LaunchedEffect(makePicture && chatShown) {
        if (!makePicture || !chatShown) return@LaunchedEffect
        pictureViewModel.open()
        onMakePictureTaken()
    }
    RealTimeSheetHost(realTime, realTimeViewModel, onOpenCities, onEditPrompts = { onOpenPrompts(AppPromptSet.RealTime) })
    CharacterSwitchSheetHost(
        open = openSwitch,
        state = switchState,
        actions = CharacterSwitchActions(
            onAutoVoice = voicePickViewModel::setAnswers,
            onOpenVoices = {
                openSwitch = null
                openVoiceSheet(VoiceSheetUse.Change, viewModel, sceneViewModel, voicePickViewModel)
            },
            onSetUpVoices = onSetUpVoices,
            onAutoPictures = characterPicturesViewModel::setSendsWhenAsked,
            onSetUpPictures = onSetUpPictures,
            onDismiss = { openSwitch = null }
        )
    )
    ChatContent(
        uiState = uiState,
        input = viewModel.input,
        lorebookChoice = lorebookChoice,
        actions = ChatActions(
            onBack = onBack,
            onInputChange = viewModel::onInputChange,
            onSend = viewModel::onSend,
            onWriteForMe = viewModel::onWriteForMe,
            onStop = viewModel::onStop,
            onFinishEdit = viewModel::onFinishEdit,
            onMessageAction = viewModel::onMessageAction,
            onSheetDismissed = viewModel::onSheetDismissed,
            onStartNewChat = viewModel::onStartNewChat,
            onContinueInNewChat = { viewModel.followedChatFile?.let { onContinueInNewChat(viewModel.characterId, it) } },
            onRestartChat = viewModel::onRestartChat,
            onEditCharacter = { onEditCharacter(viewModel.characterId) },
            onOpenGallery = { onOpenGallery(viewModel.characterId) },
            onOpenLorebook = { lorebookViewModel.open(viewModel.followedChatFile) },
            onOpenRealTime = realTimeViewModel::open,
            onOpenAutoVoice = {
                voicePickViewModel.reset()
                sceneViewModel.loadVoiceName()
                openSwitch = CharacterSwitch.AutoVoice
            },
            onOpenAutoPictures = {
                characterPicturesViewModel.forgetProblem()
                openSwitch = CharacterSwitch.AutoPictures
            },
            onConfirm = viewModel::onConfirm,
            onConfirmationDismissed = viewModel::onConfirmationDismissed,
            onDeleteLorebookChange = viewModel::onDeleteLorebookChange,
            onInputBarHeightChange = onInputBarHeightChange,
            onPersonaClick = onOpenPersonas,
            onSceneClick = sceneViewModel::open,
            onConnectModel = viewModel::onConnectModel,
            onOpenApiConnections = onOpenApiConnections,
            onRetryOpen = viewModel::onRetryOpen,
            onOpenAnyway = viewModel::onOpenAnyway,
            onOpenFullSillyTavern = onOpenFullSillyTavern,
            onRefreshStuckPage = viewModel::onRefreshStuckPage,
            onOpenWaitingMemoryChat = { memoryReviewViewModel.openWaiting()?.let { onOpenChat(it.characterId, it.chatFile) } },
            onCloseJobNotice = memoryJobsViewModel::dismissNotice,
            onOpenMemories = { viewModel.followedChatFile?.let { onOpenMemories(viewModel.characterId, it) } },
            onStopPicking = pickViewModel::stop,
            onClearPick = pickViewModel::clear,
            onMakePickedMemory = pickViewModel::makeMemory,
            onOpenChatDisplay = { onOpenChatDisplay(viewModel.characterId) },
            onToggleVisualNovel = visualNovelViewModel::toggle,
            voiceNote = VoiceNoteActions(
                onStart = { viewModel.followedChatFile?.let { voiceNoteViewModel.start(it, context.mayRecord()) } },
                onStop = voiceNoteViewModel::stop,
                onDiscard = voiceNoteViewModel::discard,
                onRecordAgain = { voiceNoteViewModel.recordAgain(context.mayRecord()) },
                onSend = voiceNoteViewModel::send,
                onTryAgain = voiceNoteViewModel::tryAgain,
                onTogglePlay = voiceNoteViewModel::togglePlay,
                onToggleWords = voiceNoteViewModel::toggleWords,
                onFixWords = voiceNoteViewModel::fixWords,
                onOpenVoiceSettings = onOpenVoiceSettings
            )
        ),
        voiceNote = voiceNote,
        picking = picking,
        mindReadOn = scene.mindRead == true,
        clockCity = realTime.clockCity,
        switches = CharacterSwitches(
            realTime = realTimeOn?.let { if (it) SwitchStatus.On else SwitchStatus.Off },
            autoVoice = switchState.autoVoice,
            autoPictures = switchState.autoPictures
        ),
        memoryBooksOn = memoryJobs.memoryBooksOn,
        waitingReview = waitingReview,
        jobNotice = memoryJobs.notice,
        topBarAction = {
            MemoryJobsAction(onOpenChat = onOpenChat, onOpenFullSillyTavern = onOpenFullSillyTavern, viewModel = memoryJobsViewModel)
        },
        snackbarHostState = snackbarHostState,
        visualNovelOn = visualNovel.settings?.isOn,
        // The bars for choosing messages are never see-through.
        pictureBase = stage.base.takeIf { picking == null },
        modifier = modifier
    )
    if (lorebookState.isOpen) {
        ChatLorebookSheet(
            state = lorebookState,
            onPick = lorebookViewModel::pick,
            onRemove = lorebookViewModel::requestRemove,
            onConfirm = lorebookViewModel::confirm,
            onCancelConfirm = lorebookViewModel::cancelConfirm,
            onDismiss = lorebookViewModel::dismiss
        )
    }
}

/** Opens the character's voice sheet; for a voice note only when one could be asked for now. */
private fun openVoiceSheet(use: VoiceSheetUse, chat: ChatViewModel, scene: SceneViewModel, voices: VoicePickViewModel) {
    val open = {
        voices.reset()
        scene.openVoiceSheet(use, chat.followedChatFile)
    }
    if (use == VoiceSheetUse.GetVoiceNote) chat.beforeVoiceNote(open) else open()
}

/** Opens Character voices from a voice note that couldn't be made. Nothing goes on by itself on the way back, so nothing is remembered. */
@Composable
private fun VoiceSetUpEffect(viewModel: SceneViewModel, onSetUpVoices: () -> Unit) {
    val setUpVoices by rememberUpdatedState(onSetUpVoices)
    val lifecycleOwner = LocalLifecycleOwner.current
    // Only while Chat is on view: a tap told of later opens nothing.
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.setUpTaps.collect { setUpVoices() } }
    }
}

/** Closes the voice sheet, with its sample and a save that still runs. */
private fun closeVoiceSheet(scene: SceneViewModel, voices: VoicePickViewModel) {
    scene.closeVoiceSheet()
    voices.reset()
}

/**
 * Choosing messages: starts it when Memories asked for it ([start], once the chat shows), says why
 * it couldn't start or make the memory, and ends it when Chat goes away (not on a rotation).
 */
@Composable
private fun ChooseMessagesEffects(viewModel: ChatPickViewModel, snackbarHostState: SnackbarHostState, start: Boolean, onStart: () -> Unit) {
    val resources = LocalResources.current
    val activity = LocalActivity.current
    val begin by rememberUpdatedState(onStart)
    LaunchedEffect(start) { if (start) begin() }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                ChatPickEvent.LoadFailed -> R.string.choose_messages_load_failed
                ChatPickEvent.MakeFailed -> R.string.memories_make_failed
                ChatPickEvent.ChatLoading -> R.string.chat_loading_try_again
            }
            snackbarHostState.showSnackbar(resources.getString(message))
        }
    }
    DisposableEffect(viewModel) {
        onDispose { if (activity?.isChangingConfigurations != true) viewModel.stop() }
    }
}

/** Copies text for the Copy action and shows short notices. */
@Composable
private fun ChatEventsEffect(viewModel: ChatViewModel, snackbarHostState: SnackbarHostState, onOpenApiConnections: () -> Unit) {
    val clipboard = LocalClipboard.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current
    // Collected only while the screen is visible, so an interrupt in the background shows on return.
    // Not keyed on the flag: clearing it would restart the effect and cancel the snackbar it shows.
    // Cleared once shown, so leaving again mid-snackbar shows it on the next return.
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.replyInterrupted.filter { it }.collect {
                snackbarHostState.showSnackbar(resources.getString(R.string.chat_reply_interrupted))
                viewModel.onReplyInterruptedShown()
            }
        }
    }
    // Only while this screen is on view (STARTED): a notice arriving anywhere else is dropped.
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.replyNotStarted.collect { notice ->
                viewModel.onReplyNotStartedShown(notice)
                val result = snackbarHostState.showReplyNotStarted(resources, notice)
                if (result == SnackbarResult.ActionPerformed) viewModel.onRegenerateReply()
            }
        }
    }
    val openApiConnections by rememberUpdatedState(onOpenApiConnections)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ChatEvent.CopyText ->
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(null, event.text)))
                ChatEvent.MessageChanged ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_message_changed))
                ChatEvent.ActionFailed ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_action_failed))
                ChatEvent.SendBusy ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_send_busy))
                ChatEvent.SendLoading ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_send_loading))
                ChatEvent.SendNotLoaded ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_send_not_loaded))
                ChatEvent.NotSent ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.own_voice_not_sent))
                ChatEvent.ReplyBusy ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_reply_busy))
                ChatEvent.ChatLoading ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_loading))
                ChatEvent.NewChatUnsaved ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_new_unsaved))
                ChatEvent.OldChatLeft ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_old_chat_left))
                ChatEvent.ChatNotLoaded ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_not_loaded))
                is ChatEvent.LorebookLeft ->
                    snackbarHostState.showSnackbar(resources.getString(R.string.chat_delete_lorebook_left, event.name))
                // Its action only opens API connections, never a send.
                ChatEvent.NotConnected ->
                    if (snackbarHostState.showNotConnected(resources) == SnackbarResult.ActionPerformed) openApiConnections()
            }
        }
    }
}

/**
 * "Not connected to a model" with the action API connections. Shown long: with an
 * action and no duration it would stay until tapped and hold back the screen's other events.
 */
internal suspend fun SnackbarHostState.showNotConnected(resources: Resources): SnackbarResult = showSnackbar(
    message = resources.getString(R.string.chat_not_connected),
    actionLabel = resources.getString(R.string.chat_open_api_connections),
    duration = SnackbarDuration.Long
)

/**
 * The "couldn't start the reply" snackbar. After a send it says the message was saved and
 * offers Regenerate, shown long enough to tap.
 */
internal suspend fun SnackbarHostState.showReplyNotStarted(
    resources: Resources,
    notice: ReplyNotStartedNotice
): SnackbarResult = when (notice) {
    is ReplyNotStartedNotice.MessageSaved -> showSnackbar(
        message = resources.getString(R.string.chat_reply_not_started_saved),
        actionLabel = resources.getString(R.string.chat_action_regenerate),
        duration = SnackbarDuration.Long
    )
    ReplyNotStartedNotice.TryAgain -> showSnackbar(resources.getString(R.string.chat_reply_not_started))
}

/**
 * The banners over the top of the page: stuck saving the last reply, "Not connected to a model",
 * a review waiting for another chat ([waitingReview]), then Memory Books making a memory ([jobNotice]).
 */
@Composable
private fun ChatBanners(ready: ChatUiState.Ready, waitingReview: WaitingReview?, jobNotice: MemoryJobNotice?, actions: ChatActions) {
    // Nothing at all with no banner, so an idle Chat lays out as without banners.
    if (ready.stuckPage == null && ready.modelBanner == null && waitingReview == null && jobNotice == null) return
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ready.stuckPage?.let { StuckPageBanner(it, onRefresh = actions.onRefreshStuckPage) }
        ready.modelBanner?.let { banner ->
            ModelConnectionBanner(
                banner = banner,
                onConnect = actions.onConnectModel,
                onOpenApiConnections = actions.onOpenApiConnections
            )
        }
        waitingReview?.let { MemoryWaitingBanner(waiting = it, onOpenChat = actions.onOpenWaitingMemoryChat) }
        jobNotice?.let { MemoryJobNoticeBanner(notice = it, onClose = { actions.onCloseJobNotice(it.jobId) }) }
    }
}

/**
 * The screen itself. [visualNovelOn]: null until that is known. [pictureBase]: a picture lies behind the chat, dark
 * and fading into this color, so the bars are see-through.
 */
@Composable
fun ChatContent(
    uiState: ChatUiState,
    input: String,
    actions: ChatActions,
    modifier: Modifier = Modifier,
    waitingReview: WaitingReview? = null,
    jobNotice: MemoryJobNotice? = null,
    memoryBooksOn: Boolean = false,
    picking: ChatPickUiState? = null,
    mindReadOn: Boolean = false,
    clockCity: City? = null,
    switches: CharacterSwitches = CharacterSwitches(),
    voiceNote: VoiceNoteUiState = VoiceNoteUiState.Idle,
    topBarAction: @Composable () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    visualNovelOn: Boolean? = null,
    pictureBase: Color? = null,
    lorebookChoice: ChatLorebookChoice = ChatLorebookChoice()
) {
    val ready = uiState as? ChatUiState.Ready
    val character = when (uiState) {
        is ChatUiState.Loading -> uiState.character
        is ChatUiState.Ready -> uiState.character
        is ChatUiState.Error, ChatUiState.NotFound -> null
        is ChatUiState.OpenFailed -> uiState.character
        is ChatUiState.WaitingForReply -> uiState.character
    }
    // The page's bottom edge is the input bar's top (the shell keeps the WebView above the bar).
    Box(modifier = modifier.fillMaxSize()) {
        OnPictureTheme(base = pictureBase) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (picking != null) {
                    ChooseMessagesTopBar(onClose = actions.onStopPicking)
                } else {
                    ChatTopBar(
                        character = character,
                        menu = ChatMenuState(
                            enabled = ready?.menuEnabled == true,
                            chatShown = ready != null,
                            memoryBooksOn = memoryBooksOn,
                            character = character,
                            switches = switches
                        ),
                        clockCity = clockCity,
                        visualNovelOn = visualNovelOn,
                        isSeeThrough = pictureBase != null,
                        actions = actions,
                        extraAction = topBarAction
                    )
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // While SillyTavern swaps chats it briefly shows an empty or half-drawn list; cover it.
                    // Errors are shown by the WebView layer's own overlay underneath.
                    if (uiState is ChatUiState.Loading) ChatLoadingCover(Modifier.fillMaxSize())
                    if (uiState is ChatUiState.WaitingForReply) {
                        ChatWaitingForReply(
                            onStop = actions.onStop,
                            onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (uiState is ChatUiState.OpenFailed) {
                        ChatOpenFailed(
                            isOtherUnsaved = uiState.isOtherUnsaved,
                            onRetry = actions.onRetryOpen,
                            onOpenAnyway = actions.onOpenAnyway,
                            onOpenFullSillyTavern = actions.onOpenFullSillyTavern,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (uiState is ChatUiState.NotFound) ChatNotFound(onBack = actions.onBack, modifier = Modifier.fillMaxSize())
                    // Over the top of the page (the WebView sits right below the top bar).
                    if (ready != null && picking != null) {
                        ChooseMessagesHint(picking, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                    } else if (ready != null) {
                        ChatBanners(ready = ready, waitingReview = waitingReview, jobNotice = jobNotice, actions = actions)
                    }
                }
                if (picking != null) {
                    val density = LocalDensity.current
                    ChooseMessagesBar(
                        state = picking,
                        onClear = actions.onClearPick,
                        onMakeMemory = actions.onMakePickedMemory,
                        modifier = Modifier.onSizeChanged { size -> actions.onInputBarHeightChange(with(density) { size.height.toDp() }) }
                    )
                } else if (uiState !is ChatUiState.Error && uiState !is ChatUiState.OpenFailed && uiState !is ChatUiState.NotFound) {
                    MeasuredInputBar(ready, input, mindReadOn, voiceNote, isSeeThrough = pictureBase != null, actions)
                }
            }
        }
        SnackbarHost(hostState = snackbarHostState, modifier = Modifier.align(Alignment.BottomCenter).imePadding())
    }
    ready?.sheet?.let { sheet ->
        MessageActionsSheet(sheet = sheet, onAction = actions.onMessageAction, onDismiss = actions.onSheetDismissed)
    }
    ready?.confirmation?.let { ChatConfirmationSheet(it, lorebookChoice, actions) }
}

/**
 * The input bar above the keyboard, reporting its own height (without the keyboard) to the shell. Scene and the
 * microphone put the keyboard away for good: closing the sheet or the recording bar doesn't bring it back.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeasuredInputBar(
    ready: ChatUiState.Ready?,
    input: String,
    mindReadOn: Boolean,
    voiceNote: VoiceNoteUiState,
    isSeeThrough: Boolean,
    actions: ChatActions
) {
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    // The field keeps its focus when the keyboard is closed, and the keyboard can be a sheet's or the page's.
    var isFieldFocused by remember { mutableStateOf(false) }
    val isTyping = isFieldFocused && WindowInsets.isImeVisible && LocalWindowInfo.current.isWindowFocused
    ChatInputBar(
        text = input,
        isSeeThrough = isSeeThrough,
        generating = ready?.generating == true,
        canSend = ready?.canSend(input) == true,
        onTextChange = actions.onInputChange,
        onSend = actions.onSend,
        onWriteForMe = actions.onWriteForMe,
        onStop = actions.onStop,
        isEditingMessage = ready?.isEditing == true,
        onFinishEdit = actions.onFinishEdit,
        persona = ready?.persona,
        onPersonaClick = actions.onPersonaClick,
        // Until this chat shows, the page may have another one open.
        mindReadOn = mindReadOn && ready != null,
        chatShown = ready != null,
        onSceneClick = {
            focus.clearFocus()
            actions.onSceneClick()
        },
        isTyping = isTyping,
        onFieldFocusChange = { isFieldFocused = it },
        characterName = ready?.character?.name.orEmpty(),
        voiceNote = voiceNote,
        voiceNoteActions = actions.voiceNote.copy(
            onStart = {
                focus.clearFocus()
                actions.voiceNote.onStart()
            }
        ),
        modifier = Modifier
            .imePadding()
            .onSizeChanged { size -> actions.onInputBarHeightChange(with(density) { size.height.toDp() }) }
    )
}

@Composable
private fun ChatConfirmationSheet(confirmation: ChatConfirmation, lorebookChoice: ChatLorebookChoice, actions: ChatActions) {
    when (confirmation) {
        ChatConfirmation.RestartChat -> ConfirmDeleteChatDialog(
            title = stringResource(R.string.chat_restart_title),
            message = stringResource(R.string.chat_restart_message),
            confirmLabel = stringResource(R.string.chat_restart_action),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onConfirmationDismissed,
            lorebook = lorebookChoice,
            onDeleteLorebookChange = actions.onDeleteLorebookChange
        )
        is ChatConfirmation.DeleteMessage -> ConfirmDeleteSheet(
            title = stringResource(R.string.chat_delete_message_title),
            message = listOfNotNull(
                stringResource(R.string.chat_delete_message_text),
                stringResource(R.string.chat_delete_message_memory).takeIf { confirmation.message.deletesMemory }
            ).joinToString("\n\n"),
            onConfirm = actions.onConfirm,
            onDismiss = actions.onConfirmationDismissed
        )
    }
}

/** Opaque until the chat is drawn; the spinner only appears if that takes a while. */
@Composable
private fun ChatLoadingCover(modifier: Modifier = Modifier) {
    var showSpinner by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SPINNER_DELAY)
        showSpinner = true
    }
    Surface(modifier = modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.background) {
        Box(contentAlignment = Alignment.Center) {
            if (showSpinner) CircularProgressIndicator()
        }
    }
}

private val SPINNER_DELAY = 800.milliseconds

/**
 * Covers the page when the chat couldn't be opened: what happened, Retry, and the way into full SillyTavern, or, while the
 * chat before it can't be saved, into this one all the same.
 */
@Composable
private fun ChatOpenFailed(
    isOtherUnsaved: Boolean,
    onRetry: () -> Unit,
    onOpenAnyway: () -> Unit,
    onOpenFullSillyTavern: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(if (isOtherUnsaved) R.string.chat_open_other_unsaved else R.string.chat_open_failed),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Button(onClick = onRetry) { Text(stringResource(R.string.webview_retry)) }
            if (isOtherUnsaved) {
                TextButton(onClick = onOpenAnyway) { Text(stringResource(R.string.chat_open_anyway)) }
            } else {
                TextButton(onClick = onOpenFullSillyTavern) { Text(stringResource(R.string.chat_open_full)) }
            }
        }
    }
}

/** Covers the page when the character isn't in SillyTavern any more: what happened and Back. */
@Composable
private fun ChatNotFound(onBack: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.chat_character_not_found),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Button(onClick = onBack) { Text(stringResource(R.string.chat_back)) }
        }
    }
}

/**
 * Covers the page while another chat's reply keeps SillyTavern from switching: what's happening,
 * Stop, and the way into full SillyTavern.
 */
@Composable
private fun ChatWaitingForReply(onStop: () -> Unit, onOpenFullSillyTavern: () -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.chat_waiting_for_reply),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
            Button(onClick = onStop) { Text(stringResource(R.string.chat_waiting_stop)) }
            TextButton(onClick = onOpenFullSillyTavern) { Text(stringResource(R.string.chat_open_full)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    character: CharacterSummary?,
    menu: ChatMenuState,
    clockCity: City?,
    visualNovelOn: Boolean?,
    isSeeThrough: Boolean,
    actions: ChatActions,
    extraAction: @Composable () -> Unit
) {
    TopAppBar(
        expandedHeight = ChatChromeHeight,
        colors = if (isSeeThrough) TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent) else TopAppBarDefaults.topAppBarColors(),
        navigationIcon = {
            IconButton(onClick = actions.onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.chat_back))
            }
        },
        title = {
            if (character != null) {
                ChatTitle(character) {
                    clockCity?.let { ClockLine(it, characterName = character.name, enabled = menu.enabled, onClick = actions.onOpenRealTime) }
                }
            }
        },
        actions = {
            extraAction()
            if (character != null) {
                IconButton(onClick = actions.onOpenGallery) {
                    Icon(painterResource(R.drawable.ic_photo_library), contentDescription = stringResource(R.string.gallery_title))
                }
            }
            if (character != null && visualNovelOn != null) {
                VisualNovelToggle(isOn = visualNovelOn, enabled = menu.chatShown, onToggle = actions.onToggleVisualNovel)
            }
            ChatMenu(menu, actions)
        }
    )
}

/** The character's picture and name, with [underName] below it. */
@Composable
private fun ChatTitle(character: CharacterSummary, underName: @Composable () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CharacterAvatar(
            imageUrl = character.avatarUrl,
            name = character.name,
            size = 32.dp,
            initialStyle = MaterialTheme.typography.labelLarge
        )
        Column {
            Text(text = character.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            underName()
        }
    }
}

/** ⋮ and the sheet it opens. */
@Composable
private fun ChatMenu(state: ChatMenuState, actions: ChatActions) {
    val focus = LocalFocusManager.current
    var isOpen by rememberSaveable { mutableStateOf(false) }
    IconButton(
        onClick = {
            focus.clearFocus()
            isOpen = true
        }
    ) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.chat_more)) }
    if (isOpen) AppColors { ChatMenuSheet(state, actions, onDismiss = { isOpen = false }) }
}

@Preview(name = "Chat · light", showBackground = true)
@Preview(name = "Chat · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatContentPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.Ready(CharacterSummary("Seraphina.png", "Seraphina", "", "", null)),
            input = "Hello",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · not connected", showBackground = true)
@Composable
private fun ChatNotConnectedPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.Ready(
                character = CharacterSummary("Seraphina.png", "Seraphina", "", "", null),
                modelBanner = ModelBanner()
            ),
            input = "",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · memory waiting for another chat", showBackground = true)
@Composable
private fun ChatMemoryWaitingPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.Ready(CharacterSummary("Seraphina.png", "Seraphina", "", "", null)),
            input = "",
            actions = ChatActions(),
            waitingReview = WaitingReview(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"), summaries = false)
        )
    }
}

@Preview(name = "Chat · stuck saving a reply", showBackground = true)
@Composable
private fun ChatStuckPagePreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.Ready(
                character = CharacterSummary("Seraphina.png", "Seraphina", "", "", null),
                stuckPage = StuckPage.ReplySave
            ),
            input = "Hello?",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · couldn't open · light", showBackground = true)
@Preview(name = "Chat · couldn't open · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatOpenFailedPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.OpenFailed(CharacterSummary("Seraphina.png", "Seraphina", "", "", null)),
            input = "",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · other chat unsaved · light", showBackground = true)
@Preview(name = "Chat · other chat unsaved · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatOtherUnsavedPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.OpenFailed(CharacterSummary("Seraphina.png", "Seraphina", "", "", null), isOtherUnsaved = true),
            input = "",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · character not found · light", showBackground = true)
@Preview(name = "Chat · character not found · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatNotFoundPreview() {
    TravelingTavernTheme {
        ChatContent(uiState = ChatUiState.NotFound, input = "", actions = ChatActions())
    }
}

@Preview(name = "Chat · waiting for another reply · light", showBackground = true)
@Preview(name = "Chat · waiting for another reply · dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ChatWaitingForReplyPreview() {
    TravelingTavernTheme {
        ChatContent(
            uiState = ChatUiState.WaitingForReply(CharacterSummary("Seraphina.png", "Seraphina", "", "", null)),
            input = "",
            actions = ChatActions()
        )
    }
}

@Preview(name = "Chat · loading", showBackground = true)
@Composable
private fun ChatLoadingPreview() {
    TravelingTavernTheme {
        ChatContent(uiState = ChatUiState.Loading(), input = "", actions = ChatActions())
    }
}
