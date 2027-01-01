package com.tiffles.travelingtavern.ui.navigation

import android.content.Intent
import androidx.activity.compose.LocalActivity
import androidx.annotation.VisibleForTesting
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.core.util.Consumer
import androidx.activity.ComponentActivity
import androidx.compose.runtime.State
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NamedNavArgument
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryPreview
import com.tiffles.travelingtavern.domain.model.memorybooks.PendingReview
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryPreview
import com.tiffles.travelingtavern.ui.fullsillytavern.FullSillyTavernScreen
import com.tiffles.travelingtavern.ui.apiconnections.ApiConnectionsScreen
import com.tiffles.travelingtavern.ui.apiconnections.models.ApiModelsScreen
import com.tiffles.travelingtavern.ui.characters.list.CharactersScreen
import com.tiffles.travelingtavern.ui.characters.create.CreateCharacterScreen
import com.tiffles.travelingtavern.ui.chat.pictures.large.LargePictureScreen
import com.tiffles.travelingtavern.ui.chat.ChatScreen
import com.tiffles.travelingtavern.ui.chat.continuechat.ContinueChatScreen
import com.tiffles.travelingtavern.ui.chat.display.ChatDisplayScreen
import com.tiffles.travelingtavern.domain.model.chats.AppPromptSet
import com.tiffles.travelingtavern.ui.chat.prompts.AppPromptsScreen
import com.tiffles.travelingtavern.ui.chat.prompts.editor.AppPromptEditorScreen
import com.tiffles.travelingtavern.ui.chat.realtime.RealTimeViewModel
import com.tiffles.travelingtavern.ui.chat.realtime.cities.CitiesScreen
import com.tiffles.travelingtavern.ui.chat.realtime.components.RealTimeSheetHost
import com.tiffles.travelingtavern.ui.chats.ChatsScreen
import com.tiffles.travelingtavern.ui.gallery.GalleryScreen
import com.tiffles.travelingtavern.ui.memorybooks.jobs.components.KeepScreenOnHost
import com.tiffles.travelingtavern.ui.memorybooks.memories.MemoriesScreen
import com.tiffles.travelingtavern.ui.memorybooks.memories.editor.MemoryEditorScreen
import com.tiffles.travelingtavern.ui.memorybooks.summaries.ReviewSummariesScreen
import com.tiffles.travelingtavern.ui.memorybooks.summaries.make.MakeSummaryScreen
import com.tiffles.travelingtavern.ui.settings.voice.YourVoiceScreen
import com.tiffles.travelingtavern.ui.webview.SillyTavernWebView
import com.tiffles.travelingtavern.ui.webview.SillyTavernWebViewModel
import com.tiffles.travelingtavern.ui.connect.ConnectScreen
import com.tiffles.travelingtavern.ui.session.lease.LeaseGuard
import com.tiffles.travelingtavern.ui.settings.licenses.LicensesScreen
import com.tiffles.travelingtavern.ui.characters.lorebooks.CharacterLorebooksScreen
import com.tiffles.travelingtavern.ui.characters.expressions.ExpressionsScreen
import com.tiffles.travelingtavern.ui.characters.pictures.CharacterPicturesScreen
import com.tiffles.travelingtavern.ui.characters.pictures.looks.CharacterLooksScreen
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatBackgroundPicture
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatStages
import com.tiffles.travelingtavern.ui.chat.visualnovel.ChatTypingEffect
import com.tiffles.travelingtavern.ui.chat.visualnovel.VisualNovelPicture
import com.tiffles.travelingtavern.ui.components.EditorConnection
import com.tiffles.travelingtavern.ui.lorebooks.LorebookDetailScreen
import com.tiffles.travelingtavern.ui.lorebooks.LorebookEntryScreen
import com.tiffles.travelingtavern.ui.lorebooks.LorebooksScreen
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryEnd
import com.tiffles.travelingtavern.ui.memorybooks.review.ReviewMemoryScreen
import com.tiffles.travelingtavern.ui.session.protection.ProtectionScreen
import com.tiffles.travelingtavern.ui.settings.SettingsScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.MemoryBooksSettingsScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.MemoryBooksProfilesScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.MemoryPromptsScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.SidePromptsScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.sideprompts.editor.SidePromptEditorScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.prompts.editor.PromptEditorScreen
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor.ProfileEditorMode
import com.tiffles.travelingtavern.ui.settings.memorybooks.profiles.editor.ProfileEditorScreen
import com.tiffles.travelingtavern.ui.settings.pictures.PictureSettingsScreen
import com.tiffles.travelingtavern.ui.settings.pictures.editor.PictureProfileScreen
import com.tiffles.travelingtavern.ui.settings.pictures.models.PictureModelsScreen
import com.tiffles.travelingtavern.ui.settings.presets.PresetsScreen
import com.tiffles.travelingtavern.ui.settings.voice.CharacterVoicesScreen
import com.tiffles.travelingtavern.ui.settings.voice.VoicePickScreen
import com.tiffles.travelingtavern.ui.settings.voice.VoiceSettingsScreen
import com.tiffles.travelingtavern.ui.personas.PersonaEditorScreen
import com.tiffles.travelingtavern.ui.personas.PersonasScreen
import com.tiffles.travelingtavern.ui.session.protection.ExtensionPromptHost
import kotlin.math.roundToInt

/**
 * The app shell: a bottom navigation bar over four tab graphs, plus full-screen
 * destinations (Connect, Chat, Review memory, full SillyTavern, Licenses, lorebook detail and entry,
 * Personas and the persona editor) that hide the bar. The bar also hides while
 * the keyboard is open.
 *
 * The one SillyTavern WebView lives here, behind everything, attached for the whole session
 * so the JS bridge keeps feeding the tabs. Every destination except Chat and full SillyTavern covers it
 * with an opaque surface; those two are transparent below their top bars, which reveals the page.
 *
 * The WebView has Chat's geometry (below the status bar and Chat's top bar, above Chat's input
 * bar and the navigation bar, clear of a display cutout), covered or not: resizing it makes
 * SillyTavern lay out the whole page again, and the WebView paints nothing until it has — a
 * visible blank on every tab ↔ Chat move. Only the keyboard and the input bar growing with its
 * text resize it, and only while Chat or full SillyTavern shows it. Full SillyTavern is the one exception: it
 * shows the full page (clean mode off) down to the navigation bar ([pageChromeFor]), so opening
 * and leaving it costs one such blank each (a known limit).
 *
 * In visual novel mode the character's picture lies under the WebView while Chat shows ([VisualNovelPicture]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TravelingTavernNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestinationViewModel: StartDestinationViewModel = hiltViewModel(),
    webViewModel: SillyTavernWebViewModel = hiltViewModel()
) {
    // Blank until the saved server config has been read (a few ms) so the graph
    // starts on the right screen instead of flashing Connect.
    val startDestination = startDestinationViewModel.startDestination
        .collectAsStateWithLifecycle().value ?: return
    ChatDeepLinkHandling(navController = navController, serverSaved = startDestination != Routes.FullScreen.CONNECT)

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val selectedTab = currentDestination?.topLevelTab()
    val showBottomBar = selectedTab != null && !WindowInsets.isImeVisible
    val pageChrome = pageChromeFor(currentDestination?.route)
    val openServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
    val reselectEvents = remember { TabReselectEvents() }
    var inputBarHeight by remember { mutableStateOf(DefaultChatInputBarHeight) }
    val stages = remember { ChatStages() }
    ChatTypingEffect(stages)

    // Over the whole Scaffold, tab bar included, so the parked scrim covers it all.
    LeaseGuard(modifier = modifier) { leaseSnackbarHost ->
        CompositionLocalProvider(LocalTabReselectEvents provides reselectEvents) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                snackbarHost = leaseSnackbarHost,
                bottomBar = {
                    if (showBottomBar) {
                        TravelingTavernBottomBar(
                            selectedTab = selectedTab,
                            onTabSelected = { tab ->
                                if (tab == selectedTab) {
                                    reselectEvents.reselect(tab)
                                } else {
                                    navController.navigateToTab(tab)
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                // The WebView ignores innerPadding on purpose (see above); it sits inside the
                // Scaffold so the Scaffold's surface, which swallows touches, stays behind it.
                Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { stages.shellTop = it.positionInWindow().y.roundToInt() }) {
                    stages.current?.scene?.let {
                        val isAtRest by webViewModel.isChatAtRest.collectAsStateWithLifecycle()
                        VisualNovelPicture(scene = it, inputBarHeight = inputBarHeight, shellTop = stages.shellTop, isAtRest = isAtRest, isTyping = stages.isTyping)
                    }
                    stages.current?.background?.let { ChatBackgroundPicture(it, inputBarHeight = inputBarHeight, shellTop = stages.shellTop) }
                    SillyTavernWebView(
                        revealed = pageChrome.revealed,
                        cleanMode = pageChrome.clean,
                        onOpenServerSettings = openServerSettings,
                        onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
                        stages = stages,
                        viewModel = webViewModel,
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                            .padding(top = ChatChromeHeight, bottom = if (pageChrome.aboveInputBar) inputBarHeight else 0.dp)
                    )
                    NavHost(
                        navController = navController,
                        startDestination = startDestination,
                        // Connect goes at once when it closes: while it fades out it lies on top and takes the taps.
                        popEnterTransition = { if (leavesConnect()) EnterTransition.None else fadeIn(tween(FADE_MS)) },
                        popExitTransition = { if (leavesConnect()) ExitTransition.None else fadeOut(tween(FADE_MS)) },
                        // Consumed so screens that add imePadding() don't count the system bars twice.
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                    ) {
                        tabGraphs(navController = navController, onOpenServerSettings = openServerSettings)
                        fullScreenDestinations(
                            navController = navController,
                            onInputBarHeightChange = { inputBarHeight = it },
                            stages = stages
                        )
                    }
                }
            }
            // The one-time extension dialog: drawn only while no scrim covers the app.
            ExtensionPromptHost()
            KeepScreenOnHost()
        }
    }
}

/**
 * Deep links to a chat (`travelingtavern://chat/…`). With no server saved the link is dropped
 * and the app starts at Connect. While the app is running (`singleTop`), a new link is handed
 * to the NavController instead of starting a second Activity, without its task flags: with
 * `FLAG_ACTIVITY_NEW_TASK` (set by launchers, `am start` and notification taps)
 * `handleDeepLink` would restart the task and recreate the Activity instead of navigating.
 */
@Composable
private fun ChatDeepLinkHandling(navController: NavHostController, serverSaved: Boolean) {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    if (!serverSaved) activity.intent?.data = null
    DisposableEffect(activity, navController, serverSaved) {
        val listener = Consumer<Intent> { intent ->
            if (serverSaved && intent.data != null) navController.handleDeepLink(Intent(intent).apply { flags = 0 })
        }
        activity.addOnNewIntentListener(listener)
        onDispose { activity.removeOnNewIntentListener(listener) }
    }
}

/** Finds which tab (if any) the destination belongs to, by walking its parent graphs. */
private fun NavDestination.topLevelTab(): TopLevelTab? =
    TopLevelTab.entries.firstOrNull { tab -> hierarchy.any { it.route == tab.graphRoute } }

/**
 * Switches tabs, keeping each tab's own back stack (saveState / restoreState), with Chats always
 * under the other tabs so Back from any tab lands on Chats.
 *
 * Pops to the Chats tab's own screen, not to its graph: popping to the graph pops that screen
 * too, which leaves the graph empty and Navigation removes it as well, so every later popUpTo
 * finds nothing and the tabs pile up (Back from Settings landing on Lorebooks, or closing the app).
 * Not the root start destination either: after a first launch that is Connect.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun NavHostController.navigateToTab(tab: TopLevelTab) {
    navigate(tab.graphRoute) {
        popUpTo(Routes.Tab.CHATS_ROOT) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * After a successful save on Connect. Opened from inside the app (an error state): go back
 * to where the user was. Opened as the first screen: go to Chats and drop Connect.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun NavHostController.leaveConnectAfterSave() {
    if (previousBackStackEntry != null) {
        popBackStack()
        return
    }
    navigate(Routes.Tab.CHATS) {
        popUpTo(Routes.FullScreen.CONNECT) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * After a character was created or imported: the chat replaces the form ([form] is its route), so Back from
 * the chat goes to Characters (where the + was), not back into the form. A second tap while the form is
 * leaving does nothing.
 */
private fun NavHostController.openCreatedCharacterChat(characterId: String, form: String) {
    if (currentDestination?.route != form) return
    navigate(Routes.FullScreen.Chat.create(characterId)) {
        popUpTo(form) { inclusive = true }
    }
}

/**
 * Back from Chat. Opened from a list: back to it. Opened by a deep link (nothing under it but
 * the start destination, or a fresh task): the Chats tab. Only while [entry] is the top of the back
 * stack: a second tap while the chat is leaving does nothing.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun NavHostController.leaveChat(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id != entry.id) return
    val previous = previousBackStackEntry?.destination
    if (previous?.topLevelTab() != null) {
        popBackStack()
        return
    }
    navigate(Routes.Tab.CHATS) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

private fun NavGraphBuilder.tabGraphs(navController: NavHostController, onOpenServerSettings: () -> Unit) {
    val openFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
    val openChat = { characterId: String, chatFile: String? ->
        navController.navigate(Routes.FullScreen.Chat.create(characterId, chatFile))
    }
    navigation(startDestination = Routes.Tab.CHATS_ROOT, route = Routes.Tab.CHATS) {
        coveringComposable(Routes.Tab.CHATS_ROOT) {
            ChatsScreen(
                onOpenChat = openChat,
                onBrowseCharacters = { navController.navigateToTab(TopLevelTab.CHARACTERS) },
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = openFullSillyTavern
            )
        }
    }
    navigation(startDestination = Routes.Tab.CHARACTERS_ROOT, route = Routes.Tab.CHARACTERS) {
        coveringComposable(Routes.Tab.CHARACTERS_ROOT) {
            CharactersScreen(
                onOpenChat = { characterId -> openChat(characterId, null) },
                onCreateCharacter = { navController.navigate(Routes.FullScreen.CREATE_CHARACTER) },
                onImported = { characterId ->
                    navController.navigate(Routes.FullScreen.EditCharacter.create(characterId, imported = true))
                },
                onEditCharacter = { characterId -> navController.navigate(Routes.FullScreen.EditCharacter.create(characterId)) },
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = openFullSillyTavern
            )
        }
    }
    navigation(startDestination = Routes.Tab.LOREBOOKS_ROOT, route = Routes.Tab.LOREBOOKS) {
        coveringComposable(Routes.Tab.LOREBOOKS_ROOT) {
            LorebooksScreen(
                onOpenLorebook = { name -> navController.navigate(Routes.FullScreen.LorebookDetail.create(name)) },
                onOpenServerSettings = onOpenServerSettings,
                onOpenFullSillyTavern = openFullSillyTavern
            )
        }
    }
    navigation(startDestination = Routes.Tab.SETTINGS_ROOT, route = Routes.Tab.SETTINGS) {
        coveringComposable(Routes.Tab.SETTINGS_ROOT) {
            SettingsScreen(
                // From Settings no chat is showing, so picking a persona locks no chat.
                onOpenPersonas = { navController.navigate(Routes.FullScreen.Personas.create(inChat = false)) },
                onOpenApiConnections = { navController.navigate(Routes.FullScreen.API_CONNECTIONS) },
                onOpenPresets = { navController.navigate(Routes.FullScreen.PRESETS) },
                onOpenVoice = { navController.navigate(Routes.FullScreen.VOICE_SETTINGS) },
                onOpenPictures = { navController.navigate(Routes.FullScreen.PICTURE_SETTINGS) },
                // Server opens Connect directly.
                onOpenServer = onOpenServerSettings,
                onOpenProtection = { navController.navigate(Routes.FullScreen.PROTECTION) },
                onOpenMemoryBooks = { navController.navigate(Routes.FullScreen.MEMORY_BOOKS_SETTINGS) },
                onOpenFullSillyTavern = openFullSillyTavern,
                onOpenLicenses = { navController.navigate(Routes.FullScreen.LICENSES) }
            )
        }
    }
}

private fun NavGraphBuilder.fullScreenDestinations(
    navController: NavHostController,
    onInputBarHeightChange: (Dp) -> Unit,
    stages: ChatStages
) {
    coveringComposable(Routes.FullScreen.CONNECT) {
        ConnectScreen(onSaved = { navController.leaveConnectAfterSave() })
    }
    // Not covering: between its bars, Chat shows the WebView drawn behind the NavHost.
    composable(
        route = Routes.FullScreen.Chat.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.Chat.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.Chat.ARG_CHAT_FILE) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        ),
        deepLinks = listOf(navDeepLink { uriPattern = Routes.FullScreen.Chat.DEEP_LINK })
    ) { entry ->
        val reviewEnd by entry.reviewEnd()
        // Choose messages on Memories: set in this entry's handle on the way back.
        val startPicking by entry.savedStateHandle
            .getStateFlow(Routes.FullScreen.START_PICKING, false)
            .collectAsStateWithLifecycle()
        // Character voices, opened from the Scene sheet: set in this entry's handle once they are set up.
        val voicesSetUp by entry.savedStateHandle
            .getStateFlow(Routes.FullScreen.VOICES_SET_UP, false)
            .collectAsStateWithLifecycle()
        val makePicture by entry.savedStateHandle
            .getStateFlow(Routes.FullScreen.MAKE_PICTURE, false)
            .collectAsStateWithLifecycle()
        ChatScreen(
            onBack = { navController.leaveChat(entry) },
            onInputBarHeightChange = onInputBarHeightChange,
            onStageChange = { stages.set(entry.id, it) },
            onOpenPersonas = { navController.navigate(Routes.FullScreen.Personas.create(inChat = true)) },
            onOpenApiConnections = { navController.navigate(Routes.FullScreen.API_CONNECTIONS) },
            onEditCharacter = { characterId -> navController.navigate(Routes.FullScreen.EditCharacter.create(characterId)) },
            onOpenGallery = { characterId -> navController.navigate(Routes.FullScreen.Gallery.create(characterId, fromChat = true)) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenReview = navController::openReview,
            onOpenChat = { characterId, chatFile -> navController.openChatInPlace(characterId, chatFile) },
            onOpenMemories = { characterId, chatFile -> navController.navigate(Routes.FullScreen.Memories.create(characterId, chatFile)) },
            onMakeSummary = navController::openMakeSummary,
            onContinueInNewChat = { characterId, chatFile -> navController.navigate(Routes.FullScreen.ContinueChat.create(characterId, chatFile)) },
            onOpenChatDisplay = { characterId ->
                navController.navigate(Routes.FullScreen.ChatDisplay.create(characterId)) { launchSingleTop = true }
            },
            onOpenExpressions = { characterId ->
                navController.navigate(Routes.FullScreen.Expressions.create(characterId)) { launchSingleTop = true }
            },
            onOpenPrompts = { set -> navController.navigate(Routes.FullScreen.AppPrompts.create(set.name)) },
            onOpenCities = { navController.navigate(Routes.FullScreen.Cities.create(inChat = true)) },
            onOpenVoiceSettings = { navController.navigate(Routes.FullScreen.VOICE_SETTINGS) },
            onSetUpVoices = { navController.navigate(Routes.FullScreen.CHARACTER_VOICES) { launchSingleTop = true } },
            onSetUpPictures = { navController.navigate(Routes.FullScreen.PICTURE_SETTINGS) },
            onOpenPicture = { navController.navigate(Routes.FullScreen.LARGE_PICTURE) { launchSingleTop = true } },
            reviewEnd = reviewEnd,
            onReviewEndShown = entry::clearReviewEnd,
            startPicking = startPicking,
            onStartPickingTaken = { entry.savedStateHandle[Routes.FullScreen.START_PICKING] = false },
            voicesSetUp = voicesSetUp,
            onVoicesSetUpTaken = { entry.savedStateHandle[Routes.FullScreen.VOICES_SET_UP] = false },
            makePicture = makePicture,
            onMakePictureTaken = { entry.savedStateHandle[Routes.FullScreen.MAKE_PICTURE] = false }
        )
    }
    coveringComposable(
        Routes.FullScreen.Cities.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.Cities.ARG_IN_CHAT) { type = NavType.BoolType })
    ) { entry ->
        // Always opened over the screen whose sheet has the setting and saves it.
        val inChat = entry.arguments?.getBoolean(Routes.FullScreen.Cities.ARG_IN_CHAT) == true
        val below = remember(entry) {
            navController.getBackStackEntry(if (inChat) Routes.FullScreen.Chat.ROUTE else Routes.FullScreen.EditCharacter.ROUTE)
        }
        CitiesScreen(onBack = { navController.popIfTop(entry) }, realTime = hiltViewModel(below))
    }
    coveringComposable(
        Routes.FullScreen.ChatDisplay.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.ChatDisplay.ARG_CHARACTER_ID) { type = NavType.StringType })
    ) { entry ->
        ChatDisplayScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenExpressions = { characterId ->
                navController.navigate(Routes.FullScreen.Expressions.create(characterId)) { launchSingleTop = true }
            }
        )
    }
    coveringComposable(
        Routes.FullScreen.AppPrompts.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.AppPrompts.ARG_SET) { type = NavType.StringType })
    ) { entry ->
        AppPromptsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenEditor = { kind -> navController.navigate(Routes.FullScreen.AppPrompt.create(kind.name)) }
        )
    }
    editorComposable(
        navController,
        Routes.FullScreen.AppPrompt.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.AppPrompt.ARG_KIND) { type = NavType.StringType })
    ) { entry ->
        AppPromptEditorScreen(onBack = { navController.popIfTop(entry) })
    }
    coveringComposable(Routes.FullScreen.REVIEW_MEMORY) { entry ->
        ReviewMemoryScreen(
            onEnded = { end -> navController.closeReviewMemory(entry, end) },
            // Memory Books' own pop-up still waits in the page there.
            onOpenFullSillyTavern = {
                navController.closeReviewMemory(entry, ReviewMemoryEnd.Done)
                navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN)
            }
        )
    }
    coveringComposable(Routes.FullScreen.REVIEW_SUMMARIES) { entry ->
        ReviewSummariesScreen(
            onEnded = { end -> navController.closeReviewMemory(entry, end) },
            // Memory Books' own pop-up still waits in the page there.
            onOpenFullSillyTavern = {
                navController.closeReviewMemory(entry, ReviewMemoryEnd.Done)
                navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN)
            }
        )
    }
    coveringComposable(
        route = Routes.FullScreen.Memories.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.Memories.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.Memories.ARG_CHAT_FILE) { type = NavType.StringType }
        )
    ) { entry ->
        val reviewEnd by entry.reviewEnd()
        MemoriesScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenMemory = { book, uid -> navController.navigate(Routes.FullScreen.MemoryEditor.create(book, uid)) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenReview = navController::openReview,
            onChooseMessages = {
                navController.previousBackStackEntry?.savedStateHandle?.set(Routes.FullScreen.START_PICKING, true)
                navController.popIfTop(entry)
            },
            onMakeSummary = navController::openMakeSummary,
            reviewEnd = reviewEnd,
            onReviewEndShown = entry::clearReviewEnd
        )
    }
    coveringComposable(
        route = Routes.FullScreen.MakeSummary.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.MakeSummary.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.MakeSummary.ARG_CHAT_FILE) { type = NavType.StringType },
            navArgument(Routes.FullScreen.MakeSummary.ARG_KIND) {
                type = NavType.StringType
                nullable = true
            }
        )
    ) { entry ->
        MakeSummaryScreen(onBack = { navController.popIfTop(entry) }, onStarted = { navController.popIfTop(entry) })
    }
    coveringComposable(
        route = Routes.FullScreen.ContinueChat.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.ContinueChat.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.ContinueChat.ARG_CHAT_FILE) { type = NavType.StringType }
        )
    ) { entry ->
        val reviewEnd by entry.reviewEnd()
        ContinueChatScreen(
            onBack = { navController.popIfTop(entry) },
            // Chat underneath follows the page to the new chat.
            onStarted = { navController.popIfTop(entry) },
            onOpenChat = { characterId, chatFile ->
                if (navController.currentBackStackEntry?.id == entry.id) navController.openChatInPlace(characterId, chatFile)
            },
            onOpenReview = navController::openReview,
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onMakeSummary = navController::openMakeSummary,
            reviewEnd = reviewEnd,
            onReviewEndShown = entry::clearReviewEnd
        )
    }
    editorComposable(
        navController,
        route = Routes.FullScreen.MemoryEditor.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.MemoryEditor.ARG_BOOK) { type = NavType.StringType },
            navArgument(Routes.FullScreen.MemoryEditor.ARG_UID) { type = NavType.IntType }
        )
    ) { entry ->
        MemoryEditorScreen(onBack = { navController.popIfTop(entry) })
    }
    // Not covering either: below its top bar, full SillyTavern shows the full page (clean mode off).
    composable(Routes.FullScreen.FULL_SILLYTAVERN) { entry -> FullSillyTavernScreen(onBack = { navController.popIfTop(entry) }) }
    coveringComposable(Routes.FullScreen.LICENSES) { entry -> LicensesScreen(onBack = { navController.popIfTop(entry) }) }
    coveringComposable(Routes.FullScreen.PROTECTION) { entry -> ProtectionScreen(onBack = { navController.popIfTop(entry) }) }
    coveringComposable(Routes.FullScreen.MEMORY_BOOKS_SETTINGS) { entry ->
        MemoryBooksSettingsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenProfiles = { navController.navigate(Routes.FullScreen.MEMORY_BOOKS_PROFILES) },
            onOpenPrompts = { navController.navigate(Routes.FullScreen.MEMORY_BOOKS_PROMPTS) },
            onOpenSidePrompts = { navController.navigate(Routes.FullScreen.MEMORY_BOOKS_SIDE_PROMPTS) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
        )
    }
    coveringComposable(Routes.FullScreen.MEMORY_BOOKS_PROFILES) { entry ->
        MemoryBooksProfilesScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenEditor = { mode, profile -> navController.navigate(Routes.FullScreen.MemoryBooksProfile.create(mode.route, profile.index, profile.key)) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
        )
    }
    editorComposable(
        navController,
        Routes.FullScreen.MemoryBooksProfile.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.MemoryBooksProfile.ARG_MODE) { type = NavType.StringType },
            navArgument(Routes.FullScreen.MemoryBooksProfile.ARG_INDEX) { type = NavType.IntType },
            navArgument(Routes.FullScreen.MemoryBooksProfile.ARG_KEY) { type = NavType.StringType }
        )
    ) { entry ->
        ProfileEditorScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    coveringComposable(Routes.FullScreen.MEMORY_BOOKS_PROMPTS) { entry ->
        MemoryPromptsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenEditor = { key, isNew -> navController.navigate(Routes.FullScreen.MemoryPrompt.create(key, isNew)) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
        )
    }
    editorComposable(
        navController,
        Routes.FullScreen.MemoryPrompt.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.MemoryPrompt.ARG_NEW) { type = NavType.BoolType },
            navArgument(Routes.FullScreen.MemoryPrompt.ARG_KEY) { type = NavType.StringType }
        )
    ) { entry ->
        PromptEditorScreen(
            onBack = { navController.popIfTop(entry) },
            // The copy's editor takes this one's place, so Back returns to the list.
            onOpenCopy = { key ->
                if (navController.currentBackStackEntry == entry) {
                    navController.navigate(Routes.FullScreen.MemoryPrompt.create(key, isNew = true)) {
                        popUpTo(entry.destination.id) { inclusive = true }
                    }
                }
            },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    coveringComposable(Routes.FullScreen.MEMORY_BOOKS_SIDE_PROMPTS) { entry ->
        SidePromptsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenEditor = { key -> navController.navigate(Routes.FullScreen.SidePrompt.create(key)) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
        )
    }
    editorComposable(
        navController,
        Routes.FullScreen.SidePrompt.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.SidePrompt.ARG_KEY) { type = NavType.StringType })
    ) { entry ->
        SidePromptEditorScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    coveringComposable(Routes.FullScreen.API_CONNECTIONS) { entry ->
        ApiConnectionsScreen(
            onClose = { navController.popIfTop(entry) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenModels = { navController.navigate(Routes.FullScreen.API_MODELS) },
            // The same screen as Settings' Open full SillyTavern row.
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    coveringComposable(Routes.FullScreen.API_MODELS) { entry -> ApiModelsScreen(onClose = { navController.popIfTop(entry) }) }
    coveringComposable(Routes.FullScreen.PRESETS) { entry ->
        PresetsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    editorComposable(navController, Routes.FullScreen.CREATE_CHARACTER) { entry ->
        CreateCharacterScreen(
            onClose = { navController.popIfTop(entry) },
            onCreated = { characterId -> navController.openCreatedCharacterChat(characterId, Routes.FullScreen.CREATE_CHARACTER) },
            // Once created with its other greetings still to save, the screen edits the character.
            onOpenLorebooks = { characterId -> navController.navigate(Routes.FullScreen.CharacterLorebooks.create(characterId)) },
            onOpenApiConnections = { navController.navigate(Routes.FullScreen.API_CONNECTIONS) },
            onOpenPictures = { characterId -> navController.navigate(Routes.FullScreen.CharacterPictures.create(characterId)) },
            onOpenGallery = { characterId -> navController.navigate(Routes.FullScreen.Gallery.create(characterId, fromChat = false)) },
            onOpenExpressions = { characterId -> navController.navigate(Routes.FullScreen.Expressions.create(characterId)) },
            onOpenVoice = { characterId -> navController.navigate(Routes.FullScreen.VoicePick.create(characterId)) }
        )
    }
    editorComposable(
        navController,
        route = Routes.FullScreen.EditCharacter.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.EditCharacter.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.EditCharacter.ARG_IMPORTED) {
                type = NavType.BoolType
                defaultValue = false
            }
        )
    ) { entry ->
        // Save closes back to Chat or Characters; only Start chat, right after an import, opens a chat.
        val realTimeViewModel: RealTimeViewModel = hiltViewModel()
        val realTime by realTimeViewModel.uiState.collectAsStateWithLifecycle()
        CreateCharacterScreen(
            onClose = { navController.popIfTop(entry) },
            onCreated = { characterId -> navController.openCreatedCharacterChat(characterId, Routes.FullScreen.EditCharacter.ROUTE) },
            onOpenLorebooks = { characterId -> navController.navigate(Routes.FullScreen.CharacterLorebooks.create(characterId)) },
            onOpenApiConnections = { navController.navigate(Routes.FullScreen.API_CONNECTIONS) },
            onOpenPictures = { characterId -> navController.navigate(Routes.FullScreen.CharacterPictures.create(characterId)) },
            onOpenGallery = { characterId -> navController.navigate(Routes.FullScreen.Gallery.create(characterId, fromChat = false)) },
            onOpenExpressions = { characterId -> navController.navigate(Routes.FullScreen.Expressions.create(characterId)) },
            onOpenVoice = { characterId -> navController.navigate(Routes.FullScreen.VoicePick.create(characterId)) },
            onOpenRealTime = realTimeViewModel::open,
            onDeleted = { navController.leaveDeletedCharacter(entry) }
        )
        RealTimeSheetHost(
            state = realTime,
            viewModel = realTimeViewModel,
            onOpenCities = { navController.navigate(Routes.FullScreen.Cities.create(inChat = false)) },
            onEditPrompts = { navController.navigate(Routes.FullScreen.AppPrompts.create(AppPromptSet.RealTime.name)) }
        )
    }
    coveringComposable(
        route = Routes.FullScreen.CharacterLorebooks.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.CharacterLorebooks.ARG_CHARACTER_ID) { type = NavType.StringType })
    ) { entry ->
        CharacterLorebooksScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenLorebook = { name -> navController.navigate(Routes.FullScreen.LorebookDetail.create(name)) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    lorebookDestinations(navController)
    personaDestinations(navController)
    voiceDestinations(navController)
    pictureDestinations(navController)
    chatPictureDestinations(navController)
}

private fun NavGraphBuilder.voiceDestinations(navController: NavHostController) {
    val openServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
    val openFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
    coveringComposable(Routes.FullScreen.VOICE_SETTINGS) { entry ->
        VoiceSettingsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenCharacterVoices = { navController.navigate(Routes.FullScreen.CHARACTER_VOICES) },
            onOpenDefaultVoice = { navController.navigate(Routes.FullScreen.VoicePick.create()) },
            onOpenYourVoice = { navController.navigate(Routes.FullScreen.YOUR_VOICE) },
            onOpenPrompt = { kind -> navController.navigate(Routes.FullScreen.AppPrompt.create(kind.name)) },
            onOpenServerSettings = openServerSettings,
            onOpenFullSillyTavern = openFullSillyTavern
        )
    }
    coveringComposable(Routes.FullScreen.YOUR_VOICE) { entry ->
        YourVoiceScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenServerSettings = openServerSettings,
            onOpenFullSillyTavern = openFullSillyTavern
        )
    }
    coveringComposable(Routes.FullScreen.CHARACTER_VOICES) { entry ->
        CharacterVoicesScreen(
            onBack = { navController.popIfTop(entry) },
            onSaved = {
                navController.previousBackStackEntry
                    ?.takeIf { it.destination.route == Routes.FullScreen.Chat.ROUTE }
                    ?.savedStateHandle?.set(Routes.FullScreen.VOICES_SET_UP, true)
                navController.popIfTop(entry)
            },
            onOpenServerSettings = openServerSettings,
            onOpenFullSillyTavern = openFullSillyTavern
        )
    }
    coveringComposable(
        route = Routes.FullScreen.VoicePick.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.VoicePick.ARG_CHARACTER_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        )
    ) { entry ->
        VoicePickScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenCharacterVoices = { navController.navigate(Routes.FullScreen.CHARACTER_VOICES) { launchSingleTop = true } }
        )
    }
}

private fun NavGraphBuilder.pictureDestinations(navController: NavHostController) {
    val openServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) }
    val openFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
    coveringComposable(Routes.FullScreen.PICTURE_SETTINGS) { entry ->
        PictureSettingsScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenProfile = { id -> navController.navigate(Routes.FullScreen.PictureProfile.create(id)) },
            onOpenPrompt = { kind -> navController.navigate(Routes.FullScreen.AppPrompt.create(kind.name)) },
            onOpenServerSettings = openServerSettings,
            onOpenFullSillyTavern = openFullSillyTavern
        )
    }
    coveringComposable(
        route = Routes.FullScreen.PictureProfile.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.PictureProfile.ARG_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        )
    ) { entry ->
        PictureProfileScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenModels = { service -> navController.navigate(Routes.FullScreen.PictureModels.create(service.name)) },
            onOpenServerSettings = openServerSettings,
            onOpenFullSillyTavern = openFullSillyTavern
        )
    }
    coveringComposable(
        route = Routes.FullScreen.PictureModels.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.PictureModels.ARG_SERVICE) { type = NavType.StringType })
    ) { entry ->
        // Always opened over the editor, which has the profile and saves it.
        val editor = remember(entry) { navController.getBackStackEntry(Routes.FullScreen.PictureProfile.ROUTE) }
        PictureModelsScreen(onBack = { navController.popIfTop(entry) }, editor = hiltViewModel(editor))
    }
}

/** Not in [pictureDestinations]: these belong to a chat and to a character. */
private fun NavGraphBuilder.chatPictureDestinations(navController: NavHostController) {
    coveringComposable(Routes.FullScreen.LARGE_PICTURE) { entry ->
        // Always opened over Chat, whose view models have the picture and what is changed of it.
        val chat = remember(entry) { navController.getBackStackEntry(Routes.FullScreen.Chat.ROUTE) }
        LargePictureScreen(onBack = { navController.popIfTop(entry) }, viewModel = hiltViewModel(chat), change = hiltViewModel(chat))
    }
    coveringComposable(
        route = Routes.FullScreen.Gallery.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.Gallery.ARG_CHARACTER_ID) { type = NavType.StringType },
            navArgument(Routes.FullScreen.Gallery.ARG_FROM_CHAT) {
                type = NavType.BoolType
                defaultValue = false
            }
        )
    ) { entry ->
        GalleryScreen(
            onBack = { navController.popIfTop(entry) },
            onMakePicture = {
                navController.previousBackStackEntry
                    ?.takeIf { it.destination.route == Routes.FullScreen.Chat.ROUTE }
                    ?.savedStateHandle?.set(Routes.FullScreen.MAKE_PICTURE, true)
                navController.popIfTop(entry)
            },
            // A second tap opens no second one.
            onOpenPictureSettings = { id -> navController.navigate(Routes.FullScreen.CharacterPictures.create(id)) { launchSingleTop = true } },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) { launchSingleTop = true } },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) { launchSingleTop = true } }
        )
    }
    coveringComposable(
        route = Routes.FullScreen.Expressions.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.Expressions.ARG_CHARACTER_ID) { type = NavType.StringType })
    ) { entry ->
        ExpressionsScreen(
            onBack = { navController.popIfTop(entry) },
            // A second tap opens no second one.
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) { launchSingleTop = true } },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) { launchSingleTop = true } }
        )
    }
    coveringComposable(
        route = Routes.FullScreen.CharacterPictures.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.CharacterPictures.ARG_CHARACTER_ID) { type = NavType.StringType })
    ) { entry ->
        CharacterPicturesScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenLooks = { characterId -> navController.navigate(Routes.FullScreen.CharacterLooks.create(characterId)) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    coveringComposable(
        route = Routes.FullScreen.CharacterLooks.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.CharacterLooks.ARG_CHARACTER_ID) { type = NavType.StringType })
    ) { entry ->
        CharacterLooksScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenApiConnections = { navController.navigate(Routes.FullScreen.API_CONNECTIONS) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
}

private fun NavGraphBuilder.personaDestinations(navController: NavHostController) {
    coveringComposable(
        route = Routes.FullScreen.Personas.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.Personas.ARG_IN_CHAT) {
                type = NavType.BoolType
                defaultValue = false
            }
        )
    ) { entry ->
        PersonasScreen(
            onClose = { navController.popIfTop(entry) },
            onOpenEditor = { avatarId -> navController.navigate(Routes.FullScreen.PersonaEditor.create(avatarId)) },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    editorComposable(
        navController,
        route = Routes.FullScreen.PersonaEditor.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.PersonaEditor.ARG_AVATAR_ID) {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            }
        )
    ) { entry ->
        PersonaEditorScreen(onBack = { navController.popIfTop(entry) })
    }
}

private fun NavGraphBuilder.lorebookDestinations(navController: NavHostController) {
    coveringComposable(
        route = Routes.FullScreen.LorebookDetail.ROUTE,
        arguments = listOf(navArgument(Routes.FullScreen.LorebookDetail.ARG_NAME) { type = NavType.StringType })
    ) { entry ->
        LorebookDetailScreen(
            onBack = { navController.popIfTop(entry) },
            onOpenEntry = { lorebook, uid ->
                navController.navigate(
                    Routes.FullScreen.LorebookEntry.create(lorebook, uid ?: Routes.FullScreen.LorebookEntry.NEW_ENTRY)
                )
            },
            onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
            onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
        )
    }
    editorComposable(
        navController,
        route = Routes.FullScreen.LorebookEntry.ROUTE,
        arguments = listOf(
            navArgument(Routes.FullScreen.LorebookEntry.ARG_NAME) { type = NavType.StringType },
            navArgument(Routes.FullScreen.LorebookEntry.ARG_UID) { type = NavType.IntType }
        )
    ) { entry ->
        LorebookEntryScreen(onBack = { navController.popIfTop(entry) })
    }
}

/** Opens another chat in place of the one showing, so Back from it goes where Back from this one would. */
private fun NavHostController.openChatInPlace(characterId: String, chatFile: String) {
    navigate(Routes.FullScreen.Chat.create(characterId, chatFile)) {
        popUpTo(Routes.FullScreen.Chat.ROUTE) { inclusive = true }
    }
}

/** Opens Make a summary for a chat, with [kind] picked. */
private fun NavHostController.openMakeSummary(characterId: String, chatFile: String, kind: SummaryKind?) {
    navigate(Routes.FullScreen.MakeSummary.create(characterId, chatFile, kind)) { launchSingleTop = true }
}

/** Opens the screen for what Memory Books shows for review: one memory, or a round of summaries. */
private fun NavHostController.openReview(review: PendingReview) {
    val route = when (review) {
        is MemoryPreview -> Routes.FullScreen.REVIEW_MEMORY
        is SummaryPreview -> Routes.FullScreen.REVIEW_SUMMARIES
    }
    navigate(route) { launchSingleTop = true }
}

/** How Review memory or Review summaries over this screen ended, left in its handle by [closeReviewMemory]; null once told. */
@Composable
private fun NavBackStackEntry.reviewEnd(): State<ReviewMemoryEnd?> =
    savedStateHandle.getStateFlow<ReviewMemoryEnd?>(Routes.FullScreen.REVIEW_MEMORY_END, null).collectAsStateWithLifecycle()

private fun NavBackStackEntry.clearReviewEnd() {
    savedStateHandle[Routes.FullScreen.REVIEW_MEMORY_END] = null
}

/**
 * Leaves Review memory or Review summaries ([entry], if still on top) and tells the screen under it how it ended,
 * through that screen's SavedStateHandle.
 */
private fun NavHostController.closeReviewMemory(entry: NavBackStackEntry, end: ReviewMemoryEnd) {
    if (currentBackStackEntry?.id != entry.id) return
    previousBackStackEntry?.savedStateHandle?.set(Routes.FullScreen.REVIEW_MEMORY_END, end)
    popBackStack()
}

/**
 * Pops [entry] only while it is the top of the back stack, so a second close (Back during a save,
 * then the save's own close) can't also close the screen underneath. Unlike `dropUnlessResumed`,
 * a close that arrives right after a rotation, before the entry is resumed again, still pops.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun NavHostController.popIfTop(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

/** After Edit character ([entry]) deleted its character: closes the form, and the character's chat when that was under it. */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun NavHostController.leaveDeletedCharacter(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id != entry.id) return
    popBackStack()
    currentBackStackEntry?.takeIf { it.destination.route == Routes.FullScreen.Chat.ROUTE }?.let(::leaveChat)
}

/** The profile editor's mode as its route spells it. */
private val ProfileEditorMode.route: String
    get() = when (this) {
        ProfileEditorMode.Edit -> Routes.FullScreen.MemoryBooksProfile.MODE_EDIT
        ProfileEditorMode.New -> Routes.FullScreen.MemoryBooksProfile.MODE_NEW
        ProfileEditorMode.Duplicate -> Routes.FullScreen.MemoryBooksProfile.MODE_DUPLICATE
    }

/**
 * A destination drawn over the WebView: an opaque surface that also consumes touches, so
 * nothing reaches the page underneath.
 */
private fun NavGraphBuilder.coveringComposable(
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit
) {
    composable(route, arguments) { entry ->
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content(entry)
        }
    }
}

/** A [coveringComposable] with something to type in: it says when SillyTavern's page couldn't be loaded, and can load it again. */
private fun NavGraphBuilder.editorComposable(
    navController: NavHostController,
    route: String,
    arguments: List<NamedNavArgument> = emptyList(),
    content: @Composable (NavBackStackEntry) -> Unit
) = coveringComposable(route, arguments) { entry ->
    EditorConnection(
        onOpenServerSettings = { navController.navigate(Routes.FullScreen.CONNECT) },
        onOpenFullSillyTavern = { navController.navigate(Routes.FullScreen.FULL_SILLYTAVERN) }
    ) { content(entry) }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.leavesConnect() =
    initialState.destination.route == Routes.FullScreen.CONNECT

/** As long as the fades of `NavHost` itself. */
private const val FADE_MS = 700
