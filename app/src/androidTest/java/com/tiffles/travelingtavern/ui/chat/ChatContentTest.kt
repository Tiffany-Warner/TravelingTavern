package com.tiffles.travelingtavern.ui.chat

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterSummary
import com.tiffles.travelingtavern.domain.model.chats.MessageAction
import com.tiffles.travelingtavern.domain.model.apiconnections.ModelBanner
import com.tiffles.travelingtavern.domain.model.chats.StuckPage
import com.tiffles.travelingtavern.domain.model.memorybooks.MemoryChat
import com.tiffles.travelingtavern.domain.model.personas.Persona
import com.tiffles.travelingtavern.domain.model.chats.TappedMessage
import com.tiffles.travelingtavern.domain.usecase.chats.GetMessageActionsUseCase
import com.tiffles.travelingtavern.ui.chat.components.CharacterSwitches
import com.tiffles.travelingtavern.ui.chat.components.SwitchStatus
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int) = InstrumentationRegistry.getInstrumentation().targetContext.getString(id)

    // No image URL: the initial shows instead, and nothing touches the network.
    private val bob = CharacterSummary("Bob.png", "Bob", avatarUrl = "", portraitUrl = "")
    private val calls = mutableListOf<String>()
    private val actionsRun = mutableListOf<MessageAction>()

    private val actions = ChatActions(
        onSend = { calls += "send" },
        onWriteForMe = { calls += "writeForMe" },
        onStop = { calls += "stop" },
        onMessageAction = { actionsRun += it },
        onStartNewChat = { calls += "startNewChat" },
        onContinueInNewChat = { calls += "continue" },
        onRestartChat = { calls += "restartChat" },
        onOpenLorebook = { calls += "lorebook" },
        onOpenRealTime = { calls += "realTime" },
        onOpenAutoVoice = { calls += "autoVoice" },
        onOpenAutoPictures = { calls += "autoPictures" },
        onOpenChatDisplay = { calls += "chatDisplay" },
        onEditCharacter = { calls += "editCharacter" },
        onOpenGallery = { calls += "gallery" },
        onOpenMemories = { calls += "memories" },
        onConfirm = { calls += "confirm" },
        onPersonaClick = { calls += "persona" },
        onConnectModel = { calls += "connect" },
        onOpenApiConnections = { calls += "apiConnections" },
        onRetryOpen = { calls += "retryOpen" },
        onOpenAnyway = { calls += "openAnyway" },
        onOpenFullSillyTavern = { calls += "openFull" },
        onRefreshStuckPage = { calls += "refreshStuck" },
        onOpenWaitingMemoryChat = { calls += "openWaitingMemoryChat" },
        onBack = { calls += "back" }
    )

    private val state = mutableStateOf<ChatUiState>(ChatUiState.Loading())
    private val input = mutableStateOf("")
    private val waitingReview = mutableStateOf<WaitingReview?>(null)
    private var shown = false

    /** Shows [newState]; later calls in the same test just change the state. */
    private fun show(newState: ChatUiState.Ready, text: String = "", waiting: WaitingReview? = null) {
        state.value = newState
        input.value = text
        waitingReview.value = waiting
        if (shown) return
        shown = true
        composeRule.setContent {
            TravelingTavernTheme {
                ChatContent(uiState = state.value, input = input.value, actions = actions, waitingReview = waitingReview.value)
            }
        }
    }

    private fun message(isUser: Boolean) = TappedMessage(
        messageId = 3,
        sendDate = "2026-11-19T15:04:00.000Z",
        senderName = if (isUser) "User" else "Bob",
        isHidden = false
    )

    private fun sheet(message: TappedMessage, enabled: (MessageAction) -> Boolean = { true }): MessageSheet {
        val list = GetMessageActionsUseCase()(message)
        return MessageSheet(message, list, list.filter(enabled).toSet())
    }

    // -- Couldn't open

    @Test
    fun openFailedSaysSoWithRetryAndOpenFullAndNoInputBar() {
        composeRule.setContent { TravelingTavernTheme { ChatContent(uiState = ChatUiState.OpenFailed(bob), input = "", actions = actions) } }

        composeRule.onNodeWithText("Bob").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_open_failed)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_open_full)).performClick()
        assertEquals(listOf("retryOpen", "openFull"), calls)
    }

    @Test
    fun otherChatUnsavedSaysWhatIsLostWithRetryAndOpenAnyway() {
        composeRule.setContent {
            TravelingTavernTheme { ChatContent(uiState = ChatUiState.OpenFailed(bob, isOtherUnsaved = true), input = "", actions = actions) }
        }

        composeRule.onNodeWithText(string(R.string.chat_open_other_unsaved)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.webview_retry)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_open_anyway)).performClick()
        assertEquals(listOf("retryOpen", "openAnyway"), calls)
    }

    @Test
    fun notFoundSaysSoWithBackAndNoInputBar() {
        composeRule.setContent { TravelingTavernTheme { ChatContent(uiState = ChatUiState.NotFound, input = "", actions = actions) } }

        composeRule.onNodeWithText(string(R.string.chat_character_not_found)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.webview_retry)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_back)).performClick()
        assertEquals(listOf("back"), calls)
    }

    // -- Waiting for another chat's reply

    @Test
    fun waitingForAnotherReplySaysSoWithStopAndOpenFull() {
        composeRule.setContent {
            TravelingTavernTheme { ChatContent(uiState = ChatUiState.WaitingForReply(bob), input = "", actions = actions) }
        }

        composeRule.onNodeWithText("Bob").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_waiting_for_reply)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.chat_waiting_stop)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_open_full)).performClick()
        assertEquals(listOf("stop", "openFull"), calls)
    }

    // -- Input bar

    @Test
    fun sendIsDisabledWhenEmptyAndSendsWithText() {
        show(ChatUiState.Ready(bob))
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertIsNotEnabled()

        show(ChatUiState.Ready(bob), text = "Hi")
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertIsEnabled().performClick()
        assertEquals(listOf("send"), calls)
    }

    @Test
    fun writeForMeCallsBack() {
        show(ChatUiState.Ready(bob))
        composeRule.onNodeWithContentDescription(string(R.string.chat_write_for_me)).performClick()
        assertEquals(listOf("writeForMe"), calls)
    }

    @Test
    fun whileGeneratingStopReplacesSendAndWriteForMeIsDisabled() {
        show(ChatUiState.Ready(bob, generating = true), text = "Hi")
        composeRule.onNodeWithContentDescription(string(R.string.chat_send)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.chat_write_for_me)).assertIsNotEnabled()
        composeRule.onNodeWithContentDescription(string(R.string.chat_stop)).performClick()
        assertEquals(listOf("stop"), calls)
    }

    // -- Message actions

    @Test
    fun characterMessageSheetHasNoRegenerateOrContinue() {
        show(ChatUiState.Ready(bob, sheet = sheet(message(isUser = false))))
        assertNoRegenerateOrContinue()
        composeRule.onNodeWithText("Sent by Bob").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_action_branch)).performClick()
        assertEquals(listOf(MessageAction.Branch), actionsRun)
    }

    @Test
    fun userMessageSheetHasNoRegenerateOrContinue() {
        show(ChatUiState.Ready(bob, sheet = sheet(message(isUser = true))))
        assertNoRegenerateOrContinue()
        composeRule.onNodeWithText(string(R.string.chat_action_copy)).assertIsDisplayed()
    }

    private fun assertNoRegenerateOrContinue() {
        composeRule.onNodeWithText(string(R.string.chat_action_regenerate)).assertDoesNotExist()
        composeRule.onNodeWithText("Continue").assertDoesNotExist()
    }

    @Test
    fun whileGeneratingOnlyCopyCanBeTapped() {
        val sheet = sheet(message(isUser = false)) { it == MessageAction.Copy }
        show(ChatUiState.Ready(bob, generating = true, sheet = sheet))
        composeRule.onNodeWithText(string(R.string.chat_action_edit)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_action_copy)).performClick()
        assertEquals(listOf(MessageAction.Copy), actionsRun)
    }

    @Test
    fun deleteConfirmationCallsBackOnlyWhenConfirmed() {
        show(ChatUiState.Ready(bob, confirmation = ChatConfirmation.DeleteMessage(message(isUser = false))))
        composeRule.onNodeWithText(string(R.string.chat_delete_message_title)).assertIsDisplayed()
        assertEquals(emptyList<String>(), calls)
        composeRule.onNodeWithText(string(R.string.chat_action_delete)).performClick()
        assertEquals(listOf("confirm"), calls)
    }

    // -- ⋮ menu

    private fun openMenu() = composeRule.onNodeWithContentDescription(string(R.string.chat_more)).performClick()

    private fun openNewChat() {
        openMenu()
        composeRule.onNodeWithText(string(R.string.chat_new_title)).performClick()
    }

    @Test
    fun restartAsksWithItsOwnButton() {
        show(ChatUiState.Ready(bob))
        openNewChat()
        composeRule.onNodeWithText(string(R.string.chat_restart)).performClick()
        assertEquals(listOf("restartChat"), calls)

        show(ChatUiState.Ready(bob, confirmation = ChatConfirmation.RestartChat))
        composeRule.onNodeWithText(string(R.string.chat_restart_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_restart_action)).performClick()
        assertEquals(listOf("restartChat", "confirm"), calls)
    }

    @Test
    fun thePicturesIconOpensTheGalleryAlsoWhileGenerating() {
        show(ChatUiState.Ready(bob, generating = true))
        composeRule.onNodeWithContentDescription(string(R.string.gallery_title)).assertIsDisplayed().performClick()
        assertEquals(listOf("gallery"), calls)
    }

    @Test
    fun whatSavesTheChatWaitsWhileGenerating() {
        show(ChatUiState.Ready(bob, generating = true))
        openMenu()
        listOf(R.string.chat_new_title, R.string.memories_menu, R.string.real_time_menu).forEach {
            composeRule.onNodeWithText(string(it)).assertIsNotEnabled()
        }
        composeRule.onNodeWithText(string(R.string.edit_character_menu)).assertIsEnabled()
    }

    @Test
    fun newChatSaysThatATapStartsNothingYet_andTheCharactersTilesSayWhatIsOn() {
        val switches = mutableStateOf(CharacterSwitches())
        composeRule.setContent {
            TravelingTavernTheme { ChatContent(ChatUiState.Ready(bob), input = "", actions = actions, switches = switches.value) }
        }
        openMenu()
        composeRule.onNodeWithText(string(R.string.chat_new_title)).assert(hasText(string(R.string.chat_new_line)))
        composeRule.onNodeWithText("Bob's settings").assertIsDisplayed()
        val tiles = listOf(R.string.real_time_menu, R.string.auto_voice_title, R.string.auto_pictures_title).map { composeRule.onNodeWithText(string(it)) }
        tiles[0].assertTextEquals(string(R.string.real_time_menu))
        // Not known yet: nothing to open.
        tiles.drop(1).forEach { it.assertIsNotEnabled() }
        switches.value = CharacterSwitches(SwitchStatus.On, SwitchStatus.Off, SwitchStatus.NotSetUp)
        listOf(R.string.character_switch_on, R.string.character_switch_off, R.string.character_switch_not_set_up).forEachIndexed { index, line ->
            tiles[index].assert(hasText(string(line)))
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun aReplyThatStartsWhileNewChatIsOpenTurnsItsRowsOff() {
        show(ChatUiState.Ready(bob))
        openNewChat()
        show(ChatUiState.Ready(bob, generating = true))
        listOf(R.string.chat_start_fresh, R.string.continue_chat_title, R.string.chat_restart).forEach {
            composeRule.onNodeWithText(string(it)).assertIsNotEnabled().performClick()
        }
        assertEquals(emptyList<String>(), calls)
    }

    @Test
    fun eachTileOpensItsOwnAndClosesTheMenu() {
        composeRule.setContent {
            val switches = CharacterSwitches(SwitchStatus.Off, SwitchStatus.On, SwitchStatus.NotSetUp)
            TravelingTavernTheme { ChatContent(ChatUiState.Ready(bob), input = "", actions = actions, switches = switches) }
        }
        val tiles = listOf(
            R.string.memories_menu, R.string.chat_display_menu, R.string.edit_character_menu,
            R.string.real_time_menu, R.string.auto_voice_title, R.string.auto_pictures_title
        )
        tiles.forEach { item ->
            openMenu()
            composeRule.onNodeWithText(string(item)).assertIsEnabled().performClick()
            composeRule.onNodeWithText(string(R.string.chat_menu_title)).assertDoesNotExist()
        }
        assertEquals(listOf("lorebook", "chatDisplay", "editCharacter", "realTime", "autoVoice", "autoPictures"), calls)
    }

    @Test
    fun newChatStartsFreshOrContinues() {
        show(ChatUiState.Ready(bob))
        listOf(R.string.chat_start_fresh, R.string.continue_chat_title).forEach { item ->
            openNewChat()
            composeRule.onNodeWithText(string(item)).assertIsEnabled().performClick()
            composeRule.onNodeWithText(string(R.string.chat_start_fresh)).assertDoesNotExist()
        }
        assertEquals(listOf("startNewChat", "continue"), calls)
    }

    @Test
    fun memoriesOpensTheMemoriesPageWithMemoryBooks_alsoWhileGenerating() {
        composeRule.setContent {
            TravelingTavernTheme { ChatContent(uiState = ChatUiState.Ready(bob, generating = true), input = "", actions = actions, memoryBooksOn = true) }
        }
        openMenu()
        composeRule.onNodeWithText(string(R.string.memories_menu)).assert(hasText(string(R.string.memories_menu_line))).assertIsEnabled().performClick()
        assertEquals(listOf("memories"), calls)
    }

    @Test
    fun chatDisplayWaitsForTheChat() {
        composeRule.setContent { TravelingTavernTheme { ChatContent(uiState = ChatUiState.Loading(bob), input = "", actions = actions) } }
        composeRule.onNodeWithContentDescription(string(R.string.chat_more)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_display_menu)).assertIsNotEnabled()
    }

    @Test
    fun chatDisplayIsThereWithoutMemoryBooks_alsoWhileGenerating() {
        show(ChatUiState.Ready(bob, generating = true))
        composeRule.onNodeWithContentDescription(string(R.string.chat_more)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_display_menu)).assertIsEnabled().performClick()
        assertEquals(listOf("chatDisplay"), calls)
    }

    @Test
    fun personaChipShowsTheNameAndOpensPersonas() {
        val mira = Persona("1-Mira.png", "Mira", "", "", null, isActive = true, isDefault = false)
        show(ChatUiState.Ready(bob, persona = mira))

        composeRule.onNodeWithContentDescription(context.getString(R.string.personas_chip, "Mira")).assertIsDisplayed().performClick()

        assertEquals(listOf("persona"), calls)
    }

    @Test
    fun noBannersByDefault_andNoPersonaChipUntilThePersonaIsKnown() {
        show(ChatUiState.Ready(bob))

        composeRule.onNodeWithText(string(R.string.memory_waiting_open_chat)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_not_connected)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_connect)).assertDoesNotExist()
        // The chip's words without a name: no chip, whoever it would be for.
        composeRule.onNodeWithContentDescription(context.getString(R.string.personas_chip, "").trim(), substring = true).assertDoesNotExist()
    }

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun stuckBannerShowsAndRefreshCallsBack() {
        show(ChatUiState.Ready(bob, stuckPage = StuckPage.ReplySave))

        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.lease_refresh)).performClick()

        assertEquals(listOf("refreshStuck"), calls)
    }

    @Test
    fun memoryWaitingBannerNamesTheChatAndOpensIt() {
        show(ChatUiState.Ready(bob), waiting = WaitingReview(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara"), summaries = false))

        composeRule.onNodeWithText(context.getString(R.string.memory_waiting, "Mara")).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.memory_waiting_open_chat)).performClick()

        assertEquals(listOf("openWaitingMemoryChat"), calls)
    }

    @Test
    fun memoryWaitingBannerWithoutANameSaysAnotherChat() {
        show(ChatUiState.Ready(bob), waiting = WaitingReview(MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = ""), summaries = false))

        composeRule.onNodeWithText(string(R.string.memory_waiting_unnamed)).assertIsDisplayed()
    }

    @Test
    fun summariesWaitingForAnotherChatSaySo() {
        val mara = MemoryChat(characterId = "Mara.png", chatFile = "Mara - 1", characterName = "Mara")
        show(ChatUiState.Ready(bob), waiting = WaitingReview(mara, summaries = true))
        composeRule.onNodeWithText(context.getString(R.string.summaries_waiting, "Mara")).assertIsDisplayed()

        show(ChatUiState.Ready(bob), waiting = WaitingReview(mara.copy(characterName = ""), summaries = true))
        composeRule.onNodeWithText(string(R.string.summaries_waiting_unnamed)).assertIsDisplayed()
    }

    @Test
    fun stuckAndModelBannersShowTogether() {
        show(ChatUiState.Ready(bob, modelBanner = ModelBanner(), stuckPage = StuckPage.ReplySave))

        composeRule.onNodeWithText(string(R.string.banner_reply_save_stuck)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_not_connected)).assertIsDisplayed()
    }

    @Test
    fun modelBannerShowsNotConnectedAndConnectCallsBack() {
        show(ChatUiState.Ready(bob, modelBanner = ModelBanner()))

        composeRule.onNodeWithText(string(R.string.chat_not_connected)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_open_api_connections)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_connect)).assertIsEnabled().performClick()

        assertEquals(listOf("connect"), calls)
    }

    @Test
    fun modelBannerAfterAFailedConnectPointsToApiConnections() {
        show(ChatUiState.Ready(bob, modelBanner = ModelBanner(stillNotConnected = true)))

        composeRule.onNodeWithText(string(R.string.chat_couldnt_connect)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_not_connected)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.chat_open_api_connections)).performClick()
        composeRule.onNodeWithText(string(R.string.chat_connect)).performClick()

        assertEquals(listOf("apiConnections", "connect"), calls)
    }

    @Test
    fun modelBannerDisablesConnectWhileConnecting() {
        show(ChatUiState.Ready(bob, modelBanner = ModelBanner(connecting = true)))

        composeRule.onNodeWithText(string(R.string.chat_connecting)).assertIsNotEnabled()
    }

    // -- A reply that couldn't start

    private val snackbars = SnackbarHostState()
    private var snackbarResult: SnackbarResult? = null

    private fun showReplyNotStarted(notice: ReplyNotStartedNotice) {
        composeRule.setContent {
            TravelingTavernTheme {
                val resources = LocalResources.current
                ChatContent(uiState = ChatUiState.Ready(bob), input = "", actions = actions, snackbarHostState = snackbars)
                LaunchedEffect(Unit) { snackbarResult = snackbars.showReplyNotStarted(resources, notice) }
            }
        }
    }

    @Test
    fun replyNotStartedAfterASendSaysSavedAndRegenerateCanBeTapped() {
        showReplyNotStarted(ReplyNotStartedNotice.MessageSaved("Good morning!"))

        composeRule.onNodeWithText(string(R.string.chat_reply_not_started_saved)).assertIsDisplayed()
        assertEquals(SnackbarDuration.Long, snackbars.currentSnackbarData?.visuals?.duration)
        composeRule.onNodeWithText(string(R.string.chat_action_regenerate)).performClick()
        composeRule.waitForIdle()

        assertEquals(SnackbarResult.ActionPerformed, snackbarResult)
    }

    @Test
    fun replyNotStartedAfterAnotherStartSaysTryAgainWithoutRegenerate() {
        showReplyNotStarted(ReplyNotStartedNotice.TryAgain)

        composeRule.onNodeWithText(string(R.string.chat_reply_not_started)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.chat_action_regenerate)).assertDoesNotExist()
    }

    // -- Not connected to a model

    @Test
    fun notConnectedSnackbarOffersApiConnections() {
        composeRule.setContent {
            TravelingTavernTheme {
                val resources = LocalResources.current
                ChatContent(uiState = ChatUiState.Ready(bob), input = "", actions = actions, snackbarHostState = snackbars)
                LaunchedEffect(Unit) { snackbarResult = snackbars.showNotConnected(resources) }
            }
        }

        composeRule.onNodeWithText(string(R.string.chat_not_connected)).assertIsDisplayed()
        assertEquals(SnackbarDuration.Long, snackbars.currentSnackbarData?.visuals?.duration)
        composeRule.onNodeWithText(string(R.string.chat_open_api_connections)).performClick()
        composeRule.waitForIdle()

        assertEquals(SnackbarResult.ActionPerformed, snackbarResult)
        assertEquals(emptyList<String>(), calls)
    }
}
