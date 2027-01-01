package com.tiffles.travelingtavern.data.bridge

import com.tiffles.travelingtavern.data.bridge.mappers.LorebookPictureMapper
import com.tiffles.travelingtavern.data.bridge.mappers.toDto
import com.tiffles.travelingtavern.data.bridge.mappers.toJson
import com.tiffles.travelingtavern.data.bridge.mappers.wireName
import com.tiffles.travelingtavern.data.session.CommandOrigin
import com.tiffles.travelingtavern.data.session.LeaseCheck
import com.tiffles.travelingtavern.data.session.LeaseGate
import com.tiffles.travelingtavern.data.session.PersonaSyncSwitch
import com.tiffles.travelingtavern.data.webview.WebViewHolder
import com.tiffles.travelingtavern.domain.model.chats.ChatRef
import com.tiffles.travelingtavern.domain.model.lorebooks.LorebookFile
import com.tiffles.travelingtavern.domain.model.memorybooks.EditedSummary
import com.tiffles.travelingtavern.domain.model.pictures.OpenPicture
import com.tiffles.travelingtavern.domain.model.pictures.OwnPictureWish
import com.tiffles.travelingtavern.domain.model.pictures.PictureProfile
import com.tiffles.travelingtavern.domain.model.pictures.PictureService
import com.tiffles.travelingtavern.domain.model.pictures.PictureToChange
import com.tiffles.travelingtavern.domain.model.pictures.PictureWish
import com.tiffles.travelingtavern.domain.model.pictures.SelfieDetails
import com.tiffles.travelingtavern.domain.model.pictures.SelfieSetup
import com.tiffles.travelingtavern.domain.model.voice.OwnVoiceNote
import com.tiffles.travelingtavern.domain.model.voice.TextService
import com.tiffles.travelingtavern.domain.model.voice.VoiceService
import com.tiffles.travelingtavern.domain.model.voice.VoiceServiceForm
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.DurationUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * The only way Kotlin calls into the SillyTavern page. Calls made before the bridge is
 * loaded do nothing; watch [BridgeRepository.isReady] when timing matters.
 *
 * Every command goes through the lease pre-check ([LeaseGate]) and returns whether it was
 * sent: `false` means it was refused and never reached the page. Exempt, because they touch
 * nothing but the page's DOM or CSS: [followPlace], [setCleanMode],
 * [setPageTheme], [setTextScale], [setShowEmotions], [setVisualNovel] and [setChatBackground]. [useHere] and [onForeground] are the lease's own hooks and are never gated,
 * nor are [interruptReply] (the background reply's Stop), [stopDraft], [importPiece], [cancelImport],
 * [leaveNewChat], [stopCardLorebook], [voiceAudioPiece], [voiceAudioDone], [voiceNotePiece],
 * [cancelVoiceNote], [cancelVoiceText], [cancelVoiceRequest] and [stopVoiceNote], nor
 * [setExtensionReported], [watchEmotion] or `setAppState(false)` (page flags).
 *
 * Commands are [CommandOrigin.User] unless noted: [setAppState], [reloadChat], [requestPersonas],
 * [requestApiConnection], [countTokens], [requestCharacterIds], [requestMindRead], [requestAppPrompts], [requestRealTime], [requestPresets], [requestRenameOutcome], [requestAddOutcome],
 * [requestLorebookImportOutcome], [requestPresetRules], [requestVoiceList], [requestVoiceModels], [requestPictureModels], [prepareEmotions] and [finishImport] are always started by the app, and [requestRecentChats] takes its origin
 * from the caller. An app-started command is checked the same way, but never shows the loading bar or the
 * "still loading" message. [setAppState], [reloadChat] and [requestRecentChats] can be sent as
 * [CommandOrigin.Return] (see there).
 */
@Singleton
class BridgeClient @Inject constructor(
    private val holder: WebViewHolder,
    private val pageMode: PageModeStore,
    private val pageTheme: PageThemeStore,
    private val gate: LeaseGate
) {
    /** Asks for a fresh `characters` message; [fromServer] re-reads the list from the server first. */
    suspend fun requestCharacters(fromServer: Boolean) =
        run(BridgeScript.call("requestCharacters", JsonPrimitive(fromServer)))

    /**
     * Creates a character from [fields] as SillyTavern's own `/char-create` does, without selecting
     * it. Answered by `characterResult` tagged [requestId].
     */
    suspend fun createCharacter(requestId: String, fields: CharacterInput) =
        run(BridgeScript.call("createCharacter", JsonPrimitive(requestId), fields.toJson()))

    /**
     * Re-reads character [characterId]'s card from the server. Answered by
     * `characterCard` tagged [requestId].
     */
    suspend fun requestCharacterCard(requestId: String, characterId: String) =
        run(BridgeScript.call("requestCharacterCard", JsonPrimitive(requestId), JsonPrimitive(characterId)))

    /**
     * Saves [changes] to character [characterId] with SillyTavern's own `/char-update`.
     * Answered by `characterResult` tagged [requestId].
     */
    suspend fun updateCharacter(requestId: String, characterId: String, changes: CharacterInput) =
        run(BridgeScript.call("updateCharacter", JsonPrimitive(requestId), JsonPrimitive(characterId), changes.toJson()))

    /**
     * Replaces character [characterId]'s other greetings with [greetings]. Answered by
     * `characterResult` tagged [requestId].
     */
    suspend fun saveOtherGreetings(requestId: String, characterId: String, greetings: List<String>) = run(
        BridgeScript.call(
            "saveOtherGreetings", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonArray(greetings.map(::JsonPrimitive))
        )
    )

    /**
     * Deletes character [characterId] (avatar file name) with all of its chats through SillyTavern's
     * own deleteCharacter; answered by `characterResult` tagged [requestId].
     */
    suspend fun deleteCharacter(requestId: String, characterId: String) =
        run(BridgeScript.call("deleteCharacter", JsonPrimitive(requestId), JsonPrimitive(characterId)))

    /**
     * One request to the connected model for parts of a character, so only from a user tap. Answered by
     * `characterDraft` tagged [requestId]. [minimumLength]: the reply length in tokens, unless the
     * user's own is larger.
     */
    suspend fun draftCharacter(requestId: String, systemPrompt: String, prompt: String, minimumLength: Int) = run(
        BridgeScript.call(
            "draftCharacter", JsonPrimitive(requestId), JsonPrimitive(systemPrompt), JsonPrimitive(prompt), JsonPrimitive(minimumLength)
        )
    )

    /**
     * Stops draft [requestId] if it is still being written, and nothing else. Not gated: a Stop must
     * work whatever the lease says, and it writes nothing.
     */
    suspend fun stopDraft(requestId: String) = runUnchecked(BridgeScript.call("stopDraft", JsonPrimitive(requestId)))

    /** Makes room in the page for a file of [type] (its extension), a character card, a preset, a lorebook or an expression picture, given with [importPiece]. */
    suspend fun startImport(requestId: String, type: String) =
        run(BridgeScript.call("startImport", JsonPrimitive(requestId), JsonPrimitive(type)))

    /**
     * Gives the page piece number [index] of the file, and returns once it has it, so pieces never pile up.
     * False when the page doesn't have that import any more (it reloaded) or didn't answer. Not gated: it
     * only fills the page's memory.
     */
    suspend fun importPiece(requestId: String, index: Int, base64: String): Boolean = evaluateForAnswer(
        BridgeScript.call("importPiece", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(base64)), PIECE_ANSWER
    ) == true

    /** Sends the file, [size] bytes long, to SillyTavern's import, once. Answered by `importResult` tagged [requestId]. */
    suspend fun sendImport(requestId: String, size: Long) =
        run(BridgeScript.call("sendImport", JsonPrimitive(requestId), JsonPrimitive(size)))

    /** Stops import [requestId] and frees its file, and nothing else. Not gated: a Cancel must always work. */
    suspend fun cancelImport(requestId: String) = runUnchecked(BridgeScript.call("cancelImport", JsonPrimitive(requestId)))

    /** Asks which characters the server has now. Answered by `characterIds` tagged [requestId]. */
    suspend fun requestCharacterIds(requestId: String) =
        run(BridgeScript.call("requestCharacterIds", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * For characters whose import got no answer: turns off SillyTavern's questions about their cards and
     * reads the list again. [late]: long after the import, so the user may have allowed their scripts elsewhere.
     * Answered by `importResult` tagged [requestId].
     */
    suspend fun finishImport(requestId: String, characterIds: List<String>, late: Boolean) = run(
        BridgeScript.call("finishImport", JsonPrimitive(requestId), JsonArray(characterIds.map(::JsonPrimitive)), JsonPrimitive(late)),
        CommandOrigin.App
    )

    /** Asks the page to send a fresh `recentChats` message. */
    suspend fun requestRecentChats(origin: CommandOrigin) = run(BridgeScript.call("requestRecentChats"), origin)

    /**
     * Opens character [id]'s chat (avatar file name): [chatFile] (without `.jsonl`) if it
     * exists, else the current one; re-read first when [reload] and it was already open.
     * Answered by `chatOpened` tagged [requestId]. [leaveUnsaved]: also when the chat that is open can't be saved.
     */
    suspend fun selectCharacter(requestId: String, id: String, chatFile: String?, reload: Boolean, leaveUnsaved: Boolean) =
        run(
            BridgeScript.call(
                "selectCharacter",
                JsonPrimitive(requestId),
                JsonPrimitive(id),
                chatFile?.let(::JsonPrimitive) ?: JsonNull,
                JsonPrimitive(reload),
                JsonPrimitive(leaveUnsaved)
            )
        )

    /**
     * Tells the page whether the app is in the foreground (kept in `appState`). `true` is checked:
     * on return it runs the persona sync, which reads and can save. App-started ([origin] App or
     * Return). `false` only sets the page's flag (no request, no save), so it isn't checked: sent
     * on every background, its pre-check would park the page whenever the lease can't be read then
     * (no network), and a parked page needs a reload to hold the lease again.
     */
    suspend fun setAppState(foreground: Boolean, origin: CommandOrigin = CommandOrigin.App): Boolean {
        val script = BridgeScript.call("setAppState", JsonPrimitive(foreground))
        return if (foreground) run(script, origin) else runUnchecked(script)
    }

    /**
     * Re-reads the open chat from the server once no generation is running. While no other page
     * can have written the chat ([LeaseGate.isOnlyWriter]), the page skips it if a message is being
     * edited, so the typed text stays. With [onlyIfChanged] the page first compares the chat with its file
     * on the server, and leaves it alone when they are the same. App-started ([origin] App or Return).
     */
    suspend fun reloadChat(origin: CommandOrigin = CommandOrigin.App, onlyIfChanged: Boolean = false) =
        run(BridgeScript.call("reloadChat", JsonPrimitive(gate.isOnlyWriter()), JsonPrimitive(onlyIfChanged)), origin)

    /**
     * Runs [action] on a message of character [characterId]'s chat, answered by `chatResult` tagged
     * [requestId] (`stale` when the page shows another character).
     */
    suspend fun messageAction(requestId: String, messageId: Int, sendDate: String, action: String, characterId: String) =
        run(
            BridgeScript.call(
                "messageAction",
                JsonPrimitive(requestId),
                JsonPrimitive(messageId),
                JsonPrimitive(sendDate),
                JsonPrimitive(action),
                JsonPrimitive(characterId)
            )
        )

    /**
     * SillyTavern's regenerate for the user's message last in character [characterId]'s chat,
     * answered by `chatResult` tagged [requestId].
     */
    suspend fun regenerateReply(requestId: String, characterId: String) =
        run(BridgeScript.call("regenerateReply", JsonPrimitive(requestId), JsonPrimitive(characterId)))

    /**
     * Sends [text] into character [characterId]'s chat through SillyTavern's own send, answered by
     * `chatResult` tagged [requestId] (`stale`, nothing sent, when the page shows another character).
     */
    suspend fun sendMessage(requestId: String, text: String, characterId: String, onHandedOver: () -> Unit = {}) = run(
        BridgeScript.call("sendMessage", JsonPrimitive(requestId), JsonPrimitive(text), JsonPrimitive(characterId)),
        onHandedOver = onHandedOver
    )

    /** SillyTavern's impersonate in [characterId]'s chat, answered by `chatResult` tagged [requestId]; its text arrives as `impersonateReady`. */
    suspend fun impersonate(requestId: String, characterId: String) =
        run(BridgeScript.call("impersonate", JsonPrimitive(requestId), JsonPrimitive(characterId)))

    suspend fun stopGeneration() = run(BridgeScript.call("stopGeneration"))

    /** Closes SillyTavern's open message editor, keeping what was typed ([save]) or not, answered by `chatResult` tagged [requestId]. */
    suspend fun finishEdit(requestId: String, save: Boolean) = run(BridgeScript.call("finishEdit", JsonPrimitive(requestId), JsonPrimitive(save)))

    /**
     * Connect on the "Not connected to a model" banner: the page presses SillyTavern's
     * connect button for the selected API (as the lease does after a takeover) and answers with
     * `connectResult` tagged [requestId] once connected, or after its 10 s wait.
     */
    suspend fun connectModel(requestId: String) = run(BridgeScript.call("connectModel", JsonPrimitive(requestId)))

    /**
     * The interrupt's Stop, with the app in the background: arms the page's save watch, then
     * stops the reply; `chatSaved` follows once SillyTavern's save has completed. Not gated:
     * the interrupt must fit its time budget, and the chat save SillyTavern sends after the stop is
     * still checked by the page's own lease.
     */
    suspend fun interruptReply() = runUnchecked(BridgeScript.call("interruptReply"))

    /**
     * `leaseInfo` reported the desktop extension: the page stops its persona re-read for this load
     * ([PersonaSyncSwitch]). Not gated: it only sets a flag in the page, no
     * request, and a refusal would only keep the re-read (the safe side).
     */
    suspend fun setExtensionReported() = runUnchecked(BridgeScript.call("setExtensionReported", JsonPrimitive(true)))

    /**
     * The app has opened [chatFile] of [characterId]: the page reports from now on where that chat stands
     * (`chatPlace`), and scrolls it to [place] first, an earlier report's, if given. Exempt from the lease check: it only scrolls.
     */
    suspend fun followPlace(characterId: String, chatFile: String, place: String?) =
        runUnchecked(BridgeScript.call("followPlace", JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(place)))

    /**
     * Start new chat, or Restart chat when [deleteCurrent], for character [characterId]; answered by
     * `chatResult` (`stale`, nothing done, when the page shows another character).
     */
    suspend fun newChat(requestId: String, deleteCurrent: Boolean, characterId: String) =
        run(BridgeScript.call("newChat", JsonPrimitive(requestId), JsonPrimitive(deleteCurrent), JsonPrimitive(characterId)))

    /**
     * Starts a new chat with character [characterId], whose chat [chatFile] must be the open one, with [text] as
     * its first message and a copy of the old chat's Memory Book; not [withMemories]: without any lorebook.
     * Answered by `newChatResult` tagged [requestId]. Asks the model for nothing.
     */
    suspend fun continueInNewChat(requestId: String, characterId: String, chatFile: String, text: String, withMemories: Boolean) = run(
        BridgeScript.call(
            "continueInNewChat", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(text), JsonPrimitive(withMemories)
        )
    )

    /**
     * Nobody waits for [continueInNewChat] [requestId] any more: it finishes a save it has begun, but opens
     * nothing. Not gated: it only sets a flag in the page.
     */
    suspend fun leaveNewChat(requestId: String) = runUnchecked(BridgeScript.call("leaveNewChat", JsonPrimitive(requestId)))

    /** Asks for `mindRead`, the open chat's state; nothing comes while the page has no chat open or is loading one. */
    suspend fun requestMindRead() = run(BridgeScript.call("requestMindRead"), CommandOrigin.App)

    /**
     * Turns Mind read [on] or off in character [characterId]'s chat [chatFile], which must be the open one, and
     * saves the chat. Answered by `mindReadResult` tagged [requestId]. Asks the model for nothing.
     */
    suspend fun setMindRead(requestId: String, characterId: String, chatFile: String, on: Boolean) =
        run(BridgeScript.call("setMindRead", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(on)))

    /**
     * Starts the reply [action] (`stir` or `side`) asks for in character [characterId]'s open chat [chatFile];
     * answered by `chatResult` tagged [requestId] once it started.
     */
    suspend fun writeScene(requestId: String, characterId: String, chatFile: String, action: String) =
        run(BridgeScript.call("writeScene", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(action)))

    /** Asks whether [writeScene] could start [action] now; answered the same way, and nothing is started. */
    suspend fun canWriteScene(requestId: String, characterId: String, chatFile: String, action: String) =
        run(BridgeScript.call("canWriteScene", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(action)))

    /** Asks for the prompts of [set] (`scene` or `realTime`); answered by `appPrompts` tagged [requestId]. */
    suspend fun requestAppPrompts(requestId: String, set: String) =
        run(BridgeScript.call("requestAppPrompts", JsonPrimitive(requestId), JsonPrimitive(set)), CommandOrigin.App)

    /**
     * Saves [text] as prompt [id] of [set] in SillyTavern's settings, and for Mind read a thought in [every] Nth
     * reply. Answered by `appPromptResult` tagged [requestId]. Asks the model for nothing.
     */
    suspend fun saveAppPrompt(requestId: String, set: String, id: String, text: String, every: Int?) =
        run(
            BridgeScript.call(
                "saveAppPrompt", JsonPrimitive(requestId), JsonPrimitive(set), JsonPrimitive(id), JsonPrimitive(text), JsonPrimitive(every)
            )
        )

    /** Puts prompt [id] of [set] back to the app's own text; answered like [saveAppPrompt]. */
    suspend fun resetAppPrompt(requestId: String, set: String, id: String) =
        run(BridgeScript.call("resetAppPrompt", JsonPrimitive(requestId), JsonPrimitive(set), JsonPrimitive(id)))

    /** Saves who makes the audio of voice notes in SillyTavern's settings. Answered by `voiceSettingsResult` tagged [requestId]. */
    suspend fun setVoiceService(requestId: String, service: VoiceService) =
        run(BridgeScript.call("setVoiceService", JsonPrimitive(requestId), JsonPrimitive(service.wireName())))

    /** Saves the voice service in use's [voice] for [characterId]; null: for everyone. Answered by `voiceSettingsResult`. */
    suspend fun chooseServiceVoice(requestId: String, characterId: String?, voice: String) =
        run(BridgeScript.call("chooseServiceVoice", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(voice)))

    /** Saves whether [characterId] answers the user's voice notes with one. Answered by `voiceSettingsResult`. */
    suspend fun setAnswersInVoice(requestId: String, characterId: String, isOn: Boolean) =
        run(BridgeScript.call("setAnswersInVoice", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(isOn)))

    /** Tries [service] with [form] and [key], and saves it when it works. Answered by `voiceConnectResult` tagged [requestId]. */
    suspend fun connectVoiceService(requestId: String, service: VoiceService, form: VoiceServiceForm, key: String) =
        run(BridgeScript.call("connectVoiceService", JsonPrimitive(requestId), form.toJson(service, key)))

    /** Asks for the voices of the service in use. Answered by `voiceList` tagged [requestId]. */
    suspend fun requestVoiceList(requestId: String) =
        run(BridgeScript.call("requestVoiceList", JsonPrimitive(requestId)), CommandOrigin.App)

    /** Asks for OpenRouter's speech models. Answered by `voiceModels` tagged [requestId]. */
    suspend fun requestVoiceModels(requestId: String) =
        run(BridgeScript.call("requestVoiceModels", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * Saves picture profile [profile]: a new one, or in place of the one with its id. [key]: a new key for its service; empty:
     * the one SillyTavern has. This and the next two are answered by `pictureSettingsResult` tagged [requestId].
     */
    suspend fun savePictureProfile(requestId: String, profile: PictureProfile, key: String) =
        changePictureProfiles(requestId) {
            put("put", Json.encodeToJsonElement(BridgeMessage.PictureSettings.Profile.serializer(), profile.toDto()))
            if (key.isNotEmpty()) put("key", key)
        }

    suspend fun setDefaultPictureProfile(requestId: String, id: String) =
        changePictureProfiles(requestId) { put("defaultId", id) }

    /** Deletes picture profile [id]. [defaultId]: the one used by default afterwards, null when none is left. */
    suspend fun deletePictureProfile(requestId: String, id: String, defaultId: String?) =
        changePictureProfiles(requestId) {
            put("remove", id)
            put("defaultId", defaultId.orEmpty())
        }

    private suspend fun changePictureProfiles(requestId: String, change: JsonObjectBuilder.() -> Unit) =
        run(BridgeScript.call("changePictureProfiles", JsonPrimitive(requestId), buildJsonObject(change)))

    /** Who sets up a selfie. This and the next two are answered by `pictureSettingsResult` tagged [requestId]. */
    suspend fun setSelfieSetup(requestId: String, setup: SelfieSetup) =
        changePictureChoice(requestId) { put("selfieSetup", setup.wireName()) }

    suspend fun setSendsPicturesWhenAsked(requestId: String, characterId: String, isOn: Boolean) =
        changePictureChoice(requestId) {
            put("characterId", characterId)
            put("sendsWhenAsked", isOn)
        }

    suspend fun savePictureLooks(requestId: String, characterId: String, looks: String) =
        changePictureChoice(requestId) {
            put("characterId", characterId)
            put("looks", looks)
        }

    private suspend fun changePictureChoice(requestId: String, change: JsonObjectBuilder.() -> Unit) =
        run(BridgeScript.call("changePictureChoice", JsonPrimitive(requestId), buildJsonObject(change)))

    /** Asks for [service]'s models that make pictures. Answered by `pictureModels` tagged [requestId]. */
    suspend fun requestPictureModels(requestId: String, service: PictureService) =
        run(BridgeScript.call("requestPictureModels", JsonPrimitive(requestId), JsonPrimitive(service.wireName())), CommandOrigin.App)

    /**
     * Makes a picture in the open chat [chat]: one request to the picture service, for a selfie or the scene after one to the
     * chat's AI. Answered by `pictureResult` tagged [requestId] once it is begun.
     */
    suspend fun makePicture(requestId: String, chat: ChatRef, wish: PictureWish) = run(
        BridgeScript.call(
            "makePicture", JsonPrimitive(requestId), JsonPrimitive(chat.characterId), JsonPrimitive(chat.chatFile),
            buildJsonObject {
                put("kind", wish.kind.wireName())
                put("description", wish.description)
                put("isInIt", wish.isCharacterInIt)
                put("isSent", wish.isAskedFor)
                put("profileId", wish.profileId)
                wish.selfie?.let { put("setUp", it.toJson()) }
            }
        )
    )

    /** Makes a picture for a character, outside any chat: one request to the picture service. Answered by `ownPicture` tagged [requestId] at its end. */
    suspend fun makeOwnPicture(requestId: String, wish: OwnPictureWish) = run(
        BridgeScript.call(
            "makeOwnPicture", JsonPrimitive(requestId),
            buildJsonObject {
                put("profileId", wish.profileId)
                put("shows", wish.shows)
                put("style", wish.style)
            }
        )
    )

    /** Piece number [index] of the finished picture [requestId], in Base64; null when the page doesn't have it or didn't answer. Not gated: it only reads. */
    suspend fun ownPicturePiece(requestId: String, index: Int): String? {
        val value = evaluate(BridgeScript.call("ownPicturePiece", JsonPrimitive(requestId), JsonPrimitive(index)), PIECE_ANSWER) ?: return null
        return runCatching { Json.decodeFromString<String?>(value) }.getOrNull()
    }

    /**
     * Ends picture [requestId], and frees it if it is there already. Whether a service had been asked for it; null when the page
     * didn't answer. Not gated: a Stop must always work.
     */
    suspend fun stopOwnPicture(requestId: String): Boolean? = evaluateForAnswer(BridgeScript.call("stopOwnPicture", JsonPrimitive(requestId)), LEASE_ANSWER)

    private fun SelfieDetails.toJson() = buildJsonObject {
        put("outfit", outfit)
        put("scene", scene)
        put("looks", looks)
        position?.let { put("position", it) }
        put("isOwn", isOwn)
    }

    /** The user closed the sheet with what the chat's AI wrote for the picture with [id]. */
    suspend fun dropPictureCheck(id: String) = run(BridgeScript.call("dropPictureCheck", JsonPrimitive(id)), CommandOrigin.App)

    /** Makes another picture in place of or beside [picture], which shows [shows]. Answered like [makePicture]. */
    suspend fun changePicture(requestId: String, picture: PictureToChange, shows: String) = run(
        BridgeScript.call(
            "changePicture", JsonPrimitive(requestId), JsonPrimitive(picture.chat.characterId), JsonPrimitive(picture.chat.chatFile),
            buildJsonObject {
                when (picture) {
                    is PictureToChange.InMessage -> put("sendDate", picture.sendDate)
                    is PictureToChange.Failed -> put("cardId", picture.cardId)
                }
                put("description", shows)
            }
        )
    )

    /** The message of [picture] shows the one that shows here. */
    suspend fun showPicture(picture: OpenPicture) = run(
        BridgeScript.call(
            "showPicture", JsonPrimitive(picture.chat.characterId), JsonPrimitive(picture.chat.chatFile),
            JsonPrimitive(picture.sendDate), JsonPrimitive(picture.shown.path)
        )
    )

    /** Deletes the one that shows of [picture]. Answered by `pictureDeleted` tagged [requestId]. */
    suspend fun deletePicture(requestId: String, picture: OpenPicture) = run(
        BridgeScript.call(
            "deletePicture", JsonPrimitive(requestId), JsonPrimitive(picture.chat.characterId), JsonPrimitive(picture.chat.chatFile),
            JsonPrimitive(picture.sendDate), JsonPrimitive(picture.shown.path)
        )
    )

    /**
     * Asks for all pictures SillyTavern has of character [characterId]. Answered by `gallery` tagged [requestId]. As
     * [CommandOrigin.Return]: a server that can't be reached is said on the page itself.
     */
    suspend fun requestGallery(requestId: String, characterId: String): Boolean =
        run(BridgeScript.call("requestGallery", JsonPrimitive(requestId), JsonPrimitive(characterId)), CommandOrigin.Return)

    /** Deletes the picture file at the plain path [file], and nothing in a chat. Answered by `galleryDeleted` tagged [requestId]. */
    suspend fun deleteFromGallery(requestId: String, file: String): Boolean =
        run(BridgeScript.call("deleteFromGallery", JsonPrimitive(requestId), JsonPrimitive(file)))

    /**
     * Asks for the expression pictures of character [characterId]. Answered by `expressions` tagged [requestId]. As
     * [CommandOrigin.Return]: a server that can't be reached is said on the page itself.
     */
    suspend fun requestExpressions(requestId: String, characterId: String): Boolean =
        run(BridgeScript.call("requestExpressions", JsonPrimitive(requestId), JsonPrimitive(characterId)), CommandOrigin.Return)

    /** The same for the folder of expression pictures called [name]. */
    suspend fun requestExpressionsNamed(requestId: String, name: String): Boolean =
        run(BridgeScript.call("requestExpressionsNamed", JsonPrimitive(requestId), JsonPrimitive(name)))

    /**
     * Adds the file handed over with [startImport] and [importPiece], [size] bytes long, as character [characterId]'s picture for
     * [emotion], once; one with that name is replaced. Answered by `expressionResult` tagged [requestId]; stopped by [cancelImport].
     */
    suspend fun addExpression(requestId: String, characterId: String, emotion: String, size: Int, mayStart: () -> Boolean): Boolean = run(
        BridgeScript.call("addExpression", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(emotion), JsonPrimitive(size)),
        mayStart = mayStart
    )

    /** Deletes the files at [paths], all for [emotion], as `expressions` gave them. Answered by `expressionResult` tagged [requestId]. */
    suspend fun removeExpression(requestId: String, characterId: String, emotion: String, paths: List<String>): Boolean = run(
        BridgeScript.call(
            "removeExpression", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(emotion), JsonArray(paths.map(::JsonPrimitive))
        )
    )

    /**
     * From now on the page posts `emotion` for the open chat of character [characterId]; null: no more. [isReady]: SillyTavern has its
     * model for that. Not gated: a page flag.
     */
    suspend fun watchEmotion(characterId: String?, isReady: Boolean) = runUnchecked(
        BridgeScript.call("watchEmotion", characterId?.let {
            buildJsonObject {
                put("characterId", JsonPrimitive(it))
                put("isReady", JsonPrimitive(isReady))
            }
        } ?: JsonNull)
    )

    /** Has SillyTavern get its own small model for emotions. Answered by `emotionsPrepared` tagged [requestId]. */
    suspend fun prepareEmotions(requestId: String): Boolean =
        run(BridgeScript.call("prepareEmotions", JsonPrimitive(requestId)), CommandOrigin.App)

    /** Gives picture card [id] the [lines] that say why the chat's AI didn't describe the moment. */
    suspend fun explainPicture(id: String, lines: List<String>) =
        run(BridgeScript.call("explainPicture", JsonPrimitive(id), JsonArray(lines.map(::JsonPrimitive))), CommandOrigin.App)

    /** Has the service in use say a few words in [voice]. Answered by `voiceSample` tagged [requestId]. */
    suspend fun makeVoiceSample(requestId: String, voice: String) =
        run(BridgeScript.call("makeVoiceSample", JsonPrimitive(requestId), JsonPrimitive(voice)))

    /** Ends the Connect or the sample [requestId]. Not gated: it only stops something. */
    suspend fun cancelVoiceRequest(requestId: String) = runUnchecked(BridgeScript.call("cancelVoiceRequest", JsonPrimitive(requestId)))

    /**
     * Gives the page piece number [index] of the audio it asked for with `voiceMake`, and returns once it has it.
     * False when the page doesn't want it any more or didn't answer. Not gated: it only fills the page's memory.
     */
    suspend fun voiceAudioPiece(requestId: String, index: Int, base64: String): Boolean = evaluateForAnswer(
        BridgeScript.call("voiceAudioPiece", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(base64)), PIECE_ANSWER
    ) == true

    /** All pieces were given, with what to note [about] the audio; null: it couldn't be made. Not gated: the page checks before it saves. */
    suspend fun voiceAudioDone(requestId: String, about: VoiceNoteAbout?) =
        runUnchecked(BridgeScript.call("voiceAudioDone", JsonPrimitive(requestId), about?.toJson() ?: JsonNull))

    /**
     * Gives the page piece number [index] of the user's recording [requestId], and returns once it has it. False when it
     * didn't take it. Not gated: it only fills the page's memory.
     */
    suspend fun voiceNotePiece(requestId: String, index: Int, base64: String): Boolean = evaluateForAnswer(
        BridgeScript.call("voiceNotePiece", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(base64)), PIECE_ANSWER
    ) == true

    /** Sends [words] with the recording given as [requestId] as the user's voice note in [chat]. Answered by `voiceNoteResult`. */
    suspend fun sendVoiceNote(requestId: String, chat: ChatRef, words: String, about: VoiceNoteAbout) = run(
        BridgeScript.call(
            "sendVoiceNote", JsonPrimitive(requestId), JsonPrimitive(chat.characterId), JsonPrimitive(chat.chatFile), JsonPrimitive(words), about.toJson()
        )
    )

    /** Calls off the user's voice note [requestId] unless its message is in the chat already. Not gated: it only stops something. */
    suspend fun cancelVoiceNote(requestId: String) = runUnchecked(BridgeScript.call("cancelVoiceNote", JsonPrimitive(requestId)))

    /**
     * Saves who turns the user's voice notes into text. [key]: a new one for a service; empty: the one SillyTavern has.
     * Answered by `voiceSettingsResult` tagged [requestId].
     */
    suspend fun setTextService(requestId: String, service: TextService, key: String) =
        run(BridgeScript.call("setTextService", JsonPrimitive(requestId), JsonPrimitive(service.wireName()), JsonPrimitive(key)))

    /**
     * Has the service in use turn the recording given as [requestId], a WAV file, into text. The page gives it more time
     * for a longer one ([length]). Answered by `voiceTextResult`.
     */
    suspend fun turnIntoText(requestId: String, length: Duration) =
        run(BridgeScript.call("turnIntoText", JsonPrimitive(requestId), JsonPrimitive(length.toDouble(DurationUnit.SECONDS))))

    /** Nobody waits for the text of [requestId] any more. Not gated: it only stops something. */
    suspend fun cancelVoiceText(requestId: String) = runUnchecked(BridgeScript.call("cancelVoiceText", JsonPrimitive(requestId)))

    /** Gives the user's voice note [note] the text [text]; with [wantsReply], then asks for a new reply. Answered by `voiceFixResult`. */
    suspend fun fixVoiceNote(requestId: String, note: OwnVoiceNote, text: String, wantsReply: Boolean) = run(
        BridgeScript.call(
            "fixVoiceNote", JsonPrimitive(requestId), JsonPrimitive(note.chat.characterId), JsonPrimitive(note.chat.chatFile),
            JsonPrimitive(note.messageId), JsonPrimitive(note.sendDate), JsonPrimitive(text), JsonPrimitive(wantsReply)
        )
    )

    /** Deletes the user's latest voice note [note], after the reply to it when it has one. Answered by `voiceFixResult`. */
    suspend fun deleteVoiceNote(requestId: String, note: OwnVoiceNote) = run(
        BridgeScript.call(
            "deleteVoiceNote", JsonPrimitive(requestId), JsonPrimitive(note.chat.characterId), JsonPrimitive(note.chat.chatFile),
            JsonPrimitive(note.messageId), JsonPrimitive(note.sendDate), JsonPrimitive(note.replyBy != null)
        )
    )

    /** Stops the voice note that plays; audio being made is kept, but doesn't start. Not gated: it writes nothing. */
    suspend fun stopVoiceNote() = runUnchecked(BridgeScript.call("stopVoiceNote"))

    /**
     * Reads character [characterId]'s Real time setting; answered by `realTime` tagged [requestId]. [fresh]: from the
     * card on the server, with the card's text; else from the page's own copy of the card.
     */
    suspend fun requestRealTime(requestId: String, characterId: String, fresh: Boolean) =
        run(BridgeScript.call("requestRealTime", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(fresh)), CommandOrigin.App)

    /**
     * Saves [change] (`on`, `zone` with `city`) in character [characterId]'s Real time setting; the rest of the card stays.
     * Answered by `realTimeResult` tagged [requestId]. Asks the model for nothing.
     */
    suspend fun setRealTime(requestId: String, characterId: String, change: JsonObject) =
        run(BridgeScript.call("setRealTime", JsonPrimitive(requestId), JsonPrimitive(characterId), change))

    /** Deletes character [id]'s chat [chatFile] (without `.jsonl`); answered by `chatResult`. */
    suspend fun deleteChat(requestId: String, id: String, chatFile: String) =
        run(BridgeScript.call("deleteChat", JsonPrimitive(requestId), JsonPrimitive(id), JsonPrimitive(chatFile)))

    /** The app's colors for the clean layout. Remembered, so it is re-applied after every reload. */
    suspend fun setPageTheme(theme: PageTheme) = withContext(Dispatchers.Main) {
        pageTheme.theme = theme
        holder.webView.evaluateJavascript(BridgeScript.setTheme(theme), null)
    }

    /** The size of messages' text in the clean layout, as a factor. Remembered, so it is re-applied after every reload. */
    suspend fun setTextScale(scale: Double) = withContext(Dispatchers.Main) {
        pageTheme.textScale = scale
        holder.webView.evaluateJavascript(BridgeScript.setTextScale(scale), null)
    }

    /** Whether a character's opened voice note shows its marks for laughs and moods. Remembered, so it is re-applied after every reload. */
    suspend fun setShowEmotions(isOn: Boolean) = withContext(Dispatchers.Main) {
        pageTheme.showsEmotions = isOn
        holder.webView.evaluateJavascript(BridgeScript.setShowEmotions(isOn), null)
    }

    /** Visual novel mode's look in the clean layout, null for off. Remembered, so it is re-applied after every reload. */
    suspend fun setVisualNovel(look: PageVisualNovel?) = withContext(Dispatchers.Main) {
        if (pageTheme.visualNovel == look) return@withContext
        pageTheme.visualNovel = look
        holder.webView.evaluateJavascript(BridgeScript.setVisualNovel(look), null)
    }

    /** Whether the app draws a picture of its own behind the clean layout. Remembered, so it is re-applied after every reload. */
    suspend fun setChatBackground(on: Boolean) = withContext(Dispatchers.Main) {
        if (pageTheme.hasChatBackground == on) return@withContext
        pageTheme.hasChatBackground = on
        holder.webView.evaluateJavascript(BridgeScript.setChatBackground(on), null)
    }

    /**
     * Installs the desktop extension: the page POSTs [body] to SillyTavern's install endpoint
     * with its own request headers; answered by `extensionResult` tagged [requestId].
     */
    suspend fun installExtension(requestId: String, body: JsonObject) =
        run(BridgeScript.call("installExtension", JsonPrimitive(requestId), body))

    /** Updates the desktop extension, like [installExtension]. */
    suspend fun updateExtension(requestId: String, body: JsonObject) =
        run(BridgeScript.call("updateExtension", JsonPrimitive(requestId), body))

    /** Uninstalls the desktop extension with SillyTavern's delete endpoint, like [installExtension]. */
    suspend fun uninstallExtension(requestId: String, body: JsonObject) =
        run(BridgeScript.call("uninstallExtension", JsonPrimitive(requestId), body))

    /** Asks for a fresh `lorebooks` message, with everything read again from the server first. */
    suspend fun requestLorebooks() =
        run(BridgeScript.call("requestLorebooks"))

    /** Asks for `lorebookEntries` of [name] (or a failed `lorebookResult`), tagged [requestId]. */
    suspend fun requestLorebook(requestId: String, name: String) =
        run(BridgeScript.call("requestLorebook", JsonPrimitive(requestId), JsonPrimitive(name)))

    suspend fun createLorebook(requestId: String, name: String) =
        run(BridgeScript.call("createLorebook", JsonPrimitive(requestId), JsonPrimitive(name)))

    suspend fun deleteLorebook(requestId: String, name: String) =
        run(BridgeScript.call("deleteLorebook", JsonPrimitive(requestId), JsonPrimitive(name)))

    /** Asks for the lorebook of a chat that may be deleted and whether anything else uses it; answered by `deletableLorebook`. */
    suspend fun requestDeletableLorebook(requestId: String, characterId: String, chatFile: String) =
        run(BridgeScript.call("requestDeletableLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile)))

    /** Deletes lorebook [name], whose chat was just deleted, unless something else uses it; answered by `lorebookResult`. */
    suspend fun deleteUnusedLorebook(requestId: String, name: String) =
        run(BridgeScript.call("deleteUnusedLorebook", JsonPrimitive(requestId), JsonPrimitive(name)))

    suspend fun setLorebookGlobal(requestId: String, name: String, enabled: Boolean) =
        run(BridgeScript.call("setLorebookGlobal", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(enabled)))

    /**
     * Reads character [characterId]'s chat [chatFile]'s lorebook; answered by `chatLorebook`
     * (`notFound` unless it is the page's open chat).
     */
    suspend fun requestChatLorebook(requestId: String, characterId: String, chatFile: String) =
        run(BridgeScript.call("requestChatLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile)))

    /**
     * Sets lorebook [name] as character [characterId]'s chat [chatFile]'s lorebook (null removes
     * it) and saves the chat's metadata. Answered by `lorebookResult`: `busy` while a reply
     * generates or isn't saved, `loading` while the open chat is being read, `notFound` unless it is the page's open chat, `failed` when [name]
     * is gone or the save didn't answer 2xx.
     */
    suspend fun setChatLorebook(requestId: String, characterId: String, chatFile: String, name: String?) =
        run(BridgeScript.call("setChatLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile), JsonPrimitive(name)))

    /**
     * Unties lorebook [name] as character [characterId]'s Primary Lorebook and drops the card's
     * embedded copy in the same card write. Answered by `lorebookResult`.
     */
    suspend fun untiePrimaryLorebook(requestId: String, characterId: String, name: String) =
        run(BridgeScript.call("untiePrimaryLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(name)))

    /**
     * Adds lorebook [name] to character [characterId]'s Additional Lorebooks ([tied] true) or
     * removes it; the page works out the new list from its own settings. Answered by `lorebookResult`.
     */
    suspend fun setCharacterLorebook(requestId: String, characterId: String, name: String, tied: Boolean) =
        run(BridgeScript.call(
            "setCharacterLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(name), JsonPrimitive(tied)
        ))

    /**
     * Saves the lorebook inside character [characterId]'s card as a new one and makes it the character's
     * Primary. [again]: an earlier try failed or got no answer, so what it saved is used. Answered by
     * `lorebookResult` tagged [requestId].
     */
    suspend fun addCardLorebook(requestId: String, characterId: String, again: Boolean) =
        run(BridgeScript.call("addCardLorebook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(again)))

    /** The user no longer wants a card's lorebook: an [addCardLorebook] that still goes on writes nothing more. Not gated. */
    suspend fun stopCardLorebook() = runUnchecked(BridgeScript.call("stopCardLorebook"))

    /** Saves [entry] (uid null = new) into lorebook [name], unless it isn't as [loaded] anymore; null doesn't compare. */
    suspend fun saveLorebookEntry(requestId: String, name: String, entry: LorebookEntryInput, loaded: LorebookEntryInput?) =
        run(BridgeScript.call("saveLorebookEntry", JsonPrimitive(requestId), JsonPrimitive(name), entry.toJson(), loaded?.toJson() ?: JsonNull))

    /** [loaded] as in [saveLorebookEntry]. */
    suspend fun deleteLorebookEntry(requestId: String, name: String, uid: Int, loaded: LorebookEntryInput?) =
        run(BridgeScript.call("deleteLorebookEntry", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(uid), loaded?.toJson() ?: JsonNull))

    /** Deletes the entries [uids] of lorebook [name], and nothing else in it, in one save. */
    suspend fun clearLorebookEntries(requestId: String, name: String, uids: List<Int>) =
        run(BridgeScript.call("clearLorebookEntries", JsonPrimitive(requestId), JsonPrimitive(name), JsonArray(uids.map(::JsonPrimitive))))

    /** Sets lorebook [name]'s stored picture ([picture] as [LorebookPictureMapper.toStored] makes it; JSON null removes it). */
    suspend fun setLorebookPicture(requestId: String, name: String, picture: JsonElement) =
        run(BridgeScript.call("setLorebookPicture", JsonPrimitive(requestId), JsonPrimitive(name), picture))

    /** Uploads [dataUrl] (a shrunk JPEG `data:` URL) and sets it as lorebook [name]'s picture. */
    suspend fun setLorebookPhoto(requestId: String, name: String, dataUrl: String) =
        run(BridgeScript.call("setLorebookPhoto", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(dataUrl)))

    /**
     * Asks for a fresh `personas` message; [refreshPictures] makes every picture load again.
     * App-started (Personas' automatic refresh on opening).
     */
    suspend fun requestPersonas(refreshPictures: Boolean) =
        run(BridgeScript.call("requestPersonas", JsonPrimitive(refreshPictures)), CommandOrigin.App)

    /** Asks for a fresh `presets` message. */
    suspend fun requestPresets() = run(BridgeScript.call("requestPresets"), CommandOrigin.App)

    /**
     * Uses Chat Completion preset [name], leaving the connection as it is. [changes]: what happens to unsaved
     * settings, `keep` (saved as a copy first) or `drop`; null answers `unsaved` when there are any. Answered by
     * `presetResult` tagged [requestId]. Asks the model for nothing.
     */
    suspend fun selectPreset(requestId: String, name: String, changes: String?) =
        run(BridgeScript.call("selectPreset", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(changes)))

    /** Renames preset [name] to [newName], as typed; answered by `presetResult` tagged [requestId]. */
    suspend fun renamePreset(requestId: String, name: String, newName: String) =
        run(BridgeScript.call("renamePreset", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(newName)))

    /** Asks how a rename without a clear answer ended; answered by `presetNames` tagged [requestId]. Changes nothing on the server. */
    suspend fun requestRenameOutcome(requestId: String, name: String, newName: String) =
        run(BridgeScript.call("requestRenameOutcome", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(newName)), CommandOrigin.App)

    /**
     * Adds the file handed over with [startImport] and [importPiece], [size] bytes long, as a preset called [name],
     * once. [useRules]: whether its text rules may run. Answered by `presetAdding` when it goes out and `presetResult`,
     * both tagged [requestId]; stopped by [cancelImport].
     */
    suspend fun addPreset(requestId: String, size: Long, name: String, useRules: Boolean) =
        run(BridgeScript.call("addPreset", JsonPrimitive(requestId), JsonPrimitive(size), JsonPrimitive(name), JsonPrimitive(useRules)))

    /**
     * Asks how an add without a clear answer ended: whether [name] is new since the server had the names [before].
     * If so, its text rules are turned on or off as in [useRules]. Answered by `presetResult` tagged [requestId].
     */
    suspend fun requestAddOutcome(requestId: String, name: String, before: List<String>, useRules: Boolean) = run(
        BridgeScript.call(
            "requestAddOutcome", JsonPrimitive(requestId), JsonPrimitive(name), JsonArray(before.map(::JsonPrimitive)), JsonPrimitive(useRules)
        ),
        CommandOrigin.App
    )

    /**
     * Adds [file], handed over with [startImport] and [importPiece], as a lorebook called [name], once. Answered by
     * `lorebookAdding` when it goes out and `lorebookResult`, both tagged [requestId]; [cancelImport] stops it before that.
     */
    suspend fun importLorebook(requestId: String, file: LorebookFile, name: String) = run(
        BridgeScript.call(
            "importLorebook", JsonPrimitive(requestId), JsonPrimitive(file.content.size), JsonPrimitive(name),
            JsonPrimitive(file.entryCount), JsonPrimitive(file.isCardFormat)
        )
    )

    /** Asks whether import [importId], sent as [name], is there. Answered by `lorebookResult` tagged [requestId]. */
    suspend fun requestLorebookImportOutcome(requestId: String, importId: String, name: String) = run(
        BridgeScript.call("requestLorebookImportOutcome", JsonPrimitive(requestId), JsonPrimitive(importId), JsonPrimitive(name)),
        CommandOrigin.App
    )

    /** Asks for preset [name]'s text rules; answered by `presetRules` tagged [requestId]. */
    suspend fun requestPresetRules(requestId: String, name: String) =
        run(BridgeScript.call("requestPresetRules", JsonPrimitive(requestId), JsonPrimitive(name)), CommandOrigin.App)

    /** Turns preset [name]'s text rules on or off; answered by `presetResult` tagged [requestId]. */
    suspend fun setPresetRules(requestId: String, name: String, on: Boolean) =
        run(BridgeScript.call("setPresetRules", JsonPrimitive(requestId), JsonPrimitive(name), JsonPrimitive(on)))

    /** Asks for a fresh `apiConnection` message. App-started (API connections' refresh on opening). */
    suspend fun requestApiConnection() = run(BridgeScript.call("requestApiConnection"), CommandOrigin.App)

    /**
     * Connect on API connections: the page writes the key, address and model, then runs
     * SillyTavern's connect, answering `apiConnectResult` tagged [requestId]. The key travels only
     * inside this script (JSON-encoded); it is never logged.
     */
    suspend fun connectApi(requestId: String, input: ApiConnectInput) =
        run(BridgeScript.call("connectApi", JsonPrimitive(requestId), input.toJson()))

    /** The selected setup's model list; answers `apiModels` tagged [requestId]. A read: app-started. */
    suspend fun requestApiModels(requestId: String) =
        run(BridgeScript.call("requestApiModels", JsonPrimitive(requestId)), CommandOrigin.App)

    /** Picks model [value], exactly one of the listed ones; answers `apiResult` tagged [requestId]. */
    suspend fun setModel(requestId: String, value: String) =
        run(BridgeScript.call("setModel", JsonPrimitive(requestId), JsonPrimitive(value)))

    /**
     * Test Message: one short generation, only ever from the user's tap; answers `apiResult`
     * tagged [requestId] (ok when the model answered). The answer's text never leaves the page.
     */
    suspend fun testMessage(requestId: String) = run(BridgeScript.call("testMessage", JsonPrimitive(requestId)))

    /** Selects profile [id], or none when null; answers `apiResult` tagged [requestId]. */
    suspend fun selectProfile(requestId: String, id: String?) =
        run(BridgeScript.call("selectProfile", JsonPrimitive(requestId), id?.let(::JsonPrimitive) ?: JsonNull))

    /** Creates profile [name] from the current settings; answers `apiResult`. */
    suspend fun createProfile(requestId: String, name: String) =
        run(BridgeScript.call("createProfile", JsonPrimitive(requestId), JsonPrimitive(name)))

    /** Overwrites the selected profile with the current settings; answers `apiResult`. */
    suspend fun updateProfile(requestId: String) = run(BridgeScript.call("updateProfile", JsonPrimitive(requestId)))

    /** Renames profile [id] to [name]; answers `apiResult`. */
    suspend fun renameProfile(requestId: String, id: String, name: String) =
        run(BridgeScript.call("renameProfile", JsonPrimitive(requestId), JsonPrimitive(id), JsonPrimitive(name)))

    /** Deletes profile [id], the selected one, after the app's confirm; answers `apiResult`. */
    suspend fun deleteProfile(requestId: String, id: String) =
        run(BridgeScript.call("deleteProfile", JsonPrimitive(requestId), JsonPrimitive(id)))

    /** SillyTavern's suggested name for a new profile, in `apiResult.name`. A read: app-started. */
    suspend fun requestProfileName(requestId: String) =
        run(BridgeScript.call("requestProfileName", JsonPrimitive(requestId)), CommandOrigin.App)

    /** SillyTavern's Auto-connect setting; answers `apiResult` tagged [requestId]. */
    suspend fun setAutoConnect(requestId: String, enabled: Boolean) =
        run(BridgeScript.call("setAutoConnect", JsonPrimitive(requestId), JsonPrimitive(enabled)))

    /** Switches to persona [avatarId]; [lockToChat] also locks it to the open chat. */
    suspend fun selectPersona(requestId: String, avatarId: String, lockToChat: Boolean) =
        run(BridgeScript.call("selectPersona", JsonPrimitive(requestId), JsonPrimitive(avatarId), JsonPrimitive(lockToChat)))

    /** Asks for a `personaResult` carrying [avatarId]'s full fields. */
    suspend fun requestPersona(requestId: String, avatarId: String) =
        run(BridgeScript.call("requestPersona", JsonPrimitive(requestId), JsonPrimitive(avatarId)))

    suspend fun createPersona(requestId: String, fields: PersonaInput) =
        run(BridgeScript.call("createPersona", JsonPrimitive(requestId), fields.toJson()))

    /** Saves only the non-null [fields] of [avatarId]. */
    suspend fun savePersona(requestId: String, avatarId: String, fields: PersonaInput) =
        run(BridgeScript.call("savePersona", JsonPrimitive(requestId), JsonPrimitive(avatarId), fields.toJson()))

    suspend fun deletePersona(requestId: String, avatarId: String) =
        run(BridgeScript.call("deletePersona", JsonPrimitive(requestId), JsonPrimitive(avatarId)))

    suspend fun setDefaultPersona(requestId: String, avatarId: String, isDefault: Boolean) =
        run(BridgeScript.call("setDefaultPersona", JsonPrimitive(requestId), JsonPrimitive(avatarId), JsonPrimitive(isDefault)))

    /**
     * Answers Memory Books' preview [previewId] as a tap in its pop-up would: [action] `save` (with
     * [title], [content] and [keywords]) or `discard`. Answered by `memoryPreviewResult` tagged
     * [requestId]. User origin (the lease is checked first): Save writes a lorebook entry.
     */
    suspend fun answerMemoryPreview(
        requestId: String,
        previewId: Int,
        action: String,
        title: String,
        content: String,
        keywords: List<String>
    ) = run(
        BridgeScript.call(
            "answerMemoryPreview",
            JsonPrimitive(requestId),
            JsonPrimitive(previewId),
            JsonPrimitive(action),
            JsonPrimitive(title),
            JsonPrimitive(content),
            JsonArray(keywords.map(::JsonPrimitive))
        )
    )

    /**
     * Answers Memory Books' consolidation preview [previewId] as a tap in its pop-up would: [action]
     * `save` (with every one of [cards]), `retry` or `discard`. Answered by `memoryPreviewResult`
     * tagged [requestId]. User origin (the lease is checked first): Save writes lorebook entries.
     */
    suspend fun answerSummaryPreview(requestId: String, previewId: Int, action: String, cards: List<EditedSummary>) = run(
        BridgeScript.call(
            "answerSummaryPreview",
            JsonPrimitive(requestId),
            JsonPrimitive(previewId),
            JsonPrimitive(action),
            JsonArray(cards.map { it.toJson() })
        )
    )

    private fun EditedSummary.toJson() = JsonObject(
        mapOf(
            "index" to JsonPrimitive(index),
            "title" to JsonPrimitive(title),
            "content" to JsonPrimitive(content),
            "keywords" to JsonArray(keywords.map(::JsonPrimitive)),
            "keep" to JsonPrimitive(keep)
        )
    )

    /**
     * Answers Memory Books' question [questionId] with [answer], one of those `memory-questions.js` lists for its kind;
     * [value] goes with `lorebook`, its name. Answered by `memoryQuestionResult` tagged [requestId]. User origin (the
     * lease is checked first): an answer can save the chat, and delete entries.
     */
    suspend fun answerMemoryQuestion(requestId: String, questionId: Int, answer: String, value: String? = null) =
        run(BridgeScript.call("answerMemoryQuestion", JsonPrimitive(requestId), JsonPrimitive(questionId), JsonPrimitive(answer), JsonPrimitive(value)))

    /**
     * Presses Memory Books' Cancel for job [jobId] in its Jobs drawer. Answered by `memoryJobResult`
     * tagged [requestId]. User origin (the lease is checked first).
     */
    suspend fun cancelMemoryJob(requestId: String, jobId: String) =
        run(BridgeScript.call("cancelMemoryJob", JsonPrimitive(requestId), JsonPrimitive(jobId)))

    /**
     * Presses Memory Books' Retry for failed job [jobId] (Retry All for a memory job): it makes the
     * memory again, so only from a user tap. Answered by `memoryJobResult` tagged [requestId].
     */
    suspend fun retryMemoryJob(requestId: String, jobId: String) =
        run(BridgeScript.call("retryMemoryJob", JsonPrimitive(requestId), JsonPrimitive(jobId)))

    /** Reads Memory Books' chat display settings; answered by `chatDisplay` tagged [requestId]. App origin. */
    suspend fun requestChatDisplay(requestId: String) =
        run(BridgeScript.call("requestChatDisplay", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * Saves Memory Books' chat display settings in SillyTavern's settings (the desktop gets them too):
     * the [line] where memories end, the [jumpButton] and the [clipButton]. Answered by `chatDisplay`
     * tagged [requestId]. User origin (the lease is checked first).
     */
    suspend fun setChatDisplay(requestId: String, line: Boolean, jumpButton: Boolean, clipButton: Boolean) = run(
        BridgeScript.call("setChatDisplay", JsonPrimitive(requestId), JsonPrimitive(line), JsonPrimitive(jumpButton), JsonPrimitive(clipButton))
    )

    /** Reads Memory Books' phone settings and profiles; answered by `memoryBooksSettings` tagged [requestId]. App origin. */
    suspend fun requestMemoryBooksSettings(requestId: String) =
        run(BridgeScript.call("requestMemoryBooksSettings", JsonPrimitive(requestId)), CommandOrigin.App)

    /** Reads Memory Books' summary prompts (names, texts, users); answered by `memoryPrompts` tagged [requestId]. App origin. */
    suspend fun requestMemoryPrompts(requestId: String) =
        run(BridgeScript.call("requestMemoryPrompts", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * Saves summary prompt [key]'s [name] and [text] into Memory Books' prompt file, read fresh just
     * before; with [loadedText] (and [loadedName]), refused as `changed` when the entry no longer has
     * them. Answered by `memoryPrompts` tagged [requestId]. User origin.
     */
    suspend fun saveMemoryPrompt(
        requestId: String,
        key: String,
        name: String,
        text: String,
        loadedText: String? = null,
        loadedName: String? = null
    ) = run(
        BridgeScript.call(
            "saveMemoryPrompt", JsonPrimitive(requestId), JsonPrimitive(key), JsonPrimitive(name), JsonPrimitive(text),
            JsonPrimitive(loadedText), JsonPrimitive(loadedName)
        )
    )

    /**
     * A new summary prompt with prompt [key]'s text (or [text], when filled), named [name] (Memory
     * Books' "(Copy)" name when empty). Answered by `memoryPrompts` with `created`, its key. User origin.
     */
    suspend fun copyMemoryPrompt(requestId: String, key: String, name: String, text: String? = null) =
        run(BridgeScript.call("copyMemoryPrompt", JsonPrimitive(requestId), JsonPrimitive(key), JsonPrimitive(name), JsonPrimitive(text)))

    /**
     * Asks the page to answer `reloadable` tagged [requestId] once reloading it would lose nothing
     * (no reply or chat save, no message being edited, Memory Books not making a memory), with
     * `reloadWaiting` meanwhile. Changes nothing. App origin.
     */
    suspend fun awaitReloadable(requestId: String) =
        run(BridgeScript.call("awaitReloadable", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * Replaces every summary prompt with those of [file] (the phone's copy of the prompt file).
     * Answered by `memoryPrompts`. User origin.
     */
    suspend fun restoreMemoryPrompts(requestId: String, file: JsonObject) =
        run(BridgeScript.call("restoreMemoryPrompts", JsonPrimitive(requestId), file))

    /** Removes summary prompt [key] from the prompt file. Answered by `memoryPrompts`. User origin. */
    suspend fun deleteMemoryPrompt(requestId: String, key: String) =
        run(BridgeScript.call("deleteMemoryPrompt", JsonPrimitive(requestId), JsonPrimitive(key)))

    /** Reads Memory Books' side prompts; answered by `sidePrompts` tagged [requestId]. App origin. */
    suspend fun requestSidePrompts(requestId: String) =
        run(BridgeScript.call("requestSidePrompts", JsonPrimitive(requestId)), CommandOrigin.App)

    /**
     * Saves side prompt [key]'s [name], [prompt] and [responseFormat] into Memory Books' side
     * prompt file, read fresh just before; with [loadedPrompt] (and [loadedName], [loadedFormat]: the
     * prompt as the editor opened it), refused as `changed` when the entry no longer has them.
     * Answered by `sidePrompts` tagged [requestId]. User origin.
     */
    suspend fun saveSidePrompt(
        requestId: String,
        key: String,
        name: String,
        prompt: String,
        responseFormat: String,
        loadedName: String? = null,
        loadedPrompt: String? = null,
        loadedFormat: String? = null
    ) = run(
        BridgeScript.call(
            "saveSidePrompt", JsonPrimitive(requestId), JsonPrimitive(key), JsonPrimitive(name), JsonPrimitive(prompt),
            JsonPrimitive(responseFormat), JsonPrimitive(loadedName), JsonPrimitive(loadedPrompt), JsonPrimitive(loadedFormat)
        )
    )

    /**
     * Turns side prompt [key] on or off. With [useCommand] (no prompt reload waiting), through
     * Memory Books' own command when it finds exactly that prompt, which needs no reload; else a
     * file write. Answered by `sidePrompts` tagged [requestId]. User origin.
     */
    suspend fun setSidePromptEnabled(requestId: String, key: String, enabled: Boolean, useCommand: Boolean) = run(
        BridgeScript.call("setSidePromptEnabled", JsonPrimitive(requestId), JsonPrimitive(key), JsonPrimitive(enabled), JsonPrimitive(useCommand))
    )

    /** Replaces every side prompt and set with those of [file] (the phone's copy). Answered by `sidePrompts`. User origin. */
    suspend fun restoreSidePrompts(requestId: String, file: JsonObject) =
        run(BridgeScript.call("restoreSidePrompts", JsonPrimitive(requestId), file))

    /**
     * Saves Memory Books' phone setting [name] (the app's name for it) as [value], in SillyTavern's
     * settings. Answered by `memoryBooksSettings` tagged [requestId]. User origin (the lease is checked first).
     */
    suspend fun setMemoryBooksSetting(requestId: String, name: String, value: JsonPrimitive) =
        run(BridgeScript.call("setMemoryBooksSetting", JsonPrimitive(requestId), JsonPrimitive(name), value))

    /**
     * Saves [fields] into Memory Books' profile [index] (only while it has key [key]); [makeDefault]
     * also makes it the default. Answered by `memoryBooksSettings`. User origin.
     */
    suspend fun saveMemoryBooksProfile(requestId: String, index: Int, key: String, fields: JsonObject, makeDefault: Boolean) = run(
        BridgeScript.call(
            "saveMemoryBooksProfile", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(key), fields, JsonPrimitive(makeDefault)
        )
    )

    /** A new Memory Books profile copied from profile [index] / [key], then [fields]. Answered by `memoryBooksSettings` with `created`. User origin. */
    suspend fun createMemoryBooksProfile(requestId: String, index: Int, key: String, fields: JsonObject, makeDefault: Boolean) = run(
        BridgeScript.call(
            "createMemoryBooksProfile", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(key), fields, JsonPrimitive(makeDefault)
        )
    )

    /** Makes Memory Books' profile [index] / [key] the default. Answered by `memoryBooksSettings`. User origin. */
    suspend fun setDefaultMemoryBooksProfile(requestId: String, index: Int, key: String) =
        run(BridgeScript.call("setDefaultMemoryBooksProfile", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(key)))

    /** Deletes Memory Books' profile [index] / [key] by its own rules. Answered by `memoryBooksSettings`. User origin. */
    suspend fun deleteMemoryBooksProfile(requestId: String, index: Int, key: String) =
        run(BridgeScript.call("deleteMemoryBooksProfile", JsonPrimitive(requestId), JsonPrimitive(index), JsonPrimitive(key)))

    /**
     * Starts choosing messages: taps on the chat's messages come as `messagePicked` instead of
     * opening anything, and the range's ends are tagged [firstLabel] / [lastLabel]. DOM only.
     */
    suspend fun startPicking(firstLabel: String, lastLabel: String) =
        runUnchecked(BridgeScript.call("startPicking", JsonPrimitive(firstLabel), JsonPrimitive(lastLabel)))

    /** Marks messages [first]–[last] (either may be null) and fades every message inside one of [faded]. DOM only. */
    suspend fun showPicked(first: Int?, last: Int?, faded: List<IntRange>) = runUnchecked(
        BridgeScript.call(
            "showPicked",
            first?.let(::JsonPrimitive) ?: JsonNull,
            last?.let(::JsonPrimitive) ?: JsonNull,
            JsonArray(faded.map { JsonArray(listOf(JsonPrimitive(it.first), JsonPrimitive(it.last))) })
        )
    )

    /** Ends choosing messages: every mark goes and SillyTavern's own taps come back. DOM only. */
    suspend fun stopPicking() = runUnchecked(BridgeScript.call("stopPicking"))

    /**
     * Runs Memory Books' own command for a new memory: messages [first]–[last] (`/scenememory`) when
     * both are given, else from the last memory to the newest message (`/nextmemory`). It makes a
     * memory with the connected model, so only from a user tap. Answered by `memoryJobResult` tagged
     * [requestId] once started. User origin (the lease is checked first).
     */
    suspend fun makeMemory(requestId: String, first: Int?, last: Int?) = run(
        BridgeScript.call(
            "makeMemory",
            JsonPrimitive(requestId),
            first?.let(::JsonPrimitive) ?: JsonNull,
            last?.let(::JsonPrimitive) ?: JsonNull
        )
    )

    /**
     * Reads character [characterId]'s chat [chatFile]'s Memory Book (it must be the page's open chat).
     * Answered by `memoryBook` tagged [requestId]. App origin: a read.
     */
    suspend fun requestMemoryBook(requestId: String, characterId: String, chatFile: String) =
        run(BridgeScript.call("requestMemoryBook", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile)), CommandOrigin.App)

    /**
     * Reads what summaries of character [characterId]'s chat [chatFile] can be made from (it must be the
     * page's open chat). Answered by `summarySources` tagged [requestId]. App origin: a read.
     */
    suspend fun requestSummarySources(requestId: String, characterId: String, chatFile: String) =
        run(BridgeScript.call("requestSummarySources", JsonPrimitive(requestId), JsonPrimitive(characterId), JsonPrimitive(chatFile)), CommandOrigin.App)

    /**
     * Starts one summary in Memory Books as [request] says (see `makeSummary` in memory-books.js). It
     * uses the model Memory Books is set up with, so only from a user tap. Answered by `summaryStarted`
     * tagged [requestId]. User origin (the lease is checked first).
     */
    suspend fun makeSummary(requestId: String, request: JsonObject) =
        run(BridgeScript.call("makeSummary", JsonPrimitive(requestId), request))

    /** Saves the [minimum] of entries Memory Books wants for a summary of kind [tier]. Answered by `memoryBooksSettings`. User origin. */
    suspend fun setSummaryMinimum(requestId: String, tier: Int, minimum: Int) =
        run(BridgeScript.call("setSummaryMinimum", JsonPrimitive(requestId), JsonPrimitive(tier), JsonPrimitive(minimum)))

    /** Reads lorebook [book]'s Memory Books entries. Answered by `memoryBook` tagged [requestId]. App origin: a read. */
    suspend fun requestMemories(requestId: String, book: String) =
        run(BridgeScript.call("requestMemories", JsonPrimitive(requestId), JsonPrimitive(book)), CommandOrigin.App)

    /** App-started: counted while the user types. */
    suspend fun countTokens(requestId: String, text: String) =
        run(BridgeScript.call("countTokens", JsonPrimitive(requestId), JsonPrimitive(text)), CommandOrigin.App)

    /**
     * Turns the clean theme on or off (off for full SillyTavern). Remembered, so it is re-applied after
     * every page reload.
     */
    suspend fun setCleanMode(enabled: Boolean) = withContext(Dispatchers.Main) {
        pageMode.cleanMode = enabled
        holder.webView.evaluateJavascript(BridgeScript.call("setClean", JsonPrimitive(enabled)), null)
    }

    /**
     * Use here: the page claims the lease and reloads. Never gated by the lease check:
     * it is how a parked page stops being parked.
     */
    suspend fun useHere() = withContext(Dispatchers.Main) {
        holder.webView.evaluateJavascript(BridgeScript.leaseCall("useHere"), null)
    }

    /**
     * The app is back in the foreground, or the pre-check found the lease changed: the page
     * confirms its pair and parks if it lost the lease. Never gated.
     */
    suspend fun onForeground() = withContext(Dispatchers.Main) {
        holder.webView.evaluateJavascript(BridgeScript.leaseCall("onForeground"), null)
    }

    /**
     * The page's ways out of a parked state: `takeOverAnyway`, `turnOffProtection`,
     * `turnProtectionOn` or `refresh`. Never gated (like [useHere]); the caller has shown the
     * warning where one is needed. Returns the page's answer: true only when the script's value
     * is `true` (the page reloads), false when it answered anything else, null when it didn't
     * answer within [LEASE_ANSWER] (e.g. a hung page).
     */
    suspend fun leaseAction(function: String): Boolean? = evaluateForAnswer(BridgeScript.leaseCall(function), LEASE_ANSWER)

    /** Runs [script] unchecked. Whether its value is `true`, or null when the page doesn't answer within [limit]. */
    private suspend fun evaluateForAnswer(script: String, limit: Duration): Boolean? = evaluate(script, limit)?.let { it == "true" }

    /** Runs [script] unchecked. Its value as JSON (`null` as text for nothing), or null when the page doesn't answer within [limit]. */
    private suspend fun evaluate(script: String, limit: Duration): String? = withContext(Dispatchers.Main) {
        withTimeoutOrNull(limit) {
            suspendCancellableCoroutine { cont ->
                holder.webView.evaluateJavascript(script) { value -> if (cont.isActive) cont.resume(value.orEmpty()) }
            }
        }
    }

    /**
     * Runs [script] if the lease pre-check allows it; true when it was sent. A caller that gave up during
     * the check sends nothing. [onHandedOver] is called in the same step as the hand-over: a caller that gives
     * up right after it gets no result, and still has to know. [mayStart] is asked last, as the check can take seconds.
     */
    private suspend fun run(
        script: String,
        origin: CommandOrigin = CommandOrigin.User,
        onHandedOver: () -> Unit = {},
        mayStart: () -> Boolean = { true }
    ): Boolean =
        withContext(Dispatchers.Main) {
            when (gate.check(origin)) {
                LeaseCheck.Allowed -> {
                    ensureActive()
                    if (!mayStart()) return@withContext false
                    holder.webView.evaluateJavascript(script, null)
                    onHandedOver()
                    true
                }
                LeaseCheck.Refused -> false
                LeaseCheck.RefusedPageMustCheck -> {
                    holder.webView.evaluateJavascript(BridgeScript.leaseCall("onForeground"), null)
                    false
                }
            }
        }

    /** Commands exempt from the lease check (DOM/CSS only, or a page flag). Always true. */
    private suspend fun runUnchecked(script: String): Boolean = withContext(Dispatchers.Main) {
        holder.webView.evaluateJavascript(script, null)
        true
    }

    private companion object {
        /** How long a lease action waits for the page's answer before the caller falls back. */
        val LEASE_ANSWER = 2.seconds

        /** The page can be busy for a while, for example drawing a long chat. */
        val PIECE_ANSWER = 30.seconds
    }
}

/** The fields of an entry the app writes. [uid] null = a new entry. */
data class LorebookEntryInput(
    val uid: Int?,
    val title: String,
    val keys: List<String>,
    val content: String,
    val enabled: Boolean
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("uid", uid?.let(::JsonPrimitive) ?: JsonNull)
        put("title", JsonPrimitive(title))
        put("keys", JsonArray(keys.map(::JsonPrimitive)))
        put("content", JsonPrimitive(content))
        put("enabled", JsonPrimitive(enabled))
    }
}

/**
 * Persona fields the app writes. Null fields are left out, so SillyTavern keeps them as they
 * are. [picture] is an image as a `data:` URL.
 */
data class PersonaInput(
    val name: String? = null,
    val title: String? = null,
    val description: String? = null,
    val picture: String? = null
) {
    fun toJson(): JsonObject = buildJsonObject {
        name?.let { put("name", JsonPrimitive(it)) }
        title?.let { put("title", JsonPrimitive(it)) }
        description?.let { put("description", JsonPrimitive(it)) }
        picture?.let { put("picture", JsonPrimitive(it)) }
    }
}

/**
 * A character's text fields by the page's name for them (`firstMessage`, …): all of them for a new
 * character, only the changed ones for an update. [picture] is an image as a `data:` URL, or null
 * for none.
 */
data class CharacterInput(val fields: Map<String, String> = emptyMap(), val picture: String? = null) {
    fun toJson(): JsonObject = buildJsonObject {
        fields.forEach { (name, value) -> put(name, JsonPrimitive(value)) }
        picture?.let { put("picture", JsonPrimitive(it)) }
    }

    /** Never prints what the user typed or the picture: lengths only. */
    override fun toString() =
        "CharacterInput(${fields.mapValues { it.value.length }}, picture=${if (picture != null) "set" else "none"})"
}

/**
 * What Connect on API connections sends. Blank [key], [url] and [model] are left out, so SillyTavern keeps
 * what it has (a blank key would delete the saved one). [unencrypted]: the user said that a key may go to an
 * http:// address. [toString] never shows the key.
 */
class ApiConnectInput(
    val api: String,
    val source: String?,
    val type: String?,
    val key: String?,
    val url: String?,
    val model: String?,
    val unencrypted: Boolean = false
) {
    fun toJson(): JsonObject = buildJsonObject {
        put("api", JsonPrimitive(api))
        source?.let { put("source", JsonPrimitive(it)) }
        type?.let { put("type", JsonPrimitive(it)) }
        key?.takeIf { it.isNotBlank() }?.let { put("key", JsonPrimitive(it)) }
        url?.takeIf { it.isNotBlank() }?.let { put("url", JsonPrimitive(it)) }
        model?.takeIf { it.isNotBlank() }?.let { put("model", JsonPrimitive(it)) }
        if (unencrypted) put("unencrypted", JsonPrimitive(true))
    }

    override fun toString(): String =
        "ApiConnectInput(api=$api, source=$source, type=$type, key=${if (key.isNullOrBlank()) "none" else "***"})"
}

/** What to note about a voice note's audio: its length, how loud each part is (0 to 100), and who made it, unless the user did. */
data class VoiceNoteAbout(val seconds: Double, val wave: List<Int>, val by: String? = null) {
    fun toJson(): JsonObject = buildJsonObject {
        put("seconds", JsonPrimitive(seconds))
        put("wave", JsonArray(wave.map(::JsonPrimitive)))
        by?.let { put("by", JsonPrimitive(it)) }
    }
}
