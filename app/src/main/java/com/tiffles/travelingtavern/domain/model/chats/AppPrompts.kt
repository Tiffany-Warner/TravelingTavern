package com.tiffles.travelingtavern.domain.model.chats

/** The prompts the app ships with and the user can change, by the sheet or page that has them. */
enum class AppPromptSet { Scene, RealTime, Voice, Pictures }

/** One of those prompts, the same for all chats and characters. */
enum class AppPromptKind(val set: AppPromptSet) {
    MindRead(AppPromptSet.Scene),
    StirThingsUp(AppPromptSet.Scene),
    TheirSide(AppPromptSet.Scene),

    /** Has the AI write the user's message, for the wand in the message box. */
    WriteForMe(AppPromptSet.Scene),

    /** What the character does with the time; the app writes the time itself. */
    KnowsTheTime(AppPromptSet.RealTime),

    /** What the character does with how long the user was away. */
    NoticesAway(AppPromptSet.RealTime),

    /** How a character answers with a voice note. */
    VoiceNote(AppPromptSet.Voice),

    /** How the character marks its tone in a voice note, for a voice that follows such marks. */
    Tone(AppPromptSet.Voice),

    /** How the picture service makes a selfie. */
    Selfie(AppPromptSet.Pictures),

    /** How the picture service makes a picture of the scene. */
    ScenePicture(AppPromptSet.Pictures),

    /** Asks an AI what the character wears and does, before either of them. */
    Moment(AppPromptSet.Pictures)
}

/** Mind read shows a thought in every [everyNth] reply. */
enum class HowOften(val everyNth: Int) { EveryReply(1), EveryOther(2), EveryThird(3) }

/**
 * One prompt: its [text] now, the app's [original], and whether the user has something saved for it
 * ([isEdited]). [howOften]: Mind read only, null for the others. [toString] never shows a text.
 */
data class AppPrompt(
    val kind: AppPromptKind,
    val text: String,
    val original: String,
    val isEdited: Boolean = false,
    val howOften: HowOften? = null
) {
    override fun toString() = "AppPrompt($kind, isEdited=$isEdited, howOften=$howOften)"
}

/** Every prompt of a set. [isNewer]: a newer version of the app saved them, so these are the originals and can't be changed here. */
data class AppPrompts(val prompts: List<AppPrompt>, val isNewer: Boolean = false) {
    operator fun get(kind: AppPromptKind): AppPrompt = prompts.first { it.kind == kind }
}

/** How saving or resetting a prompt went. */
enum class AppPromptChange {
    Saved,

    /** Prompts a newer version of the app saved are never written over. */
    Newer,

    /** Not saved, or no answer in time. */
    Failed
}
