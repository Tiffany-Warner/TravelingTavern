package com.tiffles.travelingtavern.domain.model.chats

/** What SillyTavern has been stuck at for so long that only a page reload may end it. */
enum class StuckPage {
    /** The open chat's messages don't arrive, or it gave up on them. */
    ChatNotLoaded,

    /** The last reply's save doesn't end, and nothing can be sent before it does. */
    ReplySave
}
