package com.tiffles.travelingtavern.domain.model.apiconnections

/**
 * SillyTavern's model connection as its page reports it. Nothing here is a key: only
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
    val selectedProfileId: String?,
    /** SillyTavern's name for "no profile", which a profile can't be called. */
    val noneProfileName: String = ""
) {
    val selectedProfile: ConnectionProfile? get() = profiles.firstOrNull { it.id == selectedProfileId }

    /** The status line's state: Not checked wins over Connected. */
    val status: ApiStatus
        get() = when {
            connected && bypassed -> ApiStatus.NotChecked
            connected -> ApiStatus.Connected
            else -> ApiStatus.NotConnected
        }
}

/** What the connection's status line says. */
enum class ApiStatus { Connected, NotChecked, NotConnected }

/**
 * One of SillyTavern's APIs. [form]: which of the app's forms it gets, null for "Set up {name}
 * in full SillyTavern".
 */
data class ApiChoice(val id: String, val name: String, val form: ApiForm?) {
    val setUp: Boolean get() = form != null
}

/** Chat Completion (pick a source) or Text Completion (pick a type). */
enum class ApiForm { Chat, Text }

/**
 * One Chat Completion source or Text Completion type, with SillyTavern's saved setup for it.
 * When [setUp] is false the app shows "Set up {name} in full SillyTavern" and the rest is unused.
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

/**
 * What Connect asks SillyTavern to do. [source] is set for Chat Completion, [type] for
 * Text Completion. Blank [key] / [url] / [model] mean "keep SillyTavern's". [unencrypted]: the user
 * said yes to [ApiConnectOutcome.AsksUnencrypted]. [toString] never
 * shows the key, so it can't end up in a log or a test report.
 */
class ApiConnectRequest(
    val api: String,
    val source: String? = null,
    val type: String? = null,
    val key: String? = null,
    val url: String? = null,
    val model: String? = null,
    val unencrypted: Boolean = false
) {
    override fun toString(): String =
        "ApiConnectRequest(api=$api, source=$source, type=$type, key=${if (key.isNullOrBlank()) "none" else "***"}, " +
            "url=${if (url.isNullOrBlank()) "none" else "set"}, model=$model)"
}

/** How Connect ended. */
enum class ApiConnectOutcome {
    Connected,

    /** SillyTavern's check finished without a connection. */
    NotConnected,

    /** The key couldn't be saved; nothing else changed. */
    KeyFailed,

    /**
     * Nothing was done: a key would go to an http:// address, which SillyTavern (from 1.20 on, once a
     * Custom profile was picked) does only after the user says yes.
     */
    AsksUnencrypted,

    /**
     * SillyTavern refused a step, or no answer came in time. Also the page's rare `unsupported`
     * and `noContext`, which the screen can't tell apart, so they show the same inline error.
     */
    Failed,

    /** The session lease refused the command (another device holds it): nothing was sent. */
    Refused
}

/** One model SillyTavern can use: its value ([id]) and the name its list shows. */
data class ApiModel(val id: String, val name: String)

/** How a model pick or a profile action ended. */
enum class ApiActionOutcome {
    Done,

    /** SillyTavern didn't take it, or no answer came in time. */
    Failed,

    /** The session lease refused the command: nothing was sent. */
    Refused
}

/** How Test Message ended. */
enum class TestMessageOutcome {
    /** The model answered with some text. */
    Answered,

    /** An error, an empty answer, or no answer in time. */
    NoAnswer,

    /** The session lease refused the command: nothing was sent. */
    Refused
}
