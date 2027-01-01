package com.tiffles.travelingtavern.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore

/** The app's single Preferences DataStore. */
val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Keys for everything stored in [settingsDataStore]. Credentials are stored as Tink ciphertext. */
object SettingsKeys {
    val SERVER_BASE_URL = stringPreferencesKey("server_base_url")
    val SERVER_USERNAME_ENCRYPTED = stringPreferencesKey("server_username_enc")
    val SERVER_PASSWORD_ENCRYPTED = stringPreferencesKey("server_password_enc")

    /** Chats hidden from the Chats tab, as `avatar/chatFile` keys. */
    val HIDDEN_CHATS = stringSetPreferencesKey("hidden_chats")

    /** The user's own names for chats, as a JSON object of chat to name. */
    val CHAT_NAMES = stringPreferencesKey("chat_names")

    /** The app's light or dark choice, as the name of an `Appearance`. */
    val APPEARANCE = stringPreferencesKey("appearance")

    /** The size of messages' text, as the name of a `MessageTextSize`. */
    val MESSAGE_TEXT_SIZE = stringPreferencesKey("message_text_size")

    /** The marks for laughs and moods show in the text of a character's voice note. */
    val SHOW_VOICE_EMOTIONS = booleanPreferencesKey("show_voice_emotions")

    /** Visual novel mode: on or off, and the names of a `MessageLook` and a `TextRoom`. */
    val VISUAL_NOVEL_ON = booleanPreferencesKey("visual_novel_on")
    val VISUAL_NOVEL_MESSAGES = stringPreferencesKey("visual_novel_messages")
    val VISUAL_NOVEL_ROOM = stringPreferencesKey("visual_novel_room")

    /** The sheet that explains visual novel mode was shown. */
    val VISUAL_NOVEL_INTRO_SEEN = booleanPreferencesKey("visual_novel_intro_seen")

    /** The servers whose SillyTavern has its model for emotions, by address. */
    val EMOTIONS_READY = stringSetPreferencesKey("emotions_ready")

    /** The voices chosen for characters among this phone's, as JSON by server. */
    val PHONE_VOICES = stringPreferencesKey("phone_voices")

    /** The one-time desktop extension dialog was shown. */
    val EXTENSION_PROMPT_SHOWN = booleanPreferencesKey("extension_prompt_shown")

    /** Full SillyTavern's first-visit banner was shown. */
    val FULL_SILLYTAVERN_BANNER_SEEN = booleanPreferencesKey("full_sillytavern_banner_seen")
}
