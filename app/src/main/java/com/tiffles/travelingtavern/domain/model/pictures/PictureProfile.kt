package com.tiffles.travelingtavern.domain.model.pictures

/** Who makes the pictures. [title]: its own name, the same in every language. */
enum class PictureService(val title: String) {
    OpenRouter("OpenRouter"),
    Google("Google AI Studio")
}

/** The form of a picture: 2:3, 1:1 or 3:2. */
enum class PictureShape { Tall, Square, Wide }

/**
 * A model that makes pictures. [takesPortrait]: it can be given a character's picture; the others only read words.
 * [answersText]: it can write as well, which a request to it has to say.
 */
data class PictureModel(val id: String, val name: String, val takesPortrait: Boolean, val answersText: Boolean = false)

/**
 * How pictures are made: by which service and model, in which shape and [style] (empty: as the character's portrait).
 * [id] never changes; [name] is only a label.
 */
data class PictureProfile(
    val id: String,
    val name: String,
    val service: PictureService,
    val model: PictureModel,
    val shape: PictureShape = PictureShape.Tall,
    val style: String = ""
)

/** Who says what a selfie shows: the chat's AI, the same with the user checking it, or the user. */
enum class SelfieSetup { ChatAi, ChatAiChecked, Myself }

/**
 * The picture profiles, as SillyTavern has them. [isSupported]: this SillyTavern is new enough for pictures. [isNewer]: a
 * newer version of the app set them up, so this one can't show or change them. [keys]: the services SillyTavern has a key
 * for; the key itself never comes to the app. [sendWhenAsked]: the characters (by id) who offer a picture when the user asks
 * for one in the chat. [lastOutfits]: what the user last wrote as a character's outfit. [selfiePosition]: how a selfie is
 * taken, with `{{char}}` for the name; null when the prompt has no such part.
 */
data class PictureSettings(
    val isSupported: Boolean = true,
    val isNewer: Boolean = false,
    val profiles: List<PictureProfile> = emptyList(),
    val defaultId: String? = null,
    val keys: Set<PictureService> = emptySet(),
    val selfieSetup: SelfieSetup = SelfieSetup.ChatAi,
    val sendWhenAsked: Set<String> = emptySet(),
    val lastOutfits: Map<String, String> = emptyMap(),
    val selfiePosition: String? = null
) {
    val default: PictureProfile? get() = profiles.firstOrNull { it.id == defaultId }

    /** A picture can be made. */
    val isSetUp: Boolean get() = isSupported && !isNewer && default != null

    val hasRoom: Boolean get() = profiles.size < MAX_PROFILES

    /** Never shows what the characters wear. */
    override fun toString() = "PictureSettings(isSupported=$isSupported, isNewer=$isNewer, size=${profiles.size})"

    fun profile(id: String): PictureProfile? = profiles.firstOrNull { it.id == id }

    /** Another profile than [id] has [name], capital letters aside. */
    fun isNameTaken(name: String, id: String): Boolean = profiles.any { it.id != id && it.name.isSameNameAs(name) }

    /** [name], or "[name] 2", "[name] 3" … when a profile has it. A number at its end counts on: "Fast 2" gives "Fast 3". */
    fun freeName(name: String): String {
        if (profiles.none { it.name.isSameNameAs(name) }) return name
        val number = NUMBER_AT_END.find(name.trim())
        val base = number?.let { name.trim().take(it.range.first) } ?: name.trim()
        val start = (number?.groupValues?.get(1)?.toInt() ?: 1) + 1
        return generateSequence(start) { it + 1 }.map { "$base $it" }.first { free -> profiles.none { it.name.isSameNameAs(free) } }
    }

    /** The default once profile [id] is deleted: the next in the list takes over, after the last one the first. Null: none is left. */
    fun defaultAfterDeleting(id: String): String? {
        if (id != defaultId) return defaultId
        val at = profiles.indexOfFirst { it.id == id }
        return (profiles.getOrNull(at + 1) ?: profiles.firstOrNull { it.id != id })?.id
    }

    private fun String.isSameNameAs(other: String) = trim().equals(other.trim(), ignoreCase = true)

    companion object {
        const val MAX_PROFILES = 20
        private val NUMBER_AT_END = Regex(" (\\d{1,4})$")
    }
}

/** How a change to the profiles ended. */
enum class PictureChange {
    Saved,

    /** A newer version of the app set them up: nothing was changed. */
    Newer,
    Failed
}
