package com.tiffles.travelingtavern.ui.characters.create

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextRange
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.characters.CharacterCard
import com.tiffles.travelingtavern.domain.model.characters.CharacterField
import com.tiffles.travelingtavern.domain.model.characters.ReminderFrom
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterMenu
import com.tiffles.travelingtavern.ui.characters.create.components.CharacterMenuActions
import com.tiffles.travelingtavern.ui.characters.create.components.KeptCharacterDialog
import com.tiffles.travelingtavern.ui.theme.TravelingTavernTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateCharacterContentTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun string(id: Int, vararg args: Any) =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    private var saved = 0
    private var startedChats = 0
    private var backs = 0
    private var discarded = 0
    private var keptEditing = 0
    private var picks = 0
    private var lastForm: CharacterCard? = null
    private var retries = 0
    private var openedList: CharacterTextList? = null

    private fun show(state: CreateCharacterUiState) = composeRule.setContent { TravelingTavernTheme { Screen(state) } }

    @Composable
    private fun Screen(state: CreateCharacterUiState) = CreateCharacterContent(
        uiState = state,
        onBack = { backs++ },
        onFormChange = { lastForm = it },
        onChangePicture = { picks++ },
        onSave = { saved++ },
        onStartChat = { startedChats++ },
        onDiscard = { discarded++ },
        onKeepEditing = { keptEditing++ },
        onRetryLoad = { retries++ },
        onOpenList = { openedList = it }
    )

    /** The text box named [label]; its visible label above it is another node. */
    private fun field(label: Int) = composeRule.onNode(hasSetTextAction() and hasText(string(label)))

    private fun openMoreOptions() =
        composeRule.onNodeWithText(string(R.string.character_more_options)).performScrollTo().performClick()

    /** Two flings are enough. One more at the page's end could land on a field and open the keyboard. */
    private fun swipeToTheEnd() = repeat(2) {
        composeRule.onRoot().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f) }
        composeRule.waitForIdle()
    }

    private fun saveButton() = composeRule.onNodeWithText(string(R.string.create_character_save))

    @Test
    fun emptyForm_showsFields_andSaveIsDisabled() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.create_character_title)).assertIsDisplayed()
        field(R.string.create_character_name).assertIsDisplayed().assertIsEnabled()
        field(R.string.create_character_description).assertIsDisplayed()
        field(R.string.create_character_first_message).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_first_message_hint)).assertExists()
        field(R.string.character_scenario).performScrollTo().assertIsDisplayed()
        saveButton().assertIsNotEnabled()
    }

    @Test
    fun typingANameReportsTheForm() {
        show(CreateCharacterUiState())

        field(R.string.create_character_name).performTextInput("Ash")

        assertEquals(CharacterCard(name = "Ash"), lastForm)
    }

    @Test
    fun usableName_enablesSave_andTapSaves() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash")))

        saveButton().assertIsEnabled().performClick()

        assertEquals(1, saved)
    }

    @Test
    fun generating_disablesSave() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash"), isGenerating = true))

        saveButton().assertIsNotEnabled()
    }

    @Test
    fun saving_showsProgressInsteadOfSave() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash"), isSaving = true))

        composeRule.onNodeWithContentDescription(string(R.string.create_character_saving)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_save)).assertDoesNotExist()
    }

    @Test
    fun nameSillyTavernChanges_showsTheSavedAsHint() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Who?")))

        composeRule.onNodeWithText(string(R.string.create_character_saved_as, "Who")).assertIsDisplayed()
    }

    @Test
    fun errors_showTheirInlineMessage() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash"), error = CreateCharacterError.MaybeSaved))

        composeRule.onNodeWithText(string(R.string.create_character_maybe_saved)).assertIsDisplayed()
        saveButton().assertIsEnabled()
    }

    @Test
    fun failedError_saysSo_andSaveCanBeTappedAgain() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash"), error = CreateCharacterError.Failed))

        composeRule.onNodeWithText(string(R.string.create_character_failed)).assertIsDisplayed()
        saveButton().assertIsEnabled()
    }

    @Test
    fun discardDialog_discardsOrKeepsEditing() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash"), showDiscard = true))

        composeRule.onNodeWithText(string(R.string.create_character_discard_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_keep_editing)).performClick()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()

        assertEquals(1, keptEditing)
        assertEquals(1, discarded)
    }

    @Test
    fun backAndPictureButtons_callBack() {
        show(CreateCharacterUiState(pictureUri = "content://test/picture"))

        composeRule.onNodeWithContentDescription(string(R.string.chat_back)).performClick()
        composeRule.onNodeWithContentDescription(string(R.string.create_character_change_picture)).performClick()

        assertEquals(1, backs)
        assertEquals(1, picks)
    }

    @Test
    fun noPicture_offersChoosePicture() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithContentDescription(string(R.string.create_character_picture)).performClick()

        assertEquals(1, picks)
    }

    // Edit mode

    private val card = CharacterCard(name = "Seraphina", description = "Guards the glade.", firstMessage = "Welcome back.")

    @Test
    fun justImported_saysSavedAndStartsAChatInPlaceOfSave() {
        show(editing().copy(isImported = true))
        composeRule.onNodeWithText("Seraphina is saved in your characters.").assertIsDisplayed()
        saveButton().assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.import_card_start_chat)).performClick()
        assertEquals(1, startedChats)
    }

    @Test
    fun importedAndChanged_hasSaveAgain() {
        show(editing(form = card.copy(description = "Changed")).copy(isImported = true))
        composeRule.onNodeWithText(string(R.string.import_card_start_chat)).assertDoesNotExist()
        composeRule.onNodeWithText("Seraphina is saved in your characters.").assertDoesNotExist()
        saveButton().performClick()
        assertEquals(1, saved)
    }

    private fun editing(form: CharacterCard = card, load: CardLoad = CardLoad.Loaded) =
        CreateCharacterUiState(form = form, editingId = "Seraphina.png", load = load, original = card)

    @Test
    fun editLoading_showsNoFields() {
        show(CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Loading))

        composeRule.onNodeWithText(string(R.string.edit_character_title)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.edit_character_loading)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_name)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.create_character_description)).assertDoesNotExist()
        saveButton().assertDoesNotExist()
    }

    @Test
    fun editLoadFailed_saysSo_andRetryCallsBack() {
        show(CreateCharacterUiState(editingId = "Seraphina.png", load = CardLoad.Failed))

        composeRule.onNodeWithText(string(R.string.edit_character_load_failed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.edit_character_retry)).performClick()
        assertEquals(1, retries)
        composeRule.onNodeWithText(string(R.string.create_character_name)).assertDoesNotExist()
    }

    @Test
    fun editLoaded_showsTitleCurrentNameAndFirstMessageHint_andSaveWaitsForAChange() {
        show(editing())

        saveButton().assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.edit_character_title)).assertIsDisplayed()
        composeRule.onNodeWithText("Seraphina").assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.edit_character_first_message_hint)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun editName_canBeChanged() {
        show(editing())

        field(R.string.create_character_name).assertIsEnabled().performTextReplacement("Sera")

        assertEquals(card.copy(name = "Sera"), lastForm)
    }

    @Test
    fun editEmptyName_saysOneIsNeeded_andCantBeSaved() {
        show(editing(form = card.copy(name = "")))

        composeRule.onNodeWithText(string(R.string.edit_character_name_missing)).assertIsDisplayed()
        saveButton().assertIsNotEnabled()
    }

    @Test
    fun editSave_isEnabledAfterAnEdit() {
        show(editing(form = card.copy(firstMessage = "Welcome back, traveler.")))

        saveButton().assertIsEnabled()
        saveButton().performClick()
        assertEquals(1, saved)
    }

    @Test
    fun editTypingReportsTheForm() {
        show(editing())

        composeRule.onNodeWithText("Guards the glade.").performTextInput(" Still does.")
        composeRule.waitForIdle()
        assertEquals("Guards the glade. Still does.", lastForm?.description)
    }

    @Test
    fun editDiscardDialog_saysDiscardChanges() {
        show(editing(form = card.copy(description = "Changed.")).copy(showDiscard = true))

        composeRule.onNodeWithText(string(R.string.discard_changes_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.discard_changes_discard)).performClick()
        assertEquals(1, discarded)
    }

    // More options

    @Test
    fun moreOptions_isClosedAtFirst_andSaysWhatIsInside() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithText(string(R.string.character_more_options_empty)).performScrollTo().assertIsDisplayed()
        field(R.string.character_notes).assertDoesNotExist()
    }

    @Test
    fun moreOptions_closed_namesWhatIsFilledIn_andOpensItsFields() {
        show(editing(form = card.copy(reminder = "Never says why.", tags = "cozy")))

        composeRule.onNodeWithText("Reminder, tags").performScrollTo().assertIsDisplayed()
        openMoreOptions()

        composeRule.onNodeWithText("Reminder, tags").assertDoesNotExist()
        listOf(
            R.string.character_personality, R.string.character_reminder, R.string.character_depth,
            R.string.character_start_instructions, R.string.character_end_instructions, R.string.character_notes,
            R.string.character_tags, R.string.character_made_by, R.string.character_version
        ).forEach { field(it).performScrollTo().assertIsDisplayed() }
    }

    @Test
    fun instructions_warnThatTheyReplaceThePreset() {
        show(CreateCharacterUiState())
        openMoreOptions()

        composeRule.onNodeWithText(string(R.string.character_instructions_warning)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun moreOptions_openedAtTheEndOfTheForm_scrollsItsFieldsIntoView() {
        show(editing())
        openMoreOptions()
        composeRule.waitForIdle()

        field(R.string.character_personality).assertIsDisplayed()
    }

    @Test
    fun moreOptions_rightAfterOpening_theFormScrollsToItsLastField() {
        show(editing())
        openMoreOptions()
        composeRule.waitForIdle()

        swipeToTheEnd()
        field(R.string.character_version).assertIsDisplayed()
    }

    @Test
    fun moreOptions_restoredOpen_leavesThePageWhereItWas() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { TravelingTavernTheme { Screen(editing()) } }
        openMoreOptions()
        composeRule.waitForIdle()
        swipeToTheEnd()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.waitForIdle()
        field(R.string.character_version).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_more_options)).assertIsNotDisplayed()
    }

    @Test
    fun reminderFrom_picksWhoItComesFrom() {
        show(CreateCharacterUiState())
        openMoreOptions()

        val note = string(R.string.character_from_note)
        composeRule.onNodeWithContentDescription("${string(R.string.character_from)}: $note").performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.character_from_you)).performClick()

        assertEquals(CharacterCard(reminderFrom = ReminderFrom.You), lastForm)
    }

    @Test
    fun reminderDepth_ignoresANumberOverTheLimit() {
        show(CreateCharacterUiState())
        openMoreOptions()

        field(R.string.character_depth).performScrollTo().performTextReplacement("10000")
        assertEquals(null, lastForm)
        field(R.string.character_depth).performTextReplacement("9999")
        assertEquals("9999", lastForm?.reminderDepth)
    }

    // Info icons, name buttons, tokens

    private fun tapInfoIcon(name: Int) = composeRule
        .onNodeWithContentDescription(string(R.string.character_info_label, string(name)))
        .performScrollTo().performClick()

    private fun assertInfoIconOpens(name: Int, text: Int) {
        show(CreateCharacterUiState())
        openMoreOptions()
        tapInfoIcon(name)
        composeRule.onNodeWithText(string(text)).assertIsDisplayed()
    }

    @Test
    fun reminderInfo_opensItsText() = assertInfoIconOpens(R.string.character_reminder, R.string.character_info_reminder_1)

    @Test
    fun depthInfo_opensItsText() = assertInfoIconOpens(R.string.character_depth, R.string.character_info_depth_1)

    @Test
    fun fromInfo_opensItsText() = assertInfoIconOpens(R.string.character_from, R.string.character_info_from)

    @Test
    fun startInstructionsInfo_opensItsText() =
        assertInfoIconOpens(R.string.character_start_instructions, R.string.character_info_start)

    @Test
    fun endInstructionsInfo_opensItsText() =
        assertInfoIconOpens(R.string.character_end_instructions, R.string.character_info_end)

    @Test
    fun alwaysSentInfo_opensItsText() {
        show(CreateCharacterUiState())

        composeRule.onNodeWithContentDescription(string(R.string.character_info_label, string(R.string.character_always_sent)))
            .performClick()

        composeRule.onNodeWithText(string(R.string.character_info_tokens_1)).assertIsDisplayed()
    }

    @Test
    fun nameButtons_showInTheFocusedField_insertAtTheCursor_andExplainThemselves() {
        show(editing())
        composeRule.onNodeWithText(string(R.string.character_their_name)).assertDoesNotExist()

        field(R.string.create_character_description).performClick()
        field(R.string.create_character_description).performTextInputSelection(TextRange(7))
        composeRule.onNodeWithText(string(R.string.character_their_name)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("Guards {{char}}the glade.", lastForm?.description)
        composeRule.onNodeWithText(string(R.string.character_your_name)).performClick()
        composeRule.waitForIdle()
        assertEquals("Guards {{char}}{{user}}the glade.", lastForm?.description)

        tapInfoIcon(R.string.character_names_info)
        composeRule.onNodeWithText(string(R.string.character_info_names_1)).assertIsDisplayed()
    }

    @Test
    fun tokens_showPerFieldAndInTotal_andTheTotalWaitsForAMissingCount() {
        val counts = mapOf(
            CharacterField.Name to CountedText("Seraphina", 3),
            CharacterField.Description to CountedText("Guards the glade.", 5)
        )
        var state by mutableStateOf(editing().copy(counts = counts))
        composeRule.setContent {
            TravelingTavernTheme {
                CreateCharacterContent(
                    uiState = state,
                    onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
                )
            }
        }
        composeRule.onNodeWithText("5 tokens").assertIsDisplayed()
        composeRule.onNodeWithText("8 tokens").assertIsDisplayed()

        composeRule.runOnIdle { state = editing().copy(counts = counts - CharacterField.Name) }
        composeRule.onNodeWithText(string(R.string.character_always_sent)).assertIsDisplayed()
        composeRule.onNodeWithText("8 tokens").assertDoesNotExist()
    }

    // The menu

    private fun openMenu() = composeRule.onNodeWithContentDescription(string(R.string.character_menu, "Seraphina")).performClick()

    private fun showMenu(state: CreateCharacterUiState, items: CharacterMenuItems, actions: CharacterMenuActions) = composeRule.setContent {
        TravelingTavernTheme {
            CreateCharacterContent(
                uiState = state,
                onBack = {}, onFormChange = {}, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {},
                menuItems = items,
                menuActions = actions
            )
        }
    }

    private val menuLabels = listOf(R.string.character_menu_lorebooks, R.string.gallery_title, R.string.expressions_title, R.string.character_picture_settings, R.string.real_time_title, R.string.voice_title)

    @Test
    fun edit_theMenuOpensEachPlace() {
        val opened = mutableListOf<String>()
        val actions = CharacterMenuActions(
            { opened += "lorebooks" }, { opened += "gallery" }, { opened += "expressions" }, { opened += "pictures" }, { opened += "real time" }, { opened += "voice" }
        )
        showMenu(editing(), CharacterMenuItems(hasPictures = true), actions)
        menuLabels.forEach { label ->
            openMenu()
            composeRule.onNodeWithText(string(label)).performClick()
        }
        assertEquals(listOf("lorebooks", "gallery", "expressions", "pictures", "real time", "voice"), opened)
    }

    @Test
    fun edit_withoutPictures_theMenuHasVoiceAndNoPictureSettings_andTheFormHasNoRowsForIt() {
        showMenu(editing(), CharacterMenuItems(), CharacterMenuActions())
        menuLabels.forEach { composeRule.onNodeWithText(string(it)).assertDoesNotExist() }
        openMenu()
        listOf(R.string.character_menu_lorebooks, R.string.gallery_title, R.string.expressions_title, R.string.voice_title).forEach { composeRule.onNodeWithText(string(it)).assertIsDisplayed() }
        composeRule.onNodeWithText(string(R.string.character_picture_settings)).assertDoesNotExist()
    }

    @Test
    fun edit_whileSaving_theMenuOpensNothing() {
        showMenu(editing().copy(isSaving = true), CharacterMenuItems(), CharacterMenuActions(onRealTime = {}))
        openMenu()
        composeRule.onNodeWithText(string(R.string.character_menu_lorebooks)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.real_time_title)).assertIsNotEnabled()
        composeRule.onNodeWithText(string(R.string.voice_title)).assertIsNotEnabled()
    }

    @Test
    fun edit_theMenuDeletes_unlessAReplyIsWritten() {
        var deletes = 0
        var items by mutableStateOf(CharacterMenuItems(canDelete = false))
        composeRule.setContent {
            TravelingTavernTheme { CharacterMenu("Seraphina", items, enabled = true, CharacterMenuActions(onDelete = { deletes++ })) }
        }
        openMenu()
        composeRule.onNodeWithText(string(R.string.delete_character_menu)).assertIsNotEnabled()
        items = CharacterMenuItems()
        composeRule.onNodeWithText(string(R.string.delete_character_menu)).performClick()
        composeRule.runOnIdle { assertEquals(1, deletes) }
        composeRule.onNodeWithText(string(R.string.delete_character_menu)).assertDoesNotExist()
    }

    @Test
    fun create_hasNoMenu() {
        showMenu(CreateCharacterUiState(form = CharacterCard("Ash")), CharacterMenuItems(hasPictures = true), CharacterMenuActions(onRealTime = {}))
        composeRule.onNodeWithContentDescription(string(R.string.character_menu, "Ash")).assertDoesNotExist()
    }

    // Other greetings and example chats

    private val twoOfEach = CharacterCard(name = "Ash", otherGreetings = listOf("Two.", " ", "Three."), exampleChats = listOf("{{user}}: Hi"))

    private fun listState(list: CharacterTextList, form: CharacterCard = CharacterCard(), editingId: String? = null) =
        CreateCharacterUiState(form = form, openList = list, editingId = editingId)

    private fun plural(id: Int, count: Int) =
        InstrumentationRegistry.getInstrumentation().targetContext.resources.getQuantityString(id, count, count)

    @Test
    fun rows_sayNoneYet_andOpenTheirList() {
        show(CreateCharacterUiState())

        composeRule.onAllNodesWithText(string(R.string.character_list_none)).assertCountEquals(2)
        composeRule.onNodeWithText(string(R.string.character_greetings)).performScrollTo().performClick()
        assertEquals(CharacterTextList.Greetings, openedList)
        composeRule.onNodeWithText(string(R.string.character_examples)).performScrollTo().performClick()
        assertEquals(CharacterTextList.Examples, openedList)
    }

    @Test
    fun rows_countOnlyWhatHoldsText() {
        show(CreateCharacterUiState(form = twoOfEach))

        composeRule.onNodeWithText(plural(R.plurals.character_greetings_count, 2)).assertExists()
        composeRule.onNodeWithText(plural(R.plurals.character_examples_count, 1)).assertExists()
    }

    @Test
    fun greetingsTheAppCouldNotRead_haveNoRow() {
        show(CreateCharacterUiState(form = CharacterCard(name = "Ash", otherGreetings = null)))

        composeRule.onNodeWithText(string(R.string.character_greetings)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.character_examples)).assertExists()
    }

    @Test
    fun emptyLists_saySo_andAddOne() {
        var state by mutableStateOf(listState(CharacterTextList.Greetings))
        composeRule.setContent { ListContent(state) }

        composeRule.onNodeWithText(string(R.string.character_greetings_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_list_saved_later)).assertDoesNotExist()
        composeRule.onNodeWithText(string(R.string.character_greeting_add)).performClick()
        assertEquals(listOf(""), lastForm?.otherGreetings)

        state = listState(CharacterTextList.Examples, editingId = "Ash.png")
        composeRule.onNodeWithText(string(R.string.character_examples_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_list_saved_later)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.character_example_add)).performClick()
        assertEquals(listOf("{{user}}: \n{{char}}: "), lastForm?.exampleChats)

        composeRule.onNodeWithText(string(R.string.character_list_done)).performClick()
        assertEquals(1, backs)
    }

    @Composable
    private fun ListContent(state: CreateCharacterUiState) = TravelingTavernTheme {
        CreateCharacterContent(
            uiState = state, onBack = { backs++ }, onFormChange = { lastForm = it }, onChangePicture = {}, onSave = {}, onDiscard = {}, onKeepEditing = {}
        )
    }

    @Test
    fun deletingAGreetingWithText_asksFirst_andAnEmptyOneGoesAtOnce() {
        var state by mutableStateOf(listState(CharacterTextList.Greetings, CharacterCard(otherGreetings = listOf("Two.", "", "Four."))))
        composeRule.setContent { ListContent(state) }

        composeRule.onNodeWithContentDescription(string(R.string.character_greeting_delete, 3)).performScrollTo().performClick()
        assertEquals(listOf("Two.", "Four."), lastForm?.otherGreetings)
        state = state.copy(form = lastForm!!)

        composeRule.onNodeWithContentDescription(string(R.string.character_greeting_delete, 2)).performScrollTo().performClick()
        composeRule.onNodeWithText(string(R.string.character_greeting_delete_title, 2)).assertIsDisplayed()
        assertEquals(listOf("Two.", "Four."), lastForm?.otherGreetings)
        composeRule.onNodeWithText(string(R.string.lorebook_delete_action)).performClick()
        assertEquals(listOf("Four."), lastForm?.otherGreetings)
        state = state.copy(form = lastForm!!)
        composeRule.onNode(hasSetTextAction() and hasText("Four.")).assertExists()
    }

    @Test
    fun anExampleWithOnlyItsStartingLines_isDeletedWithoutAsking() {
        show(listState(CharacterTextList.Examples, CharacterCard(exampleChats = listOf("{{user}}: \n{{char}}: "))))

        composeRule.onNodeWithContentDescription(string(R.string.character_example_delete, 1)).performClick()

        assertEquals(emptyList<String>(), lastForm?.exampleChats)
    }

    @Test
    fun createdButNotAllOfItSaved_eachHasItsLine_andSaveWorks() {
        val form = CharacterCard(name = "Ash", otherGreetings = listOf("Two."))
        var state by mutableStateOf(CreateCharacterUiState(form = form, original = form.copy(otherGreetings = emptyList()), editingId = "Ash.png"))
        composeRule.setContent { TravelingTavernTheme { Screen(state) } }

        composeRule.onNodeWithText(string(R.string.edit_character_title)).assertIsDisplayed()
        mapOf(
            CreateCharacterError.GreetingsNotSaved to R.string.character_greetings_not_saved,
            CreateCharacterError.PictureNotSaved to R.string.character_picture_not_saved,
            CreateCharacterError.PictureAndGreetingsNotSaved to R.string.character_picture_and_greetings_not_saved
        ).forEach { (error, line) ->
            state = state.copy(error = error)
            composeRule.onNodeWithText(string(line)).assertIsDisplayed()
        }
        saveButton().assertIsEnabled().performClick()
        assertEquals(1, saved)
    }

    @Test
    fun keptCharacter_namesIt_andContinuesOrStartsOver() {
        var continued = 0
        var startedOver = 0
        var name by mutableStateOf("Juniper Hale")
        composeRule.setContent {
            TravelingTavernTheme {
                KeptCharacterDialog(name = name, onContinue = { continued++ }, onStartOver = { startedOver++ }, onLeave = {})
            }
        }

        composeRule.onNodeWithText(string(R.string.create_character_kept_message, "Juniper Hale")).assertIsDisplayed()
        name = " "
        composeRule.onNodeWithText(string(R.string.create_character_kept_message_unnamed)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.create_character_kept_continue)).performClick()
        composeRule.onNodeWithText(string(R.string.create_character_kept_start_over)).performClick()
        assertEquals(1 to 1, continued to startedOver)
    }
}
