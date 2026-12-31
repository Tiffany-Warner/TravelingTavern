package com.tiffles.travelingtavern.ui.navigation

import android.net.Uri
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind

/** All navigation routes. Screens never build route strings themselves. */
object Routes {

    /** Top-level tabs shown in the bottom navigation bar. Each is a nested graph. */
    object Tab {
        const val CHATS = "tab/chats"
        const val CHARACTERS = "tab/characters"
        const val LOREBOOKS = "tab/lorebooks"
        const val SETTINGS = "tab/settings"

        /** Start destination inside each tab graph. */
        const val CHATS_ROOT = "chats"
        const val CHARACTERS_ROOT = "characters"
        const val LOREBOOKS_ROOT = "lorebooks"
        const val SETTINGS_ROOT = "settings"
    }

    /** Destinations that cover the whole screen and hide the bottom bar. */
    object FullScreen {
        const val CONNECT = "connect"
        const val FULL_SILLYTAVERN = "full-sillytavern"
        const val LICENSES = "licenses"

        /** API connections, from its Settings row. */
        const val API_CONNECTIONS = "api-connections"

        /** API connections' model list, from its Model row. */
        const val API_MODELS = "api-connections/models"

        /** SillyTavern's Chat Completion presets, from its Settings row. */
        const val PRESETS = "settings/presets"

        /** Voice notes' voices, from the Voice row in Settings and from the Scene sheet while there are none. */
        const val VOICE_SETTINGS = "settings/voice"

        /** Who gives the characters their voices, from the Voice page. */
        const val CHARACTER_VOICES = "settings/voice/characters"

        /** Who turns the user's voice notes into text, from the Voice page. */
        const val YOUR_VOICE = "settings/voice/yours"

        /**
         * The list of voices: the default one, from the Voice page, or with [ARG_CHARACTER_ID] (URL-encoded) for one
         * character, from their settings.
         */
        object VoicePick {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "settings/voice/pick?$ARG_CHARACTER_ID={$ARG_CHARACTER_ID}"

            fun create(characterId: String? = null): String =
                if (characterId == null) "settings/voice/pick" else "settings/voice/pick?$ARG_CHARACTER_ID=${Uri.encode(characterId)}"
        }

        /** Image generation with its picture profiles, from its Settings row. */
        const val PICTURE_SETTINGS = "settings/pictures"

        /** The editor of picture profile [ARG_ID] (URL-encoded), or without it of a new one. */
        object PictureProfile {
            const val ARG_ID = "id"
            const val ROUTE = "settings/pictures/profile?$ARG_ID={$ARG_ID}"

            fun create(id: String? = null): String =
                if (id == null) "settings/pictures/profile" else "settings/pictures/profile?$ARG_ID=${Uri.encode(id)}"
        }

        /** The models of [ARG_SERVICE] (a `PictureService`'s name) that make pictures, always opened over the profile editor. */
        object PictureModels {
            const val ARG_SERVICE = "service"
            const val ROUTE = "settings/pictures/models/{$ARG_SERVICE}"

            fun create(service: String): String = "settings/pictures/models/$service"
        }

        /** A picture of the chat, large; always opened over Chat, which has it. */
        const val LARGE_PICTURE = "chat/picture"

        /** What the app does about pictures of character [ARG_CHARACTER_ID] (URL-encoded), from Edit character. */
        object CharacterPictures {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "characters/pictures/{$ARG_CHARACTER_ID}"

            fun create(characterId: String): String = "characters/pictures/${Uri.encode(characterId)}"
        }

        /** What never changes about how character [ARG_CHARACTER_ID] (URL-encoded) looks, from their Picture settings. */
        object CharacterLooks {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "characters/looks/{$ARG_CHARACTER_ID}"

            fun create(characterId: String): String = "characters/looks/${Uri.encode(characterId)}"
        }

        /** All pictures of character [ARG_CHARACTER_ID] (URL-encoded). [ARG_FROM_CHAT]: opened over their chat, not over Edit character. */
        object Gallery {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_FROM_CHAT = "fromChat"
            const val ROUTE = "characters/gallery/{$ARG_CHARACTER_ID}?$ARG_FROM_CHAT={$ARG_FROM_CHAT}"

            fun create(characterId: String, fromChat: Boolean): String =
                "characters/gallery/${Uri.encode(characterId)}?$ARG_FROM_CHAT=$fromChat"
        }

        /** The pictures of character [ARG_CHARACTER_ID] (URL-encoded) for each emotion, from Edit character. */
        object Expressions {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "characters/expressions/{$ARG_CHARACTER_ID}"

            fun create(characterId: String): String = "characters/expressions/${Uri.encode(characterId)}"
        }

        /** The Overwrite protection page, from its Settings row. */
        const val PROTECTION = "protection"

        /** Memory Books' phone settings, from its Settings row. */
        const val MEMORY_BOOKS_SETTINGS = "settings/memory-books"

        /** Memory Books' profiles, from its settings screen. */
        const val MEMORY_BOOKS_PROFILES = "settings/memory-books/profiles"

        /**
         * The profile editor: profile [ARG_INDEX] in Memory Books' list while it has key [ARG_KEY]
         * (URL-encoded). [ARG_MODE] [MODE_EDIT] edits it; [MODE_NEW] and [MODE_DUPLICATE] start a new
         * profile copied from it, saved only on Save.
         */
        object MemoryBooksProfile {
            const val ARG_INDEX = "index"
            const val ARG_KEY = "key"
            const val ARG_MODE = "mode"
            const val MODE_EDIT = "edit"
            const val MODE_NEW = "new"
            const val MODE_DUPLICATE = "duplicate"
            const val ROUTE = "settings/memory-books/profile/{$ARG_MODE}/{$ARG_INDEX}/{$ARG_KEY}"

            fun create(mode: String, index: Int, key: String): String =
                "settings/memory-books/profile/$mode/$index/${Uri.encode(key)}"
        }

        /** Memory Books' summary prompts, from its settings screen. */
        const val MEMORY_BOOKS_PROMPTS = "settings/memory-books/prompts"

        /**
         * The prompt editor for summary prompt [ARG_KEY] (URL-encoded). [ARG_NEW] true: a prompt the
         * user just made (New prompt, Duplicate, Make a copy), which offers Use in a profile once saved.
         */
        object MemoryPrompt {
            const val ARG_KEY = "key"
            const val ARG_NEW = "new"
            const val ROUTE = "settings/memory-books/prompt/{$ARG_NEW}/{$ARG_KEY}"

            fun create(key: String, isNew: Boolean): String = "settings/memory-books/prompt/$isNew/${Uri.encode(key)}"
        }

        /** Memory Books' side prompts, from its settings screen. */
        const val MEMORY_BOOKS_SIDE_PROMPTS = "settings/memory-books/side-prompts"

        /** The side prompt editor for side prompt [ARG_KEY] (URL-encoded). */
        object SidePrompt {
            const val ARG_KEY = "key"
            const val ROUTE = "settings/memory-books/side-prompt/{$ARG_KEY}"

            fun create(key: String): String = "settings/memory-books/side-prompt/${Uri.encode(key)}"
        }

        /**
         * Review memory, opened over Chat when Memory Books shows its memory preview. Memory Books
         * shows one preview at a time, so no ID travels: the screen reviews the one open now.
         */
        const val REVIEW_MEMORY = "memory/review"

        /** Review summaries, the same for Memory Books' consolidation preview. */
        const val REVIEW_SUMMARIES = "memory/review-summaries"

        /**
         * Key in the opening screen's SavedStateHandle for how Review memory or
         * Review summaries ended (a `ReviewMemoryEnd`), so Chat can say why nothing was saved.
         */
        const val REVIEW_MEMORY_END = "reviewMemoryEnd"

        /** Key in Chat's SavedStateHandle: Memories asked Chat to start choosing messages for a memory. */
        const val START_PICKING = "startPicking"

        /** Set in Chat's entry when character voices were set up on the page it opened. */
        const val VOICES_SET_UP = "voicesSetUp"

        /** Set in Chat's entry when its character's gallery asked for a picture. */
        const val MAKE_PICTURE = "makePicture"

        /** A chat's Memories, from Chat's ⋮: character [ARG_CHARACTER_ID]'s chat [ARG_CHAT_FILE] (both URL-encoded). */
        object Memories {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_CHAT_FILE = "chatFile"
            const val ROUTE = "memories/{$ARG_CHARACTER_ID}/{$ARG_CHAT_FILE}"

            fun create(characterId: String, chatFile: String): String = "memories/${Uri.encode(characterId)}/${Uri.encode(chatFile)}"
        }

        /** Continue in a new chat, from Chat's ⋮: from character [ARG_CHARACTER_ID]'s chat [ARG_CHAT_FILE] (both URL-encoded). */
        object ContinueChat {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_CHAT_FILE = "chatFile"
            const val ROUTE = "chat-continue/{$ARG_CHARACTER_ID}/{$ARG_CHAT_FILE}"

            fun create(characterId: String, chatFile: String): String = "chat-continue/${Uri.encode(characterId)}/${Uri.encode(chatFile)}"
        }

        /** How chats look, from Chat's ⋮. */
        object ChatDisplay {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "chat-display/{$ARG_CHARACTER_ID}"

            fun create(characterId: String): String = "chat-display/${Uri.encode(characterId)}"
        }

        /** Scene prompts or Time prompts, from Edit prompts in Chat's sheets: [ARG_SET] is an `AppPromptSet`'s name. */
        object AppPrompts {
            const val ARG_SET = "set"
            const val ROUTE = "app-prompts/{$ARG_SET}"

            fun create(set: String): String = "app-prompts/$set"
        }

        /** The editor for one of them, or for the voice note prompt from the Voice page: [ARG_KIND] is an `AppPromptKind`'s name. */
        object AppPrompt {
            const val ARG_KIND = "kind"
            const val ROUTE = "app-prompt/{$ARG_KIND}"

            fun create(kind: String): String = "app-prompt/$kind"
        }

        /**
         * Where the character lives, from the Real time sheet, which keeps the choice. [ARG_IN_CHAT]: that sheet is Chat's, else
         * Edit character's.
         */
        object Cities {
            const val ARG_IN_CHAT = "inChat"
            const val ROUTE = "real-time/cities/{$ARG_IN_CHAT}"

            fun create(inChat: Boolean): String = "real-time/cities/$inChat"
        }

        /**
         * Make a summary, from Memories: of character [ARG_CHARACTER_ID]'s chat [ARG_CHAT_FILE] (both URL-encoded).
         * [ARG_KIND]: the name of the kind picked at first, an Arc without it.
         */
        object MakeSummary {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_CHAT_FILE = "chatFile"
            const val ARG_KIND = "kind"
            const val ROUTE = "memories/summary/{$ARG_CHARACTER_ID}/{$ARG_CHAT_FILE}?$ARG_KIND={$ARG_KIND}"

            fun create(characterId: String, chatFile: String, kind: SummaryKind? = null): String =
                "memories/summary/${Uri.encode(characterId)}/${Uri.encode(chatFile)}" + kind?.let { "?$ARG_KIND=${it.name}" }.orEmpty()
        }

        /** One Memory Books entry [ARG_UID] in lorebook [ARG_BOOK], from Memories. */
        object MemoryEditor {
            const val ARG_BOOK = "book"
            const val ARG_UID = "uid"
            const val ROUTE = "memory/edit/{$ARG_BOOK}/{$ARG_UID}"

            fun create(book: String, uid: Int): String = "memory/edit/${Uri.encode(book)}/$uid"
        }

        /** Create a character, from the + on Characters. */
        const val CREATE_CHARACTER = "character/new"

        /**
         * Edit a character, from Chat's ⋮ and a Characters card's long-press: the same
         * screen as [CREATE_CHARACTER], in edit mode. Only the ID travels; the screen reads the card.
         * Avatar file names contain spaces, so it is URL-encoded. [ARG_IMPORTED]: the character was
         * just imported, so the screen asks about the lorebook its card brought.
         */
        object EditCharacter {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_IMPORTED = "imported"
            const val ROUTE = "character/edit/{$ARG_CHARACTER_ID}?$ARG_IMPORTED={$ARG_IMPORTED}"

            fun create(characterId: String, imported: Boolean = false): String =
                "character/edit/${Uri.encode(characterId)}?$ARG_IMPORTED=$imported"
        }

        /**
         * One character's lorebooks (Primary and Additional), from the Lorebooks row on Edit
         * character. The avatar file name is URL-encoded, as for [EditCharacter].
         */
        object CharacterLorebooks {
            const val ARG_CHARACTER_ID = "characterId"
            const val ROUTE = "character/lorebooks/{$ARG_CHARACTER_ID}"

            fun create(characterId: String): String = "character/lorebooks/${Uri.encode(characterId)}"
        }

        /**
         * One character's chat; [ARG_CHAT_FILE] (SillyTavern's chat file name without `.jsonl`)
         * is optional — without it SillyTavern's current chat for the character opens.
         */
        object Chat {
            const val ARG_CHARACTER_ID = "characterId"
            const val ARG_CHAT_FILE = "chatFile"
            const val ROUTE = "chat/{$ARG_CHARACTER_ID}?$ARG_CHAT_FILE={$ARG_CHAT_FILE}"

            /** For a future notification tap: `travelingtavern://chat/<id>?chatFile=<file>`. */
            const val DEEP_LINK = "travelingtavern://chat/{$ARG_CHARACTER_ID}?$ARG_CHAT_FILE={$ARG_CHAT_FILE}"

            /**
             * Builds the route. SillyTavern character IDs are avatar file names (e.g.
             * `Seraphina.png`) and chat files contain spaces, so both are URL-encoded.
             */
            fun create(characterId: String, chatFile: String? = null): String {
                val base = "chat/${Uri.encode(characterId)}"
                return if (chatFile == null) base else "$base?$ARG_CHAT_FILE=${Uri.encode(chatFile)}"
            }
        }

        /** One lorebook's entries. Lorebook names are their IDs (and file names), so URL-encoded. */
        object LorebookDetail {
            const val ARG_NAME = "name"
            const val ROUTE = "lorebook/{$ARG_NAME}"

            fun create(name: String): String = "lorebook/${Uri.encode(name)}"
        }

        /** The entry editor; [NEW_ENTRY] as the uid opens an empty entry. */
        object LorebookEntry {
            const val ARG_NAME = "name"
            const val ARG_UID = "uid"
            const val NEW_ENTRY = -1
            const val ROUTE = "lorebook/{$ARG_NAME}/entry/{$ARG_UID}"

            fun create(name: String, uid: Int): String = "lorebook/${Uri.encode(name)}/entry/$uid"
        }

        /** The Personas list. [ARG_IN_CHAT]: opened from a chat, so picking also locks it to that chat. */
        object Personas {
            const val ARG_IN_CHAT = "inChat"
            const val ROUTE = "personas?$ARG_IN_CHAT={$ARG_IN_CHAT}"

            fun create(inChat: Boolean): String = "personas?$ARG_IN_CHAT=$inChat"
        }

        /** The persona editor; without [ARG_AVATAR_ID] it creates a new persona. */
        object PersonaEditor {
            const val ARG_AVATAR_ID = "avatarId"
            const val ROUTE = "persona?$ARG_AVATAR_ID={$ARG_AVATAR_ID}"

            fun create(avatarId: String? = null): String =
                if (avatarId == null) "persona" else "persona?$ARG_AVATAR_ID=${Uri.encode(avatarId)}"
        }
    }
}