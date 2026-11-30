package com.tiffles.travelingtavern.domain.model

/**
 * SillyTavern's model connection as its page reports it (1.11). Nothing here is a key: only
 * whether one is saved, and its label.
 *
 * [api] is SillyTavern's `main_api` value; [chatSource] and [textType] are the selected Chat
 * Completion source and Text Completion type (both kept whatever the API). [connected] counts a
 * skipped check too; [bypassed] says the check was skipped, so the app never shows a plain
 * "Connected" for it. [model] is what the status line names, null when unknown. [profiles] is
 * empty and [selectedProfileId] null when [profilesAvailable] is false (Connection Manager off).
 */
data class ApiConnection(
    val api: String,
    val chatSource: String,
    val textType: String,
    val connected: Boolean,
    val bypassed: Boolean,
    val model: String?,
    val autoConnect: Boolean,
    val apis: List<ApiChoice>,
    val chatSources: List<ApiSetup>,
    val textTypes: List<ApiSetup>,
    val profilesAvailable: Boolean,
    val profiles: List<ConnectionProfile>,
    val selectedProfileId: String?
) {
    /** The status line's state: Not checked wins over Connected. */
    val status: ApiStatus
        get() = when {
            connected && bypassed -> ApiStatus.NotChecked
            connected -> ApiStatus.Connected
            else -> ApiStatus.NotConnected
        }
}

/** The connection's status line (1.11 spec, Status line). */
enum class ApiStatus { Connected, NotChecked, NotConnected }

/** One of SillyTavern's APIs. [setUp]: the app has a form for it, else "Set up {name} in Advanced". */
data class ApiChoice(val id: String, val name: String, val setUp: Boolean)

/**
 * One Chat Completion source or Text Completion type, with SillyTavern's saved setup for it.
 * When [setUp] is false the app shows "Set up {name} in Advanced" and the rest is unused.
 * [keyLabel] is the active key's label ('' when unlabeled), null when no key is saved.
 * [address] is the saved server address ('' when none) and only used when [hasAddress].
 * [model] is the selected (or typed) model, null when none.
 */
data class ApiSetup(
    val id: String,
    val name: String,
    val setUp: Boolean,
    val key: KeyRule = KeyRule.None,
    val keyLabel: String? = null,
    val hasAddress: Boolean = false,
    val address: String = "",
    val modelKind: ModelKind = ModelKind.Server,
    val model: String? = null
) {
    val keySaved: Boolean get() = keyLabel != null
}

/** Whether a source or type takes a key. */
enum class KeyRule { Required, Optional, None }

/** How the model is chosen: from SillyTavern's list, typed, or the one the server has loaded. */
enum class ModelKind { List, Text, Server }

/** A Connection Manager profile. [id] is SillyTavern's; [name] is what the user sees. */
data class ConnectionProfile(val id: String, val name: String)
