package com.tiffles.travelingtavern.domain.model.chats

/** How Continue in a new chat ended. [Opened.chatFile] and [NotOpened.chatFile]: the new chat's file, without `.jsonl`. */
sealed interface NewChatResult {
    /** Saved, and the chat the page has open now. */
    data class Opened(val chatFile: String) : NewChatResult

    /** Saved, but the page didn't open it. */
    data class NotOpened(val chatFile: String) : NewChatResult

    /** No new chat (for [NewChatFailure.NoAnswer]: as far as the app knows). [copyName]: a lorebook made for it before that. */
    data class Failed(val failure: NewChatFailure, val copyName: String? = null) : NewChatResult
}

/** Why there is no new chat. */
enum class NewChatFailure {
    /** A reply is being written, or isn't saved yet. */
    Busy,

    /** A message is being edited in the page. */
    Editing,

    /** The page has another chat open, or none. */
    NotOpen,

    /** The old chat's messages didn't arrive, or SillyTavern couldn't load them. */
    NotLoaded,

    /** The Memory Book couldn't be read, or its copy not be saved. */
    CopyFailed,

    /** The new chat's file couldn't be saved. */
    SaveFailed,

    /** The page didn't say in time, reloaded, or another device took over: the chat may exist. */
    NoAnswer,

    /** Refused by the session lease before it reached the page. */
    NotSent
}
