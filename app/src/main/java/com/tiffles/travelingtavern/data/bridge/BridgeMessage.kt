package com.tiffles.travelingtavern.data.bridge

import com.tiffles.travelingtavern.data.bridge.mappers.LorebookPictureMapper
import com.tiffles.travelingtavern.data.session.toLeaseStatus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** A message posted by `bridge.js`. Data-layer only — never handed to the UI. */
sealed interface BridgeMessage {

    /** SillyTavern finished loading and the bridge is listening. */
    data object Ready : BridgeMessage

    /**
     * SillyTavern's welcome popup is open and holds its start until the user answers it in full
     * SillyTavern. Once per page load, before [Ready].
     */
    data object SetupNeeded : BridgeMessage

    /** After `interruptReply`: the page's chat save request has completed (any status). Once. */
    data object ChatSaved : BridgeMessage

    /** The page is waiting for a service the user asked for something (a voice, a text or a picture), or isn't any more. */
    @Serializable
    data class ServiceRequest(val running: Boolean) : BridgeMessage

    @Serializable
    data class Characters(val items: List<CharacterDto>) : BridgeMessage

    /** SillyTavern's recent chats, one per chat file, newest first. */
    @Serializable
    data class RecentChats(val items: List<RecentChatDto>) : BridgeMessage

    /**
     * SillyTavern switched chats. [characterId] is null when no single character is open (none,
     * or a group chat); [chatFile] is the chat file name without `.jsonl`.
     */
    @Serializable
    data class ChatChanged(val characterId: String? = null, val chatFile: String? = null) : BridgeMessage

    /**
     * The chat [selectCharacter][BridgeClient.selectCharacter] asked for ([requestId]) is drawn
     * and settled. [chatFile] is the chat that actually opened.
     */
    @Serializable
    data class ChatOpened(
        val requestId: String,
        val characterId: String,
        val chatFile: String? = null
    ) : BridgeMessage

    /** SillyTavern started ([running]) or stopped generating (replies and impersonate). */
    @Serializable
    data class GenerationState(val running: Boolean) : BridgeMessage

    /** SillyTavern's message editor opened ([editing]) or closed. */
    @Serializable
    data class EditState(val editing: Boolean) : BridgeMessage

    /**
     * Sending has been impossible for longer than the bridge's bound. [cause] `reply`: a reply's chat
     * save doesn't end; `chat`: the open chat's messages don't arrive. Null once it ends by itself.
     */
    @Serializable
    data class PageStuck(val cause: String? = null) : BridgeMessage

    /** A message was tapped in clean mode. [sendDate] identifies it for the stale check. [deletesMemory]: Memory Books deletes a memory along with it, without asking. */
    @Serializable
    data class MessageTapped(
        val messageId: Int,
        val sendDate: String,
        val name: String = "",
        val isHidden: Boolean = false,
        val isPicture: Boolean = false,
        val deletesMemory: Boolean = false
    ) : BridgeMessage

    /**
     * Regenerate or Continue under the latest message was tapped (clean mode). [action] is
     * [REGENERATE] or [CONTINUE]; the parser drops anything else. [sendDate] is for the stale check.
     */
    @Serializable
    data class LatestActionTapped(val messageId: Int, val sendDate: String, val action: String) : BridgeMessage {
        companion object {
            const val REGENERATE = "regenerate"
            const val CONTINUE = "continue"
            val ACTIONS = setOf(REGENERATE, CONTINUE)
        }
    }

    /**
     * The answer to a chat command ([requestId]). [error] is `stale`, `busy`, `loading`, `notConnected` or `failed`;
     * [text] is set by the copy action.
     */
    @Serializable
    data class ChatResult(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val text: String? = null
    ) : BridgeMessage

    /** Impersonate finished; [text] is what it wrote for the user, in the chat it was asked for in (null when that isn't a character's). */
    @Serializable
    data class ImpersonateReady(val text: String, val characterId: String? = null, val chatFile: String? = null) : BridgeMessage

    /**
     * A message on its way to SillyTavern: [state] is `waiting` with its text and chat, then `taken` once SillyTavern has it,
     * or `failed` when SillyTavern gave up before it read the text.
     */
    @Serializable
    data class SendState(
        val state: String,
        val text: String = "",
        val characterId: String? = null,
        val chatFile: String? = null
    ) : BridgeMessage {
        companion object {
            const val WAITING = "waiting"
            const val FAILED = "failed"
        }
    }

    /** Every lorebook (World Info) with its entry count and links. */
    @Serializable
    data class Lorebooks(val items: List<LorebookDto>) : BridgeMessage

    /** The entries of one lorebook, answering `requestLorebook`. */
    @Serializable
    data class LorebookEntries(
        val requestId: String,
        val entries: List<LorebookEntryDto>
    ) : BridgeMessage

    /**
     * The answer to a lorebook action. [error] is `notFound`, `exists`, `busy`, `loading` or `failed`; [name] is
     * set by `createLorebook`, [uid] by `saveLorebookEntry`. Also the answer to `importLorebook` ([name]: what it is
     * called; `incomplete`, `unsure` or `failed`) and `requestLorebookImportOutcome` (`nothing`, `running` or `unsure`).
     */
    @Serializable
    data class LorebookResult(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val name: String? = null,
        val uid: Int? = null
    ) : BridgeMessage {
        override fun toString() = "LorebookResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /** Right before an imported lorebook goes to the server as [name]. From now on it may be there. */
    @Serializable
    data class LorebookAdding(val requestId: String, val name: String) : BridgeMessage {
        override fun toString() = "LorebookAdding(requestId=$requestId)"
    }

    /**
     * The answer to [requestChatLorebook][BridgeClient.requestChatLorebook]: the chat's lorebook
     * ([name], null for none) and whether Memory Books saves memories into it ([memoryBooks]).
     * [error] is `notFound` (not the page's open chat) or `failed`.
     */
    @Serializable
    data class ChatLorebook(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val name: String? = null,
        val memoryBooks: Boolean = false
    ) : BridgeMessage

    /**
     * What could be deleted along with a chat: its lorebook [name] (null for none). [usedBy] says what keeps it:
     * `allChats`, `character`, `persona`, `chat` (another one) or `memoryBooks` (a memory is being made).
     */
    @Serializable
    data class DeletableLorebook(
        val requestId: String,
        val ok: Boolean,
        val name: String? = null,
        val usedBy: String? = null,
        val memories: Int = 0,
        val otherEntries: Int = 0
    ) : BridgeMessage

    /** Every persona, with its badges. Descriptions are cut to 300 characters for previews. */
    @Serializable
    data class Personas(val items: List<PersonaDto>) : BridgeMessage

    /**
     * The answer to a persona action. [error] is `notFound` or `failed`; [avatarId] is set by
     * `createPersona`, [persona] (with the full description) by `requestPersona`.
     */
    @Serializable
    data class PersonaResult(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val avatarId: String? = null,
        val pictureSaved: Boolean = true,
        val persona: PersonaDto? = null
    ) : BridgeMessage

    /**
     * The answer to `createCharacter` and `updateCharacter`. [avatar] is the created or updated
     * character's ID (its avatar file name, e.g. `Ash.png`); [error] is `failed`. [pictureSaved] is false
     * when `createCharacter` made the character but its picture didn't arrive.
     */
    @Serializable
    data class CharacterResult(
        val requestId: String,
        val ok: Boolean,
        val avatar: String? = null,
        val pictureSaved: Boolean = true,
        val error: String? = null
    ) : BridgeMessage

    /**
     * The answer to `requestCharacterCard`: the card's text fields, re-read from the server, empty
     * where the card has none. [otherGreetings] is null when what the card holds there isn't a list of
     * texts. [lorebookEntries]: how many entries the lorebook inside the card has. [error] is `notFound`
     * or `failed`. [toString] never shows the text.
     */
    @Serializable
    data class CharacterCard(
        val requestId: String,
        val ok: Boolean,
        val name: String = "",
        val description: String = "",
        val firstMessage: String = "",
        val scenario: String = "",
        val personality: String = "",
        val reminder: String = "",
        val reminderDepth: String = "",
        val reminderFrom: String = "",
        val startInstructions: String = "",
        val endInstructions: String = "",
        val notes: String = "",
        val tags: String = "",
        val madeBy: String = "",
        val version: String = "",
        val exampleChats: String = "",
        val otherGreetings: List<String>? = null,
        val lorebookEntries: Int = 0,
        val error: String? = null
    ) : BridgeMessage {
        override fun toString() = "CharacterCard(requestId=$requestId, ok=$ok, error=$error)"
    }

    /**
     * The answer to `draftCharacter`. Ok: the AI's raw [text], how it ended ([finish]: `length` when cut
     * off at its limit, `other`, or null when the service didn't say, then with its size in [tokens]),
     * whether [thinking] came with it, and the [length] asked for. Else [error] is `noModel`, `busy`, `memoryBusy`,
     * `stopped`, `noAnswer`, `reloaded` or `failed`, with SillyTavern's own [serverStatus] or the service's [status],
     * and the service's [words]. [toString] shows neither text nor words: they can hold part of a key.
     */
    @Serializable
    data class CharacterDraft(
        val requestId: String,
        val ok: Boolean,
        val text: String = "",
        val finish: String? = null,
        val tokens: Int? = null,
        val thinking: Boolean = false,
        val length: Int = 0,
        val error: String? = null,
        val status: Int? = null,
        val serverStatus: Int? = null,
        val words: String? = null
    ) : BridgeMessage {
        override fun toString() = "CharacterDraft(requestId=$requestId, ok=$ok, error=$error)"
    }

    /**
     * The answer to `sendImport` ([avatar]: the new character's ID) and `finishImport`. [error] is
     * `incomplete` or `busy` (nothing was sent), `noCharacter` or `noAnswer`. [toString] never shows a name,
     * nor does that of [CharacterIds].
     */
    @Serializable
    data class ImportResult(
        val requestId: String,
        val ok: Boolean,
        val avatar: String? = null,
        val error: String? = null
    ) : BridgeMessage {
        override fun toString() = "ImportResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /**
     * The answer to `continueInNewChat`: the new chat's [chatFile] when it is open, or with [error] `notOpened`
     * when it is only saved. [copy]: the lorebook made for it before it failed.
     */
    @Serializable
    data class NewChatResult(
        val requestId: String,
        val ok: Boolean,
        val chatFile: String? = null,
        val error: String? = null,
        val copy: String? = null
    ) : BridgeMessage {
        override fun toString() = "NewChatResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /** Whether Mind read is [on] in character [characterId]'s chat [chatFile], the page's open chat. */
    @Serializable
    data class MindRead(val characterId: String, val chatFile: String, val on: Boolean) : BridgeMessage

    /** The answer to `setMindRead`. [error]: `busy`, `loading`, `notFound` (another chat is open) or `failed`. */
    @Serializable
    data class MindReadResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * The answer to `requestAppPrompts`: the prompts of the Scene sheet, with Mind read's thought in [every] Nth
     * reply, or of Real time. [isNewer]: saved by a newer version of the app, so these are the originals.
     * [toString] never shows a prompt.
     */
    @Serializable
    data class AppPrompts(
        val requestId: String,
        val ok: Boolean,
        val isNewer: Boolean = false,
        val every: Int? = null,
        val prompts: List<AppPromptDto> = emptyList()
    ) : BridgeMessage {
        override fun toString() = "AppPrompts(requestId=$requestId, ok=$ok, isNewer=$isNewer, every=$every)"
    }

    /** The answer to `saveAppPrompt` and `resetAppPrompt`. [error]: `newer` or `failed`; nothing was changed then. */
    @Serializable
    data class AppPromptResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * Who makes the audio of the characters' voice notes: `none`, `phone`, `elevenlabs`, `kokoro`, `openrouter` or
     * `other`, with what is filled in for the services and whether SillyTavern has a key for them ([otherKeyAddress]:
     * the address Other's is for). [everyone] and [characters] are the voices chosen for the service in use. Posted at
     * the start and after each change. [toText]: who turns the user's own voice notes into text, `phone`, `elevenlabs`,
     * `groq`, `mistral` or `openai`; [textKeys]: the ones SillyTavern has a key for.
     * [canAct]: the voice in use can do at least some sounds, such as a laugh. [canDirect]: it follows directions such as `[softly]`. [toString] shows only the service.
     */
    @Serializable
    data class VoiceSettings(
        val service: String,
        val quality: String = "",
        val model: String = "",
        val modelVoices: String = "",
        val kokoroAddress: String = "",
        val otherAddress: String = "",
        val otherModel: String = "",
        val otherVoices: String = "",
        val hasElevenLabsKey: Boolean = false,
        val hasOpenRouterKey: Boolean = false,
        val otherKeyAddress: String? = null,
        val everyone: String? = null,
        val characters: Map<String, String> = emptyMap(),
        val toText: String = "phone",
        val textKeys: List<String> = emptyList(),
        val canAct: Boolean = false,
        val canDirect: Boolean = false,
        val answersInVoice: List<String> = emptyList()
    ) : BridgeMessage {
        override fun toString() = "VoiceSettings(service=$service)"
    }

    /** The answer to `setVoiceService`, `chooseServiceVoice`, `setAnswersInVoice` and `setTextService`. [error]: `newer` or `failed`; nothing was changed then. */
    @Serializable
    data class VoiceSettingsResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * The answer to `connectVoiceService`. [error]: `failed`, `maybeBlocked`, `notLocal`, `newer` or `notSaved`. [audio]: the sample
     * that was made to try it (base64), of the voice whose samples have [sampleKey].
     */
    @Serializable
    data class VoiceConnectResult(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val sampleKey: String? = null,
        val audio: String? = null
    ) : BridgeMessage {
        override fun toString() = "VoiceConnectResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /** The answer to `requestVoiceList`: the voices of the service in use. [error]: as in [VoiceSample]. */
    @Serializable
    data class VoiceList(
        val requestId: String,
        val ok: Boolean,
        val voices: List<Item> = emptyList(),
        val error: String? = null
    ) : BridgeMessage {
        /** [sample]: the address of a free sample, where the service has one. [key] tells this voice's sample from others. */
        @Serializable
        data class Item(val id: String, val name: String, val detail: String = "", val sample: String? = null, val key: String)

        override fun toString() = "VoiceList(requestId=$requestId, ok=$ok, error=$error, size=${voices.size})"
    }

    /** The answer to `requestVoiceModels`: OpenRouter's speech models. */
    @Serializable
    data class VoiceModels(val requestId: String, val ok: Boolean, val models: List<Item> = emptyList()) : BridgeMessage {
        @Serializable
        data class Item(val id: String, val name: String, val hasVoices: Boolean)
    }

    /**
     * The picture profiles in SillyTavern's settings, and the services it has a key for (`openrouter`, `google`). [defaultId]
     * is empty without profiles. Posted at the start and after each change. [toString] shows no names.
     */
    @Serializable
    data class PictureSettings(
        val isSupported: Boolean = false,
        val isNewer: Boolean = false,
        val profiles: List<Profile> = emptyList(),
        val defaultId: String = "",
        val keys: List<String> = emptyList(),
        /** `ai`, `check` or `me`. */
        val selfieSetup: String = "",
        val askInChat: List<String> = emptyList(),
        val lastOutfits: Map<String, String> = emptyMap(),
        val selfiePosition: String? = null,
        val looks: Map<String, String> = emptyMap(),
        val describers: List<Describer> = emptyList()
    ) : BridgeMessage {
        /** One of SillyTavern's connection profiles. */
        @Serializable
        data class Describer(val id: String, val name: String)

        /**
         * [shape]: `tall`, `square` or `wide`. [describer]: the id of a connection profile; empty: the chat's AI. Also what the
         * app sends to save one.
         */
        @Serializable
        data class Profile(
            val id: String,
            val name: String,
            val service: String,
            val model: String,
            val modelName: String,
            val takesPortrait: Boolean,
            val shape: String,
            val style: String,
            val answersText: Boolean = false,
            val describer: String = ""
        ) {
            override fun toString() = "Profile(service=$service)"
        }

        override fun toString() = "PictureSettings(isSupported=$isSupported, isNewer=$isNewer, size=${profiles.size})"
    }

    /** The answer to `changePictureProfiles` and `changePictureChoice`. [error]: `newer` or `failed`; the profiles weren't changed then. */
    @Serializable
    data class PictureSettingsResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /** The answer to `requestPictureModels`: a service's models that make pictures. */
    @Serializable
    data class PictureModels(val requestId: String, val ok: Boolean, val models: List<Item> = emptyList()) : BridgeMessage {
        @Serializable
        data class Item(val id: String, val name: String, val takesPortrait: Boolean, val answersText: Boolean = false)

        override fun toString() = "PictureModels(requestId=$requestId, ok=$ok, size=${models.size})"
    }

    /**
     * The answer to `makePicture` and `changePicture`: ok once it is begun. Otherwise nothing was asked for, and [error] says why: `making`, `stale`,
     * `loading`, `notLoaded`, `busy`, `notConnected`, `memoryBusy`, `full` or `failed`.
     */
    @Serializable
    data class PictureResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * The picture that is being made, posted at the start and on each change. [isDescribing]: the chat's AI is being asked what
     * it shows. [problem]: that failed in the open chat, and its card waits for the app's words (`explainPicture`). [check]: what
     * it wrote there waits for the user.
     */
    @Serializable
    data class PictureState(
        val isMaking: Boolean = false,
        val isDescribing: Boolean = false,
        val problem: Problem? = null,
        val check: Check? = null
    ) : BridgeMessage {
        /**
         * [tries]: how often this picture has failed. [error]: `background`, `late`, `noAnswer`, `reloaded`, `empty`,
         * `profileGone` (the connection profile that describes) or `failed`; the last with what is known about the request.
         * [words] are the AI service's own; [toString] never shows them.
         */
        @Serializable
        data class Problem(
            val id: String,
            val tries: Int = 1,
            val error: String? = null,
            val status: Int? = null,
            val serverStatus: Int? = null,
            val words: String? = null
        ) {
            override fun toString() = "Problem(error=$error, status=$status, serverStatus=$serverStatus)"
        }

        @Serializable
        data class Check(
            val id: String,
            val characterId: String,
            val chatFile: String,
            val profileId: String,
            val isSelfie: Boolean,
            val outfit: String = "",
            val scene: String = ""
        ) {
            override fun toString() = "Check(isSelfie=$isSelfie)"
        }
    }

    /**
     * How the character's own picture asked for as [requestId] ended: [ok] with the number of [pieces] to take with
     * `ownPicturePiece`, or [error]: `making`, `failed`, `notAsked`, `notSetUp`, `stopped` (in SillyTavern), `unknown`
     * ([isLate]: after the page's limit) or `refused`, with the service's own [words] if it had any; [isMute]: this
     * SillyTavern can't pass them on. [toString] never shows them.
     */
    @Serializable
    data class OwnPicture(
        val requestId: String,
        val ok: Boolean,
        val pieces: Int = 0,
        val error: String? = null,
        val words: String? = null,
        val isMute: Boolean = false,
        val isLate: Boolean = false
    ) : BridgeMessage {
        override fun toString() = "OwnPicture(requestId=$requestId, ok=$ok, pieces=$pieces, error=$error)"
    }

    /** The user stopped a picture that its service had been asked for already. */
    data object PictureStopped : BridgeMessage

    /** Try again on a picture's card began nothing; [error] as in [PictureResult]. */
    @Serializable
    data class PictureRefused(val error: String = "") : BridgeMessage

    /** A tap on Describe it yourself on a picture's card. [isSent]: the user had asked the character for it; [isInIt]: they are in it. */
    @Serializable
    data class PictureDescribe(val isSent: Boolean = false, val isInIt: Boolean = true) : BridgeMessage

    /** A tap on Change it on card [cardId] of a picture that wasn't made; [shows] is what it was to show. */
    @Serializable
    data class PictureChange(val cardId: String, val name: String = "", val shows: String = "", val characterId: String, val chatFile: String) :
        BridgeMessage {
        override fun toString() = "PictureChange"
    }

    /** A tap on Make selfie or Make picture under a reply, which the user sets up themselves. */
    @Serializable
    data class PictureSetUp(val characterId: String, val chatFile: String, val isSelfie: Boolean) : BridgeMessage

    /**
     * A tap on a picture in the chat: message [messageId], sent at [sendDate], which shows picture [index] of its [pictures].
     * [isHidden]: the chat's AI doesn't get it.
     */
    @Serializable
    data class PictureOpened(
        val characterId: String,
        val chatFile: String,
        val sendDate: String,
        val name: String = "",
        val index: Int = 0,
        val pictures: List<Item> = emptyList(),
        val messageId: Int,
        val isHidden: Boolean = false
    ) : BridgeMessage {
        @Serializable
        data class Item(val path: String, val shows: String = "") {
            override fun toString() = "Item"
        }

        override fun toString() = "PictureOpened(index=$index, size=${pictures.size})"
    }

    /** The answer to `deletePicture`. [picture]: its message with what is left; null when that is gone. [error] as in [PictureResult]. */
    @Serializable
    data class PictureDeleted(val requestId: String, val ok: Boolean, val error: String? = null, val picture: PictureOpened? = null) : BridgeMessage

    /**
     * The answer to `requestGallery`: the plain paths of all pictures of a character, newest first. [error]: `noAnswer`, `login`
     * or `failed`. [toString] never shows the paths.
     */
    @Serializable
    data class Gallery(val requestId: String, val ok: Boolean, val files: List<String> = emptyList(), val error: String? = null) : BridgeMessage {
        override fun toString() = "Gallery(requestId=$requestId, ok=$ok, size=${files.size}, error=$error)"
    }

    /** The answer to `deleteFromGallery`; [ok] too when SillyTavern didn't have the file any more. */
    @Serializable
    data class GalleryDeleted(val requestId: String, val ok: Boolean) : BridgeMessage

    /**
     * The answer to `requestExpressions` and `requestExpressionsNamed`: every picture in a folder for expressions, as SillyTavern lists
     * them, also those with other names. [error]: `noAnswer`, `login` or `failed`. [asksAi]: SillyTavern itself asks the chat's AI for emotions.
     * [toString] never shows the paths.
     */
    @Serializable
    data class Expressions(
        val requestId: String,
        val ok: Boolean,
        val files: List<Item> = emptyList(),
        val error: String? = null,
        val asksAi: Boolean = false
    ) : BridgeMessage {
        @Serializable
        data class Item(val path: String) {
            override fun toString() = "Item"
        }

        override fun toString() = "Expressions(requestId=$requestId, ok=$ok, size=${files.size}, error=$error)"
    }

    /** The answer to `addExpression` and `removeExpression`. [error] as in [Expressions]. */
    @Serializable
    data class ExpressionResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * After `watchEmotion`: the emotion of the newest reply in [characterId]'s open chat [chatFile], with SillyTavern's [score] for
     * it. [label] null: this chat is open now, and its emotion isn't known. [toString] shows nothing of it.
     */
    @Serializable
    data class Emotion(val characterId: String, val chatFile: String, val label: String? = null, val score: Double = 0.0) : BridgeMessage {
        override fun toString() = "Emotion"
    }

    /** SillyTavern has answered with an emotion for the first time in this page: its model for that is there. */
    @Serializable
    data object EmotionsReady : BridgeMessage

    /**
     * Visual novel mode's Full screen came to [rest], or no longer rests: at the end of the chat with the keyboard closed, where
     * the face is free. True as well while Full screen isn't on.
     */
    @Serializable
    data class VisualNovelRest(val rest: Boolean) : BridgeMessage

    /**
     * Where the open chat stands now. [place]: the message being read, as text only the page reads
     * (`chat-place.js`), for `followPlace`; null at the end of the chat.
     */
    @Serializable
    data class ChatPlace(val characterId: String, val chatFile: String, val place: String? = null) : BridgeMessage {
        override fun toString() = "ChatPlace"
    }

    /** The answer to `prepareEmotions`. [error]: `failed` when SillyTavern answered with an error, else `noAnswer`. */
    @Serializable
    data class EmotionsPrepared(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * The answer to `makeVoiceSample`: a few words in a service's voice (base64). [error]: `unreached`, `maybeBlocked`, `noKey`,
     * `refused` or `failed`.
     */
    @Serializable
    data class VoiceSample(val requestId: String, val ok: Boolean, val audio: String? = null, val error: String? = null) : BridgeMessage {
        override fun toString() = "VoiceSample(requestId=$requestId, ok=$ok, error=$error)"
    }

    /**
     * The user tapped Play on a voice note of character [characterId] that has no audio yet: [text] is what to read.
     * Answered with `voiceAudioPiece` and `voiceAudioDone` tagged [requestId]. [toString] never shows the text.
     */
    @Serializable
    data class VoiceMake(val requestId: String, val characterId: String, val text: String) : BridgeMessage {
        override fun toString() = "VoiceMake(requestId=$requestId)"
    }

    /** The page doesn't want the audio of `voiceMake` [requestId] any more. */
    @Serializable
    data class VoiceCancel(val requestId: String) : BridgeMessage

    /**
     * The answer to `sendVoiceNote`: its message is in the chat. [error]: `stale`, `busy`, `loading`, `notConnected`, `cancelled` or
     * `failed`; nothing was sent then, and its file is deleted.
     */
    @Serializable
    data class VoiceNoteResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /** The answer to `turnIntoText`: what a service heard in a recording, empty for no words. [toString] never shows it. */
    @Serializable
    data class VoiceTextResult(val requestId: String, val ok: Boolean, val text: String = "") : BridgeMessage {
        override fun toString() = "VoiceTextResult(requestId=$requestId, ok=$ok)"
    }

    /**
     * Fix the text ([action] [FIX]) or Record again ([AGAIN]) was tapped under one of the user's voice notes; the parser
     * drops anything else. [text]: what it says. [isLatest]: it is their newest, with at most one reply after it, by
     * [replyBy]. [toString] never shows the text.
     */
    @Serializable
    data class VoiceNoteTapped(
        val action: String,
        val characterId: String,
        val chatFile: String,
        val messageId: Int,
        val sendDate: String,
        val text: String,
        val isLatest: Boolean,
        val replyBy: String? = null
    ) : BridgeMessage {
        override fun toString() = "VoiceNoteTapped(action=$action, messageId=$messageId, isLatest=$isLatest)"

        companion object {
            const val FIX = "fix"
            const val AGAIN = "again"
            val ACTIONS = setOf(FIX, AGAIN)
        }
    }

    /**
     * A tap on Check setup ([CHECK]) or Add a key ([KEY]) under a character's voice note that a service didn't make. Both
     * open Character voices.
     */
    @Serializable
    data class VoiceSetUpTapped(val action: String) : BridgeMessage {
        companion object {
            const val CHECK = "check"
            const val KEY = "key"
            val ACTIONS = setOf(CHECK, KEY)
        }
    }

    /**
     * The answer to `fixVoiceNote` and `deleteVoiceNote`: done and saved. [error]: `stale`, `busy`, `loading`, `notConnected` or
     * `failed`, or `noReply` when the text was saved but no reply could be asked for.
     */
    @Serializable
    data class VoiceFixResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * The answer to `requestRealTime`: whether character [characterId] knows the real time ([on]) and where they
     * live ([zone], [city]). [isNewer]: saved by a newer
     * version of the app. [about]: the card's text, only when it was read fresh. [toString] shows neither where nor the text.
     */
    @Serializable
    data class RealTime(
        val requestId: String,
        val characterId: String,
        val ok: Boolean,
        val isNewer: Boolean = false,
        val on: Boolean = false,
        val zone: String? = null,
        val city: String? = null,
        val about: String = ""
    ) : BridgeMessage {
        override fun toString() = "RealTime(requestId=$requestId, ok=$ok, isNewer=$isNewer)"
    }

    /** The answer to `setRealTime`. [error]: `busy`, `notFound`, `newer` or `failed`. */
    @Serializable
    data class RealTimeResult(val requestId: String, val characterId: String, val ok: Boolean, val error: String? = null) : BridgeMessage {
        override fun toString() = "RealTimeResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /** The answer to `requestCharacterIds`: every character on the server; not [ok] when they couldn't be read. */
    @Serializable
    data class CharacterIds(val requestId: String, val ok: Boolean, val ids: List<String> = emptyList()) : BridgeMessage {
        override fun toString() = "CharacterIds(requestId=$requestId, ok=$ok, ${ids.size} ids)"
    }

    @Serializable
    data class TokenCount(val requestId: String, val count: Int) : BridgeMessage

    /**
     * Something failed in the page. [source]: the command it belongs to (`selectCharacter`,
     * `recentChats`), so a wait ends on its own command's error only; null for other errors.
     */
    @Serializable
    data class Error(val message: String, val source: String? = null) : BridgeMessage

    /**
     * The session lease's state for this page load, sent by `session-lease.js` once the start
     * decision is made and on every change. Every field is required except [actions]. [state] (`holder` / `parked` / `off`) and [reason] are kept as
     * sent, so unknown values survive parsing; [toLeaseStatus] types them. [epoch] is null if this
     * load never held the lease; [pageId] is null when protection is off. [actions] (extension
     * rc.5+): the ways out offered now, primary first, unknown strings kept here and dropped when
     * typed; null from an older page, which then gets rc.4's buttons plus Refresh.
     */
    @Serializable
    data class LeaseState(
        val state: String,
        val reason: String?,
        val pageId: String?,
        val epoch: Long?,
        val busy: Boolean,
        val connected: Boolean,
        val origin: String,
        val actions: List<String>? = null
    ) : BridgeMessage

    /**
     * Lease versions for this page load: the running copy's [leaseVersion] and the
     * installed desktop extension's, null when none is installed. [stVersion] is null if
     * SillyTavern's version couldn't be read.
     */
    @Serializable
    data class LeaseInfo(
        val leaseVersion: Int,
        val extensionVersion: String?,
        val extensionLeaseVersion: Int?,
        val stVersion: String?,
        val untestedServer: Boolean
    ) : BridgeMessage

    /** A one-off lease event: [kind] `replyNotStarted` or `notConnected`, kept as sent. */
    @Serializable
    data class LeaseNotice(val kind: String) : BridgeMessage

    /**
     * The answer to `connectModel`: [outcome] `pressed` (SillyTavern's connect button for
     * the selected API was pressed), `alreadyConnecting` (an attempt was running: nothing pressed),
     * `noButton` (the selected API has none), `alreadyConnected` or `noContext`, kept as sent.
     * [connected]: SillyTavern's status at the end of the wait.
     */
    @Serializable
    data class ConnectResult(val requestId: String, val outcome: String, val connected: Boolean) : BridgeMessage

    /**
     * The answer to an extension install or update, tagged [requestId]. [status] is
     * SillyTavern's HTTP status (0 when no answer came back, e.g. a network error); [upToDate] is
     * set for a successful update only (`isUpToDate`: true means there was nothing to pull).
     */
    @Serializable
    data class ExtensionResult(
        val requestId: String,
        val ok: Boolean,
        val status: Int,
        val upToDate: Boolean? = null
    ) : BridgeMessage

    /**
     * SillyTavern's Chat Completion presets, sent after `ready`, after every change of the list or of the one
     * in use, and when asked. [selected]: null when the one in use no longer exists. [apiName]: the API that is
     * on, as SillyTavern calls it. [rules]: the presets with text rules that count.
     */
    @Serializable
    data class Presets(
        val isChatCompletion: Boolean,
        val apiName: String,
        val names: List<String>,
        val selected: String? = null,
        val rules: List<PresetRulesDto> = emptyList()
    ) : BridgeMessage {
        override fun toString() = "Presets(${names.size}, isChatCompletion=$isChatCompletion)"
    }

    /**
     * The answer to `selectPreset` and `renamePreset`. [error]: `unsaved`, `copyFailed`, `busy` or `failed`; for a
     * rename also `empty`, `same` or `taken` (nothing changed), `both` (the old one is still there) or `unsure`. Also
     * the answer to `setPresetRules`, `addPreset` ([name]: what it is called; also `incomplete`, `notPreset` or
     * `unsure`) and `requestAddOutcome` (also `nothing` or `unsure`).
     */
    @Serializable
    data class PresetResult(val requestId: String, val ok: Boolean, val error: String? = null, val name: String? = null) : BridgeMessage {
        override fun toString() = "PresetResult(requestId=$requestId, ok=$ok, error=$error)"
    }

    /** Before a preset is sent to the server as [name]: the [names] there were. From now on it may be there. */
    @Serializable
    data class PresetAdding(val requestId: String, val name: String, val names: List<String>) : BridgeMessage {
        override fun toString() = "PresetAdding(requestId=$requestId, ${names.size} names)"
    }

    /** The answer to `requestPresetRules`: the text rules as they are in the preset's file. */
    @Serializable
    data class PresetRules(
        val requestId: String,
        val ok: Boolean,
        val rules: JsonArray = JsonArray(emptyList()),
        val on: Boolean = false
    ) : BridgeMessage {
        override fun toString() = "PresetRules(requestId=$requestId, ok=$ok, ${rules.size} rules, on=$on)"
    }

    /** The answer to `requestRenameOutcome`: whether the server has a preset of the old and of the new name. */
    @Serializable
    data class PresetNames(
        val requestId: String,
        val ok: Boolean,
        val hasOld: Boolean = false,
        val hasNew: Boolean = false
    ) : BridgeMessage

    /**
     * SillyTavern's model connection, sent after `ready` and (debounced) after its
     * connection, key, profile and settings events. [api] is `main_api`; [chatSource] / [textType]
     * the selected source and type. Keys appear only as a saved key's label, never a value.
     * [selectedProfile] is a profile id. See [ApiSetupDto] for each source or type.
     */
    @Serializable
    data class ApiConnection(
        val api: String,
        val chatSource: String = "",
        val textType: String = "",
        val connected: Boolean,
        val bypassed: Boolean = false,
        val model: String? = null,
        val autoConnect: Boolean = false,
        val apis: List<ApiChoiceDto> = emptyList(),
        val chatSources: List<ApiSetupDto> = emptyList(),
        val textTypes: List<ApiSetupDto> = emptyList(),
        val profilesAvailable: Boolean = false,
        val profiles: List<ConnectionProfileDto> = emptyList(),
        val selectedProfile: String? = null,
        /** The name `/profile` takes for "no profile", which no profile may have (`<None>`). */
        val noneProfileName: String = ""
    ) : BridgeMessage

    /**
     * The answer to `connectApi`, tagged [requestId]. [outcome] `connected`, `notConnected`,
     * `keyFailed`, `askUnencrypted`, `failed`, `unsupported` or `noContext`, kept as sent; [connected] is SillyTavern's
     * status once its check finished. Never carries the key.
     */
    @Serializable
    data class ApiConnectResult(val requestId: String, val outcome: String, val connected: Boolean) : BridgeMessage

    /**
     * The answer to `requestApiModels`, tagged [requestId]: the model list SillyTavern loaded
     * for the selected setup. [ok] false when that setup has no list (or none is loaded).
     */
    @Serializable
    data class ApiModels(val requestId: String, val ok: Boolean, val models: List<ApiModelDto> = emptyList()) : BridgeMessage

    /**
     * The answer to an API connections command without its own result type, tagged
     * [requestId]. [name]: only from `requestProfileName`, SillyTavern's suggestion for a new profile.
     */
    @Serializable
    data class ApiResult(val requestId: String, val ok: Boolean, val name: String? = null) : BridgeMessage

    /** A Memory Books preview open in the page. [id] counts previews of both kinds within one page load. */
    sealed interface Preview : BridgeMessage {
        val id: Int
    }

    /**
     * Memory Books opened its memory preview in the page: what its fields hold. [titleLocked]: a side prompt (tracker) preview, whose title can't change.
     * [chat]: the chat open when it appeared, the one the memory is for.
     */
    @Serializable
    data class MemoryPreview(
        override val id: Int,
        val title: String,
        val content: String,
        val keywords: List<String> = emptyList(),
        val titleLocked: Boolean = false,
        val trackerName: String? = null,
        val scene: MemorySceneDto? = null,
        val chat: MemoryChatDto
    ) : Preview

    /**
     * Memory Books opened its consolidation preview in the page: one of [cards] per summary. [tier]:
     * their kind ("Arc"); [level]: its number, 1 Arc … 6 Epic, null for another name. [choices]: each
     * can be kept or written again. [saved]: summaries saved in
     * earlier rounds; [leftOver]: memories no summary took. [chat]: the chat they are for.
     */
    @Serializable
    data class SummaryPreview(
        override val id: Int,
        val tier: String,
        val level: Int? = null,
        val choices: Boolean,
        val saved: Int = 0,
        val leftOver: Int = 0,
        val cards: List<SummaryCardDto>,
        val chat: MemoryChatDto
    ) : Preview

    /** Memory Books' preview [id] closed (answered in the app or the page, or closed by Memory Books). */
    @Serializable
    data class MemoryPreviewClosed(val id: Int) : BridgeMessage

    /**
     * The answer to `answerMemoryPreview` / `answerSummaryPreview`, tagged [requestId]. [error] is `gone`,
     * `mismatch`, `loading` (a save while the open chat is being read) or `failed`.
     */
    @Serializable
    data class MemoryPreviewResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * Memory Books asks something about [chat] (`memory-questions.js`). [kind]: `needsLorebook` ([manual], [book], and
     * [start]–[end] when a memory is due), `confirmMemory` ([start]–[end], [isLong], [tokens], [profile]), `suggestSummary`
     * ([tier], [count]), `progressPending` ([start]–[end], [next]), `unfinishedSummary` ([tier], [book], [title],
     * [unsure]), `rollBackMemories` ([count]) or `rollBackSummaries` ([titles]). [waits]: its own pop-up waits, unseen, for the answer.
     */
    @Serializable
    data class MemoryQuestion(
        val id: Int,
        val chat: MemoryChatDto,
        val kind: String,
        val waits: Boolean = false,
        val manual: Boolean = false,
        val book: String? = null,
        val start: Int? = null,
        val end: Int? = null,
        val isLong: Boolean = false,
        val tokens: Int? = null,
        val profile: String? = null,
        val tier: Int? = null,
        val count: Int? = null,
        val next: Int? = null,
        val title: String? = null,
        val unsure: Boolean = false,
        val titles: List<String> = emptyList()
    ) : BridgeMessage

    /** Question [id] is over: answered, closed by Memory Books, or about a chat that isn't open any more. */
    @Serializable
    data class MemoryQuestionClosed(val id: Int) : BridgeMessage

    /** The answer to `answerMemoryQuestion`, tagged [requestId]. [error] is `gone`, `busy`, `loading` or `failed`. */
    @Serializable
    data class MemoryQuestionResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * Memory Books' jobs for the page's open chat [chat] (null when there are none), as its Jobs
     * drawer lists them. Sent again whenever the list changes in anything but the elapsed times.
     */
    @Serializable
    data class MemoryJobs(val chat: MemoryChatDto? = null, val jobs: List<MemoryJobDto> = emptyList()) : BridgeMessage

    /** The answer to `cancelMemoryJob` / `retryMemoryJob` / `makeMemory`, tagged [requestId]. [error] is `gone` or `failed`. */
    @Serializable
    data class MemoryJobResult(val requestId: String, val ok: Boolean, val error: String? = null) : BridgeMessage

    /**
     * After an ok to `makeMemory`, tagged with its [requestId]: Memory Books is done with the command. Its
     * job shows in [MemoryJobs] now, or, without its Jobs drawer, the memory is saved, failed or refused.
     */
    @Serializable
    data class MemoryCommandOver(val requestId: String) : BridgeMessage

    /**
     * The answer to `requestChatDisplay` / `setChatDisplay`, tagged [requestId]: Memory Books' line
     * where memories end, its jump button and its Clip button. [ok] false: no Memory Books settings.
     */
    @Serializable
    data class ChatDisplay(
        val requestId: String,
        val ok: Boolean,
        val line: Boolean = false,
        val jumpButton: Boolean = false,
        val clipButton: Boolean = false
    ) : BridgeMessage

    /**
     * The answer to `requestMemoryBooksSettings` and to each settings or profile change, tagged
     * [requestId]: Memory Books' settings the phone shows (by the app's names, kept as stored: the
     * app checks each value), its profiles and the default's index. [checked]: a Memory Books
     * version the app was checked with. [created]: a new profile's index. [error]: `notFound`
     * (no Memory Books settings), `unchecked`, `gone`, `readOnly`, `invalid`, `notAllowed` or `failed`.
     */
    @Serializable
    data class MemoryBooksSettings(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val checked: Boolean = false,
        val settings: JsonObject = JsonObject(emptyMap()),
        val profiles: List<MemoryBooksProfileDto> = emptyList(),
        val defaultProfile: Int = 0,
        val providers: List<ProfileProviderDto> = emptyList(),
        val created: Int? = null
    ) : BridgeMessage

    /**
     * The answer to a summary prompt read or write, tagged [requestId]. [error] when not [ok]:
     * `unreadable` (the file can't be read or isn't Memory Books' shape; nothing written),
     * `unchecked`, `invalid`, `gone`, `failed`. [checked]: writes allowed on this Memory Books
     * version. [written]: the file was written (Memory Books' copy in the page is now old).
     * [created]: the new prompt's key. [file]: the whole prompt file as read (or as written), for
     * the phone's copy; never logged. [before]: on a write, the file as read before the change.
     */
    @Serializable
    data class MemoryPrompts(
        override val requestId: String,
        override val ok: Boolean,
        override val error: String? = null,
        override val checked: Boolean = false,
        override val written: Boolean = false,
        val created: String? = null,
        val prompts: List<MemoryPromptDto> = emptyList(),
        override val file: JsonObject? = null,
        override val before: JsonObject? = null
    ) : BridgeMessage, PromptFileAnswer

    /**
     * The answer to a side prompt read or write, tagged [requestId]. [error] when not [ok]:
     * `unreadable`, `unchecked`, `invalid`, `gone`, `notAllowed` (Memory Assistance, or a switch on
     * a prompt that doesn't run by itself), `changed`, `macro` / `keywordMacro` (with [macros], the
     * custom macros that refused the save), `failed`. [written]: the app wrote the file (Memory
     * Books' copy in the page is now old); a switch made with Memory Books' own command isn't.
     * [hasSets]: the file has a side prompt set. [file] / [before]: as for [MemoryPrompts].
     */
    @Serializable
    data class SidePrompts(
        override val requestId: String,
        override val ok: Boolean,
        override val error: String? = null,
        override val checked: Boolean = false,
        override val written: Boolean = false,
        val prompts: List<SidePromptDto> = emptyList(),
        val hasSets: Boolean = false,
        val macros: List<String> = emptyList(),
        override val file: JsonObject? = null,
        override val before: JsonObject? = null
    ) : BridgeMessage, PromptFileAnswer

    /** The answer to `awaitReloadable` [requestId]: reloading the page now would lose nothing. */
    @Serializable
    data class Reloadable(val requestId: String) : BridgeMessage

    /**
     * `awaitReloadable` [requestId] is still waiting, for [reason]: `reply` (a reply or chat save),
     * `edit` (a message open in the editor) or `memory` (Memory Books making a memory); `failed`:
     * the page's check failed and it stops waiting (no reload).
     */
    @Serializable
    data class ReloadWaiting(val requestId: String, val reason: String) : BridgeMessage

    /** While the app is choosing messages, the user tapped message [id] in the chat. */
    @Serializable
    data class MessagePicked(val id: Int) : BridgeMessage

    /** Whether Memory Books is installed and turned on, sent each time SillyTavern is ready. */
    @Serializable
    data class MemoryBooksState(val on: Boolean = false) : BridgeMessage

    /** Lorebook [name] was saved (by Memory Books, the app or full SillyTavern). */
    @Serializable
    data class MemoryBookChanged(val name: String) : BridgeMessage

    /**
     * The answer to `requestMemoryBook` / `requestMemories`, tagged [requestId]. [error]: `notOpen`
     * (that chat isn't open in the page), `notFound` (no such lorebook) or `failed`. `requestMemories`
     * fills only [book] and [entries].
     */
    @Serializable
    data class MemoryBook(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val book: String? = null,
        val chatLorebook: String? = null,
        val manual: Boolean = false,
        val boundary: Int? = null,
        val messageCount: Int = 0,
        val processing: Boolean = false,
        val previews: Boolean = false,
        val overlapAllowed: Boolean = false,
        val profile: String? = null,
        val summaries: Boolean = false,
        val entries: List<MemoryEntryDto> = emptyList()
    ) : BridgeMessage

    /** Whether a SillyTavern pop-up the app doesn't show itself is open in the page. */
    @Serializable
    data class PopupWaiting(val waiting: Boolean = false) : BridgeMessage

    /** Full SillyTavern was left with a pop-up open that has unsaved text or may wait for an answer (`left-open.js`). */
    data object WindowLeftOpen : BridgeMessage

    /**
     * The answer to `requestSummarySources`, tagged [requestId]: the open chat's [book] (null: none),
     * the entries a summary can be made from in Memory Books' order, whether the book also holds
     * memories of [otherChats], Memory Books' [minimums] (Arc first), its [review] setting and
     * whether it is [busy]. [checked]: a Memory Books version the app can start a summary in.
     * [error] is `notOpen` or `failed`.
     */
    @Serializable
    data class SummarySources(
        val requestId: String,
        val ok: Boolean,
        val error: String? = null,
        val checked: Boolean = false,
        val book: String? = null,
        val manual: Boolean = false,
        val sources: List<SummaryOptionDto> = emptyList(),
        val otherChats: Boolean = false,
        val minimums: List<Int> = emptyList(),
        val review: Boolean = false,
        val busy: Boolean = false
    ) : BridgeMessage

    /**
     * The answer to `makeSummary`, tagged [requestId]. [ok]: Memory Books' Run was pressed ([jobs]: the
     * rest shows in its Jobs drawer). Otherwise nothing was started: [error] is `notOpen`,
     * `unchecked`, `waiting`, `busy`, `loading`, `changed` or `failed`.
     */
    @Serializable
    data class SummaryStarted(val requestId: String, val ok: Boolean, val error: String? = null, val jobs: Boolean = false) : BridgeMessage

    /** Memory Books showed an error after `makeSummary` [requestId] pressed Run; only when it has no Jobs drawer. */
    @Serializable
    data class SummaryFailed(val requestId: String) : BridgeMessage

    /** A type this app version doesn't know (e.g. from a newer bridge script). Ignored. */
    data class Unknown(val type: String) : BridgeMessage
}

/** One summary of a consolidation preview, its fields as the pop-up holds them and the memories it was made from. */
@Serializable
data class SummaryCardDto(
    val index: Int,
    val heading: String = "",
    val title: String,
    val content: String,
    val keywords: List<String> = emptyList(),
    val keep: Boolean = true,
    val sources: List<SummarySourceDto> = emptyList()
)

/** A memory a summary was made from. */
@Serializable
data class SummarySourceDto(val title: String)

/** A preview's chat: the character's avatar file, the chat file (no `.jsonl`) and the character's [name]. */
@Serializable
data class MemoryChatDto(val characterId: String, val chatFile: String, val name: String = "")

/**
 * One Memory Books job. [state]: `making`, `waiting`, `review` or `failed` (anything else is
 * ignored). [kind]: `memory`, or `other` (a summary or side prompt, named by [title]). Messages
 * [start]–[end] when the drawer shows them; [elapsed] seconds since it started. [changed]: a summary
 * Memory Books won't save, because its memories changed meanwhile.
 */
@Serializable
data class MemoryJobDto(
    val id: String,
    val state: String,
    val kind: String = "",
    val title: String = "",
    val start: Int? = null,
    val end: Int? = null,
    val elapsed: Long? = null,
    val error: String? = null,
    val changed: Boolean = false,
    val tier: Int? = null
)

/**
 * One entry a summary can be made from: [level] 0 a memory, 1 an Arc … 6 an Epic. [start] / [end] and
 * [chatId] only on memories; [madeFrom], how many entries it was made from, only on summaries.
 */
@Serializable
data class SummaryOptionDto(
    val uid: Int,
    val title: String = "",
    val level: Int = 0,
    val start: Int? = null,
    val end: Int? = null,
    val chatId: String? = null,
    val madeFrom: Int? = null
)

/**
 * One Memory Books entry: [kind] `memory`, `summary`, `tracker` or `clip`. [start] / [end] (message
 * ids) and [chatId] (the chat file) only on memories; [tier] only on summaries.
 */
@Serializable
data class MemoryEntryDto(
    val uid: Int,
    val title: String = "",
    val keys: List<String> = emptyList(),
    val content: String = "",
    val disabled: Boolean = false,
    val kind: String,
    val start: Int? = null,
    val end: Int? = null,
    val chatId: String? = null,
    val tier: Int? = null
)

/** One of the app's prompts: [id] is `mindRead`, `stir` or `side`, or `time` or `away`; [original] is the app's own text. */
@Serializable
data class AppPromptDto(val id: String, val text: String, val original: String, val isEdited: Boolean = false)

/** The scene box of a memory preview: message range ([start]–[end], [count] messages) and the profile's name. */
@Serializable
data class MemorySceneDto(
    val start: Int? = null,
    val end: Int? = null,
    val count: Int? = null,
    val profile: String? = null
)

/**
 * A character as `bridge.js` reports it. [avatarUrl] is the small thumbnail,
 * [fullAvatarUrl] the original image. [hasGreeting]: whether SillyTavern starts its new chats
 * with a greeting; null when unknown (lazy-loaded).
 */
@Serializable
data class CharacterDto(
    val id: String,
    val name: String,
    val avatarUrl: String,
    val fullAvatarUrl: String? = null,
    val hasGreeting: Boolean? = null
)

/**
 * One chat file from SillyTavern's recent chats. [chatFile] is its name without `.jsonl`,
 * [chatId] SillyTavern's id of the chat (null in an old one). [lastMessage] is trimmed to 200 characters and null for a chat with no messages;
 * [lastMessageAt] is epoch milliseconds. [messageCount] is null if not reported. [tainted]: SillyTavern's
 * mark for a chat someone changed, so its only message is more than the greeting it opened with.
 */
@Serializable
data class RecentChatDto(
    val characterId: String,
    val chatFile: String? = null,
    val chatId: String? = null,
    val lastMessage: String? = null,
    val lastMessageAt: Long? = null,
    val messageCount: Int? = null,
    val tainted: Boolean = false
)

/**
 * A lorebook as `bridge.js` reports it. [entryCount] is null if it couldn't be read;
 * [characterIds] are every character it's tied to, [primaryCharacterIds] those of them whose
 * Primary Lorebook it is; [personaNames] may hold an empty name for the current persona. [picture] is the stored
 * `extensions.travelingtavern.picture` object as found in the file, checked by
 * [LorebookPictureMapper] (any shape here, so one bad file can't break the list).
 */
@Serializable
data class LorebookDto(
    val name: String,
    val entryCount: Int? = null,
    val global: Boolean = false,
    val characterIds: List<String> = emptyList(),
    val personaNames: List<String> = emptyList(),
    val picture: JsonElement? = null,
    val primaryCharacterIds: List<String> = emptyList()
)

/** How many text rules preset [name] has that count, and whether they may run. */
@Serializable
data class PresetRulesDto(val name: String, val count: Int, val on: Boolean)

/** One lorebook entry: only the fields the app shows or edits. [memory]: Memory Books made it. */
@Serializable
data class LorebookEntryDto(
    val uid: Int,
    val title: String = "",
    val keys: List<String> = emptyList(),
    val content: String = "",
    val enabled: Boolean = true,
    val memory: Boolean = false
)

/**
 * A persona as `bridge.js` reports it. [avatarId] is its ID (the picture's file name).
 */
@Serializable
data class PersonaDto(
    val avatarId: String,
    val name: String = "",
    val title: String = "",
    val description: String = "",
    val pictureUrl: String? = null,
    val isActive: Boolean = false,
    val isDefault: Boolean = false
)

/**
 * One of SillyTavern's APIs (`#main_api`): [setUp] when the app has a form for it, and [form]
 * `chat` (Chat Completion sources) or `text` (Text Completion types).
 */
@Serializable
data class ApiChoiceDto(val id: String, val name: String = "", val setUp: Boolean = false, val form: String? = null)

/**
 * One Chat Completion source or Text Completion type. Only [id] and [setUp] are sent for one
 * the app doesn't set up. [key] is `required` / `optional` / `none`; [keyLabel] the active key's
 * label ('' when unlabeled), null when none is saved; [modelKind] is `list` / `text` / `server`.
 * Unknown [key] or [modelKind] values are kept here and make the option "Set up in full SillyTavern".
 */
@Serializable
data class ApiSetupDto(
    val id: String,
    val name: String = "",
    val setUp: Boolean = false,
    val key: String = "none",
    val keyLabel: String? = null,
    val hasAddress: Boolean = false,
    val address: String = "",
    val modelKind: String = "server",
    val model: String? = null
)

/** One model option: SillyTavern's value ([id]) and the text its list shows. */
@Serializable
data class ApiModelDto(val id: String, val name: String = "")

/** A Connection Manager profile: SillyTavern's [id] and its [name]. */
@Serializable
data class ConnectionProfileDto(val id: String, val name: String)

/**
 * One Memory Books profile at [index] in its list, never with an address or API key. [api]: its
 * connection, Memory Books' own value. [readOnly]: `ownKey`, `boundConnection` or `unknown`, null
 * when the app may edit it. [legacyPrompt]: an old custom prompt wins over [prompt].
 */
@Serializable
data class MemoryBooksProfileDto(
    val index: Int,
    val key: String = "",
    val name: String = "",
    val api: String = "",
    val builtin: Boolean = false,
    val legacyPrompt: Boolean = false,
    val readOnly: String? = null,
    val model: String? = null,
    val temperature: Double? = null,
    val prompt: String? = null
)

/** What every answer about one of Memory Books' prompt files carries (see [BridgeMessage.MemoryPrompts]). */
interface PromptFileAnswer {
    val requestId: String
    val ok: Boolean
    val error: String?
    val checked: Boolean
    val written: Boolean
    val file: JsonObject?
    val before: JsonObject?
}

/**
 * One side prompt as Memory Books' file has it. [runs]: when Memory Books runs it (none for
 * Memory Assistance, which is [special]).
 */
@Serializable
data class SidePromptDto(
    val key: String,
    val name: String,
    val enabled: Boolean = false,
    val prompt: String = "",
    val responseFormat: String = "",
    val builtin: Boolean = false,
    val special: Boolean = false,
    val runs: SidePromptRunsDto? = null
)

/**
 * When Memory Books runs a side prompt: [afterMemory], every [interval] messages (null for none),
 * and by hand ([manual]). The automatic ones are left out when a custom macro stops them.
 */
@Serializable
data class SidePromptRunsDto(val afterMemory: Boolean = false, val interval: Int? = null, val manual: Boolean = false)

/** One of Memory Books' named providers: its own value [api] and its [name]. */
@Serializable
data class ProfileProviderDto(val api: String, val name: String)

/**
 * One summary prompt: an entry of Memory Books' prompt file with its [text], or a built-in without
 * an entry (no [text]: only Memory Books has it). [usedBy]: the names of the profiles using it.
 */
@Serializable
data class MemoryPromptDto(
    val key: String,
    val name: String,
    val text: String? = null,
    val builtin: Boolean = false,
    val usedBy: List<String> = emptyList()
)
